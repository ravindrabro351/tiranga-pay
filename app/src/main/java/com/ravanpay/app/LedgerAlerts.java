package com.ravanpay.app;

import android.app.*;
import android.content.*;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import java.util.*;
import org.json.JSONObject;

final class LedgerAlerts {
    static final String CHANNEL="tiranga_ledger_v1";
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("ledger_alerts",Context.MODE_PRIVATE);}
    static void setup(Activity a){
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel ch=new NotificationChannel(CHANNEL,"Transaction alerts",NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Tiranga Pay transaction history updates");
            ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
            a.getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
        if(Build.VERSION.SDK_INT>=33 && !allowed(a) && !prefs(a).getBoolean("asked",false)){
            prefs(a).edit().putBoolean("asked",true).apply();
            a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},7610);
        }
    }
    static boolean allowed(Context c){
        return Build.VERSION.SDK_INT<33 || c.checkSelfPermission("android.permission.POST_NOTIFICATIONS")==0;
    }
    static synchronized void session(Context c,String uid){
        SharedPreferences p=prefs(c);
        if(!uid.equals(p.getString("uid",""))){
            p.edit().putString("uid",uid).apply();
            c.getSystemService(NotificationManager.class).cancelAll();
        }
    }
    static String hash(String s){
        try{return android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8")),android.util.Base64.NO_WRAP);}
        catch(Exception ex){throw new IllegalStateException(ex);}
    }
    static String money(String amount){
        if(!amount.matches("-?[0-9]{1,16}(\\.[0-9]+)?"))return "";
        java.text.NumberFormat fmt=java.text.NumberFormat.getInstance(new Locale("en","IN"));
        fmt.setMinimumFractionDigits(2);
        fmt.setMaximumFractionDigits(2);
        return "₹"+fmt.format(new java.math.BigDecimal(amount));
    }
    static synchronized void show(Context c,JSONObject d){
        SharedPreferences p=prefs(c);
        String uid=d.optString("uid"), key=d.optString("key");
        if(uid.isEmpty()||!uid.equals(p.getString("uid",""))||key.isEmpty()||!allowed(c))return;
        String tag=hash(uid+"|"+key);
        if(p.contains("seen_"+tag))return;
        String kind=d.optString("kind"), status=d.optString("status");
        if(!kind.matches("credit|debit")||!status.matches("completed|rejected|failed|cancelled|pending|processing|verifying|updated"))return;
        String value=money(d.optString("amount"));
        if(value.isEmpty())return;
        boolean credit=kind.equals("credit");
        String label=status.equals("completed")?(credit?"credited":"debited"):kind+" "+status;
        String ref=d.optString("ref12"),batch=d.optString("batchCode");
        String line=batch.matches("[1-9][0-9]{3}")?"Batch ID: "+batch:"Wallet entry";
        String time="";
        long stamp=d.optLong("stamp",0);
        if(stamp>0){
            java.text.SimpleDateFormat date=new java.text.SimpleDateFormat("dd-MM-yy HH:mm:ss",Locale.US);
            date.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
            time=date.format(new Date(stamp))+" IST";
        }
        String number=ref.matches("[0-9]{12}")?"Ref ID: "+ref:"";
        String details=line+(time.isEmpty()?"":"\n"+time)+(number.isEmpty()?"":"\n"+number);
        boolean night=(c.getResources().getConfiguration().uiMode & 48)==32;
        int color=credit?(night?0xff71e59b:0xff007336):(night?0xffff9292:0xffbb1827);
        android.text.SpannableString title=new android.text.SpannableString(value+" "+label);
        title.setSpan(new android.text.style.ForegroundColorSpan(color),0,value.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        CharSequence shortTitle=android.text.TextUtils.concat(title," • ",line);
        String info=time;
        android.widget.RemoteViews compact=new android.widget.RemoteViews(c.getPackageName(),R.layout.tp_compact);
        compact.setTextViewText(R.id.tp_sum,shortTitle);
        compact.setTextViewText(R.id.tp_info,info);
        compact.setTextViewText(R.id.tp_number,number);
        android.widget.RemoteViews full=new android.widget.RemoteViews(c.getPackageName(),R.layout.tp_full);
        full.setTextViewText(R.id.tp_sum,title);
        full.setTextViewText(R.id.tp_info,details);
        Intent open=new Intent(c,MainActivity.class).setAction("com.ravanpay.app.HISTORY")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi=PendingIntent.getActivity(c,7611,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b=new NotificationCompat.Builder(c,CHANNEL)
            .setSmallIcon(R.drawable.tp_alert).setColor(color).setContentTitle(title)
            .setContentText(line+(ref.matches("[0-9]{12}")?" • Ref "+ref:""))
            .setStyle(new NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(compact).setCustomBigContentView(full).setCustomHeadsUpContentView(full)
            .setContentIntent(pi).setAutoCancel(true).setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(Notification.DEFAULT_ALL);
        try{
            c.getSystemService(NotificationManager.class).notify(tag,7611,b.build());
            long now=System.currentTimeMillis();
            SharedPreferences.Editor e=p.edit().putLong("seen_"+tag,now);
            for(String k:p.getAll().keySet())if(k.startsWith("seen_")&&now-p.getLong(k,now)>604800000L)e.remove(k);
            e.apply();
        }catch(SecurityException ignored){}
    }
}
