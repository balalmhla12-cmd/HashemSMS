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
        e.grantId = grantId; e.secret = "SECRET123"; e.state = SponsorStore.PENDING; e.ownLineMatched = true;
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

    @Test public void countBoundaryOneAndOneHundredIncludesCurrentMessage() {
        request("COUNT001", "GRANT001");
        assertTrue(store.beginMessageSend("COUNT001", "+967771234567", "SECRET123", "count", 1, 10));
        SponsorStore.Entry one = store.find(SponsorStore.IN, "GRANT001", null);
        assertEquals(1, one.limit);
        assertEquals(1, one.used);
        assertFalse(one.isActive(11));

        request("COUNT100", "GRANT100");
        assertTrue(store.beginMessageSend("COUNT100", "+967771234567", "SECRET123", "count", 100, 12));
        SponsorStore.Entry hundred = store.find(SponsorStore.IN, "GRANT100", null);
        assertEquals(100, hundred.limit);
        assertEquals(1, hundred.used);
        assertTrue(hundred.isActive(13));
    }

    @Test public void automaticAcceptanceRequiresTheMatchingGrantSecret() {
        request("AUTOSEC1", "GRANTSEC");
        grant("GRANTSEC", 5);
        SponsorStore.Entry grant = store.find(SponsorStore.IN, "GRANTSEC", null);
        grant.secret = "OTHERSEC";
        store.put(grant);

        assertFalse(store.beginMessageSend("AUTOSEC1", "+967771234567", "SECRET123", "auto", 0, 10));
        assertEquals(0, store.find(SponsorStore.IN, "GRANTSEC", null).used);
        assertEquals(SponsorStore.PENDING,
                store.find(SponsorStore.MESSAGE_IN, "AUTOSEC1", null).state);
    }

    @Test public void permanentGrantCanBeRevoked() {
        request("ALWAYS01", "GRANTALW");
        assertTrue(store.beginMessageSend("ALWAYS01", "+967771234567", "SECRET123", "always", 0, 10));
        SponsorStore.Entry grant = store.find(SponsorStore.IN, "GRANTALW", null);
        assertEquals(0, grant.limit);
        grant.state = SponsorStore.REVOKED;
        store.put(grant);
        assertFalse(store.find(SponsorStore.IN, "GRANTALW", null).isActive(11));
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

    @Test public void unknownOwnLineNeverAllowsAutomaticAcceptance() {
        request("UNKNOWN01", "GRANT01");
        SponsorStore.Entry g = grant("GRANT01", 5);
        SponsorStore.Entry pending = store.find(SponsorStore.MESSAGE_IN, "UNKNOWN01", null);
        pending.ownLineMatched = false;
        store.put(pending);
        assertFalse(store.beginMessageSend("UNKNOWN01", "+967771234567", "SECRET123", "auto", 0, 10));
        assertEquals(SponsorStore.PENDING, store.find(SponsorStore.MESSAGE_IN, "UNKNOWN01", null).state);
        assertEquals(0, store.find(SponsorStore.IN, "GRANT01", null).used);
    }

    @Test public void exposedDifferentOwnLineIsRejected() {
        assertTrue(SponsorService.shouldRejectOwnLineNumber(SponsorService.OwnLineStatus.MISMATCH));
        assertFalse(SponsorService.shouldRejectOwnLineNumber(SponsorService.OwnLineStatus.UNKNOWN));
        assertFalse(SponsorService.shouldRejectOwnLineNumber(SponsorService.OwnLineStatus.MATCH));
    }

    @Test public void twoStoreInstancesReserveSameRequestOnlyOnceAcrossThreads() throws Exception {
        request("THREAD01", "GRANT01");
        SponsorStore second = new SponsorStore(context);
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(2);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger successes = new java.util.concurrent.atomic.AtomicInteger();
        Runnable a = () -> {
            ready.countDown();
            try { start.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            if (store.beginMessageSend("THREAD01", "+967771234567", "SECRET123", "once", 0, 10)) successes.incrementAndGet();
        };
        Runnable b = () -> {
            ready.countDown();
            try { start.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            if (second.beginMessageSend("THREAD01", "+967771234567", "SECRET123", "once", 0, 10)) successes.incrementAndGet();
        };
        Thread firstThread = new Thread(a), secondThread = new Thread(b);
        firstThread.start(); secondThread.start();
        ready.await(); start.countDown();
        firstThread.join(); secondThread.join();
        assertEquals(1, successes.get());
    }


    @Test public void overflowingHistoryNeverEvictsActiveGrantsOrBlockedSenders() {
        SponsorStore.Entry active = grant("KEEP_ACTIVE", 0);
        for (int i = 0; i < 205; i++) {
            SponsorStore.Entry old = new SponsorStore.Entry();
            old.role = SponsorStore.MESSAGE_OUT;
            old.id = "OLD_" + i;
            old.peer = "+967771234567";
            old.state = "sent";
            old.created = i;
            store.put(old);
        }

        assertNotNull(store.find(SponsorStore.IN, active.id, active.peer));
        store.blockPeer("+967779999999");
        assertTrue(store.isBlocked("+967779999999"));
        assertNotNull(store.find(SponsorStore.IN, active.id, active.peer));
    }

    @Test public void blockedSenderIsRecognized() {
        store.blockPeer("+967771234567");
        assertTrue(store.isBlocked("00967771234567"));
        assertFalse(store.isBlocked("+967779999999"));
    }
    @Test public void activeOutgoingMessageExpiresAfter24HoursWithoutResult() {
        Db db = new Db(context);
        long localMessageId = db.addMessage("+967771234567", "hello", "out", "جارٍ الإرسال");
        assertTrue(localMessageId > 0);

        SponsorStore.Entry outgoing = new SponsorStore.Entry();
        outgoing.role = SponsorStore.MESSAGE_OUT;
        outgoing.id = "OUTEXPIRE1";
        outgoing.peer = "+967771234567";
        outgoing.secret = "SECRET123";
        outgoing.state = SponsorStore.ACTIVE;
        outgoing.created = System.currentTimeMillis() - SponsorProtocol.MAX_DURATION_MS - 1;
        outgoing.expiry = System.currentTimeMillis() - 1;
        outgoing.localMessageId = localMessageId;
        store.put(outgoing);

        SponsorService.expirePending(context);

        assertEquals("expired", store.find(SponsorStore.MESSAGE_OUT, "OUTEXPIRE1", null).state);
        android.database.Cursor cursor = db.getReadableDatabase().query(
                "messages", new String[]{"status"}, "id=?",
                new String[]{String.valueOf(localMessageId)}, null, null, null);
        try {
            assertTrue(cursor.moveToFirst());
            assertEquals("لم يصل تأكيد الإرسال من محمد", cursor.getString(0));
        } finally {
            cursor.close();
        }
    }

    @Test public void outgoingMessageWithReceivedResultIsNotExpired() {
        for (String state : new String[]{"sent", "failed"}) {
            SponsorStore.Entry outgoing = new SponsorStore.Entry();
            outgoing.role = SponsorStore.MESSAGE_OUT;
            outgoing.id = "RESULT_" + state;
            outgoing.peer = "+967771234567";
            outgoing.secret = "SECRET123";
            outgoing.state = state;
            outgoing.created = 1;
            outgoing.expiry = 1;
            store.put(outgoing);
        }

        SponsorService.expirePending(context);

        assertEquals("sent", store.find(SponsorStore.MESSAGE_OUT, "RESULT_sent", null).state);
        assertEquals("failed", store.find(SponsorStore.MESSAGE_OUT, "RESULT_failed", null).state);
    }
}
