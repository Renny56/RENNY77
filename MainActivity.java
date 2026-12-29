package ke.myassistant;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import java.util.LinkedHashMap;
import java.util.List;
import org.json.JSONArray;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.util.ArrayList;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private WebView web;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.addJavascriptInterface(this, "Android");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                if (url.startsWith("file:")) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Nothing can open that", Toast.LENGTH_SHORT).show();
                }
                return true;
            }
            @Override
            public void onPageFinished(WebView v, String url) {
                if (Intent.ACTION_ASSIST.equals(getIntent().getAction())) listen();
            }
        });
        web.setWebChromeClient(new android.webkit.WebChromeClient());
        web.loadUrl("file:///android_asset/index.html");
        setContentView(web);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (Intent.ACTION_ASSIST.equals(intent.getAction())) listen();
    }

    private boolean allowed() {
        String[] needed = {"android.permission.READ_CONTACTS", "android.permission.CALL_PHONE",
            "android.permission.READ_PHONE_STATE"};
        for (String p : needed) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(() -> requestPermissions(needed, 2));
                return false;
            }
        }
        return true;
    }

    // Returns a message, or a JSON array of choices when more than one number matches.
    @JavascriptInterface
    public String call(String who, int sim) {
        if (!allowed()) return "Allow the permissions, then say it again.";
        if (who.matches("[+0-9 -]{3,}")) return dial(who, sim);
        LinkedHashMap<String, String[]> exact = new LinkedHashMap<>(), partial = new LinkedHashMap<>();
        String want = who.toLowerCase().trim();
        try (Cursor c = getContentResolver().query(Phone.CONTENT_URI,
                new String[]{Phone.DISPLAY_NAME, Phone.NUMBER}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String name = c.getString(0), num = c.getString(1);
                if (name == null || num == null) continue;
                String digits = num.replaceAll("[^0-9]", "");
                String key = digits.substring(Math.max(0, digits.length() - 9));
                String low = name.toLowerCase().trim();
                if (low.equals(want)) exact.put(key, new String[]{name, num});
                else if (low.contains(want)) partial.put(key, new String[]{name, num});
            }
        }
        if (exact.size() == 1) {
            String[] one = exact.values().iterator().next();
            String result = dial(one[1], sim);
            return result.startsWith("Calling") ? "Calling " + one[0] + "." : result;
        }
        LinkedHashMap<String, String[]> found = exact.isEmpty() ? partial : exact;
        if (found.isEmpty()) return "No contact matches " + who + ".";
        JSONArray list = new JSONArray();
        for (String[] f : found.values()) list.put(new JSONArray().put(f[0]).put(f[1]));
        return list.toString();
    }

    // sim is 1 or 2, or 0 to leave the choice to the phone.
    @JavascriptInterface
    public String dial(String number, int sim) {
        if (!allowed()) return "Allow the permissions, then say it again.";
        try {
            TelecomManager telecom = (TelecomManager) getSystemService(TELECOM_SERVICE);
            Bundle extras = new Bundle();
            if (sim > 0) {
                List<PhoneAccountHandle> sims = telecom.getCallCapablePhoneAccounts();
                if (sim > sims.size()) return "SIM " + sim + " was not found.";
                extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, sims.get(sim - 1));
            }
            telecom.placeCall(Uri.fromParts("tel", number, null), extras);
            return "Calling " + number + ".";
        } catch (Exception e) {
            return "The call failed: " + e.getMessage();
        }
    }

    private static String clean(CharSequence s) {
        return s.toString().toLowerCase().replaceAll("[^a-z0-9]", "");
    }

    @JavascriptInterface
    public String open(String query) {
        String want = clean(query);
        if (want.isEmpty()) return "";
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        ResolveInfo best = null;
        for (ResolveInfo app : pm.queryIntentActivities(main, 0)) {
            String label = clean(app.loadLabel(pm));
            if (label.equals(want)) { best = app; break; }
            if (best == null && label.contains(want)) best = app;
        }
        if (best == null) return "";
        Intent launch = pm.getLaunchIntentForPackage(best.activityInfo.packageName);
        if (launch == null) return "";
        startActivity(launch);
        return best.loadLabel(pm).toString();
    }

    @JavascriptInterface
    public void listen() {
        runOnUiThread(() -> {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            try {
                startActivityForResult(i, 1);
            } catch (Exception e) {
                Toast.makeText(this, "No speech recognition on this phone", Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != 1 || result != RESULT_OK || data == null) return;
        ArrayList<String> words = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (words != null && !words.isEmpty())
            web.evaluateJavascript("run(" + JSONObject.quote(words.get(0)) + ")", null);
    }
}
