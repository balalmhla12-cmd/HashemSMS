package com.hashem.sms;

import static org.junit.Assert.*;
import android.content.Context;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SponsorStoreTest {
    private Context context;
    private SponsorStore store;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("hashem_sponsor", Context.MODE_PRIVATE).edit().clear().commit();
        store = new SponsorStore(context);
    }

    private SponsorStore.Entry request(String id, String grantId) {
        SponsorStore.Entry e = new SponsorStore.Entry();
        e.role = SponsorStore.MESSAGE_IN; e.id = id; e.peer = "+967771234567";
        e.grantId = grantId; e.secret = "SECRET123"; e.state = SponsorStore.PENDING;
        e.expiry = Long.MAX_VALUE; e.created = 1; e.body = "hello";
        store.put(e);
        return e;
    }

    private SponsorStore.Entry grant(String id, int limit) {
        SponsorStore.Entry e = new SponsorStore.Entry();
        e.role = SponsorStore.IN; e.id = id; e.peer = "+967771234567";
        e.secret = "SECRET123"; e.state = SponsorStore.ACTIVE;
        e.limit = limit; e.used = 0; e.expiry = Long.MAX_VALUE; e.created = 1;
        store.put(e);
        return e;
    }

    @Test public void fixedLimitIncludesTheFirstApprovedMessage() {
        request("REQUEST1", "GRANT01");
        assertTrue(store.beginMessageSend("REQUEST1", "+967771234567", "SECRET123", "count", 2, 10));
        SponsorStore.Entry g = store.find(SponsorStore.IN, "GRANT01", null);
        assertEquals(2, g.limit);
        assertEquals(1, g.used);
        assertTrue(g.isActive(11));
        request("REQUEST2", "GRANT01");
        assertTrue(store.beginMessageSend("REQUEST2", "+967771234567", "SECRET123", "auto", 0, 12));
        assertEquals(2, store.find(SponsorStore.IN, "GRANT01", null).used);
        request("REQUEST3", "GRANT01");
        assertFalse(store.beginMessageSend("REQUEST3", "+967771234567", "SECRET123", "auto", 0, 13));
    }

    @Test public void permanentGrantAutoAcceptsWithoutLimitUntilRevoked() {
        request("REQUEST1", "GRANT01");
        assertTrue(store.beginMessageSend("REQUEST1", "+967771234567", "SECRET123", "always", 0, 10));
        SponsorStore.Entry g = store.find(SponsorStore.IN, "GRANT01", null);
        assertNotNull(g);
        assertEquals(0, g.limit);
        assertEquals(1, g.used);
        assertTrue(g.isActive(11));
        assertTrue(store.finishMessageSend("REQUEST1", "+967771234567", true));
        request("REQUEST2", "GRANT01");
        assertTrue(store.beginMessageSend("REQUEST2", "+967771234567", "SECRET123", "auto", 0, 12));
        assertEquals(2, store.find(SponsorStore.IN, "GRANT01", null).used);
    }

    @Test public void duplicateReservationCannotDoubleSpendAndFailureRestoresSlotOnce() {
        grant("GRANT01", 1);
        request("REQUEST1", "GRANT01");
        assertTrue(store.beginMessageSend("REQUEST1", "+967771234567", "SECRET123", "auto", 0, 10));
        assertFalse(store.beginMessageSend("REQUEST1", "+967771234567", "SECRET123", "auto", 0, 10));
        assertEquals(1, store.find(SponsorStore.IN, "GRANT01", null).used);
        assertTrue(store.finishMessageSend("REQUEST1", "+967771234567", false));
        assertFalse(store.finishMessageSend("REQUEST1", "+967771234567", false));
        assertEquals(0, store.find(SponsorStore.IN, "GRANT01", null).used);
    }

    @Test public void oneTimeApprovalDoesNotCreateGrant() {
        request("REQUEST1", "GRANT01");
        assertTrue(store.beginMessageSend("REQUEST1", "+967771234567", "SECRET123", "once", 0, 10));
        assertNull(store.find(SponsorStore.IN, "GRANT01", null));
    }

    @Test public void invalidCountAndWrongSecretAreRejected() {
        request("REQUEST1", "GRANT01");
        assertFalse(store.beginMessageSend("REQUEST1", "+967771234567", "SECRET123", "count", 101, 10));
        assertFalse(store.beginMessageSend("REQUEST1", "+967771234567", "WRONGSEC", "once", 0, 10));
    }

    @Test public void expiredRequestCannotBeReserved() {
        request("REQUEST1", "GRANT01");
        SponsorStore.Entry e = store.find(SponsorStore.MESSAGE_IN, "REQUEST1", null);
        e.expiry = 5;
        store.put(e);
        assertFalse(store.beginMessageSend("REQUEST1", "+967771234567", "SECRET123", "once", 0, 10));
    }

    @Test public void requestCannotBeReservedByAnotherSender() {
        request("REQUEST1", "GRANT01");
        assertFalse(store.beginMessageSend("REQUEST1", "+967779999999", "SECRET123", "once", 0, 10));
    }

    @Test public void blockedSenderIsRecognized() {
        store.blockPeer("+967771234567");
        assertTrue(store.isBlocked("00967771234567"));
        assertFalse(store.isBlocked("+967779999999"));
    }
}
