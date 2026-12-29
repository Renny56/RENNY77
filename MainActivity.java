package ke.myassistant;

import android.app.Activity;
import android.content.Intent;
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
        });
        web.loadUrl("file:///android_asset/index.html");
        setContentView(web);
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
