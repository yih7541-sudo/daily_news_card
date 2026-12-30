package com.dailynews.app;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.File;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String HOME = "https://yih7541-sudo.github.io/daily_news_card/";
    private WebView web;
    private volatile String startKey = "";
    private volatile boolean visible;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String k = getIntent().getStringExtra("key");
        if (k != null && b == null) startKey = k;
        web = new WebView(this);
        web.setBackgroundColor(0);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.addJavascriptInterface(new Bridge(), "App");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                // 앱 안에는 이 화면만 띄우고, 기사 링크는 모두 브라우저로 연다
                Uri u = r.getUrl();
                if ("https".equals(u.getScheme()) || "http".equals(u.getScheme())) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) { /* 브라우저 없음 */ }
                }
                return true;
            }
        });
        setContentView(web);
        web.loadDataWithBaseURL(HOME, Store.screen(this), "text/html", "UTF-8", null);
        CheckJob.channel(this);
        CheckJob.schedule(this);
        if (!CheckJob.prefs(this).getBoolean("asked", false)) askPermission();
    }

    private void askPermission() {
        CheckJob.prefs(this).edit().putBoolean("asked", true).apply();
        if (Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    private void js(String s) { web.evaluateJavascript(s, null); }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) {
        js("window.onNotifChanged&&onNotifChanged()");
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        String k = i.getStringExtra("key");
        if (k != null) js("window.openEdition&&openEdition(" + JSONObject.quote(k) + ")");
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        web.onResume();
        js("window.onNotifChanged&&onNotifChanged()");
    }

    @Override protected void onPause() { visible = false; web.onPause(); super.onPause(); }

    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }

    @Override public void onBackPressed() {
        web.evaluateJavascript("!!(window.onBack&&onBack())", new ValueCallback<String>() {
            @Override public void onReceiveValue(String v) { if (!"true".equals(v)) moveTaskToBack(true); }
        });
    }

    private final class Bridge {
        private File data(String name) {
            return name.matches("[a-z]{1,20}") ? Store.file(MainActivity.this, "data-" + name + ".json") : null;
        }
        @JavascriptInterface public String index() { return Store.index(MainActivity.this).toString().equals("{}") ? "" : Store.index(MainActivity.this).toString(); }
        @JavascriptInterface public String edition(String key) {
            File f = Store.edition(MainActivity.this, key);
            return f == null ? "" : Store.read(f);
        }
        @JavascriptInterface public String load(String name) {
            File f = data(name);
            return f == null ? "" : Store.read(f);
        }
        @JavascriptInterface public void save(String name, String value) {
            File f = data(name);
            if (f != null) try { Store.write(f, value); } catch (Exception e) { /* 저장 공간 부족 */ }
        }
        @JavascriptInterface public String startKey() { String k = startKey; startKey = ""; return k; }
        @JavascriptInterface public boolean notifOn() {
            return getSystemService(NotificationManager.class).areNotificationsEnabled();
        }
        @JavascriptInterface public void askNotif() {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
        @JavascriptInterface public void sync() {
            new Thread() { @Override public void run() {
                final boolean ok = Store.sync(getApplicationContext());
                if (visible) CheckJob.markSeen(getApplicationContext());
                runOnUiThread(new Runnable() { @Override public void run() {
                    if (!isDestroyed()) js("window.onSync&&onSync(" + ok + ")");
                } });
            } }.start();
        }
    }
}
