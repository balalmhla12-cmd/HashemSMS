package com.hashem.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public final class LegacySmsControlDataMigrationTest {
    private Context context;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.deleteDatabase("sms_control.db");
        context.getSharedPreferences("hashem_711", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test public void migratesOldRecordsWithoutDeletingTheirSourceOrExpiringHistory()
            throws Exception {
        long oldCreated = System.currentTimeMillis() - 90L * 24L * 60L * 60L * 1000L;
        String raw = "[{\"role\":\"out\",\"id\":\"AB12CD37\","
                + "\"token\":\"ABCDEFGH2345\",\"peer\":\"+15551230002\","
                + "\"body\":\"رسالة محفوظة\",\"state\":\"pending\","
                + "\"created\":" + oldCreated + "}]";
        context.getSharedPreferences("hashem_711", Context.MODE_PRIVATE).edit()
                .putString("items", raw).commit();

        LegacySmsControlDataMigration.run(context);

        assertEquals(raw, context.getSharedPreferences("hashem_711", Context.MODE_PRIVATE)
                .getString("items", null));
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(
                context.getDatabasePath("sms_control.db").getPath(), null,
                SQLiteDatabase.OPEN_READONLY);
             Cursor cursor = db.query("approval_requests",
                     new String[]{"body", "created_at"}, "request_id=?",
                     new String[]{"AB12CD37"}, null, null, null)) {
            assertTrue(cursor.moveToFirst());
            assertEquals("رسالة محفوظة", cursor.getString(0));
            assertEquals(oldCreated, cursor.getLong(1));
        }
    }
}
