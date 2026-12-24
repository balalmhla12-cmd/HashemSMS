package com.hashem.sms;

import static org.junit.Assert.*;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class DbConversationReadStateTest {
    @Test
    public void readStateUpdatesOnlyIncomingMessagesOutsideTrash() {
        Context context = RuntimeEnvironment.getApplication();
        context.deleteDatabase("hashem.db");
        Db db = new Db(context);
        SQLiteDatabase database = db.getWritableDatabase();

        insert(database, "+967700000001", "in", 0, 0);
        insert(database, "+967700000001", "out", 0, 0);
        insert(database, "+967700000001", "in", 0, 1);

        assertTrue(db.hasUnreadIncomingMessages("+967700000001"));

        db.setThreadReadState("+967700000001", true);
        assertEquals(1, readValue(database, "type='in' AND trash=0"));
        assertEquals(0, readValue(database, "type='out' AND trash=0"));
        assertEquals(0, readValue(database, "type='in' AND trash=1"));
        assertFalse(db.hasUnreadIncomingMessages("+967700000001"));

        db.setThreadReadState("+967700000001", false);
        assertEquals(0, readValue(database, "type='in' AND trash=0"));
        assertTrue(db.hasUnreadIncomingMessages("+967700000001"));
        db.close();
    }

    @Test
    public void emptyAddressDoesNotChangeAnyMessage() {
        Context context = RuntimeEnvironment.getApplication();
        context.deleteDatabase("hashem.db");
        Db db = new Db(context);
        SQLiteDatabase database = db.getWritableDatabase();
        insert(database, "+967700000002", "in", 0, 0);

        db.setThreadReadState(" ", true);

        assertEquals(0, readValue(database, "type='in' AND trash=0"));
        db.close();
    }

    private static void insert(SQLiteDatabase database, String address, String type, int read, int trash) {
        ContentValues values = new ContentValues();
        values.put("address", address);
        values.put("body", "test");
        values.put("type", type);
        values.put("status", "received");
        values.put("ts", System.currentTimeMillis());
        values.put("read", read);
        values.put("trash", trash);
        assertTrue(database.insertOrThrow("messages", null, values) > 0);
    }

    private static int readValue(SQLiteDatabase database, String selection) {
        try (Cursor cursor = database.query("messages", new String[]{"read"}, selection, null, null, null, null)) {
            assertTrue(cursor.moveToFirst());
            return cursor.getInt(0);
        }
    }
}
