package com.tirangapay.smsgateway;

import static org.junit.Assert.*;
import org.junit.Test;

public class GatewayVerificationTest {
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
