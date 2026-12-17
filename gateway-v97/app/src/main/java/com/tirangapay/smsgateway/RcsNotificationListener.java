package com.tirangapay.smsgateway;

import android.app.Notification;
import android.os.Bundle;
import android.os.Parcelable;
import android.content.Context;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public class RcsNotificationListener extends NotificationListenerService {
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

    private static final String[] MESSAGE_PACKAGES = {
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.messaging",
        "com.google.android.apps.messaging.rcs"
    };

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || !isMessagePackage(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return;

        StringBuilder sb = new StringBuilder();
        append(sb, n.extras.getCharSequence("android.title"));
        append(sb, n.extras.getCharSequence("android.text"));
        append(sb, n.extras.getCharSequence("android.bigText"));

        CharSequence[] lines = n.extras.getCharSequenceArray("android.textLines");
        if (lines != null) {
            for (CharSequence cs : lines) append(sb, cs);
        }
        Parcelable[] messages = n.extras.getParcelableArray("android.messages");
        if (messages != null) {
            for (Parcelable p : messages) {
                if (p instanceof Bundle) append(sb, ((Bundle) p).getCharSequence("text"));
            }
        }

        final PaymentParser.Result parsed = PaymentParser.parseIncomingCredit(sb.toString());
        if (parsed != null) {
            final Context appContext = getApplicationContext();
            new Thread(() -> {
                if (!FirebaseRest.put(parsed.utr, parsed.amount)) {
                    PendingSyncStore.add(appContext, parsed.utr, parsed.amount);
                }
            }).start();
        }
    }

    private static boolean isMessagePackage(String pkg) {
        if (pkg == null) return false;
        for (String p : MESSAGE_PACKAGES) if (p.equals(pkg)) return true;
        return false;
    }

    private static void append(StringBuilder sb, CharSequence cs) {
        if (cs != null && cs.length() > 0) {
            if (sb.length() > 0) sb.append(" | ");
            sb.append(cs);
        }
    }
}
