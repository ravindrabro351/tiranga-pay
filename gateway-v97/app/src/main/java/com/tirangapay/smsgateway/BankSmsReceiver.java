package com.tirangapay.smsgateway;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

public class BankSmsReceiver extends BroadcastReceiver {
    private static String extractUtrOrUpiNumber(String body) {
        if (body == null) return "";
        java.util.regex.Matcher m1 = java.util.regex.Pattern.compile("\\(UPI\\s*:\\s*([0-9]{8,18})\\)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (m1.find()) return m1.group(1).trim();
        java.util.regex.Matcher m2 = java.util.regex.Pattern.compile("\\b(?:UPI|UTR|Ref(?:erence)?\\s*ID)\\s*[:#-]?\\s*([0-9]{8,18})\\b", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (m2.find()) return m2.group(1).trim();
        java.util.regex.Matcher m3 = java.util.regex.Pattern.compile("\\b([0-9]{12})\\b").matcher(body);
        if (m3.find()) return m3.group(1).trim();
        return "";
    }

    private static String extractCreditedOrReceivedAmount(String body) {
        if (body == null) return "";
        java.util.regex.Matcher c = java.util.regex.Pattern.compile("credited\\s+(?:for\\s+)?(?:INR|Rs\.?|₹)\\s*([0-9]+(?:\\.[0-9]{1,2})?)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (c.find()) return c.group(1).trim();
        java.util.regex.Matcher r = java.util.regex.Pattern.compile("(?:INR|Rs\.?|₹)\\s*([0-9]+(?:\\.[0-9]{1,2})?)\\s+received", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (r.find()) return r.group(1).trim();
        java.util.regex.Matcher anyAmt = java.util.regex.Pattern.compile("(?:INR|Rs\.?|₹)\\s*([0-9]+(?:\\.[0-9]{1,2})?)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (anyAmt.find()) return anyAmt.group(1).trim();
        return "";
    }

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
                    }
                }).start();
            }
        }
    }
}
