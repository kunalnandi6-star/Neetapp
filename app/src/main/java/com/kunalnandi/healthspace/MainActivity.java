package com.kunalnandi.healthspace;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int FILE_REQ = 41;
    private static final String HOST = "appassets.androidplatform.net";
    private WebView web;
    private WebView printWeb;
    private ValueCallback<Uri[]> fileCb;
    private Uri cameraUri;
    private File cameraFile;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("healthspace", MODE_PRIVATE);
        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setTextZoom(100);

        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .setDomain(HOST)
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                return loader.shouldInterceptRequest(req.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (HOST.equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                return openChooser(params);
            }
        });

        web.addJavascriptInterface(new Bridge(), "Android");
        if (saved != null) web.restoreState(saved);
        else web.loadUrl("https://" + HOST + "/assets/www/index.html");
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    private boolean openChooser(WebChromeClient.FileChooserParams params) {
        String[] accept = params.getAcceptTypes();
        List<String> mimes = new ArrayList<>();
        boolean wantsImage = false;
        if (accept != null) for (String a : accept) {
            for (String part : a.split(",")) {
                String t = part.trim();
                if (t.isEmpty()) continue;
                if (t.startsWith("image")) wantsImage = true;
                if (t.equals(".json") || t.equals("application/json")) {
                    mimes.add("application/json"); mimes.add("application/octet-stream"); mimes.add("text/plain");
                } else if (t.contains("/")) mimes.add(t);
            }
        }
        if (mimes.isEmpty()) { mimes.add("*/*"); wantsImage = true; }

        Intent camera = null;
        if (wantsImage) {
            try {
                File dir = new File(getCacheDir(), "camera");
                dir.mkdirs();
                cameraFile = new File(dir, "photo_" + System.currentTimeMillis() + ".jpg");
                cameraUri = FileProvider.getUriForFile(this, getPackageName() + ".files", cameraFile);
                camera = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                camera.putExtra(MediaStore.EXTRA_OUTPUT, cameraUri);
                camera.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception e) { camera = null; cameraUri = null; }
        } else { cameraUri = null; }

        try {
            if (params.isCaptureEnabled() && camera != null) {
                startActivityForResult(camera, FILE_REQ);
                return true;
            }
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType(mimes.size() == 1 ? mimes.get(0) : "*/*");
            if (mimes.size() > 1) pick.putExtra(Intent.EXTRA_MIME_TYPES, mimes.toArray(new String[0]));
            pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE);
            Intent chooser = Intent.createChooser(pick, "Choose file");
            if (camera != null) chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{camera});
            startActivityForResult(chooser, FILE_REQ);
            return true;
        } catch (ActivityNotFoundException e) {
            if (fileCb != null) { fileCb.onReceiveValue(null); fileCb = null; }
            Toast.makeText(this, "No app found to pick files", Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req != FILE_REQ || fileCb == null) return;
        Uri[] res = null;
        if (result == RESULT_OK) {
            if (data != null && data.getClipData() != null) {
                ClipData c = data.getClipData();
                res = new Uri[c.getItemCount()];
                for (int i = 0; i < c.getItemCount(); i++) res[i] = c.getItemAt(i).getUri();
            } else if (data != null && data.getData() != null) {
                res = new Uri[]{data.getData()};
            } else if (cameraUri != null && cameraFile != null && cameraFile.length() > 0) {
                res = new Uri[]{cameraUri};
            }
        }
        fileCb.onReceiveValue(res);
        fileCb = null;
    }

    private File writeCache(String b64, String name) throws Exception {
        File dir = new File(getCacheDir(), "share");
        dir.mkdirs();
        String safe = name.replaceAll("[^A-Za-z0-9._ -]", "_");
        if (safe.isEmpty()) safe = "file";
        File f = new File(dir, safe);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(Base64.decode(b64, Base64.DEFAULT)); }
        return f;
    }

    private void callJs(final String js) {
        runOnUiThread(() -> web.evaluateJavascript(js, null));
    }

    private class Bridge {
        @JavascriptInterface public boolean isApp() { return true; }

        @JavascriptInterface public String version() {
            try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return ""; }
        }

        @JavascriptInterface public boolean hasKey() { return !prefs.getString("key", "").isEmpty(); }

        @JavascriptInterface public void setKey(String k) { prefs.edit().putString("key", k == null ? "" : k.trim()).apply(); }

        @JavascriptInterface public void clearKey() { prefs.edit().remove("key").apply(); }

        @JavascriptInterface public void claude(final String body, final String cbId) {
            new Thread(() -> {
                int code = 0;
                String text;
                try {
                    URL url = new URL("https://api.anthropic.com/v1/messages");
                    HttpURLConnection c = (HttpURLConnection) url.openConnection();
                    c.setConnectTimeout(30000);
                    c.setReadTimeout(180000);
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setRequestProperty("content-type", "application/json");
                    c.setRequestProperty("x-api-key", prefs.getString("key", ""));
                    c.setRequestProperty("anthropic-version", "2023-06-01");
                    try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
                    code = c.getResponseCode();
                    InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    if (in != null) { byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) bo.write(buf, 0, n); in.close(); }
                    text = bo.toString("UTF-8");
                } catch (Exception e) {
                    code = 0;
                    text = String.valueOf(e.getMessage());
                }
                callJs("window.__native(" + JSONObject.quote(cbId) + "," + code + "," + JSONObject.quote(text) + ")");
            }).start();
        }

        @JavascriptInterface public String saveFile(String b64, String name, String mime) {
            try {
                byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.Downloads.DISPLAY_NAME, name);
                    v.put(MediaStore.Downloads.MIME_TYPE, mime);
                    v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/HealthSpace");
                    Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                    if (u == null) return "";
                    try (OutputStream o = getContentResolver().openOutputStream(u)) { o.write(bytes); }
                    return "Downloads/HealthSpace/" + name;
                } else {
                    File dir = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "HealthSpace");
                    dir.mkdirs();
                    File f = new File(dir, name);
                    try (FileOutputStream o = new FileOutputStream(f)) { o.write(bytes); }
                    return f.getAbsolutePath();
                }
            } catch (Exception e) { return ""; }
        }

        @JavascriptInterface public boolean openFile(String b64, String name, String mime) {
            try {
                File f = writeCache(b64, name);
                Uri u = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".files", f);
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(u, mime);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(i, "Open with"));
                return true;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface public boolean shareFile(String b64, String name, String mime) {
            try {
                File f = writeCache(b64, name);
                Uri u = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".files", f);
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType(mime);
                i.putExtra(Intent.EXTRA_STREAM, u);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(i, "Share"));
                return true;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface public void printHtml(final String html, final String job) {
            runOnUiThread(() -> {
                printWeb = new WebView(MainActivity.this);
                printWeb.setWebViewClient(new WebViewClient() {
                    @Override public void onPageFinished(WebView v, String url) {
                        PrintManager pm = (PrintManager) getSystemService(PRINT_SERVICE);
                        PrintDocumentAdapter ad = v.createPrintDocumentAdapter(job);
                        pm.print(job, ad, new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build());
                    }
                });
                printWeb.loadDataWithBaseURL("https://" + HOST + "/assets/www/", html, "text/html", "UTF-8", null);
            });
        }

        @JavascriptInterface public void toast(String t) {
            runOnUiThread(() -> Toast.makeText(MainActivity.this, t, Toast.LENGTH_SHORT).show());
        }
    }
}
