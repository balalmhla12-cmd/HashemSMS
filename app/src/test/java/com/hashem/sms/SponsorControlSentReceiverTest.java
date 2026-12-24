package com.hashem.sms;

import static org.junit.Assert.*;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.os.Bundle;
import android.os.Looper;
import org.robolectric.Shadows;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SponsorControlSentReceiverTest {
    @Test public void failedSentIntentMarksRequestFailedAndUpdatesMessage() {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("hashem_sponsor", Context.MODE_PRIVATE).edit().clear().commit();
        context.getSharedPreferences("hashem_sponsor_control_callbacks", Context.MODE_PRIVATE).edit().clear().commit();

        Db db = new Db(context);
        long messageId = db.addMessage("+967771234567", "hello", "out", "pending");
        SponsorStore.Entry request = new SponsorStore.Entry();
        request.role = SponsorStore.MESSAGE_OUT;
        request.id = "REQUEST1";
        request.peer = "+967771234567";
        request.secret = "SECRET123";
        request.state = SponsorStore.PENDING;
        request.localMessageId = messageId;
        new SponsorStore(context).put(request);

        String action = context.getPackageName() + ".SPONSOR_CONTROL_SENT.TEST";
        SponsorControlSentReceiver receiver = new SponsorControlSentReceiver();
        context.registerReceiver(receiver, new IntentFilter(action));
        try {
            Intent callback = new Intent(action)
                    .putExtra("requestId", "REQUEST1")
                    .putExtra("partCount", 1)
                    .putExtra("partIndex", 0);
            context.sendOrderedBroadcast(callback, null, null, null,
                    Activity.RESULT_CANCELED, null, (Bundle) null);
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            SponsorStore.Entry failed = new SponsorStore(context)
                    .find(SponsorStore.MESSAGE_OUT, "REQUEST1", null);
            assertNotNull(failed);
            assertEquals("failed", failed.state);
            Cursor c = db.getReadableDatabase().query("messages", new String[]{"status"},
                    "id=?", new String[]{String.valueOf(messageId)}, null, null, null);
            try {
                assertTrue(c.moveToFirst());
                assertEquals("فشل إرسال الطلب (قد يكون الرصيد غير كافٍ)", c.getString(0));
            } finally { c.close(); }
        } finally {
            context.unregisterReceiver(receiver);
            db.close();
        }
    }

    @Test public void multipartReqCallbackWaitsForAllPartsAndIgnoresLateDuplicates() {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("hashem_sponsor", Context.MODE_PRIVATE).edit().clear().commit();
        context.getSharedPreferences("hashem_sponsor_control_callbacks", Context.MODE_PRIVATE).edit().clear().commit();

        SponsorStore.Entry request = new SponsorStore.Entry();
        request.role = SponsorStore.OUT;
        request.id = "REQMULTI1";
        request.peer = "+967771234567";
        request.state = "sending";
        new SponsorStore(context).put(request);

        String action = context.getPackageName() + ".SPONSOR_CONTROL_SENT.MULTIPART";
        SponsorControlSentReceiver receiver = new SponsorControlSentReceiver();
        context.registerReceiver(receiver, new IntentFilter(action));
        try {
            Intent first = new Intent(action).putExtra("operation", "REQ")
                    .putExtra("operationId", request.id).putExtra("peer", request.peer)
                    .putExtra("partCount", 2).putExtra("partIndex", 0);
            context.sendOrderedBroadcast(first, null, null, null, Activity.RESULT_OK, null, (Bundle) null);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("sending", new SponsorStore(context)
                    .find(SponsorStore.OUT, request.id, request.peer).state);

            Intent second = new Intent(action).putExtra("operation", "REQ")
                    .putExtra("operationId", request.id).putExtra("peer", request.peer)
                    .putExtra("partCount", 2).putExtra("partIndex", 1);
            context.sendOrderedBroadcast(second, null, null, null, Activity.RESULT_CANCELED, null, (Bundle) null);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("failed", new SponsorStore(context)
                    .find(SponsorStore.OUT, request.id, request.peer).state);

            Intent lateDuplicate = new Intent(action).putExtra("operation", "REQ")
                    .putExtra("operationId", request.id).putExtra("peer", request.peer)
                    .putExtra("partCount", 2).putExtra("partIndex", 1);
            context.sendOrderedBroadcast(lateDuplicate, null, null, null, Activity.RESULT_OK, null, (Bundle) null);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("failed", new SponsorStore(context)
                    .find(SponsorStore.OUT, request.id, request.peer).state);
        } finally {
            context.unregisterReceiver(receiver);
        }
    }
}
