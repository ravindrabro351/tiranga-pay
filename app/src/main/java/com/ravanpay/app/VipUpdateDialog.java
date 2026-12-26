package com.ravanpay.app;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Local, network-disabled artwork. All actions are native and user initiated. */
final class VipUpdateDialog extends Dialog {
    private final WebView art;
    private final Button left, right;
    private final int width, height;
    private int mode;
    private boolean ready;
    private String pending;
    private String lastStatus = "";

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    VipUpdateDialog(Activity activity, Runnable closed) {
        super(activity, android.R.style.Theme_Material_Dialog_NoActionBar);
        Window win=getWindow();
        win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        win.setGravity(Gravity.CENTER);
        win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        win.setDimAmount(0.55f);
        android.util.DisplayMetrics dm=activity.getResources().getDisplayMetrics();
        width=Math.min((int)(dm.widthPixels*.96f),Math.min((int)(440*dm.density),(int)(dm.heightPixels*1.72f)));
        height=Math.round(width*200f/380f);
        FrameLayout root=new FrameLayout(activity);
        art=new WebView(activity);
        art.setBackgroundColor(Color.TRANSPARENT);
        art.getSettings().setAllowFileAccess(false);
        art.getSettings().setAllowContentAccess(false);
        art.getSettings().setBlockNetworkLoads(true);
        art.getSettings().setJavaScriptEnabled(true);
        art.setVerticalScrollBarEnabled(false);
        art.setHorizontalScrollBarEnabled(false);
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        art.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,String url){return true;}
            @Override public void onPageFinished(WebView view,String url){
                ready=true;
                if(isShowing()&&pending!=null)view.evaluateJavascript(pending,null);
            }
        });
        root.addView(art,new FrameLayout.LayoutParams(width,height));
        left=new Button(activity);right=new Button(activity);
        for(Button button:new Button[]{left,right}){
            button.setBackgroundColor(Color.TRANSPARENT);
            button.setMinHeight(0);button.setMinWidth(0);
            root.addView(button);
        }
        setContentView(root);
        setOnDismissListener(d->{
            ready=false;
            root.removeView(art);
            art.destroy();
            closed.run();
        });
        try(InputStream in=activity.getAssets().open("vip-update.html");
            ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] bytes=new byte[4096];
            int n;
            while((n=in.read(bytes))!=-1)out.write(bytes,0,n);
            art.loadDataWithBaseURL("https://update.invalid/",new String(out.toByteArray(),StandardCharsets.UTF_8),"text/html","UTF-8",null);
        }catch(java.io.IOException e){throw new IllegalStateException("Missing bundled update artwork",e);}
    }
    @Override protected void onStart(){
        super.onStart();
        getWindow().setLayout(width,height);
    }
    private void action(Button b,String label,int x,int y,int w,int h,Runnable handler){
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(width*w/380,height*h/200);
        lp.gravity=Gravity.LEFT|Gravity.TOP;
        lp.leftMargin=width*x/380;lp.topMargin=height*y/200;
        b.setLayoutParams(lp);
        b.setEnabled(true);
        b.setVisibility(View.VISIBLE);
        b.setContentDescription(label);
        b.setOnClickListener(v->{b.setEnabled(false);handler.run();});
    }
    private void paint(long count,long total,boolean checking,boolean saved){
        pending="updateView("+mode+","+count+","+total+","+checking+","+saved+")";
        if(ready&&isShowing())art.evaluateJavascript(pending,null);
    }
    void prompt(Runnable download){
        setTitle("Tiranga Pay update available");
        action(left,"Not now",30,116,119,49,this::dismiss);
        action(right,"Download Tiranga Pay",151,116,199,49,download);
        paint(0,-1,false,false);
    }
    void downloading(Runnable cancel){
        mode=1;
        setCancelable(false);
        setCanceledOnTouchOutside(false);
        right.setVisibility(View.GONE);
        action(left,"Cancel download",28,130,324,44,()->{cancel.run();dismiss();});
        report(0,-1,false);
    }
    void report(long count,long total,boolean checking){
        if(mode!=1)return;
        paint(count,total,checking,false);
        String status=checking?"Checking signature":total>0?"Downloading "+count*100/total+" percent":
            String.format(Locale.ROOT,"Downloading %.2f MB",count/1048576d);
        if(!lastStatus.equals(status)){
            lastStatus=status;
            left.setContentDescription(status+". Cancel download");
        }
    }
    void complete(boolean saved,Runnable install){
        mode=2;
        setCancelable(true);setCanceledOnTouchOutside(true);
        setTitle("Download complete");
        action(left,"Later",30,116,119,49,this::dismiss);
        action(right,"Install update",151,116,199,49,()->{dismiss();install.run();});
        paint(0,-1,false,saved);
        right.announceForAccessibility("Download complete. Install update or choose Later.");
    }
}
