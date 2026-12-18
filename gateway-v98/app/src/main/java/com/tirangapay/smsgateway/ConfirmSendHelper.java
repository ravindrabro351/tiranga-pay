package com.tirangapay.smsgateway;

import android.app.Activity;
import android.app.AlertDialog;

public final class ConfirmSendHelper {

    public interface SendCallback {
        void onConfirmedSend(PaymentParser.ParsedPayment payment);
    }

    private ConfirmSendHelper() {}

    public static void promptAndSend(Activity activity, String selectedMessage, SendCallback callback) {
        PaymentParser.ParsedPayment parsed = PaymentParser.parse(selectedMessage);
        if (parsed == null) {
            new AlertDialog.Builder(activity)
                    .setTitle("Invalid / Ignored Message")
                    .setMessage("Yeh message valid credit/UPI (12-digit UTR) format mein nahi hai ya Debit/OTP/Failed hai.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }

        if (UtrDedupeStore.isDuplicate(activity, parsed.utr)) {
            new AlertDialog.Builder(activity)
                    .setTitle("Duplicate UTR")
                    .setMessage("UTR " + parsed.utr + " pehle hi bheja ja chuka hai.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }

        String details = "Format: " + parsed.formatType
                + "\nCredit Amount: Rs. " + parsed.amount
                + "\n12-Digit UTR: " + parsed.utr
                + "\n\nKya aap ise Admin Panel mein bhejna chahte hain?";

        new AlertDialog.Builder(activity)
                .setTitle("Confirm Payment Details")
                .setMessage(details)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Send to Admin", (dialog, which) -> {
                    UtrDedupeStore.markSent(activity, parsed.utr);
                    callback.onConfirmedSend(parsed);
                })
                .show();
    }
}
