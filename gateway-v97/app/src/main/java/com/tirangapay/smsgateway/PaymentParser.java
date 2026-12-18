package com.tirangapay.smsgateway;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PaymentParser {
    private static final String[] CREDIT_HINTS = {
        "credited", "received", "deposited", "payment received", "upi credit"
    };
    private static final String[] EXCLUDE_HINTS = {
        "otp", "one time password", "one-time password", "debited", "debit",
        "sent rs", "sent inr", "paid rs", "paid inr", "paid to",
        "failed", "declined", "pending", "expired", "promo", "promotional",
        "offer", "cashback", "password", "pin"
    };

    private static final Pattern UTR_12 = Pattern.compile(
        "(?i)\\b(?:utr|rrn|upi\\s*(?:[:#-]|ref(?:erence)?(?:\\s*(?:no\\.?|id|number))?)|transaction\\s*(?:id|no)|txn\\s*(?:id|no)|ref(?:erence)?(?:\\s*(?:no|id))?)[^A-Za-z0-9]*([0-9]{12})(?!\\d)"
    );
    private static final Pattern AMOUNT = Pattern.compile(
        "(?i)(?:rs\\.?|inr|₹)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)"
    );

    private static final Pattern BALANCE = Pattern.compile(
        "(?i)\\b(?:avl|avail|available)\\.?\\s*bal(?:ance)?\\b"
    );

    public static final class Result {
        public final String utr;
        public final String amount;

        public Result(String utr, String amount) {
            this.utr = utr;
            this.amount = amount;
        }
    }

    private PaymentParser() {}

    public static Result parseIncomingCredit(String rawText) {
        if (rawText == null || rawText.trim().isEmpty()) return null;
        rawText = java.text.Normalizer.normalize(rawText, java.text.Normalizer.Form.NFKC);
        String lower = rawText.toLowerCase(Locale.ROOT);

        for (String bad : EXCLUDE_HINTS) {
            if (lower.contains(bad)) return null;
        }
        boolean isCredit = false;
        for (String hint : CREDIT_HINTS) {
            if (lower.contains(hint)) {
                isCredit = true;
                break;
            }
        }
        if (!isCredit) return null;

        Matcher um = UTR_12.matcher(rawText);
        if (!um.find()) return null;
        String utr = um.group(1);

        Matcher am = AMOUNT.matcher(BALANCE.split(rawText, 2)[0]);
        if (!am.find()) return null;
        String numericAmount = am.group(1).replace(",", "").trim();
        try {
            if (Double.parseDouble(numericAmount) <= 0.0d) return null;
        } catch (NumberFormatException e) {
            return null;
        }
        return new Result(utr, numericAmount);
    }
}
