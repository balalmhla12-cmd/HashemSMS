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
public class SponsorServiceTest {
    private Context context;
    private SponsorStore store;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("hashem_sponsor", Context.MODE_PRIVATE).edit().clear().commit();
        context.deleteDatabase("hashem.db");
        store = new SponsorStore(context);
    }

    @Test public void wrongSecretCannotRejectOutgoingMessageButCorrectSecretCan() {
        SponsorStore.Entry outgoing = new SponsorStore.Entry();
        outgoing.role = SponsorStore.MESSAGE_OUT;
        outgoing.id = "REQSECRET";
        outgoing.peer = "+967771234567";
        outgoing.secret = "RIGHTSEC";
        outgoing.state = SponsorStore.PENDING;
        store.put(outgoing);

        assertTrue(SponsorService.handleIncoming(context, outgoing.peer,
                SponsorProtocol.messageDecision(outgoing.id, "WRONGSEC", false, -1, 0, 0)));
        assertEquals(SponsorStore.PENDING,
                store.find(SponsorStore.MESSAGE_OUT, outgoing.id, outgoing.peer).state);

        assertTrue(SponsorService.handleIncoming(context, outgoing.peer,
                SponsorProtocol.messageDecision(outgoing.id, "RIGHTSEC", false, -1, 0, 0)));
        assertEquals(SponsorStore.REJECTED,
                store.find(SponsorStore.MESSAGE_OUT, outgoing.id, outgoing.peer).state);
    }

    @Test public void expiresPendingRequestsOnBothSidesAtTwentyFourHours() {
        long now = System.currentTimeMillis();
        SponsorStore.Entry incoming = new SponsorStore.Entry();
        incoming.role = SponsorStore.MESSAGE_IN;
        incoming.id = "REQINEXP";
        incoming.peer = "+967771111111";
        incoming.secret = "INSECRET";
        incoming.state = SponsorStore.PENDING;
        incoming.expiry = now - 1;
        store.put(incoming);

        SponsorStore.Entry outgoing = new SponsorStore.Entry();
        outgoing.role = SponsorStore.MESSAGE_OUT;
        outgoing.id = "REQOUTEX";
        outgoing.peer = "+967772222222";
        outgoing.secret = "OUTSECRE";
        outgoing.state = SponsorStore.PENDING;
        outgoing.expiry = now - 1;
        store.put(outgoing);

        SponsorService.expirePending(context);

        assertEquals("expired", store.find(SponsorStore.MESSAGE_IN, incoming.id, null).state);
        assertEquals("expired", store.find(SponsorStore.MESSAGE_OUT, outgoing.id, null).state);
    }

    @Test public void blockedSenderRequestIsRejectedWithoutCreatingPendingEntry() {
        store.blockPeer("+967773333333");
        String wire = SponsorProtocol.messageRequest("REQBLOCK", "GRANTBLK", "BLOCKSEC",
                "+967774444444", "رسالة اختبار");
        assertTrue(SponsorService.handleIncoming(context, "+967773333333", wire));
        assertNull(store.find(SponsorStore.MESSAGE_IN, "REQBLOCK", null));
        assertTrue(store.isBlocked("00967773333333"));
    }
    @Test public void unknownOwnLineRequiresManualApprovalAndShowsRecipientWarning() {
        assertFalse(SponsorService.shouldAutoAcceptOwnLineNumber(SponsorService.OwnLineStatus.UNKNOWN));
        assertFalse(SponsorService.shouldRejectOwnLineNumber(SponsorService.OwnLineStatus.UNKNOWN));
        assertEquals("لم يمكن التحقق من أن الرقم المستلم هو رقمك: ستُرسل الرسالة من شريحتك وبرصيدك إلى: "
                        + "+967771234567" + ". وافق فقط إذا كان هذا رقمك.",
                SponsorService.ownLineWarning("+967771234567", false));
        assertNull(SponsorService.ownLineWarning("+967771234567", true));
    }

    @Test public void mismatchedOwnLineIsRejectedAndNeverAutoAccepted() {
        assertTrue(SponsorService.shouldRejectOwnLineNumber(SponsorService.OwnLineStatus.MISMATCH));
        assertFalse(SponsorService.shouldAutoAcceptOwnLineNumber(SponsorService.OwnLineStatus.MISMATCH));
    }


    @Test public void outgoingRequestBecomesFailedOnlyAfterFailedSendCallback() {
        SponsorStore.Entry request = new SponsorStore.Entry();
        request.role = SponsorStore.OUT;
        request.id = "REQSEND1";
        request.peer = "+967771234567";
        request.state = "sending";
        store.put(request);

        SponsorService.onControlSendResult(context, "REQ", request.id, request.peer, false);
        assertEquals("failed", store.find(SponsorStore.OUT, request.id, request.peer).state);
        // A duplicate/late callback must not change the terminal result.
        SponsorService.onControlSendResult(context, "REQ", request.id, request.peer, true);
        assertEquals("failed", store.find(SponsorStore.OUT, request.id, request.peer).state);
    }

    @Test public void incomingGrantActivatesOnlyAfterSuccessfulAcceptCallback() {
        SponsorStore.Entry grant = new SponsorStore.Entry();
        grant.role = SponsorStore.IN;
        grant.id = "GRANTACC1";
        grant.peer = "+967771234567";
        grant.state = "accepting";
        grant.limit = 5;
        grant.expiry = System.currentTimeMillis() + SponsorProtocol.MAX_DURATION_MS;
        store.put(grant);

        SponsorService.onControlSendResult(context, "ACC", grant.id, grant.peer, true);
        assertEquals(SponsorStore.ACTIVE, store.find(SponsorStore.IN, grant.id, grant.peer).state);
    }

    @Test public void failedAcceptCallbackRestoresPendingGrantRequest() {
        SponsorStore.Entry grant = new SponsorStore.Entry();
        grant.role = SponsorStore.IN;
        grant.id = "GRANTACC2";
        grant.peer = "+967771234568";
        grant.state = "accepting";
        store.put(grant);

        SponsorService.onControlSendResult(context, "ACC", grant.id, grant.peer, false);
        assertEquals(SponsorStore.PENDING, store.find(SponsorStore.IN, grant.id, grant.peer).state);
    }

    @Test public void failedMessageApprovalControlRestoresReservedQuotaOnce() {
        SponsorStore.Entry grant = new SponsorStore.Entry();
        grant.role = SponsorStore.IN;
        grant.id = "GRANTMSG1";
        grant.peer = "+967771234569";
        grant.secret = "MSGSECRET";
        grant.state = SponsorStore.ACTIVE;
        grant.limit = 5;
        grant.used = 1;
        grant.expiry = System.currentTimeMillis() + SponsorProtocol.MAX_DURATION_MS;
        store.put(grant);

        SponsorStore.Entry request = new SponsorStore.Entry();
        request.role = SponsorStore.MESSAGE_IN;
        request.id = "REQMSG001";
        request.peer = grant.peer;
        request.grantId = grant.id;
        request.secret = grant.secret;
        request.state = SponsorStore.PENDING;
        request.ownLineMatched = true;
        request.expiry = System.currentTimeMillis() + SponsorProtocol.MAX_DURATION_MS;
        store.put(request);
        assertTrue(store.beginMessageSend(request.id, request.peer, request.secret,
                "auto", 0, System.currentTimeMillis()));
        assertEquals(2, store.find(SponsorStore.IN, grant.id, grant.peer).used);

        SponsorService.onControlSendResult(context, "MESSAGE_ACCEPT", request.id, request.peer, false);
        SponsorService.onControlSendResult(context, "MESSAGE_ACCEPT", request.id, request.peer, false);

        assertEquals("failed", store.find(SponsorStore.MESSAGE_IN, request.id, request.peer).state);
        assertEquals(1, store.find(SponsorStore.IN, grant.id, grant.peer).used);
    }

    @Test public void failedApprovalDoesNotLeaveNewGrantActive() {
        SponsorStore.Entry request = new SponsorStore.Entry();
        request.role = SponsorStore.MESSAGE_IN;
        request.id = "REQNEWGR1";
        request.peer = "+967771234570";
        request.grantId = "GRANTNEW1";
        request.secret = "NEWSECRET";
        request.state = SponsorStore.PENDING;
        request.expiry = System.currentTimeMillis() + SponsorProtocol.MAX_DURATION_MS;
        store.put(request);

        assertTrue(store.beginMessageSend(request.id, request.peer, request.secret,
                "count", 8, System.currentTimeMillis()));
        assertNotNull(store.find(SponsorStore.IN, request.grantId, request.peer));

        SponsorService.onControlSendResult(context, "MESSAGE_ACCEPT", request.id, request.peer, false);
        assertNull(store.find(SponsorStore.IN, request.grantId, request.peer));
    }
}
