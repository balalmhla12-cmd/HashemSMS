package com.hashem.sms;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.telephony.SmsManager;
import android.util.Log;
import java.util.ArrayList;

/** Implements the *711 approve-before-send flow. The sender's handset sends the final SMS. */
final class Approval711Service {
    private static final String TAG = "HashemSMS711";
    private static final long REQUEST_EXPIRY_MS = 24L * 60L * 60L * 1000L;
    private Approval711Service() {}

    static boolean handleIncoming(Context c, String from, String text) {
        Approval711Protocol.Packet p = Approval711Protocol.parse(text);
        if (p == null || from == null || from.trim().isEmpty()) return false;
        try {
            Approval711Store store = new Approval711Store(c);
            if (Approval711Protocol.REQUEST.equals(p.type)) {
                Approval711Store.Entry e = new Approval711Store.Entry();
                e.role = Approval711Store.IN;
                e.id = p.id;
                e.token = p.token;
                e.peer = from;
                e.body = p.payload;
                e.state = Approval711Store.PENDING;
                e.created = System.currentTimeMillis();
                if (store.insertIfAbsent(e)) notifyApproval(c, e);
            } else {
                Approval711Store.Entry e = store.find(Approval711Store.OUT, p.id, from);
                if (e != null && Approval711Store.PENDING.equals(e.state)
                        && e.token.equals(p.token) && !expired(e)) {
                    if ("A".equals(p.payload)) {
                        // Claim the request before starting SMS so duplicate replies cannot send twice.
                        if (store.transitionState(Approval711Store.OUT, e.id,
                                Approval711Store.PENDING, Approval711Store.SENDING)) {
                            int sub = selectedSubscription(c, e.peer);
                            boolean started = SmsSending.sendSmsInBackground(c, new Db(c), e.peer,
                                    e.body, "APPROVAL_711:" + e.id, 17000, 18000, sub, false);
                            if (!started) {
                                store.transitionState(Approval711Store.OUT, e.id,
                                        Approval711Store.SENDING, Approval711Store.FAILED);
                            }
                            Approval711Store.Entry current = store.find(Approval711Store.OUT, e.id, e.peer);
                            if (current != null) notifySender(c, current, started
                                    ? "وافق المستلم؛ يجري هاتفك إرسال الرسالة الآن"
                                    : "وافق المستلم لكن تعذّر بدء إرسال الرسالة");
                        }
                    } else if (store.transitionState(Approval711Store.OUT, e.id,
                            Approval711Store.PENDING, Approval711Store.REJECTED)) {
                        e.state = Approval711Store.REJECTED;
                        notifySender(c, e, "رفض المستلم الرسالة؛ لم يتم إرسالها");
                    }
                    c.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED)
                            .setPackage(c.getPackageName()));
                }
            }
        } catch (Exception ex) {
            Log.e(TAG, "*711 protocol failed", ex);
        }
        return true;
    }

    static boolean request(Context c, String peer, String body) {
        if (!SponsorGrant.validRecipient(peer) || body == null || body.trim().isEmpty()
                || body.length() > 900) return false;
        Approval711Store store = new Approval711Store(c);
        Approval711Store.Entry e = new Approval711Store.Entry();
        e.role = Approval711Store.OUT;
        e.id = SponsorProtocol.newToken(8);
        e.token = SponsorProtocol.newToken(12);
        e.peer = peer.trim();
        e.body = body.trim();
        e.state = Approval711Store.PENDING;
        e.created = System.currentTimeMillis();
        if (!store.insertIfAbsent(e)) return false;
        if (!send(c, e.peer, Approval711Protocol.request(e.id, e.token, e.body),
                selectedSubscription(c, e.peer))) {
            store.transitionState(Approval711Store.OUT, e.id,
                    Approval711Store.PENDING, Approval711Store.FAILED);
            return false;
        }
        return true;
    }

    static boolean decide(Context c, String id, boolean approved) {
        Approval711Store store = new Approval711Store(c);
        Approval711Store.Entry e = store.find(Approval711Store.IN, id, null);
        if (e == null || !Approval711Store.PENDING.equals(e.state) || expired(e)) return false;
        String next = approved ? Approval711Store.APPROVED : Approval711Store.REJECTED;
        if (!store.transitionState(Approval711Store.IN, id, Approval711Store.PENDING, next)) return false;
        if (!send(c, e.peer, Approval711Protocol.result(e.id, e.token, approved),
                selectedSubscription(c, e.peer))) {
            store.transitionState(Approval711Store.IN, id, next, Approval711Store.PENDING);
            return false;
        }
        c.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED).setPackage(c.getPackageName()));
        return true;
    }

    static void notifyFinalSendResult(Context c, String requestId, boolean success) {
        Approval711Store.Entry e = new Approval711Store(c).find(Approval711Store.OUT, requestId, null);
        if (e != null) notifySender(c, e, success
                ? "تم إرسال الرسالة بنجاح بعد الموافقة"
                : "فشلت عملية إرسال الرسالة بعد الموافقة");
    }

    private static boolean expired(Approval711Store.Entry e) {
        return e == null || System.currentTimeMillis() - e.created > REQUEST_EXPIRY_MS;
    }

    private static int selectedSubscription(Context c, String peer) {
        return c.getSharedPreferences(SimPreferenceStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
                .getInt(SimPreferenceKey.forAddress(peer), -1);
    }

    private static boolean send(Context c, String to, String body, int subscriptionId) {
        try {
            SmsManager manager;
            if (subscriptionId >= 0) {
                manager = Build.VERSION.SDK_INT >= 31
                        ? SmsManager.getDefault().createForSubscriptionId(subscriptionId)
                        : SmsManager.getSmsManagerForSubscriptionId(subscriptionId);
            } else {
                manager = SmsManager.getDefault();
            }
            ArrayList<String> parts = manager.divideMessage(body);
            manager.sendMultipartTextMessage(to, null, parts, null, null);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Unable to send *711 control SMS", e);
            return false;
        }
    }

    private static void notifySender(Context c, Approval711Store.Entry e, String message) {
        try {
            NotificationHelper.createChannel(c);
            Intent open = new Intent(c, ConversationActivity.class).putExtra("address", e.peer);
            int id = 9200 + Math.floorMod(e.id.hashCode(), 100000);
            PendingIntent pi = PendingIntent.getActivity(c, id, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = new Notification.Builder(c, NotificationHelper.CHANNEL_ID);
            b.setSmallIcon(R.drawable.ic_stat_sms).setContentTitle("نتيجة طلب *711")
                    .setContentText(message)
                    .setStyle(new Notification.BigTextStyle().bigText(message + "\n" + e.body))
                    .setContentIntent(pi).setAutoCancel(true);
            android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
            if (nm != null) nm.notify(id, b.build());
        } catch (Exception ex) {
            Log.e(TAG, "Unable to notify sender about *711 result", ex);
        }
    }

    private static void notifyApproval(Context c, Approval711Store.Entry e) {
        try {
            NotificationHelper.createChannel(c);
            Intent open = new Intent(c, Approval711Activity.class).putExtra("request_id", e.id);
            PendingIntent pi = PendingIntent.getActivity(c,
                    8100 + Math.floorMod(e.id.hashCode(), 100000), open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = new Notification.Builder(c, NotificationHelper.CHANNEL_ID);
            b.setSmallIcon(R.drawable.ic_stat_sms).setContentTitle("طلب موافقة على رسالة")
                    .setContentText(e.peer + " يريد إرسال رسالة إليك")
                    .setContentIntent(pi).setAutoCancel(true);
            android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
            if (nm != null) nm.notify(8100 + Math.floorMod(e.id.hashCode(), 100000), b.build());
        } catch (Exception ex) {
            Log.e(TAG, "Unable to show *711 notification", ex);
        }
    }
}
