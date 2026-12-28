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
        cover.setBackgroundColor(0xffaeb3b8);
        LinearLayout body=new LinearLayout(owner);
        body.setPadding(dp(18),dp(20),dp(18),dp(20));
        body.setOrientation(LinearLayout.VERTICAL);body.setGravity(Gravity.CENTER);
        cover.addView(body,new FrameLayout.LayoutParams(-1,-2));
        LinearLayout card=new LinearLayout(owner);
        card.setOrientation(LinearLayout.VERTICAL);card.setGravity(Gravity.CENTER);
        GradientDrawable bg=paint(24,0xfffffbf7,0xfff5f8ff,0xfffffcf6);
        bg.setStroke(dp(2),0xffffffff);card.setBackground(bg);card.setClipToOutline(true);
        card.setElevation(dp(10));card.setPadding(0,0,0,dp(19));
        body.addView(card,new LinearLayout.LayoutParams(Math.min(dp(288),owner.getResources().getDisplayMetrics().widthPixels-dp(36)),-2));
        View stripe=new View(owner);stripe.setBackground(paint(0,0xffffa313,0xffffefd3,0xff22b755));card.addView(stripe,-1,dp(14));
        ImageView logo=new ImageView(owner);logo.setImageResource(R.drawable.tp_launch_brand);
        card.addView(logo,new LinearLayout.LayoutParams(dp(76),dp(76)));
        text(card,"Please Wait...",21,0xff111829,true,5);
        text(card,"Processing your request...",13,0xff394151,false,5);
        LinearLayout dots=new LinearLayout(owner);dots.setGravity(Gravity.CENTER);card.addView(dots,-1,dp(30));
        int[] colors={0xffff9121,0xffb8c1cb,0xff30ae58};
        for(int i=0;i<3;i++){
            View dot=new View(owner);dot.setBackgroundColor(colors[i]);
            GradientDrawable circle=new GradientDrawable();circle.setShape(GradientDrawable.OVAL);circle.setColor(colors[i]);dot.setBackground(circle);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(9),dp(9));lp.setMargins(dp(6),dp(8),dp(6),0);dots.addView(dot,lp);
            android.view.animation.AlphaAnimation pulse=new android.view.animation.AlphaAnimation(.35f,1f);
            pulse.setStartOffset(i*120);pulse.setDuration(500);pulse.setRepeatMode(2);pulse.setRepeatCount(-1);dot.startAnimation(pulse);
        }
        hint=text(card,"",13,0xff075d44,true,6);hint.setVisibility(View.GONE);
        hint.setOnClickListener(v->{if(stalled){reload.run();resume();}});
        parent.addView(cover,new FrameLayout.LayoutParams(-1,-1));
        web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }
    void pause(){running=false;generation++;web.removeCallbacks(probe);}
    void resume(){
        if(finished)return;
        pause();running=true;stalled=false;since=SystemClock.elapsedRealtime();
        hint.setVisibility(View.GONE);web.post(probe);
    }
    private void check(){
        if(!running||finished||owner.isFinishing()||owner.isDestroyed())return;
        if(SystemClock.elapsedRealtime()-since>15000){
            stalled=true;hint.setVisibility(View.VISIBLE);hint.setText("Check your connection. Tap here to retry.");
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
