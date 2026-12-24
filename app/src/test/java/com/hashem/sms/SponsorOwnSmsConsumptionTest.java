package com.hashem.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.Cursor;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SponsorOwnSmsConsumptionTest {
    @Test public void successfulSponsorMessageIsRegisteredOnlyOnceAcrossDuplicateCallbacks() {
        Context context = RuntimeEnvironment.getApplication();
        context.deleteDatabase("hashem.db");
        context.getSharedPreferences("hashem_sponsor", Context.MODE_PRIVATE).edit().clear().commit();

        SponsorStore.Entry request = new SponsorStore.Entry();
        request.role = SponsorStore.MESSAGE_IN;
        request.id = "REQDUP1";
        request.peer = "+967771111111";
        request.recipient = "+967772222222";
        request.body = "رسالة واردة مرة واحدة";
        request.state = "sent";
        SponsorStore store = new SponsorStore(context);
        store.put(request);

        Db db = new Db(context);
        try {
            assertTrue(SponsorService.consumeOwnSponsorSms(context, request.recipient, request.body));
            long firstId = store.find(SponsorStore.MESSAGE_IN, request.id, null).localMessageId;
            assertTrue(firstId > 0);
            assertTrue(SponsorService.consumeOwnSponsorSms(context, request.recipient, request.body));
            SponsorStore.Entry saved = store.find(SponsorStore.MESSAGE_IN, request.id, null);
            assertEquals(firstId, saved.localMessageId);
            try (Cursor cursor = db.getReadableDatabase().rawQuery(
                    "SELECT COUNT(*) FROM messages WHERE address=? AND body=? AND type='in'",
                    new String[]{request.peer, request.body})) {
                assertTrue(cursor.moveToFirst());
                assertEquals(1, cursor.getInt(0));
            }
        } finally {
            db.close();
        }
    }

    @Test public void failedSponsorSendIsConsumedWithoutCreatingIncomingMessage() {
        Context context = RuntimeEnvironment.getApplication();
        context.deleteDatabase("hashem.db");
        context.getSharedPreferences("hashem_sponsor", Context.MODE_PRIVATE)
                .edit().clear().commit();

        SponsorStore.Entry request = new SponsorStore.Entry();
        request.role = SponsorStore.MESSAGE_IN;
        request.id = "REQ1234";
        request.peer = "+967771111111";
        request.recipient = "+967772222222";
        request.body = "رسالة لم تُرسل";
        request.state = "failed";
        SponsorStore store = new SponsorStore(context);
        store.put(request);

        Db db = new Db(context);
        try {
            assertTrue(SponsorService.consumeOwnSponsorSms(
                    context, request.recipient, request.body));
            SponsorStore.Entry saved = store.find(SponsorStore.MESSAGE_IN, request.id, null);
            assertTrue(saved != null);
            assertEquals(0L, saved.localMessageId);
            try (Cursor cursor = db.getReadableDatabase().rawQuery(
                    "SELECT COUNT(*) FROM messages", null)) {
                assertTrue(cursor.moveToFirst());
                assertEquals(0, cursor.getInt(0));
            }
        } finally {
            db.close();
        }
    }
}
