package com.hashem.sms;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.telephony.SmsManager;
import android.util.Log;
import java.util.ArrayList;

/** Handles "message on my account" protocol traffic and the actions taken from its screen. */
final class SponsorService {
    private static final String TAG = "HashemSMS";
    private SponsorService() { }

    /** Returns true when the incoming SMS was a protocol message and must not enter the inbox. */
    static boolean handleIncoming(Context context, String address, String body) {
        SponsorProtocol.Msg m = SponsorProtocol.parse(body);
        if (m == null || address == null) return false;
        try {
            SponsorStore store = new SponsorStore(context);
            long now = System.currentTimeMillis();
            switch (m.type) {
                case SponsorProtocol.REQ: onRequest(context, store, address, m, now); break;
                case SponsorProtocol.ACC: onAccepted(store, address, m, now); break;
                case SponsorProtocol.REJ: setOutState(store, address, m.args[0], SponsorStore.REJECTED); break;
                case SponsorProtocol.REV: setOutState(store, address, m.args[0], SponsorStore.REVOKED); break;
                case SponsorProtocol.SEND: onRelay(context, store, address, m, now); break;
                case SponsorProtocol.RES: onResult(store, address, m); break;
                default: return false;
            }
        } catch (Exception e) {
            Log.e(TAG, "Sponsor protocol handling failed", e);
        }
        context.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED).setPackage(context.getPackageName()));
        return true;
    }

    private static void onRequest(Context c, SponsorStore store, String from, SponsorProtocol.Msg m, long now) {
        if (store.find(SponsorStore.IN, m.args[0], null) != null) return;
        if (store.incomingRequestsToday(from, now) >= SponsorProtocol.MAX_REQUESTS_PER_DAY) return;
        int asked = 1;
        try { asked = Integer.parseInt(m.args[1]); } catch (NumberFormatException ignored) { }
        SponsorStore.Entry e = new SponsorStore.Entry();
        e.role = SponsorStore.IN; e.id = m.args[0]; e.peer = from; e.state = SponsorStore.PENDING;
        e.limit = SponsorGrant.clampLimit(asked); e.created = now;
        store.put(e);
        notifyRequest(c, from);
    }

    private static void onAccepted(SponsorStore store, String from, SponsorProtocol.Msg m, long now) {
        SponsorStore.Entry e = store.find(SponsorStore.OUT, m.args[0], from);
        if (e == null || !SponsorStore.PENDING.equals(e.state)) return;
        try {
            e.limit = SponsorGrant.clampLimit(Integer.parseInt(m.args[1]));
            e.expiry = Math.min(Long.parseLong(m.args[2]), now + SponsorProtocol.MAX_DURATION_MS);
        } catch (NumberFormatException ex) { return; }
        e.secret = m.args[3]; e.state = SponsorStore.ACTIVE;
        store.put(e);
    }

    private static void setOutState(SponsorStore store, String from, String id, String state) {
        SponsorStore.Entry e = store.find(SponsorStore.OUT, id, from);
        if (e == null) return;
        e.state = state;
        store.put(e);
    }

    private static void onResult(SponsorStore store, String from, SponsorProtocol.Msg m) {
        SponsorStore.Entry e = store.find(SponsorStore.OUT, m.args[0], from);
        if (e == null) return;
        try { e.used = Math.max(e.used, Integer.parseInt(m.args[2])); } catch (NumberFormatException ignored) { }
        store.put(e);
    }

    private static void onRelay(Context c, SponsorStore store, String from, SponsorProtocol.Msg m, long now) {
        SponsorStore.Entry e = store.find(SponsorStore.IN, m.args[0], from);
        if (e == null || !SponsorStore.ACTIVE.equals(e.state)) return;
        SponsorGrant g = e.grant();
        int verdict = g.check(from, m.args[1], m.args[2], m.args[3], now);
        if (verdict != SponsorGrant.OK) { sendControl(c, from, SponsorProtocol.result(e.id, false, e.used)); return; }
        // Reserve the slot first so a retry or duplicate delivery cannot exceed the limit.
        e.used++;
        store.put(e);
        String text = m.args[3].trim() + "\n" + c.getString(R.string.sponsor_footer);
        Db db = new Db(c);
        int sub = c.getSharedPreferences("hashem_ui", Context.MODE_PRIVATE)
                .getInt(SimPreferenceKey.forAddress(m.args[2]), -1);
        boolean started = SmsSending.sendSmsInBackground(c, db, m.args[2].trim(), text, "SPONSOR", 13000, 14000, sub, false);
        if (!started) { e.used--; store.put(e); }
        sendControl(c, from, SponsorProtocol.result(e.id, started, e.used));
    }

    /** Sends a protocol message directly, without saving it as a conversation message. */
    static void sendControl(Context c, String to, String text) {
        try {
            SmsManager sm = SmsManager.getDefault();
            ArrayList<String> parts = sm.divideMessage(text);
            sm.sendMultipartTextMessage(to, null, parts, null, null);
        } catch (Exception e) {
            Log.e(TAG, "Unable to send sponsor control message", e);
        }
    }

    private static void notifyRequest(Context c, String from) {
        try {
            NotificationHelper.createChannel(c);
            Intent open = new Intent(c, SponsorActivity.class);
            PendingIntent pi = PendingIntent.getActivity(c, 7001, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = new Notification.Builder(c, NotificationHelper.CHANNEL_ID);
            b.setSmallIcon(R.drawable.ic_stat_sms).setContentTitle(c.getString(R.string.sponsor_notif_title))
                    .setContentText(c.getString(R.string.sponsor_notif_text, from)).setContentIntent(pi).setAutoCancel(true);
            android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
            if (nm != null) nm.notify(7001, b.build());
        } catch (Exception e) {
            Log.e(TAG, "Unable to notify sponsor request", e);
        }
    }

    // ---- actions from the screen ----

    static void sendRequest(Context c, String peer, int count) {
        SponsorStore.Entry e = new SponsorStore.Entry();
        e.role = SponsorStore.OUT; e.id = SponsorProtocol.newToken(6); e.peer = peer.trim();
        e.state = SponsorStore.PENDING; e.limit = SponsorGrant.clampLimit(count); e.created = System.currentTimeMillis();
        new SponsorStore(c).put(e);
        sendControl(c, e.peer, SponsorProtocol.request(e.id, e.limit) + "\n" + c.getString(R.string.sponsor_request_text));
    }

    static void accept(Context c, String id, int count) {
        SponsorStore store = new SponsorStore(c);
        SponsorStore.Entry e = store.find(SponsorStore.IN, id, null);
        if (e == null || !SponsorStore.PENDING.equals(e.state)) return;
        e.limit = SponsorGrant.clampLimit(count);
        e.expiry = System.currentTimeMillis() + SponsorProtocol.MAX_DURATION_MS;
        e.secret = SponsorProtocol.newToken(10); e.state = SponsorStore.ACTIVE;
        store.put(e);
        sendControl(c, e.peer, SponsorProtocol.accept(e.id, e.limit, e.expiry, e.secret));
    }

    static void reject(Context c, String id) {
        SponsorStore store = new SponsorStore(c);
        SponsorStore.Entry e = store.find(SponsorStore.IN, id, null);
        if (e == null) return;
        e.state = SponsorStore.REJECTED; store.put(e);
        sendControl(c, e.peer, SponsorProtocol.reject(e.id));
    }

    static void revoke(Context c, String id) {
        SponsorStore store = new SponsorStore(c);
        SponsorStore.Entry e = store.find(SponsorStore.IN, id, null);
        if (e == null) return;
        e.state = SponsorStore.REVOKED; store.put(e);
        sendControl(c, e.peer, SponsorProtocol.revoke(e.id));
    }

    /** Requester side: relay one message through the sponsor's account. */
    static boolean relay(Context c, String id, String recipient, String body) {
        SponsorStore store = new SponsorStore(c);
        SponsorStore.Entry e = store.find(SponsorStore.OUT, id, null);
        long now = System.currentTimeMillis();
        if (e == null || !e.isActive(now) || !SponsorGrant.validRecipient(recipient) || body == null || body.trim().isEmpty()) return false;
        e.used++;
        store.put(e);
        sendControl(c, e.peer, SponsorProtocol.send(e.id, e.secret, recipient.trim(), body.trim()));
        return true;
    }
}
