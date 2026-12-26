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

    private boolean tpHistory;
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if("com.ravanpay.app.HISTORY".equals(intent.getAction())&&isAccountPage()){
            webView.evaluateJavascript("window.dispatchEvent(new Event('tpOpenLedger'))",null);
        }
    }
    private void attachLedger(){

        tpHistory="com.ravanpay.app.HISTORY".equals(getIntent().getAction());
        if(!androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER))return;
        androidx.webkit.WebViewCompat.addWebMessageListener(webView,"TirangaLedger",
            java.util.Collections.singleton("https://tirangapayroyalhub.web.app"),
            (view,message,origin,main,reply)->{
                if(!main||!isAccountPage())return;
                try{
                    JSONObject data=new JSONObject(message.getData());
                    String uid=data.optString("uid");
                    if("session".equals(data.optString("action"))){
                        LedgerAlerts.session(this,uid);
                        if(uid.isEmpty())return;
                        if(tpHistory){
                            tpHistory=false;
                            reply.postMessage(new JSONObject().put("uid",uid).put("open",true).toString());
                        }
                        // TP_FCM_HOOK
                    }else if("entry".equals(data.optString("action")))LedgerAlerts.show(this,data);
                }catch(Exception ignored){}
            });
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
        stopApk=true;
        if(apkDialog!=null&&apkDialog.isShowing())apkDialog.dismiss();
        updates.removeCallbacksAndMessages(null);
        super.onDestroy();
    }



    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        LedgerAlerts.setup(this);

        webView = findViewById(R.id.webView);
        fitSystemBars();

        WebSettings settings = webView.getSettings();
        settings.setUserAgentString(settings.getUserAgentString()+" TirangaPayApp/"+BuildConfig.VERSION_CODE);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(false);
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
                if (latestApkUrl().equals(url)) {
                    if (!isAccountPage()) return true;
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
        opening = new android.widget.ProgressBar(this);
        ((android.widget.FrameLayout)webView.getParent()).addView(opening,
            new android.widget.FrameLayout.LayoutParams(-2,-2,android.view.Gravity.CENTER));
    }

    private android.widget.ProgressBar opening;
    private boolean visible, checkingRelease, panelLoaded;
    private int lastOffered;
    private final Handler updates = new Handler(Looper.getMainLooper());
    private final Runnable poll = this::checkForAppUpdate;
    private final Runnable fallback = this::openPanel;

    private static final int ALERT_PERMISSION = 7610;
    private boolean waitingForAlerts, alertAttempted, startedPanelCheck;

    @Override protected void onResume(){
        super.onResume();
        if(waitingForAlerts)return;
        if(!alertAttempted && Build.VERSION.SDK_INT>=33 && !LedgerAlerts.allowed(this)
                && !LedgerAlerts.prefs(this).getBoolean("notificationDecisionV2",false)){
            alertAttempted=true;
            waitingForAlerts=true;
            try{
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},ALERT_PERMISSION);
                return;
            }catch(RuntimeException unavailable){
                waitingForAlerts=false;
                Log.w("TirangaPay","Notification permission dialog unavailable");
            }
        }
        startPanelCheck();
    }

    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(code,permissions,grants);
        if(code!=ALERT_PERMISSION)return;
        waitingForAlerts=false;
        if(grants.length>0 && permissions.length>0 &&
                android.Manifest.permission.POST_NOTIFICATIONS.equals(permissions[0])){
            LedgerAlerts.prefs(this).edit().putBoolean("notificationDecisionV2",true).apply();
        }
        startPanelCheck();
    }

    private void startPanelCheck(){
        if(!visible || waitingForAlerts || startedPanelCheck || isFinishing() || isDestroyed())return;
        startedPanelCheck=true;
        if(!panelLoaded)updates.postDelayed(fallback,2500);
        checkForAppUpdate();
    }

    @Override protected void onStart(){
        super.onStart();
        visible=true;
        if(panelLoaded && isAccountPage()){
            webView.evaluateJavascript("window.dispatchEvent(new Event('tpAppStart'))",null);
        }
    }
    @Override protected void onStop(){
        if(panelLoaded && isAccountPage()){
            webView.evaluateJavascript("window.dispatchEvent(new Event('tpAppStop'))",null);
        }
        visible=false;
        startedPanelCheck=false;
        updates.removeCallbacks(poll);
        updates.removeCallbacks(fallback);
        super.onStop();
    }
    private void openPanel(){
        if(!visible || panelLoaded || isDestroyed() || isFinishing() ||
           (apkDialog!=null && apkDialog.isShowing())) return;
        panelLoaded=true;
        opening.setVisibility(android.view.View.GONE);
        attachLedger();
        webView.loadUrl(USER_PANEL_URL);
    }
    private void checked(int version){
        checkingRelease=false;
        if(!visible || isDestroyed() || isFinishing())return;
        updates.removeCallbacks(fallback);
        if(version>BuildConfig.VERSION_CODE && version>lastOffered && !apkBusy &&
           activeApk==null && (apkDialog==null || !apkDialog.isShowing())){
            lastOffered=version;
            offerApk(version);
        }
        openPanel();
        updates.removeCallbacks(poll);
        updates.postDelayed(poll,300000L);
    }

    private String latestApkUrl() {
        return "https://github.com/" + BuildConfig.GITHUB_REPOSITORY + "/releases/latest/download/TirangaPay.apk";
    }

    private void fitSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            android.view.View root = (android.view.View) webView.getParent();
            root.setBackgroundColor(android.graphics.Color.WHITE);
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets area = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
                v.setPadding(area.left, area.top, area.right, area.bottom);
                return android.view.WindowInsets.CONSUMED;
            });
            root.post(root::requestApplyInsets);
        }
    }

    private android.app.Dialog apkDialog;
    private volatile boolean apkBusy;
    private volatile boolean stopApk;
    private volatile HttpURLConnection activeApk;
    private static final String APK_MIME = "application/vnd.android.package-archive";

    private void downloadTirangaPay() { offerApk(0); }

    private void offerApk(int version) {
        if (isFinishing() || isDestroyed() || apkBusy || activeApk != null || (apkDialog != null && apkDialog.isShowing())) return;
        VipUpdateDialog dialog = new VipUpdateDialog(this, this::openPanel);
        apkDialog = dialog;
        dialog.show();
        dialog.prompt(() -> startApkDownload(dialog,version));
    }

    private void apkError(String message) {
        if (isDestroyed() || isFinishing()) return;
        apkDialog = new AlertDialog.Builder(this).setTitle("Download failed").setMessage(message)
            .setOnDismissListener(d->openPanel()).setNegativeButton("Cancel",null).setPositiveButton("Download",(d,i)->{apkDialog=null;downloadTirangaPay();}).show();
    }

    @SuppressWarnings("deprecation")
    private void checkApk(java.io.File file,int version) throws Exception {
        android.content.pm.PackageManager pm = getPackageManager();
        android.content.pm.PackageInfo remote = pm.getPackageArchiveInfo(file.getAbsolutePath(),android.content.pm.PackageManager.GET_SIGNATURES);
        android.content.pm.PackageInfo local = pm.getPackageInfo(getPackageName(),android.content.pm.PackageManager.GET_SIGNATURES);
        if (remote == null || !getPackageName().equals(remote.packageName) || remote.versionCode < local.versionCode || (version>0 && remote.versionCode!=version) ||
            remote.signatures == null || remote.signatures.length == 0 || !java.util.Arrays.equals(local.signatures,remote.signatures))
            throw new java.io.IOException("APK verification failed. Check the signed release.");
    }

    private void startApkDownload(VipUpdateDialog progress,int version) {
        if(apkBusy || !progress.isShowing()) return;
        apkBusy=true;
        stopApk=false;
        progress.downloading(()->{
            stopApk=true;
            HttpURLConnection c=activeApk;
            if(c!=null)new Thread(c::disconnect).start();
        });
        new Thread(()->{
            java.io.File tmp=null;
            try {
                java.io.File dir=new java.io.File(getCacheDir(),"updates");
                if(!dir.exists()&&!dir.mkdirs())throw new java.io.IOException("Storage unavailable");
                tmp=java.io.File.createTempFile("tp-", ".apk",dir);
                URL url=new URL(version==0?latestApkUrl():latestApkUrl().replace("/latest/download/", "/download/v"+version+"/"));
                for(int hop=0;hop<6;hop++){
                    if(stopApk)return;
                    String host=url.getHost().toLowerCase(java.util.Locale.ROOT);
                    if(!"https".equals(url.getProtocol()) || !(host.equals("github.com") || host.endsWith(".githubusercontent.com")))
                        throw new java.io.IOException("Unexpected download host");
                    HttpURLConnection c=(HttpURLConnection)url.openConnection();
                    activeApk=c;
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(15000);c.setReadTimeout(30000);
                    c.setRequestProperty("Accept-Encoding","identity");
                    c.setRequestProperty("User-Agent","TirangaPay-Android/"+BuildConfig.VERSION_CODE);
                    int code=c.getResponseCode();
                    if(code>=300&&code<400&&c.getHeaderField("Location")!=null){
                        url=new URL(url,c.getHeaderField("Location"));c.disconnect();continue;
                    }
                    if(code!=200)throw new java.io.IOException("Release download failed (HTTP "+code+")");
                    int total=c.getContentLength();
                    long count=0,last=-500;
                    try(java.io.InputStream input=c.getInputStream();java.io.FileOutputStream out=new java.io.FileOutputStream(tmp)){
                        byte[] buf=new byte[32768];int n;
                        while((n=input.read(buf))!=-1){
                            if(stopApk)return;
                            count+=n;
                            if(count>268435456L)throw new java.io.IOException("Unexpected file size");
                            out.write(buf,0,n);
                            long tick=android.os.SystemClock.elapsedRealtime();
                            if(tick-last>=250){
                                last=tick;
                                final long received=count;
                                runOnUiThread(()->{if(progress.isShowing()&&!stopApk)progress.report(received,total,false);});
                            }
                        }
                    }
                    if(count==0 || (total>0&&count!=total))throw new java.io.IOException("Incomplete download");
                    if(stopApk)return;
                    final long finished=count;
                    runOnUiThread(()->{if(progress.isShowing()&&!stopApk)progress.report(finished,finished,true);});
                    checkApk(tmp,version);
                    if(stopApk)return;
                    java.io.File file=new java.io.File(dir,"Tiranga Pay.apk");
                    if(!tmp.renameTo(file))throw new java.io.IOException("Could not save APK");
                    Uri copy=saveDownload(file);
                    runOnUiThread(()->{
                        if(stopApk||isFinishing()||isDestroyed())return;
                        if(progress.isShowing())progress.complete(copy!=null,()->installApk(file));
                    });
                    return;
                }
                throw new java.io.IOException("Too many redirects");
            }catch(Exception e){
                runOnUiThread(()->{if(!stopApk&&!isDestroyed()&&!isFinishing()){progress.dismiss();apkError(e instanceof java.io.IOException && e.getMessage()!=null && !e.getMessage().contains("://")?e.getMessage():"Check connection and storage. Try again.");}});
            }finally{
                if(tmp!=null)tmp.delete();
                if(activeApk!=null)activeApk.disconnect();
                activeApk=null;
                apkBusy=false;
            }
        }).start();
    }

    private Uri saveDownload(java.io.File file) {
        if(Build.VERSION.SDK_INT<29)return null;
        android.content.ContentResolver cr=getContentResolver();
        android.content.ContentValues v=new android.content.ContentValues();
        v.put("_display_name","Tiranga Pay.apk");v.put("mime_type",APK_MIME);v.put("is_pending",1);
        Uri u=null;
        try{
            u=cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
            if(u==null)return null;
            try(java.io.InputStream in=new java.io.FileInputStream(file);java.io.OutputStream out=cr.openOutputStream(u)){
                byte[] buf=new byte[32768];int n;
                while((n=in.read(buf))!=-1)out.write(buf,0,n);
            }
            v.clear();v.put("is_pending",0);cr.update(u,v,null,null);
            return u;
        }catch(Exception e){if(u!=null)try{cr.delete(u,null,null);}catch(Exception ignored){}return null;}
    }

    private void installApk(java.io.File file){
        try{
            Uri u=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".updates",file);
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u,APK_MIME).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        }catch(RuntimeException e){apkError("Open the downloaded APK from Downloads.");}
    }


    private void checkForAppUpdate() {
        if(checkingRelease || !visible)return;
        final String repository = BuildConfig.GITHUB_REPOSITORY;
        if (repository == null || repository.trim().isEmpty()){openPanel();return;}
        checkingRelease=true;
        new Thread(() -> {
            int found=0;
            HttpURLConnection connection = null;
            try {
                URL url = new URL("https://api.github.com/repos/" + repository + "/releases/latest");
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setUseCaches(false);
                connection.setRequestProperty("User-Agent","TirangaPay-Android/"+BuildConfig.VERSION_CODE);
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
                if(!tag.matches("v[1-9][0-9]*") || release.optBoolean("draft") || release.optBoolean("prerelease"))return;
                int latestVersion=Integer.parseInt(tag.substring(1));
                if(latestVersion<=BuildConfig.VERSION_CODE)return;
                JSONArray assets=release.optJSONArray("assets");
                if(assets==null)return;
                for(int i=0;i<assets.length();i++){
                    JSONObject asset=assets.optJSONObject(i);
                    if(asset!=null && "TirangaPay.apk".equals(asset.optString("name")) &&
                       "uploaded".equals(asset.optString("state")) && asset.optLong("size")>0){
                        found=latestVersion;
                        break;
                    }
                }
            } catch (Exception e) {
                Log.d("RavanPayUpdate", "Update check skipped: " + e.getMessage());
            } finally {
                if (connection != null) connection.disconnect();
                final int result=found;
                updates.post(()->checked(result));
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
