package com.tirangapay.smsgateway;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

public class BankSmsReceiver extends BroadcastReceiver {

    private static boolean isCreditOrReceivePaymentText(String body) {
        if (body == null) return false;
        String low = body.toLowerCase(java.util.Locale.ROOT);
        boolean hasCreditOrRecv = low.contains("credited") || low.contains("received");
        boolean hasUpiOrRef = low.contains("upi") || low.contains("utr") || low.contains("ref id") || low.contains("reference");
        return hasCreditOrRecv && hasUpiOrRef;
    }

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
                        LocalHistory.log(appContext,parsed.utr,parsed.amount,"SMS • Pending");
                    } else {
                        LocalHistory.log(appContext,parsed.utr,parsed.amount,"SMS • Server accepted");
                    }
                }).start();
            }
        }
    }
}
