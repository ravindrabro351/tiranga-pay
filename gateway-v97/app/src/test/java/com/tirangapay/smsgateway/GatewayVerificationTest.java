package com.tirangapay.smsgateway;

import static org.junit.Assert.*;
import org.junit.Test;

public class GatewayVerificationTest {

    private static boolean isCreditOrReceivePaymentText(String body) {
        if (body == null) return false;
        String low = body.toLowerCase(java.util.Locale.ROOT);
        boolean hasCreditOrRecv = low.contains("credited") || low.contains("received");
        boolean hasUpiOrRef = low.contains("upi") || low.contains("utr") || low.contains("ref id") || low.contains("reference");
        return hasCreditOrRecv && hasUpiOrRef;
    }

    @Test
    public void verifiesIncomingCreditOnlyAndRejectsInvalidOrNonCredit() {
        PaymentParser.Result valid = PaymentParser.parseIncomingCredit(
            "Payment received of Rs 1999.00 via UPI UTR 987654321098."
        );
        assertNotNull(valid);
        assertEquals("987654321098", valid.utr);
        assertEquals("1999.00", valid.amount);

        assertNull(PaymentParser.parseIncomingCredit("Rs 1999.00 sent to merchant UTR 987654321098."));
        assertNull(PaymentParser.parseIncomingCredit("Payment pending for UTR 987654321098."));
    }
}
