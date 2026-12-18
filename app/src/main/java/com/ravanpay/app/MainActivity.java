package com.ravanpay.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String USER_PANEL_URL = "https://tirangapayroyalhub.web.app/user/";
    private WebView webView;
    private static final int REQUEST_PROFILE_PHOTO = 4512;
    private android.webkit.ValueCallback<Uri[]> pendingPhoto;

    private boolean isAccountPage() {
        String current = webView.getUrl();
        if (current == null) return false;
        Uri page = Uri.parse(current);
        return "https".equalsIgnoreCase(page.getScheme())
                && "tirangapayroyalhub.web.app".equalsIgnoreCase(page.getHost())
                && (page.getPort() == -1 || page.getPort() == 443)
                && page.getPath() != null && page.getPath().startsWith("/user/");
    }

    private void installPhotoPicker() {
        webView.setWebChromeClient(new android.webkit.WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, android.webkit.ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (!isAccountPage() || pendingPhoto != null) {
                    callback.onReceiveValue(null);
                    return true;
                }
                pendingPhoto = callback;
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                pick.setType("image/*");
                pick.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/jpeg", "image/png", "image/webp"});
                pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    startActivityForResult(pick, REQUEST_PROFILE_PHOTO);
                } catch (android.content.ActivityNotFoundException missing) {
                    pick.setAction(Intent.ACTION_GET_CONTENT);
                    try {
                        startActivityForResult(Intent.createChooser(pick, "Choose photo"), REQUEST_PROFILE_PHOTO);
                    } catch (RuntimeException error) {
                        finishPhoto(null);
                        showPhotoError();
                    }
                } catch (SecurityException denied) {
                    finishPhoto(null);
                    showPhotoError();
                }
                return true;
            }
        });
    }

    private void showPhotoError() {
        android.widget.Toast.makeText(this, "Choose a readable JPG, PNG or WebP photo.",
                android.widget.Toast.LENGTH_LONG).show();
    }

    private void finishPhoto(Uri uri) {
        android.webkit.ValueCallback<Uri[]> callback = pendingPhoto;
        pendingPhoto = null;
        if (callback != null) callback.onReceiveValue(uri == null ? null : new Uri[]{uri});
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQUEST_PROFILE_PHOTO || pendingPhoto == null) return;
        if (result != RESULT_OK || data == null || !isAccountPage()) {
            finishPhoto(null);
            return;
        }
        Uri uri = data.getData();
        if (uri == null && data.getClipData() != null && data.getClipData().getItemCount() == 1)
            uri = data.getClipData().getItemAt(0).getUri();
        boolean valid = false;
        if (uri != null && "content".equals(uri.getScheme())) {
            try {
                String type = getContentResolver().getType(uri);
                valid = "image/jpeg".equals(type) || "image/png".equals(type) || "image/webp".equals(type);
            } catch (RuntimeException ignored) {
                valid = false;
            }
        }
        finishPhoto(valid ? uri : null);
        if (!valid) showPhotoError();
    }

    @Override
    protected void onDestroy() {
        finishPhoto(null);
        super.onDestroy();
    }



    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        webView = findViewById(R.id.webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);

        webView.clearCache(true);

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url == null) return false;
                if (latestApkUrl().equals(url) && isAccountPage()) {
                    downloadTirangaPay();
                    return true;
                }
                Uri uri = Uri.parse(url);
                String scheme = uri.getScheme();
                String host = uri.getHost();
                boolean telegram = "tg".equalsIgnoreCase(scheme)
                        || "t.me".equalsIgnoreCase(host)
                        || "telegram.me".equalsIgnoreCase(host)
                        || "telegram.dog".equalsIgnoreCase(host);
                boolean upi = "upi".equalsIgnoreCase(scheme)
                        || "phonepe".equalsIgnoreCase(scheme)
                        || "paytmmp".equalsIgnoreCase(scheme);
                if (upi) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    } catch (Exception ignored) {
                        view.loadUrl("https://play.google.com/store/search?q=upi%20payment&c=apps");
                    }
                    return true;
                }
                if (telegram) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    } catch (Exception ignored) {
                        // If Telegram is not installed, allow the WebView/browser to handle the URL.
                        view.loadUrl(url);
                    }
                    return true;
                }
                return false;
            }
        });

        webView.setDownloadListener((url, userAgent, disposition, mime, length) -> {
            if (latestApkUrl().equals(url) && isAccountPage()) downloadTirangaPay();
        });
        installPhotoPicker();
        webView.loadUrl(USER_PANEL_URL);
        checkForAppUpdate();
    }


    /** Checks the latest GitHub Release. The update check is optional and never blocks app startup. */
    private long lastApkTap = -10000L;
    private String latestApkUrl() {
        return "https://github.com/" + BuildConfig.GITHUB_REPOSITORY + "/releases/latest/download/TirangaPay.apk";
    }

    private void downloadTirangaPay() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastApkTap < 2000L) return;
        lastApkTap = now;
        Uri uri = Uri.parse(latestApkUrl());
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                android.app.DownloadManager dm = (android.app.DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                android.app.DownloadManager.Request request = new android.app.DownloadManager.Request(uri);
                request.setTitle("Tiranga Pay.apk");
                request.setMimeType("application/vnd.android.package-archive");
                request.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                // Keep existing downloads intact.
                String name = "Tiranga Pay.apk";
                java.io.File folder = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS);
                for (int i = 1; new java.io.File(folder, name).exists(); i++) name = "Tiranga Pay (" + i + ").apk";
                request.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, name);
                dm.enqueue(request);
                android.widget.Toast.makeText(this, "Downloading Tiranga Pay.apk", android.widget.Toast.LENGTH_SHORT).show();
                return;
            } catch (RuntimeException unavailable) { /* Use the browser below. */ }
        }
        try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
        catch (RuntimeException unavailable) {
            android.widget.Toast.makeText(this, "Open the Tiranga Pay website in Chrome to download.", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void checkForAppUpdate() {
        final String repository = BuildConfig.GITHUB_REPOSITORY;
        if (repository == null || repository.trim().isEmpty()) return;
        new Thread(() -> {
            HttpURLConnection connection = null;
            try {
                URL url = new URL("https://api.github.com/repos/" + repository + "/releases/latest");
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                int code = connection.getResponseCode();
                if (code != 200) return;
                BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
                StringBuilder body = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) body.append(line);
                reader.close();
                JSONObject release = new JSONObject(body.toString());
                String tag = release.optString("tag_name", "");
                int latestVersion = 0;
                try { latestVersion = Integer.parseInt(tag.replaceFirst("^[^0-9]*", "")); } catch (Exception ignored) {}
                if (latestVersion <= BuildConfig.VERSION_CODE) return;
                JSONArray assets = release.optJSONArray("assets");
                if (assets == null) return;
                String downloadUrl = null;
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.optJSONObject(i);
                    if (asset != null && "TirangaPay.apk".equals(asset.optString("name"))) {
                        downloadUrl = asset.optString("browser_download_url", null);
                        break;
                    }
                }
                if (downloadUrl == null || downloadUrl.isEmpty()) return;
                final String apkUrl = downloadUrl;
                final String releaseName = release.optString("name", tag);
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Tiranga Pay Update Available")
                        .setMessage("A new version is available: " + releaseName + "\nDownload the update now?")
                        .setNegativeButton("Later", (dialog, which) -> dialog.dismiss())
                        .setPositiveButton("Download Update", (dialog, which) -> {
                            try { downloadTirangaPay(); }
                            catch (Exception ignored) {}
                        })
                        .setCancelable(true)
                        .show();
                });
            } catch (Exception e) {
                Log.d("RavanPayUpdate", "Update check skipped: " + e.getMessage());
            } finally {
                if (connection != null) connection.disconnect();
            }
        }).start();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
