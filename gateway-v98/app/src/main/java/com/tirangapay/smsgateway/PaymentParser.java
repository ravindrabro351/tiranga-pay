package com.tirangapay.smsgateway;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PaymentParser {

    public static final class Result {
        public final String amount;
        public final String utr;
        public final String formatType;
        public final String rawMessage;

        public Result(String amount, String utr, String formatType, String rawMessage) {
            this.amount = amount;
            this.utr = utr;
            this.formatType = formatType;
            this.rawMessage = rawMessage;
        }
    }

    public static final class ParsedPayment {
        public final String amount;
        public final String utr;
        public final String formatType;
        public final String rawMessage;

        public ParsedPayment(String amount, String utr, String formatType, String rawMessage) {
            this.amount = amount;
            this.utr = utr;
            this.formatType = formatType;
            this.rawMessage = rawMessage;
        }
    }

    private static final Pattern HARD_BLOCK_PATTERN = Pattern.compile(
            "\\b(otp|one\\s*time\\s*password|failed|declined|txn\\s*failed|debit|debited|withdrawn|spent|purchase)\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern CREDIT_SIGNAL_PATTERN = Pattern.compile(
            "\\b(credited|credit|received|deposited|upi)\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern AVL_BAL_PATTERN = Pattern.compile(
            "\\b(?:avl\\.?\\s*bal(?:ance)?|avail(?:able)?\\s*bal(?:ance)?|available\\s*balance)\\s*(?:inr|rs\\.?)?\\s*[0-9,]+(?:\\.[0-9]{1,2})?",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern CREDITED_AMOUNT_PATTERN = Pattern.compile(
            "\\bcredited\\s+(?:for\\s+|to\\s+|with\\s+)?(?:inr|rs\\.?)?\\s*([0-9,]+(?:\\.[0-9]{1,2})?)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern CURRENCY_BEFORE_VERB_PATTERN = Pattern.compile(
            "(?:inr|rs\\.?)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)\\s*(?:received|credited)\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern RECEIVED_AMOUNT_PATTERN = Pattern.compile(
            "\\breceived\\s+(?:of\\s+)?(?:inr|rs\\.?)?\\s*([0-9,]+(?:\\.[0-9]{1,2})?)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern UPI_PARENS_12_PATTERN = Pattern.compile(
            "\\(\\s*upi\\s*[:#\\-]?\\s*([0-9]{12})\\s*\\)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern REF_ID_12_PATTERN = Pattern.compile(
            "\\b(?:ref(?:erence)?\\s*id|utr|upi\\s*ref(?:erence)?|rrn)\\s*[:#\\-]?\\s*([0-9]{12})\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern STANDALONE_12_DIGIT_PATTERN = Pattern.compile(
            "\\b([0-9]{12})\\b"
    );

    private PaymentParser() {}

    public static Result parseIncomingCredit(String rawMessage) {
        ParsedPayment parsed = parse(rawMessage);
        if (parsed == null) return null;
        return new Result(parsed.amount, parsed.utr, parsed.formatType, parsed.rawMessage);
    }

    public static ParsedPayment parse(String rawMessage) {
        if (rawMessage == null) return null;
        String body = rawMessage.trim();
        if (body.isEmpty()) return null;

        if (HARD_BLOCK_PATTERN.matcher(body).find()) return null;
        if (!CREDIT_SIGNAL_PATTERN.matcher(body).find()) return null;

        String utr = extract12DigitUtr(body);
        if (utr == null) return null;

        String sanitized = AVL_BAL_PATTERN.matcher(body).replaceAll(" ");

        Matcher credited = CREDITED_AMOUNT_PATTERN.matcher(sanitized);
        if (credited.find()) {
            String amt = normalizeAmount(credited.group(1));
            if (amt != null) return new ParsedPayment(amt, utr, "CREDITED_UPI", body);
        }

        Matcher beforeVerb = CURRENCY_BEFORE_VERB_PATTERN.matcher(sanitized);
        if (beforeVerb.find()) {
            String amt = normalizeAmount(beforeVerb.group(1));
            if (amt != null) return new ParsedPayment(amt, utr, "RECEIVED_REF", body);
        }

        Matcher received = RECEIVED_AMOUNT_PATTERN.matcher(sanitized);
        if (received.find()) {
            String amt = normalizeAmount(received.group(1));
            if (amt != null) return new ParsedPayment(amt, utr, "RECEIVED_REF", body);
        }

        return null;
    }

    public static String extract12DigitUtr(String body) {
        if (body == null) return null;

        Matcher m1 = UPI_PARENS_12_PATTERN.matcher(body);
        if (m1.find()) return m1.group(1);

        Matcher m2 = REF_ID_12_PATTERN.matcher(body);
        if (m2.find()) return m2.group(1);

        if (CREDIT_SIGNAL_PATTERN.matcher(body).find()) {
            Matcher m3 = STANDALONE_12_DIGIT_PATTERN.matcher(body);
            if (m3.find()) return m3.group(1);
        }
        return null;
    }

    private static String normalizeAmount(String raw) {
        if (raw == null) return null;
        String cleaned = raw.replace(",", "").trim();
        try {
            double val = Double.parseDouble(cleaned);
            if (val <= 0d) return null;
            return val == Math.rint(val)
                    ? String.format(Locale.US, "%.0f", val)
                    : String.format(Locale.US, "%.2f", val);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
