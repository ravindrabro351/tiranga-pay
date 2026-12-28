package com.ravanpay.app;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebView;
import android.widget.*;
import android.os.SystemClock;

final class LaunchWelcome {
    private final Activity owner;
    private final WebView web;
    private final Runnable reload;
    private final FrameLayout parent;
    private final ScrollView cover;
    private final TextView hint;
    private final Runnable probe=this::check;
    private int generation;
    private boolean running,finished,stalled;
    private long since;
    private String pending="";
    private int dp(int value){return Math.round(value*owner.getResources().getDisplayMetrics().density);}
    private GradientDrawable paint(int r,int... colors){
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,colors);
        bg.setCornerRadius(dp(r));return bg;
    }
    private TextView text(LinearLayout container,String value,int size,int color,boolean bold,int gap){
        TextView v=new TextView(owner);
        v.setText(value);v.setTextSize(size);v.setTextColor(color);v.setGravity(Gravity.CENTER);
        if(bold)v.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(gap);container.addView(v,lp);return v;
    }
    private void action(LinearLayout card,String label,String key,int color,int... colors){
        TextView button=text(card,label,16,color,true,10);
        button.setMinHeight(dp(48));button.setFocusable(true);
        GradientDrawable bg=paint(24,colors);
        if(!"login".equals(key))bg.setStroke(dp(1),0xffe7d8b7);
        button.setBackground(bg);
        button.setOnClickListener(v->{
            pending=key;
            if(stalled){reload.run();resume();}
            hint.setText("Opening "+label+"…");
        });
    }
    LaunchWelcome(Activity activity,WebView view,Runnable retry){
        owner=activity;web=view;reload=retry;parent=(FrameLayout)view.getParent();
        cover=new ScrollView(owner);cover.setFillViewport(true);cover.setClickable(true);
        cover.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xffffefd1,0xfff8faff,0xffe2f6ee}));
        LinearLayout body=new LinearLayout(owner);
        body.setPadding(dp(16),dp(32),dp(16),dp(24));
        body.setOrientation(LinearLayout.VERTICAL);body.setGravity(Gravity.CENTER);
        cover.addView(body,new FrameLayout.LayoutParams(-1,-2));
        ImageView logo=new ImageView(owner);logo.setImageResource(R.drawable.tp_launch_brand);
        body.addView(logo,new LinearLayout.LayoutParams(dp(88),dp(88)));
        text(body,"TIRANGA PAY",26,0xffbd5409,true,6);
        text(body,"Bharat ka Vishwas, Tirange ke Saath",13,0xff56676b,false,2);
        LinearLayout card=new LinearLayout(owner);
        card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(19),dp(28),dp(19),dp(20));
        card.setBackground(paint(22,0xffffffff,0xfff8faff));card.setElevation(dp(5));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(14);body.addView(card,lp);
        View stripe=new View(owner);stripe.setBackground(paint(4,0xffff9225,0xffffffff,0xff07843d));card.addView(stripe,-1,dp(6));
        text(card,"Welcome to Tiranga Pay",21,0xff815116,true,18);
        text(card,"Safe • Fast • Trusted",14,0xff263845,false,12).setPadding(0,0,0,dp(16));
        action(card,"Login","login",0xffffffff,0xfff89d01,0xffdf6700,0xff008737);
        action(card,"Register","register",0xff76511e,0xfffff8e6,0xfffff3dc);
        action(card,"Customer Support","support",0xff086448,0xfff0fcf4,0xffe6f9eb);
        hint=text(body,"",13,0xff364c4d,false,15);hint.setMinHeight(dp(36));
        hint.setOnClickListener(v->{if(stalled){reload.run();resume();}});
        parent.addView(cover,new FrameLayout.LayoutParams(-1,-1));
        web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }
    void pause(){running=false;generation++;web.removeCallbacks(probe);}
    void resume(){
        if(finished)return;
        pause();running=true;stalled=false;since=SystemClock.elapsedRealtime();
        hint.setText(pending.isEmpty()?"":"Connecting…");web.post(probe);
    }
    private void check(){
        if(!running||finished||owner.isFinishing()||owner.isDestroyed())return;
        if(SystemClock.elapsedRealtime()-since>15000){
            stalled=true;hint.setText("Check your connection. Tap here to retry.");
        }
        if(!((MainActivity)owner).isAccountPage()){later();return;}
        int token=generation;
        web.evaluateJavascript("(function(){var e=function(k){var v=document.getElementById(k);return v&&!v.classList.contains('hidden')};if(e('tpMailGate'))return 2;if(e('loading')||document.documentElement.classList.contains('tp-booting'))return 0;if(e('appView'))return 2;return e('authView')&&typeof window.showAuth==='function'?1:0})()",v->{
            if(token!=generation||!running||finished)return;
            if(!"1".equals(v)&&!"2".equals(v)){later();return;}
            if("1".equals(v)&&!pending.isEmpty()&&((MainActivity)owner).isAccountPage()){
                String target="support".equals(pending)?"#supportBeforeLogin":"[data-auth="+pending+"]";
                web.evaluateJavascript("document.querySelector('"+target+"')?.click()",null);
            }
            finished=true;pause();parent.removeView(cover);
            web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        });
    }
    private void later(){web.postDelayed(probe,stalled?700:100);}
}
