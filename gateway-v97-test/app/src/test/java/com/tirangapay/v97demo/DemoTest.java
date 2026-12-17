package com.tirangapay.v97demo;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
public class DemoTest {
 @Test public void matchOnce() {
    DemoRecord d=new DemoRecord();
    assertEquals("Mismatch",d.check("000000000098",199900));
    assertEquals("Mismatch",d.check("000000000097",199901));
    assertEquals("Sample matched",d.check("000000000097",199900));
    assertEquals("Duplicate rejected",d.check("000000000097",199900));
 }
}
