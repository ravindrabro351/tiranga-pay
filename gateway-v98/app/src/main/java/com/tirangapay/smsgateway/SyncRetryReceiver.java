package com.tirangapay.smsgateway;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class SyncRetryReceiver extends BroadcastReceiver {
    private static final long INTERVAL_MS = 900000L;
    private static final int REQUEST = 4127;

    @Override
    public void onReceive(Context context, Intent intent) {
        FirebaseRest.retryPending(context.getApplicationContext());
        schedule(context.getApplicationContext());
    }

    public static void schedule(Context context) {
        if (context == null) return;
        Intent i = new Intent(context, SyncRetryReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getBroadcast(context, REQUEST, i, flags);
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + INTERVAL_MS, INTERVAL_MS, pi);
        }
    }
}
