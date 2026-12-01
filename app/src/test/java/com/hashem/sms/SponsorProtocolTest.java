package com.hashem.sms;

import static org.junit.Assert.*;
import org.junit.Test;

public class SponsorProtocolTest {
    @Test public void parsesRequestAndAccept() {
        SponsorProtocol.Msg r = SponsorProtocol.parse(SponsorProtocol.request("AB12CD", 20) + "\nنص للقراءة");
        assertEquals(SponsorProtocol.REQ, r.type);
        assertEquals("20", r.args[1]);
        SponsorProtocol.Msg a = SponsorProtocol.parse(SponsorProtocol.accept("AB12CD", 20, 99L, "SEC123"));
        assertEquals("SEC123", a.args[3]);
    }

    @Test public void sendKeepsColonsAndLinesInBody() {
        SponsorProtocol.Msg m = SponsorProtocol.parse(SponsorProtocol.send("AB12CD", "SEC123", "+967771234567", "مرحبا: كيف\nالحال"));
        assertEquals("+967771234567", m.args[2]);
        assertEquals("مرحبا: كيف\nالحال", m.args[3]);
    }

    @Test public void rejectsGarbage() {
        assertNull(SponsorProtocol.parse(null));
        assertNull(SponsorProtocol.parse("hello"));
        assertNull(SponsorProtocol.parse("HSMSREQ:ab:3"));
        assertNull(SponsorProtocol.parse("HSMSSEND:AB12CD:S:+96777"));
        assertNull(SponsorProtocol.parse("HSMSXXX:AB12CD"));
    }

    @Test public void tokenIsValid() {
        assertTrue(SponsorProtocol.newToken(6).matches("[A-Z0-9]{6}"));
    }

    @Test public void policyChecks() {
        SponsorGrant g = new SponsorGrant("AB12CD", "+967771234567", "SEC123", 2, 1000, 0, false);
        assertEquals(SponsorGrant.OK, g.check("00967771234567", "SEC123", "+967700000000", "hi", 10));
        assertEquals(SponsorGrant.BAD_SENDER, g.check("+967799999999", "SEC123", "+967700000000", "hi", 10));
        assertEquals(SponsorGrant.BAD_SECRET, g.check("+967771234567", "X", "+967700000000", "hi", 10));
        assertEquals(SponsorGrant.EXPIRED, g.check("+967771234567", "SEC123", "+967700000000", "hi", 1000));
        assertEquals(SponsorGrant.BAD_RECIPIENT, g.check("+967771234567", "SEC123", "12", "hi", 10));
        assertEquals(SponsorGrant.EMPTY, g.check("+967771234567", "SEC123", "+967700000000", " ", 10));
        g.used = 2;
        assertEquals(SponsorGrant.EXHAUSTED, g.check("+967771234567", "SEC123", "+967700000000", "hi", 10));
        g.revoked = true;
        assertEquals(SponsorGrant.REVOKED, g.check("+967771234567", "SEC123", "+967700000000", "hi", 10));
    }

    @Test public void limitIsClamped() {
        assertEquals(100, SponsorGrant.clampLimit(500));
        assertEquals(1, SponsorGrant.clampLimit(0));
    }
}
