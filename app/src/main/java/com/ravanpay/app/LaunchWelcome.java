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
        hint=text(body,"",13,0xff364c4d,false,15);hint.setMinHeight(dp(36));
        hint.setOnClickListener(v->{if(stalled){reload.run();resume();}});
        parent.addView(cover,new FrameLayout.LayoutParams(-1,-1));
        web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }
    void pause(){running=false;generation++;web.removeCallbacks(probe);}
    void resume(){
        if(finished)return;
        pause();running=true;stalled=false;since=SystemClock.elapsedRealtime();
        hint.setText("");web.post(probe);
    }
    private void check(){
        if(!running||finished||owner.isFinishing()||owner.isDestroyed())return;
        if(SystemClock.elapsedRealtime()-since>15000){
            stalled=true;hint.setText("Check your connection. Tap here to retry.");
        }
        if(!((MainActivity)owner).isAccountPage()){later();return;}
        int token=generation;
        web.evaluateJavascript("(function(){var e=function(k){var v=document.getElementById(k);return v&&!v.classList.contains('hidden')};if(document.documentElement.classList.contains('tp-session-covered'))return 0;if(e('tpMailGate'))return 2;if(e('loading')||document.documentElement.classList.contains('tp-booting'))return 0;if(e('appView'))return 2;return e('authView')&&typeof window.showAuth==='function'?1:0})()",v->{
            if(token!=generation||!running||finished)return;
            if(!"1".equals(v)&&!"2".equals(v)){later();return;}
            finished=true;pause();parent.removeView(cover);
            web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        });
    }
    private void later(){web.postDelayed(probe,stalled?700:100);}
}
