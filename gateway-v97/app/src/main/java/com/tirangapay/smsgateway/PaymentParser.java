package com.tirangapay.smsgateway;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PaymentParser {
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
        java.util.regex.Matcher c = java.util.regex.Pattern.compile("credited\\s+(?:for\\s+)?(?:INR|Rs\\.?|\\u20B9)\\s*([0-9]+(?:\\.[0-9]{1,2})?)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (c.find()) return c.group(1).trim();
        java.util.regex.Matcher r = java.util.regex.Pattern.compile("(?:INR|Rs\\.?|\\u20B9)\\s*([0-9]+(?:\\.[0-9]{1,2})?)\\s+received", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (r.find()) return r.group(1).trim();
        java.util.regex.Matcher anyAmt = java.util.regex.Pattern.compile("(?:INR|Rs\\.?|\\u20B9)\\s*([0-9]+(?:\\.[0-9]{1,2})?)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (anyAmt.find()) return anyAmt.group(1).trim();
        return "";
    }


    private static String extractCreditedOrReceivedAmount(String body) {
        if (body == null) return "";
        java.util.regex.Matcher c = java.util.regex.Pattern.compile("credited\s+(?:for\s+)?(?:INR|Rs\.?|\u20B9)\s*([0-9]+(?:\.[0-9]{1,2})?)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (c.find()) return c.group(1).trim();
        java.util.regex.Matcher r = java.util.regex.Pattern.compile("(?:INR|Rs\.?|\u20B9)\s*([0-9]+(?:\.[0-9]{1,2})?)\s+received", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (r.find()) return r.group(1).trim();
        java.util.regex.Matcher anyAmt = java.util.regex.Pattern.compile("(?:INR|Rs\.?|\u20B9)\s*([0-9]+(?:\.[0-9]{1,2})?)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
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
        "(?i)(?:utr|rrn|upi\\s*ref(?:erence)?|transaction\\s*(?:id|no)|txn\\s*(?:id|no)|ref(?:\\s*(?:no|id))?)[^A-Za-z0-9]*([0-9]{12})(?!\\d)"
    );
    private static final Pattern AMOUNT = Pattern.compile(
        "(?i)(?:rs\\.?|inr|₹)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)"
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

        Matcher am = AMOUNT.matcher(rawText);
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
