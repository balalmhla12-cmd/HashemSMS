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

    @Test public void perMessageRequestPreservesFullMessageAndDecision() {
        String wire = SponsorProtocol.messageRequest("REQ123", "GRANT1", "SECRET123",
                "+967771234567", "مرحبا: كيف حالك؟\nالسطر الثاني");
        SponsorProtocol.Msg request = SponsorProtocol.parse(wire);
        assertNotNull(request);
        assertEquals(SponsorProtocol.MESSAGE_REQUEST, request.type);
        assertEquals("REQ123", request.args[0]);
        assertEquals("GRANT1", request.args[1]);
        assertEquals("SECRET123", request.args[2]);
        assertEquals("+967771234567", request.args[3]);
        assertEquals("مرحبا: كيف حالك؟\nالسطر الثاني", request.args[4]);

        SponsorProtocol.Msg accepted = SponsorProtocol.parse(
                SponsorProtocol.messageDecision("REQ123", "SECRET123", true, 10, Long.MAX_VALUE, 1));
        assertEquals(SponsorProtocol.MESSAGE_ACCEPT, accepted.type);
        assertEquals("REQ123", accepted.args[0]);
        assertEquals("SECRET123", accepted.args[1]);
        assertEquals("10", accepted.args[2]);
        SponsorProtocol.Msg rejected = SponsorProtocol.parse(
                SponsorProtocol.messageDecision("REQ123", "SECRET123", false, -1, 0, 0));
        assertEquals(SponsorProtocol.MESSAGE_REJECT, rejected.type);
        assertEquals("1", SponsorProtocol.parse(
                SponsorProtocol.messageResult("REQ123", "SECRET123", true, 10, Long.MAX_VALUE, 1)).args[2]);
        assertEquals(SponsorProtocol.MESSAGE_EXPIRED,
                SponsorProtocol.parse(SponsorProtocol.messageExpired("REQ123", "SECRET123")).type);
    }

    @Test public void perMessageRequestRejectsInvalidFields() {
        assertNull(SponsorProtocol.parse("HSMSMREQ:REQ123:GRANT1:SHORT:123:+967771234567"));
        assertNull(SponsorProtocol.parse("HSMSMREQ:REQ123:GRANT1:SECRET123:12:text"));
        assertNull(SponsorProtocol.parse("HSMSMRS:REQ123:maybe"));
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

    @Test public void sponsorOwnLineMustMatchUsingSamePhonePolicy() {
        assertTrue(SponsorGrant.samePhone("+967771234567", "00967771234567"));
        assertFalse(SponsorGrant.samePhone("+967771234567", "+967779999999"));
    }

    @Test public void permanentGrantHasNoLimitAndNeverExhausts() {
        SponsorGrant g = new SponsorGrant("AB12CD", "+967771234567", "SEC123", 0,
                Long.MAX_VALUE, 500, false);
        assertEquals(Integer.MAX_VALUE, g.remaining());
        assertEquals(SponsorGrant.OK, g.check("+967771234567", "SEC123",
                "+967700000000", "hello", 100));
    }

    @Test public void fixedMessageLimitAcceptsOnlyOneThroughOneHundred() {
        assertTrue(SponsorGrant.validMessageLimit(1));
        assertTrue(SponsorGrant.validMessageLimit(100));
        assertFalse(SponsorGrant.validMessageLimit(0));
        assertFalse(SponsorGrant.validMessageLimit(101));
    }

    @Test public void limitIsClamped() {
        assertEquals(100, SponsorGrant.clampLimit(500));
        assertEquals(1, SponsorGrant.clampLimit(0));
    }
}
