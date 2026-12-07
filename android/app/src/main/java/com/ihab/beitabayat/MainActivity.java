package com.ihab.beitabayat;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceResponse;
import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.io.File;
import org.json.JSONObject;

/** تطبيق مستقل: ملفات التطبيق جوه الـ APK، وبيحدّث نفسه في الخلفية من غير إشعار. */
public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String HOME = "https://" + HOST + "/www/index.html";
    private static final String REMOTE = "https://ihabali300-png.github.io/beit-elabayat/";
    private static final String[] FILES = {"index.html", "manifest.json", "version.json"};
    private WebViewAssetLoader loader;
    private volatile boolean checking = false;
    private volatile String pendingOpen = null;
    private static final int PICK_CONTACT = 41, PICK_FILE = 42, CAM_PERM = 43;
    private WebView web;
    private ValueCallback<Uri[]> fileCb;
    private Uri camUri;
    private WebChromeClient.FileChooserParams pendingParams;

    /** Bridge used by the page: window.BeitApp.pickContact() → opens the phone's contacts. */
    public class Bridge {
        @JavascriptInterface public void pickContact() {
            runOnUiThread(() -> {
                try {
                    startActivityForResult(new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), PICK_CONTACT);
                } catch (Exception e) { sendContact(null, null); }
            });
        }
        @JavascriptInterface public void setLateList(String json) {
            LateReceiver.schedule(MainActivity.this, json);
            if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
                runOnUiThread(() -> requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 44));
        }
        @JavascriptInterface public String openTarget() { String t = pendingOpen; pendingOpen = null; return t == null ? "" : t; }
        @JavascriptInterface public void checkUpdate() { updateInBackground(); }
        @JavascriptInterface public int localVersion() { return localV(); }
        @JavascriptInterface public void setBars(String hex, boolean light) {
            runOnUiThread(() -> {
                try {
                    int c = android.graphics.Color.parseColor(hex);
                    getSharedPreferences("ui", MODE_PRIVATE).edit().putString("bg", hex).putBoolean("light", light).apply();
                    web.setBackgroundColor(c);
                    getWindow().setStatusBarColor(c);
                    getWindow().setNavigationBarColor(c);
                    android.view.View d = getWindow().getDecorView();
                    int f = d.getSystemUiVisibility();
                    f = light ? (f | 0x2000 | 0x10) : (f & ~0x2000 & ~0x10); // light status + nav bar icons
                    d.setSystemUiVisibility(f);
                } catch (Exception e) { }
            });
        }
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        pendingOpen = getIntent() != null ? getIntent().getStringExtra("open") : null;
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setTextZoom(100);                 // حجم خط الموبايل الكبير ميبوّظش التصميم
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        web.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null);
        web.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
        applySavedBars();
        s.setUserAgentString(s.getUserAgentString() + " BeitApk");
        web.addJavascriptInterface(new Bridge(), "BeitApp");
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                if (p.isCaptureEnabled() && checkSelfPermission("android.permission.CAMERA") != PackageManager.PERMISSION_GRANTED) {
                    pendingParams = p;
                    requestPermissions(new String[]{"android.permission.CAMERA"}, CAM_PERM);
                    return true;
                }
                openChooser(p);
                return true;
            }
            @Override public void onPermissionRequest(PermissionRequest r) { runOnUiThread(() -> r.grant(r.getResources())); }
        });
        loader = new WebViewAssetLoader.Builder().setDomain(HOST)
            .addPathHandler("/www/", path -> {
                try {
                    File f = new File(new File(getFilesDir(), "www"), path);
                    InputStream in = f.isFile() ? new FileInputStream(f) : getAssets().open("www/" + path);
                    String mime = path.endsWith(".html") ? "text/html" : path.endsWith(".json") ? "application/json" : path.endsWith(".png") ? "image/png" : "application/octet-stream";
                    return new WebResourceResponse(mime, "utf-8", in);
                } catch (Exception e) { return null; }
            }).build();
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return loader.shouldInterceptRequest(r.getUrl()); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (HOST.equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (ActivityNotFoundException e) { }
                return true;
            }
        });
        if (saved != null) web.restoreState(saved); else web.loadUrl(HOME);
        updateInBackground();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        String t = i.getStringExtra("open");
        if (t != null && web != null) web.evaluateJavascript("window.openFromNotif && openFromNotif('" + t.replaceAll("[^a-z]", "") + "')", null);
    }

    @Override protected void onResume() { super.onResume(); updateInBackground(); }

    /* ===== 🔄 التحديث الصامت: بينزّل النسخة الجديدة ويحطها جوه التطبيق ===== */
    private static int parseV(String json) {
        try { return new JSONObject(json).optInt("v", 0); } catch (Exception e) { return 0; }
    }
    private int localV() {
        try {
            File f = new File(new File(getFilesDir(), "www"), "version.json");
            InputStream in = f.isFile() ? new FileInputStream(f) : getAssets().open("www/version.json");
            return parseV(new String(readAll(in), StandardCharsets.UTF_8));
        } catch (Exception e) { return 0; }
    }
    private static byte[] readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        in.close(); return o.toByteArray();
    }
    private static byte[] download(String url) throws java.io.IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url + (url.contains("?") ? "&" : "?") + "_=" + System.currentTimeMillis()).openConnection();
        c.setUseCaches(false); c.setConnectTimeout(15000); c.setReadTimeout(30000);
        try { if (c.getResponseCode() != 200) throw new java.io.IOException("HTTP " + c.getResponseCode()); return readAll(c.getInputStream()); }
        finally { c.disconnect(); }
    }
    private void updateInBackground() {
        if (checking) return;
        checking = true;
        new Thread(() -> {
            try {
                byte[] vj = download(REMOTE + "version.json");
                int remote = parseV(new String(vj, StandardCharsets.UTF_8));
                if (remote <= localV()) return;
                File tmp = new File(getFilesDir(), "www_new"), dst = new File(getFilesDir(), "www");
                deleteDir(tmp); tmp.mkdirs();
                for (String n : FILES) {
                    byte[] b = n.equals("version.json") ? vj : download(REMOTE + n);
                    if (n.equals("index.html") && !new String(b, StandardCharsets.UTF_8).contains("APP_V")) return;  // ملف ناقص
                    try (FileOutputStream o = new FileOutputStream(new File(tmp, n))) { o.write(b); }
                }
                deleteDir(dst);
                if (!tmp.renameTo(dst)) return;
                runOnUiThread(() -> web.evaluateJavascript("window.onNativeUpdate && window.onNativeUpdate()", null));
            } catch (Exception e) { /* مفيش نت — هيحاول تاني بعدين */ }
            finally { checking = false; }
        }).start();
    }
    private static void deleteDir(File d) {
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) { if (f.isDirectory()) deleteDir(f); else f.delete(); }
        d.delete();
    }

    /** لون الثيم المحفوظ يتطبق أول ما التطبيق يفتح، قبل الصفحة */
    private void applySavedBars() {
        try {
            android.content.SharedPreferences p = getSharedPreferences("ui", MODE_PRIVATE);
            int c = android.graphics.Color.parseColor(p.getString("bg", "#050f08"));
            boolean light = p.getBoolean("light", false);
            web.setBackgroundColor(c);
            getWindow().getDecorView().setBackgroundColor(c);
            getWindow().setStatusBarColor(c);
            getWindow().setNavigationBarColor(c);
            if (light) getWindow().getDecorView().setSystemUiVisibility(0x2000 | 0x10);
        } catch (Exception e) { }
    }

    private void openChooser(WebChromeClient.FileChooserParams p) {
        Intent cam = null;
        camUri = null;
        try {
            File dir = new File(getCacheDir(), "cam");
            dir.mkdirs();
            File f = new File(dir, "photo_" + System.currentTimeMillis() + ".jpg");
            camUri = FileProvider.getUriForFile(this, getPackageName() + ".files", f);
            cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            cam.putExtra(MediaStore.EXTRA_OUTPUT, camUri);
            cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception e) { cam = null; }
        try {
            if (p.isCaptureEnabled() && cam != null) { startActivityForResult(cam, PICK_FILE); return; }
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            String[] acc = p.getAcceptTypes();
            pick.setType(acc != null && acc.length > 0 && acc[0] != null && !acc[0].isEmpty() ? acc[0] : "*/*");
            if (p.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            camUri = null;
            startActivityForResult(Intent.createChooser(pick, "اختاري صورة"), PICK_FILE);
        } catch (Exception e) {
            if (fileCb != null) { fileCb.onReceiveValue(null); fileCb = null; }
        }
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == CAM_PERM && pendingParams != null) {
            WebChromeClient.FileChooserParams p = pendingParams;
            pendingParams = null;
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) openChooser(p);
            else if (fileCb != null) { fileCb.onReceiveValue(null); fileCb = null; }
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == PICK_FILE) {
            Uri[] out = null;
            if (res == RESULT_OK) {
                if (data != null && data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    out = new Uri[n];
                    for (int i = 0; i < n; i++) out[i] = data.getClipData().getItemAt(i).getUri();
                } else if (data != null && data.getData() != null) out = new Uri[]{data.getData()};
                else if (camUri != null) out = new Uri[]{camUri};
            }
            if (fileCb != null) { fileCb.onReceiveValue(out); fileCb = null; }
            return;
        }
        if (req != PICK_CONTACT) return;
        if (res != RESULT_OK || data == null || data.getData() == null) { sendContact(null, null); return; }
        String name = null, phone = null;
        try (Cursor c = getContentResolver().query(data.getData(), new String[]{
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER }, null, null, null)) {
            if (c != null && c.moveToFirst()) { name = c.getString(0); phone = c.getString(1); }
        } catch (Exception e) { }
        sendContact(name, phone);
    }

    private void sendContact(String name, String phone) {
        try {
            JSONObject o = new JSONObject();
            o.put("name", name == null ? "" : name);
            o.put("phone", phone == null ? "" : phone);
            final String js = "window.onContactPicked && window.onContactPicked(" + o.toString() + ")";
            runOnUiThread(() -> web.evaluateJavascript(js, null));
        } catch (Exception e) { }
    }

    @Override protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); web.saveState(out); }

    @Override public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
}
