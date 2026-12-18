package com.tirangapay.smsgateway;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
final class LocalHistory {
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("review_history_99",0);}
    static synchronized void log(Context c,String id,String amount,String state){
        if(id==null||!id.matches("[0-9]{12}")||amount==null||!amount.matches("[0-9]{1,12}(\\.[0-9]{1,2})?"))return;
        SharedPreferences p=prefs(c);
        String row=new java.text.SimpleDateFormat("dd MMM HH:mm:ss",Locale.ENGLISH).format(new Date())+"  •  "+state+"\n₹"+amount+"    Ref …"+id.substring(6);
        String[] old=p.getString("rows","").split("\n\n");
        StringBuilder list=new StringBuilder(row);
        for(int i=0;i<Math.min(49,old.length);i++)if(!old[i].isEmpty())list.append("\n\n").append(old[i]);
        p.edit().putString("rows",list.toString()).apply();
    }
}
