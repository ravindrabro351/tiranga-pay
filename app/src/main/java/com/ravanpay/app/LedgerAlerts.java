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
    static boolean muted(String kind){
        return !"credit".equals(kind) && !"debit".equals(kind);
    }
    static int amountColor(String kind,boolean night){
        if("credit".equals(kind))return night?0xff71e59b:0xff007336;
        if("debit".equals(kind))return night?0xffff9292:0xffbb1827;
        return 0;
    }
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
        if(muted(kind))return;
        if(!kind.matches("credit|debit|bonus|commission|withdrawal|transaction")||!status.matches("completed|rejected|failed|cancelled|pending|processing|verifying|updated"))return;
        String label=Character.toUpperCase(kind.charAt(0))+kind.substring(1);
        if(!status.equals("completed"))label+=" · "+status;
        else switch(kind){
            case "credit": label="credited";break;
            case "debit": label="debited";break;
            case "bonus": label="bonus received";break;
            case "commission": label="commission earned";break;
            case "withdrawal": label="withdrawal successful";break;
            default:label="wallet update";
        }
        String value=money(d.optString("amount")),asset=d.optString("asset"),units=d.optString("units");
        if(asset.matches("USDT|BTC")&&units.matches("[0-9]+(\\.[0-9]+)?"))value=units+" "+asset+(value.isEmpty()?"":" · "+value);
        android.text.SpannableString title=new android.text.SpannableString((value.isEmpty()?"":value+" ")+label);
        int mode=c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        int tint=amountColor(kind,mode==android.content.res.Configuration.UI_MODE_NIGHT_YES);
        if(tint!=0&&!value.isEmpty())title.setSpan(new android.text.style.ForegroundColorSpan(tint),0,value.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        String wallet=d.optString("wallet"),ref=d.optString("ref12"),context=d.optString("context");
        if(context.trim().matches("(?i)Admin batch|Admin entry|Batch adjustment|Manual adjustment"))context="Tiranga Pay";
        String line="Tiranga Pay Wallet"+(wallet.matches("[0-9]{4}")?" X"+wallet:"");
        if(!context.isEmpty()&&!"Tiranga Pay".equalsIgnoreCase(context))line+=" • "+context;
        String details=line, time="";
        long stamp=d.optLong("stamp",0);
        if(stamp>0){
            java.text.SimpleDateFormat date=new java.text.SimpleDateFormat("dd-MM-yy HH:mm:ss",Locale.US);
            date.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
            time=date.format(new Date(stamp));
            details+="\n"+time+" IST";
        }
        String balance=money(d.optString("balance")),current=money(d.optString("current"));
        if(!balance.isEmpty())details+="\nWallet balance "+balance;
        else if(!current.isEmpty())details+="\nCurrent wallet balance "+current;
        if(ref.matches("[0-9]{12}"))details+="\nRef ID: "+ref;
        int color=!status.equals("completed")?0xff555555:kind.equals("debit")?0xffba2121:kind.equals("commission")?0xff007b77:kind.equals("bonus")?0xff965300:0xff007340;
        CharSequence shortTitle=android.text.TextUtils.concat(title," • Wallet",wallet.matches("[0-9]{4}")?" X"+wallet:"");
        String bal=!balance.isEmpty()?"Bal "+balance:!current.isEmpty()?"Now "+current:"";
        String info=time+(time.isEmpty()||bal.isEmpty()?"":" • ")+bal;
        String number=ref.matches("[0-9]{12}")?"Ref "+ref:"";
        if(!context.isEmpty())number+=(number.isEmpty()?"":" • ")+context;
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
