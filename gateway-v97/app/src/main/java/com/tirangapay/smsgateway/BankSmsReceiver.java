package com.tirangapay.smsgateway;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

public class BankSmsReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (i == null || !"android.provider.Telephony.SMS_RECEIVED".equals(i.getAction())) return;
        final Context appContext = c.getApplicationContext();
        SmsMessage[] msgs = Telephony.Sms.Intents.getMessagesFromIntent(i);
        if (msgs == null) return;
        for (SmsMessage m : msgs) {
            if (m == null) continue;
            final PaymentParser.Result parsed = PaymentParser.parseIncomingCredit(m.getMessageBody());
            if (parsed != null) {
                new Thread(() -> {
                    if (!FirebaseRest.put(parsed.utr, parsed.amount)) {
                        PendingSyncStore.add(appContext, parsed.utr, parsed.amount);
                    }
                }).start();
            }
        }
    }
}
