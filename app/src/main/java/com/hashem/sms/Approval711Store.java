package com.hashem.sms;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;

/** Private, isolated storage for *711 approval requests. */
final class Approval711Store {
    static final String IN = "in", OUT = "out";
    static final String PENDING = "pending", APPROVED = "approved", REJECTED = "rejected";
    static final String SENDING = "sending", SENT = "sent", FAILED = "failed";
    static final long RETENTION_MS = 30L * 24L * 60L * 60L * 1000L;
    private static final String DB_NAME = "sms_control.db";
    private static final int DB_VERSION = 1;

    static final class Entry {
        String role, id, token, peer, body, state;
        long created;
    }

    private final StoreDb helper;

    Approval711Store(Context context) {
        Context app = context.getApplicationContext();
        helper = new StoreDb(app);
        migrateLegacyPreferences(app);
        pruneExpired();
    }

    synchronized ArrayList<Entry> all() {
        pruneExpired();
        ArrayList<Entry> result = new ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().query("approval_requests",
                new String[]{"role", "request_id", "token", "peer", "body", "state", "created_at"},
                null, null, null, null, "created_at ASC, request_id ASC")) {
            while (c.moveToNext()) result.add(read(c));
        }
        return result;
    }

    synchronized Entry find(String role, String id, String peer) {
        if (role == null || id == null) return null;
        pruneExpired();
        try (Cursor c = helper.getReadableDatabase().query("approval_requests",
                new String[]{"role", "request_id", "token", "peer", "body", "state", "created_at"},
                "role=? AND request_id=?", new String[]{role, id}, null, null, null)) {
            while (c.moveToNext()) {
                Entry e = read(c);
                if (peer == null || SponsorGrant.samePhone(peer, e.peer)) return e;
            }
        }
        return null;
    }

    synchronized boolean insertIfAbsent(Entry entry) {
        if (!valid(entry)) throw new IllegalArgumentException("Invalid approval record");
        pruneExpired();
        return helper.getWritableDatabase().insertWithOnConflict(
                "approval_requests", null, values(entry), SQLiteDatabase.CONFLICT_IGNORE) != -1;
    }

    synchronized void put(Entry entry) {
        if (!valid(entry)) throw new IllegalArgumentException("Invalid approval record");
        pruneExpired();
        helper.getWritableDatabase().insertWithOnConflict(
                "approval_requests", null, values(entry), SQLiteDatabase.CONFLICT_REPLACE);
    }

    synchronized boolean transitionState(String role, String id, String expected, String next) {
        if (role == null || id == null || expected == null || next == null) return false;
        ContentValues values = new ContentValues();
        values.put("state", next);
        return helper.getWritableDatabase().update("approval_requests", values,
                "role=? AND request_id=? AND state=?",
                new String[]{role, id, expected}) == 1;
    }

    synchronized boolean finishSending(String id, boolean success) {
        return transitionState(OUT, id, SENDING, success ? SENT : FAILED);
    }

    synchronized void close() { helper.close(); }

    private synchronized void pruneExpired() {
        long cutoff = System.currentTimeMillis() - RETENTION_MS;
        helper.getWritableDatabase().delete("approval_requests", "created_at<?",
                new String[]{String.valueOf(cutoff)});
    }

    private void migrateLegacyPreferences(Context context) {
        SharedPreferences legacy = context.getSharedPreferences("hashem_711", Context.MODE_PRIVATE);
        String raw = legacy.getString("items", "[]");
        if (raw == null || raw.trim().isEmpty()) raw = "[]";
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        boolean migrated = false;
        try {
            if (!"1".equals(getMeta(db, "legacy_preferences_migrated"))) {
                JSONArray rows = new JSONArray(raw);
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject o = rows.optJSONObject(i);
                    if (o == null) continue;
                    Entry e = new Entry();
                    e.role = o.optString("role");
                    e.id = o.optString("id");
                    e.token = o.optString("token");
                    e.peer = o.optString("peer");
                    e.body = o.optString("body");
                    e.state = o.optString("state");
                    e.created = o.optLong("created");
                    if (valid(e) && e.created >= System.currentTimeMillis() - RETENTION_MS) {
                        db.insertWithOnConflict("approval_requests", null, values(e),
                                SQLiteDatabase.CONFLICT_IGNORE);
                    }
                }
                ContentValues marker = new ContentValues();
                marker.put("key", "legacy_preferences_migrated");
                marker.put("value", "1");
                db.insertWithOnConflict("store_meta", null, marker, SQLiteDatabase.CONFLICT_REPLACE);
                migrated = true;
            }
            db.setTransactionSuccessful();
        } catch (JSONException error) {
            android.util.Log.e("HashemSMS711", "Legacy approval records could not be migrated; keeping the old data.", error);
        } finally {
            db.endTransaction();
        }
        if (migrated) legacy.edit().remove("items").apply();
    }

    private static String getMeta(SQLiteDatabase db, String key) {
        try (Cursor c = db.query("store_meta", new String[]{"value"}, "key=?",
                new String[]{key}, null, null, null)) {
            return c.moveToFirst() ? c.getString(0) : null;
        }
    }

    private static boolean valid(Entry e) {
        return e != null && e.role != null && (IN.equals(e.role) || OUT.equals(e.role))
                && e.id != null && !e.id.isEmpty() && e.token != null && !e.token.isEmpty()
                && e.peer != null && !e.peer.isEmpty() && e.body != null && e.state != null
                && e.created > 0;
    }

    private static ContentValues values(Entry e) {
        ContentValues values = new ContentValues();
        values.put("role", e.role);
        values.put("request_id", e.id);
        values.put("token", e.token);
        values.put("peer", e.peer);
        values.put("body", e.body);
        values.put("state", e.state);
        values.put("created_at", e.created);
        return values;
    }

    private static Entry read(Cursor c) {
        Entry e = new Entry();
        e.role = c.getString(0);
        e.id = c.getString(1);
        e.token = c.getString(2);
        e.peer = c.getString(3);
        e.body = c.getString(4);
        e.state = c.getString(5);
        e.created = c.getLong(6);
        return e;
    }

    private static final class StoreDb extends SQLiteOpenHelper {
        StoreDb(Context context) { super(context, DB_NAME, null, DB_VERSION); }
        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE approval_requests (role TEXT NOT NULL, request_id TEXT NOT NULL, token TEXT NOT NULL, peer TEXT NOT NULL, body TEXT NOT NULL, state TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY(role, request_id))");
            db.execSQL("CREATE INDEX idx_approval_requests_created ON approval_requests(created_at)");
            db.execSQL("CREATE INDEX idx_approval_requests_state ON approval_requests(state)");
            db.execSQL("CREATE TABLE store_meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)");
        }
        @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            // Future schema changes must preserve approval history.
        }
    }
}
