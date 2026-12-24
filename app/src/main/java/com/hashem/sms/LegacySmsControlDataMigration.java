package com.hashem.sms;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * One-time data migration retained after retirement of the old control flow.
 * It never deletes the legacy preferences or existing database records.
 */
final class LegacySmsControlDataMigration {
    private static final String TAG = "HashemSMSDataMigration";
    private static final String DB_NAME = "sms_control.db";
    private static final int DB_VERSION = 1;
    private static final String MIGRATION_KEY = "legacy_preferences_migrated";

    private LegacySmsControlDataMigration() {}

    static void run(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        StoreDb helper = new StoreDb(app);
        try {
            migrateLegacyPreferences(app, helper.getWritableDatabase());
        } catch (Exception e) {
            Log.e(TAG, "Unable to preserve legacy SMS-control records; source data was retained.", e);
        } finally {
            helper.close();
        }
    }

    private static void migrateLegacyPreferences(Context context, SQLiteDatabase db) {
        SharedPreferences legacy = context.getSharedPreferences("hashem_711", Context.MODE_PRIVATE);
        String raw = legacy.getString("items", "[]");
        if (raw == null || raw.trim().isEmpty()) raw = "[]";

        db.beginTransaction();
        try {
            if ("1".equals(getMeta(db, MIGRATION_KEY))) {
                db.setTransactionSuccessful();
                return;
            }

            JSONArray rows = new JSONArray(raw);
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) continue;
                String role = row.optString("role");
                String id = row.optString("id");
                String token = row.optString("token");
                String peer = row.optString("peer");
                String body = row.optString("body");
                String state = row.optString("state");
                long created = row.optLong("created");
                if (!valid(role, id, token, peer, body, state, created)) continue;

                ContentValues values = new ContentValues();
                values.put("role", role);
                values.put("request_id", id);
                values.put("token", token);
                values.put("peer", peer);
                values.put("body", body);
                values.put("state", state);
                values.put("created_at", created);
                db.insertWithOnConflict("approval_requests", null, values,
                        SQLiteDatabase.CONFLICT_IGNORE);
            }

            ContentValues marker = new ContentValues();
            marker.put("key", MIGRATION_KEY);
            marker.put("value", "1");
            db.insertWithOnConflict("store_meta", null, marker, SQLiteDatabase.CONFLICT_REPLACE);
            db.setTransactionSuccessful();
        } catch (JSONException e) {
            Log.e(TAG, "Legacy preference records could not be parsed; source data was retained.", e);
        } finally {
            db.endTransaction();
        }
    }

    private static String getMeta(SQLiteDatabase db, String key) {
        try (Cursor cursor = db.query("store_meta", new String[]{"value"}, "key=?",
                new String[]{key}, null, null, null)) {
            return cursor.moveToFirst() ? cursor.getString(0) : null;
        }
    }

    private static boolean valid(String role, String id, String token, String peer,
                                 String body, String state, long created) {
        return ("in".equals(role) || "out".equals(role))
                && !id.isEmpty() && !token.isEmpty() && !peer.isEmpty()
                && body != null && state != null && created > 0;
    }

    private static final class StoreDb extends SQLiteOpenHelper {
        StoreDb(Context context) {
            super(context, DB_NAME, null, DB_VERSION);
        }

        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE approval_requests (role TEXT NOT NULL, request_id TEXT NOT NULL, token TEXT NOT NULL, peer TEXT NOT NULL, body TEXT NOT NULL, state TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY(role, request_id))");
            db.execSQL("CREATE INDEX idx_approval_requests_created ON approval_requests(created_at)");
            db.execSQL("CREATE INDEX idx_approval_requests_state ON approval_requests(state)");
            db.execSQL("CREATE TABLE store_meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)");
        }

        @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            // Preserve the existing schema and all records.
        }
    }
}
