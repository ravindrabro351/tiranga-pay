package com.tirangapay.smsgateway;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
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

    private static final int SMS_REQ = 71;
    private TextView status;

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 50, 40, 40);

        TextView title = new TextView(this);
        title.setText("Tiranga Pay SMS / RCS Gateway (V97)");
        title.setTextSize(22.0f);
        box.addView(title);

        status = new TextView(this);
        status.setPadding(0, 24, 0, 20);
        box.addView(status);

        Button notifBtn = new Button(this);
        notifBtn.setText("Enable SMS / RCS Notification Access");
        notifBtn.setOnClickListener(v -> {
            try {
                startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
            } catch (Exception e) {
                startActivity(new Intent("android.settings.SETTINGS"));
            }
        });
        box.addView(notifBtn);

        Button syncBtn = new Button(this);
        syncBtn.setText("Retry Pending Payments");
        syncBtn.setOnClickListener(v -> {
            FirebaseRest.retryPending(this);
            updateStatus();
        });
        box.addView(syncBtn);

        TextView note = new TextView(this);
        note.setText("Final payment verification requires authorized transaction records. Raw SMS, OTP and personal notifications are not stored or forwarded.");
        note.setPadding(0, 24, 0, 0);
        box.addView(note);

        setContentView(box);
        updateStatus();
        FirebaseRest.warmUp();
        FirebaseRest.retryPending(this);
        SyncRetryReceiver.schedule(this);

        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission("android.permission.RECEIVE_SMS") != 0) {
            requestPermissions(new String[]{"android.permission.RECEIVE_SMS", "android.permission.READ_SMS"}, SMS_REQ);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private void updateStatus() {
        int pending = PendingSyncStore.all(this).size();
        status.setText("Target: tirangapayroyalhub\nPending UTR queue: " + pending);
    }
}
