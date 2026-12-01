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
import androidx.core.content.FileProvider;
import java.io.File;
import org.json.JSONObject;

/** Full-screen WebView around the بيت العبايات web app (served from GitHub Pages, so it updates by itself). */
public class MainActivity extends Activity {
    private static final String HOME = "https://ihabali300-png.github.io/beit-elabayat/";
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
        @JavascriptInterface public void setBars(String hex, boolean light) {
            runOnUiThread(() -> {
                try {
                    int c = android.graphics.Color.parseColor(hex);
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
        web.setBackgroundColor(0xFF050F08);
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
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("ihabali300-png.github.io".equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (ActivityNotFoundException e) { }
                return true;
            }
        });
        if (saved != null) web.restoreState(saved); else web.loadUrl(HOME);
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
