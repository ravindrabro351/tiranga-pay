package com.tirangapay.smsgateway;

import static org.junit.Assert.*;
import org.junit.Test;

public class PaymentParserTest {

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

    @Test
    public void parsesValidCreditWith12DigitUtr() {
        PaymentParser.Result r = PaymentParser.parseIncomingCredit(
            "Acct XX1234 credited with Rs 1999.00 on 17-12-26. UPI Ref 123456789012."
        );
        assertNotNull(r);
        assertEquals("123456789012", r.utr);
        assertEquals("1999.00", r.amount);
    }

    @Test
    public void rejectsOtpDebitAndPromo() {
        assertNull(PaymentParser.parseIncomingCredit("Your OTP is 123456. Do not share."));
        assertNull(PaymentParser.parseIncomingCredit("Rs 500.00 debited from A/c. Ref 123456789012."));
        assertNull(PaymentParser.parseIncomingCredit("Get cashback offer on UPI! Ref 123456789012."));
    }
}
