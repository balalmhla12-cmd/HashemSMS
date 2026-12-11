package com.hashem.sms;

import static org.junit.Assert.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class Approval711ProtocolTest {
    @Test public void requestRoundTripsArabicAndPunctuation() {
        String body = "مرحباً: هذه رسالة *711\nالسطر الثاني";
        String wire = Approval711Protocol.request("AB12CD34", "ABCDEFGH2345", body);
        Approval711Protocol.Packet packet = Approval711Protocol.parse(wire);
        assertNotNull(packet);
        assertEquals(Approval711Protocol.REQUEST, packet.type);
        assertEquals("AB12CD34", packet.id);
        assertEquals("ABCDEFGH2345", packet.token);
        assertEquals(body, packet.payload);
    }

    @Test public void approvalAndRejectionResultsParse() {
        Approval711Protocol.Packet approved = Approval711Protocol.parse(
                Approval711Protocol.result("AB12CD34", "ABCDEFGH2345", true));
        Approval711Protocol.Packet rejected = Approval711Protocol.parse(
                Approval711Protocol.result("AB12CD34", "ABCDEFGH2345", false));
        assertNotNull(approved);
        assertNotNull(rejected);
        assertEquals("A", approved.payload);
        assertEquals("R", rejected.payload);
        assertEquals("AB12CD34", approved.id);
        assertEquals("ABCDEFGH2345", rejected.token);
    }

    @Test public void malformedPacketsAreIgnored() {
        assertNull(Approval711Protocol.parse(null));
        assertNull(Approval711Protocol.parse("ordinary SMS"));
        assertNull(Approval711Protocol.parse("HSMS711R:AB12CD34:ABCDEFGH2345:X"));
        assertNull(Approval711Protocol.parse("HSMS711Q:bad:ABCDEFGH2345:%%%"));
    }
}
