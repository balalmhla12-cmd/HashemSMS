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

import java.util.ArrayList;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class DbStarredMessagesTest {
    @Test
    public void selectedMessagesCanBeMarkedStarredWithoutTogglingExistingStars() {
        Context context = RuntimeEnvironment.getApplication();
        context.deleteDatabase("hashem.db");
        Db db = new Db(context);
        SQLiteDatabase database = db.getWritableDatabase();
        long first = insert(database, "+967700000001", 0);
        long second = insert(database, "+967700000001", 1);
        ArrayList<Long> ids = new ArrayList<>();
        ids.add(first);
        ids.add(second);

        db.setMessagesStarred(ids, true);
        assertEquals(1, star(database, first));
        assertEquals(1, star(database, second));

        db.setMessagesStarred(ids, false);
        assertEquals(0, star(database, first));
        assertEquals(0, star(database, second));
        db.close();
    }

    private static long insert(SQLiteDatabase database, String address, int starred) {
        ContentValues values = new ContentValues();
        values.put("address", address);
        values.put("body", "test");
        values.put("type", "in");
        values.put("status", "received");
        values.put("ts", System.currentTimeMillis());
        values.put("read", 1);
        values.put("trash", 0);
        values.put("star", starred);
        return database.insertOrThrow("messages", null, values);
    }

    private static int star(SQLiteDatabase database, long id) {
        try (Cursor cursor = database.query("messages", new String[]{"star"}, "id=?",
                new String[]{String.valueOf(id)}, null, null, null)) {
            assertTrue(cursor.moveToFirst());
            return cursor.getInt(0);
        }
    }
}
