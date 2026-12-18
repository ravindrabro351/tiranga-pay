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
        // The PDUs in one SMS delivery are ordered segments of one message.
        StringBuilder body = new StringBuilder();
        for (SmsMessage part : msgs) {
            if (part == null || part.getMessageBody() == null) return;
            body.append(part.getMessageBody());
        }
        final PaymentParser.Result parsed = PaymentParser.parseIncomingCredit(body.toString());
        if (parsed == null) return;

        final PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                if (!FirebaseRest.put(parsed.utr, parsed.amount)) {
                    PendingSyncStore.add(appContext, parsed.utr, parsed.amount);
                }
            } finally {
                pending.finish();
            }
        }).start();
    }
}
