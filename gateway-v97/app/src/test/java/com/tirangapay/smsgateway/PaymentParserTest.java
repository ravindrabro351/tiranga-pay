package com.tirangapay.smsgateway;

import static org.junit.Assert.*;
import org.junit.Test;

public class PaymentParserTest {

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
