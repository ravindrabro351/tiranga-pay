package com.tirangapay.smsgateway;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {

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
        title.setText("Tiranga Pay SMS / RCS Gateway (V98)");
        title.setTextSize(22.0f);
        box.addView(title);

        status = new TextView(this);
        status.setPadding(0, 24, 0, 20);
        box.addView(status);
        Button reviewBtn=new Button(this);
        reviewBtn.setText("Review a bank credit • UPI / Ref ID");
        reviewBtn.setOnClickListener(v -> {
            android.widget.EditText field=new android.widget.EditText(this);
            field.setSaveEnabled(false);
            field.setHint("Paste one credit message");
            field.setMaxLines(6);
            new android.app.AlertDialog.Builder(this)
                .setTitle("Check one bank message")
                .setMessage("Paste only your own bank credit alert. Do not paste OTPs or personal chats.")
                .setView(field).setNegativeButton("Cancel",null)
                .setPositiveButton("Preview",(dialog,which)->{
                    String[] pair=CreditReview.read(field.getText().toString());
                    field.setText("");
                    if(pair==null){
                        android.widget.Toast.makeText(this,"Need one valid credit amount and one 12-digit reference.",android.widget.Toast.LENGTH_LONG).show();
                        return;
                    }
                    new android.app.AlertDialog.Builder(this)
                        .setTitle("Unverified credit")
                        .setMessage("₹"+pair[1]+"\nUPI / Ref ID: "+pair[0]+"\n\nOnly these two fields will open in Tiranga Pay Admin. Check your bank statement before saving.")
                        .setNegativeButton("Cancel",null)
                        .setPositiveButton("Open Admin",(d,w)->{
                            android.net.Uri url=android.net.Uri.parse("https://tirangapay-admin-vault.web.app/#credit-review="+pair[0]+","+pair[1]);
                            try{startActivity(new Intent(Intent.ACTION_VIEW,url));}
                            catch(android.content.ActivityNotFoundException ex){android.widget.Toast.makeText(this,"Browser unavailable",android.widget.Toast.LENGTH_LONG).show();}
                        }).show();
                }).show();
        });
        box.addView(reviewBtn);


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

        android.widget.ScrollView scroll=new android.widget.ScrollView(this);
        scroll.addView(box);
        setContentView(scroll);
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
