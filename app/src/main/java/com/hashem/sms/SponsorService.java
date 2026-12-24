package com.hashem.sms;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.telephony.SmsManager;
import android.telephony.TelephonyManager;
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
            expirePending(context);
            SponsorStore store = new SponsorStore(context);
            long now = System.currentTimeMillis();
            switch (m.type) {
                case SponsorProtocol.REQ: onRequest(context, store, address, m, now); break;
                case SponsorProtocol.ACC: onAccepted(store, address, m, now); break;
                case SponsorProtocol.REJ: setOutState(store, address, m.args[0], SponsorStore.REJECTED); break;
                case SponsorProtocol.REV: setOutState(store, address, m.args[0], SponsorStore.REVOKED); break;
                case SponsorProtocol.MESSAGE_REQUEST: onMessageRequest(context, store, address, m, now); break;
                case SponsorProtocol.MESSAGE_ACCEPT: case SponsorProtocol.MESSAGE_REJECT: onMessageDecision(context, store, address, m); break;
                case SponsorProtocol.MESSAGE_EXPIRED: onMessageExpired(context, store, address, m); break;
                case SponsorProtocol.MESSAGE_RESULT: onMessageResult(context, store, address, m); break;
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

    /** Sends a protocol message directly, without saving it as a conversation message. */
private static void onMessageRequest(Context c, SponsorStore store, String from,
                                          SponsorProtocol.Msg m, long now) {
        if (store.find(SponsorStore.MESSAGE_IN, m.args[0], from) != null) return;
        String requestId = m.args[0], grantId = m.args[1], secret = m.args[2];
        OwnLineStatus ownLineStatus = isOwnLineNumber(c, m.args[3]);
        if (store.isBlocked(from) || !SponsorGrant.validRecipient(from)
                || !SponsorGrant.validRecipient(m.args[3]) || shouldRejectOwnLineNumber(ownLineStatus)
                || m.args[4].trim().isEmpty()) {
            sendControl(c, from, SponsorProtocol.messageDecision(requestId, secret, false, -1, 0, 0));
            return;
        }
        SponsorStore.Entry grant = store.find(SponsorStore.IN, grantId, from);
        if (grant != null && !grant.secret.equals(secret)) {
            sendControl(c, from, SponsorProtocol.messageDecision(requestId, secret, false, -1, 0, 0));
            return;
        }
        if (store.incomingRequestsToday(from, now) >= SponsorProtocol.MAX_REQUESTS_PER_DAY) {
            sendControl(c, from, SponsorProtocol.messageDecision(requestId, secret, false, -1, 0, 0));
            return;
        }
        int pending = 0;
        for (SponsorStore.Entry e : store.all()) if (SponsorStore.MESSAGE_IN.equals(e.role)
                && SponsorStore.PENDING.equals(e.state) && SponsorGrant.samePhone(e.peer, from)) pending++;
        if (pending >= 5) {
            sendControl(c, from, SponsorProtocol.messageDecision(requestId, secret, false, -1, 0, 0));
            return;
        }
        SponsorStore.Entry request = new SponsorStore.Entry();
        request.role = SponsorStore.MESSAGE_IN; request.id = requestId; request.peer = from;
        request.grantId = grantId; request.secret = secret; request.recipient = m.args[3];
        request.body = m.args[4]; request.state = SponsorStore.PENDING; request.created = now;
        request.ownLineMatched = ownLineStatus == OwnLineStatus.MATCH;
        request.expiry = now + SponsorProtocol.MAX_DURATION_MS;
        store.put(request);
        if (shouldAutoAcceptOwnLineNumber(ownLineStatus) && grant != null && grant.isActive(now)
                && store.beginMessageSend(requestId, from, secret, "auto", 0, now)) {
            request = store.find(SponsorStore.MESSAGE_IN, requestId, from);
            if (request == null) return;
            request.autoAccepted = true;
            store.put(request);
            grant = store.find(SponsorStore.IN, request.grantId, request.peer);
            sendDecisionForGrant(c, request, true, grant);
        } else {
            notifyMessageRequest(c, request);
        }
    }

    private static boolean sendDecisionForGrant(Context c, SponsorStore.Entry request, boolean accepted,
                                                SponsorStore.Entry grant) {
        int limit = accepted && grant != null ? grant.limit : -1;
        long expiry = accepted && grant != null ? grant.expiry : 0;
        int used = accepted && grant != null ? grant.used : 0;
        boolean queued = sendControl(c, request.peer, SponsorProtocol.messageDecision(request.id,
                request.secret, accepted, limit, expiry, used));
        if (accepted && !queued)
            onControlSendImmediateFailure(c, "MESSAGE_ACCEPT", request.id, request.peer);
        return queued;
    }

    private static void onMessageDecision(Context c, SponsorStore store, String from,
                                          SponsorProtocol.Msg m) {
        SponsorStore.Entry e = store.find(SponsorStore.MESSAGE_OUT, m.args[0], from);
        if (e == null || !SponsorStore.PENDING.equals(e.state) || !e.secret.equals(m.args[1])) return;
        boolean accepted = SponsorProtocol.MESSAGE_ACCEPT.equals(m.type);
        if (accepted) {
            int limit, used; long expiry;
            try {
                limit = Integer.parseInt(m.args[2]);
                expiry = Long.parseLong(m.args[3]);
                used = Integer.parseInt(m.args[4]);
            } catch (NumberFormatException ex) { return; }
            if (limit < -1 || limit > SponsorProtocol.MAX_MESSAGES || used < 0
                    || (limit > 0 && (used > limit || expiry <= System.currentTimeMillis()))) return;
            if (limit == -1) {
                SponsorStore.Entry old = store.find(SponsorStore.OUT, e.grantId, from);
                if (old != null) store.remove(SponsorStore.OUT, old.id);
            } else {
                SponsorStore.Entry grant = store.find(SponsorStore.OUT, e.grantId, from);
                if (grant == null) {
                    grant = new SponsorStore.Entry();
                    grant.role = SponsorStore.OUT; grant.id = e.grantId; grant.peer = e.peer;
                    grant.created = System.currentTimeMillis();
                }
                grant.secret = e.secret; grant.limit = limit; grant.used = used;
                grant.expiry = expiry; grant.state = SponsorStore.ACTIVE;
                store.put(grant);
            }
            e.state = SponsorStore.ACTIVE;
        } else {
            e.state = SponsorStore.REJECTED;
            SponsorStore.Entry old = store.find(SponsorStore.OUT, e.grantId, from);
            if (old != null) store.remove(SponsorStore.OUT, old.id);
        }
        store.put(e);
        if (e.localMessageId > 0)
            new Db(c).status(e.localMessageId, accepted ? "وافق " + from + "؛ جارٍ الإرسال" : "رفض " + from);
    }

    private static void onMessageExpired(Context c, SponsorStore store, String from,
                                         SponsorProtocol.Msg m) {
        SponsorStore.Entry e = store.find(SponsorStore.MESSAGE_OUT, m.args[0], from);
        if (e == null || !SponsorStore.PENDING.equals(e.state) || !e.secret.equals(m.args[1])) return;
        e.state = "expired"; store.put(e);
        if (e.localMessageId > 0) new Db(c).status(e.localMessageId, "انتهت مهلة الموافقة بعد 24 ساعة");
    }

    private static void onMessageResult(Context c, SponsorStore store, String from,
                                        SponsorProtocol.Msg m) {
        SponsorStore.Entry e = store.find(SponsorStore.MESSAGE_OUT, m.args[0], from);
        if (e == null || !SponsorStore.ACTIVE.equals(e.state)
                || !e.secret.equals(m.args[1])) return;
        boolean success = "1".equals(m.args[2]);
        int limit, used; long expiry;
        try {
            limit = Integer.parseInt(m.args[3]);
            expiry = Long.parseLong(m.args[4]);
            used = Integer.parseInt(m.args[5]);
        } catch (NumberFormatException ex) { return; }
        if (limit < -1 || limit > SponsorProtocol.MAX_MESSAGES || used < 0
                || (limit > 0 && (used > limit || expiry <= System.currentTimeMillis()))) return;
        if (limit == -1) {
            SponsorStore.Entry old = store.find(SponsorStore.OUT, e.grantId, from);
            if (old != null) store.remove(SponsorStore.OUT, old.id);
        } else {
            SponsorStore.Entry grant = store.find(SponsorStore.OUT, e.grantId, from);
            if (grant == null) {
                grant = new SponsorStore.Entry();
                grant.role = SponsorStore.OUT; grant.id = e.grantId; grant.peer = e.peer;
                grant.created = System.currentTimeMillis();
            }
            grant.secret = e.secret; grant.limit = limit; grant.expiry = expiry;
            grant.used = used; grant.state = SponsorStore.ACTIVE;
            store.put(grant);
        }
        e.state = success ? "sent" : "failed";
        store.put(e);
        if (e.localMessageId > 0)
            new Db(c).status(e.localMessageId, success ? "تم الإرسال على حساب " + from : "فشل الإرسال من هاتف " + from);
    }

    static boolean decideMessage(Context c, String requestId, boolean approve, String mode, int count) {
        SponsorStore store = new SponsorStore(c);
        SponsorStore.Entry request = store.find(SponsorStore.MESSAGE_IN, requestId, null);
        if (request == null || !SponsorStore.PENDING.equals(request.state)) return false;
        long now = System.currentTimeMillis();
        if (now >= request.expiry) {
            request.state = "expired"; store.put(request);
            sendControl(c, request.peer, SponsorProtocol.messageExpired(request.id, request.secret));
            c.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED).setPackage(c.getPackageName()));
            return false;
        }
        if (!approve) {
            request.state = SponsorStore.REJECTED; store.put(request);
            sendControl(c, request.peer, SponsorProtocol.messageDecision(request.id, request.secret, false, -1, 0, 0));
            c.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED).setPackage(c.getPackageName()));
            return true;
        }
        if ("count".equals(mode) && !SponsorGrant.validMessageLimit(count)) return false;
        if (!store.beginMessageSend(request.id, request.peer, request.secret, mode, count, now)) return false;
        request = store.find(SponsorStore.MESSAGE_IN, request.id, request.peer);
        if (request == null) return false;
        SponsorStore.Entry grant = store.find(SponsorStore.IN, request.grantId, request.peer);
        if ("once".equals(mode)) {
            request.grantId = "";
            store.put(request);
            boolean queued = sendControl(c, request.peer,
                    SponsorProtocol.messageDecision(request.id, request.secret, true, -1, 0, 0));
            if (!queued) onControlSendImmediateFailure(c, "MESSAGE_ACCEPT", request.id, request.peer);
        } else {
            sendDecisionForGrant(c, request, true, grant);
        }
        c.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED).setPackage(c.getPackageName()));
        return true;
    }

    static void onControlSendResult(Context c, String operation, String operationId,
                                    String peer, boolean success) {
        SponsorStore store = new SponsorStore(c);
        if ("REQ".equals(operation)) {
            SponsorStore.Entry e = store.find(SponsorStore.OUT, operationId, peer);
            if (e == null || !"sending".equals(e.state)) return;
            e.state = success ? SponsorStore.PENDING : "failed";
            store.put(e);
        } else if ("ACC".equals(operation)) {
            SponsorStore.Entry e = store.find(SponsorStore.IN, operationId, peer);
            if (e == null || !"accepting".equals(e.state)) return;
            e.state = success ? SponsorStore.ACTIVE : SponsorStore.PENDING;
            store.put(e);
        } else if ("MESSAGE_ACCEPT".equals(operation)) {
            SponsorStore.Entry request = store.find(SponsorStore.MESSAGE_IN, operationId, peer);
            if (request == null || !"sending".equals(request.state)) return;
            if (success) {
                if (request.autoAccepted) notifyAutoAccepted(c, request);
                startSponsorSms(c, request);
            } else {
                store.finishMessageSend(operationId, peer, false);
            }
        }
        c.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED).setPackage(c.getPackageName()));
    }

    static void onControlSendImmediateFailure(Context c, String operation, String operationId,
                                              String peer) {
        onControlSendResult(c, operation, operationId, peer, false);
    }

    static void startSponsorSms(Context c, SponsorStore.Entry request) {
        int sub = SimPreferenceKey.readSubscriptionId(
                c.getSharedPreferences("hashem_ui", Context.MODE_PRIVATE), request.recipient, -1);
        boolean started = SmsSending.sendSmsInBackground(c, new Db(c), request.recipient,
                request.body, "SPONSOR_MESSAGE_" + request.id, 15000, 16000, sub, false);
        if (!started) {
            new Db(c).removeSponsorSelfOutgoing(c, request.recipient, request.body, true);
            onSponsorSmsFinal(c, request.id, false);
        }
    }

    static void onSponsorSmsFinal(Context c, String requestId, boolean success) {
        SponsorStore store = new SponsorStore(c);
        SponsorStore.Entry request = store.find(SponsorStore.MESSAGE_IN, requestId, null);
        if (request == null || !store.finishMessageSend(requestId, request.peer, success)) return;
        request = store.find(SponsorStore.MESSAGE_IN, requestId, null);
        if (request == null) return;
        SponsorStore.Entry grant = store.find(SponsorStore.IN, request.grantId, request.peer);
        if (success) ensureIncomingMessage(c, store, request);
        int limit = grant == null ? -1 : grant.limit;
        long expiry = grant == null ? 0 : grant.expiry;
        int used = grant == null ? 0 : grant.used;
        sendControl(c, request.peer, SponsorProtocol.messageResult(request.id, request.secret,
                success, limit, expiry, used));
        c.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED).setPackage(c.getPackageName()));
    }

    private static synchronized void ensureIncomingMessage(Context c, SponsorStore store, SponsorStore.Entry request) {
        if (request.localMessageId > 0) return;
        Db db = new Db(c);
        long localId = db.addMessageAt(request.peer, request.body, "in", "received", System.currentTimeMillis());
        if (localId <= 0) return;
        db.saveIncomingToSystemProvider(c, localId);
        request.localMessageId = localId;
        store.put(request);
    }

    static boolean consumeOwnSponsorSms(Context c, String address, String body) {
        if (address == null || body == null) return false;
        SponsorStore store = new SponsorStore(c);
        for (SponsorStore.Entry request : store.all()) {
            if (!SponsorStore.MESSAGE_IN.equals(request.role)
                    || !SponsorGrant.samePhone(request.recipient, address)
                    || !request.body.equals(body)
                    || !("sending".equals(request.state) || "sent".equals(request.state)
                    || "failed".equals(request.state))) continue;
            if (!"failed".equals(request.state)) {
                ensureIncomingMessage(c, store, request);
            }
            return true;
        }
        return false;
    }

    private static void notifyAutoAccepted(Context c, SponsorStore.Entry request) {
        try {
            NotificationHelper.createChannel(c);
            Notification.Builder b = new Notification.Builder(c, NotificationHelper.CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_sms).setContentTitle("إرسال تلقائي على حسابك")
                    .setContentText("من: " + request.peer + " · " + request.body)
                    .setStyle(new Notification.BigTextStyle().bigText("من: " + request.peer
                            + "\\nالرسالة: " + request.body)).setAutoCancel(true);
            android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
            if (nm != null) nm.notify(7300 + (request.id.hashCode() & 0x7fff), b.build());
        } catch (Exception e) { Log.e(TAG, "Unable to notify automatic sponsor send", e); }
    }

    static void blockMessage(Context c, String requestId) {
        SponsorStore store = new SponsorStore(c);
        SponsorStore.Entry request = store.find(SponsorStore.MESSAGE_IN, requestId, null);
        if (request == null || !SponsorStore.PENDING.equals(request.state)) return;
        request.state = SponsorStore.REJECTED;
        store.put(request);
        store.blockPeer(request.peer);
        sendControl(c, request.peer, SponsorProtocol.messageDecision(
                request.id, request.secret, false, -1, 0, 0));
        c.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED).setPackage(c.getPackageName()));
    }

private static void notifyMessageRequest(Context c, SponsorStore.Entry request) {
        try {
            NotificationHelper.createChannel(c);
            Intent open = new Intent(c, SponsorActivity.class);
            PendingIntent content = PendingIntent.getActivity(c, request.id.hashCode(), open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Intent yes = new Intent(c, SponsorDecisionReceiver.class).setAction(SponsorDecisionReceiver.ACTION_APPROVE)
                    .putExtra("requestId", request.id);
            Intent no = new Intent(c, SponsorDecisionReceiver.class).setAction(SponsorDecisionReceiver.ACTION_REJECT)
                    .putExtra("requestId", request.id);
            PendingIntent approve = PendingIntent.getBroadcast(c, request.id.hashCode() ^ 0x41, yes,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            PendingIntent reject = PendingIntent.getBroadcast(c, request.id.hashCode() ^ 0x52, no,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Intent blocked = new Intent(c, SponsorDecisionReceiver.class).setAction(SponsorDecisionReceiver.ACTION_BLOCK)
                    .putExtra("requestId", request.id);
            PendingIntent blockPi = PendingIntent.getBroadcast(c, request.id.hashCode() ^ 0x63, blocked,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            String warning = ownLineWarning(request.recipient, request.ownLineMatched);
            String details = "من: " + request.peer + "\nإلى: " + request.recipient;
            if (warning != null) details += "\n" + warning;
            details += "\nالرسالة: " + request.body;
            Notification.Builder b = new Notification.Builder(c, NotificationHelper.CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_sms).setContentTitle("طلب إرسال على حسابك")
                    .setContentText(warning == null
                            ? request.peer + " ← " + request.recipient + " · " + request.body
                            : "تحقق من رقم المستلم قبل الموافقة: " + request.recipient)
                    .setStyle(new Notification.BigTextStyle().bigText(details))
                    .setContentIntent(content).setAutoCancel(true)
                    .addAction(new Notification.Action.Builder(R.drawable.ic_stat_sms, "موافقة", approve).build())
                    .addAction(new Notification.Action.Builder(R.drawable.ic_stat_sms, "رفض", reject).build())
                    .addAction(new Notification.Action.Builder(R.drawable.ic_stat_sms, "رفض وحظر", blockPi).build());
            android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
            if (nm != null) nm.notify(7100 + (request.id.hashCode() & 0x7fff), b.build());
        } catch (Exception e) { Log.e(TAG, "Unable to notify per-message sponsor request", e); }
    }

static void expirePending(Context c) {
        SponsorStore store = new SponsorStore(c);
        long now = System.currentTimeMillis();
        for (SponsorStore.Entry e : store.all()) {
            if (e.expiry <= 0 || now < e.expiry) continue;
            if (SponsorStore.MESSAGE_IN.equals(e.role) && SponsorStore.PENDING.equals(e.state)) {
                e.state = "expired";
                store.put(e);
                sendControl(c, e.peer, SponsorProtocol.messageExpired(e.id, e.secret));
            } else if (SponsorStore.MESSAGE_OUT.equals(e.role)) {
                if (SponsorStore.ACTIVE.equals(e.state)) {
                    e.state = "expired";
                    store.put(e);
                    if (e.localMessageId > 0)
                        new Db(c).status(e.localMessageId, "لم يصل تأكيد الإرسال من محمد");
                } else if (SponsorStore.PENDING.equals(e.state)) {
                    e.state = "expired";
                    store.put(e);
                    if (e.localMessageId > 0)
                        new Db(c).status(e.localMessageId, "انتهت مهلة موافقة الراعي");
                }
            }
        }
    }
    enum OwnLineStatus { MATCH, MISMATCH, UNKNOWN }

    static boolean shouldRejectOwnLineNumber(OwnLineStatus status) {
        return status == OwnLineStatus.MISMATCH;
    }

    static boolean shouldAutoAcceptOwnLineNumber(OwnLineStatus status) {
        return status == OwnLineStatus.MATCH;
    }

    /** A non-matching saved flag means UNKNOWN; MISMATCH requests are rejected before storage. */
    static String ownLineWarning(String recipient, boolean ownLineMatched) {
        if (ownLineMatched) return null;
        return "لم يمكن التحقق من أن الرقم المستلم هو رقمك: ستُرسل الرسالة من شريحتك وبرصيدك إلى: "
                + recipient + ". وافق فقط إذا كان هذا رقمك.";
    }

    @SuppressLint("HardwareIds")
    static OwnLineStatus isOwnLineNumber(Context c, String recipient) {
        if (!SponsorGrant.validRecipient(recipient)) return OwnLineStatus.MISMATCH;
        boolean canReadSms = c.checkSelfPermission(android.Manifest.permission.READ_SMS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
        boolean canReadPhone = c.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (!canReadSms && !canReadPhone) return OwnLineStatus.UNKNOWN;
        try {
            java.util.HashSet<String> ownNumbers = new java.util.HashSet<>();
            TelephonyManager manager = c.getSystemService(TelephonyManager.class);
            if (manager != null) {
                try {
                    String line = manager.getLine1Number();
                    if (SponsorGrant.validRecipient(line)) ownNumbers.add(line);
                } catch (RuntimeException e) {
                    Log.d(TAG, "Default line number unavailable; checking active SIM records", e);
                }
            }
            if (canReadPhone) {
                try {
                    android.telephony.SubscriptionManager subscriptions =
                            c.getSystemService(android.telephony.SubscriptionManager.class);
                    if (subscriptions != null) {
                        java.util.List<android.telephony.SubscriptionInfo> active =
                                subscriptions.getActiveSubscriptionInfoList();
                        if (active != null) for (android.telephony.SubscriptionInfo info : active) {
                            if (info == null) continue;
                            String number = info.getNumber();
                            if (SponsorGrant.validRecipient(number)) ownNumbers.add(number);
                            try {
                                if (manager != null) {
                                    String perSim = manager.createForSubscriptionId(info.getSubscriptionId())
                                            .getLine1Number();
                                    if (SponsorGrant.validRecipient(perSim)) ownNumbers.add(perSim);
                                }
                            } catch (RuntimeException e) {
                                Log.d(TAG, "SIM line number unavailable for subscription " + info.getSubscriptionId(), e);
                            }
                        }
                    }
                } catch (RuntimeException e) {
                    Log.d(TAG, "Active SIM numbers unavailable; retaining other verified numbers", e);
                }
            }
            if (ownNumbers.isEmpty()) return OwnLineStatus.UNKNOWN;
            for (String own : ownNumbers) if (SponsorGrant.samePhone(recipient, own)) return OwnLineStatus.MATCH;
            Log.w(TAG, "Sponsor recipient did not match any number exposed by this device's active SIMs");
            return OwnLineStatus.MISMATCH;
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to verify sponsor own-line recipient", e);
            return OwnLineStatus.UNKNOWN;
        }
    }

    static boolean requestOnAccount(Context c, String recipient, String rawBody, long localMessageId) {
        if (rawBody == null) return false;
        String command = rawBody.trim();
        if (!command.startsWith("*711") || (command.length() > 4
                && !Character.isWhitespace(command.charAt(4)) && command.charAt(4) != ':')) return false;
        String body = command.substring(4).trim();
        if (body.startsWith(":")) body = body.substring(1).trim();
        if (body.isEmpty() || !SponsorGrant.validRecipient(recipient)) {
            SmsSending.postToast(c, "اكتب *711 ثم نص الرسالة، وتأكد من رقم المستلم.", android.widget.Toast.LENGTH_LONG);
            return true;
        }
        SponsorStore store = new SponsorStore(c);
        long now = System.currentTimeMillis();
        SponsorStore.Entry grant = null;
        for (SponsorStore.Entry e : store.all()) {
            if (!SponsorStore.OUT.equals(e.role) || !SponsorGrant.samePhone(e.peer, recipient)) continue;
            if (e.isActive(now) && (grant == null || e.created > grant.created)) grant = e;
        }
        if (grant == null) {
            grant = new SponsorStore.Entry();
            grant.role = SponsorStore.OUT; grant.id = SponsorProtocol.newToken(8);
            grant.peer = recipient.trim(); grant.secret = SponsorProtocol.newToken(12);
            grant.state = SponsorStore.PENDING; grant.limit = 0; grant.created = now;
            grant.expiry = Long.MAX_VALUE;
        }
        String requestId = SponsorProtocol.newToken(8);
        String wire = SponsorProtocol.messageRequest(requestId, grant.id, grant.secret, recipient.trim(), body);
        store.put(grant);
        SponsorStore.Entry request = new SponsorStore.Entry();
        request.role = SponsorStore.MESSAGE_OUT; request.id = requestId;
        request.peer = grant.peer; request.grantId = grant.id; request.secret = grant.secret;
        request.recipient = recipient.trim(); request.body = body; request.state = SponsorStore.PENDING;
        request.created = now; request.expiry = now + SponsorProtocol.MAX_DURATION_MS;
        if (localMessageId > 0) request.localMessageId = localMessageId;
        else request.localMessageId = new Db(c).addMessage(recipient.trim(), body, "out", "بانتظار موافقة " + grant.peer);
        store.put(request);
        if (!sendControl(c, grant.peer, wire)) {
            request.state = "failed";
            store.put(request);
            if (request.localMessageId > 0)
                new Db(c).status(request.localMessageId, "فشل إرسال الطلب (قد يكون الرصيد غير كافٍ)");
            c.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED).setPackage(c.getPackageName()));
            return false;
        }
        SmsSending.postToast(c, "جارٍ إرسال طلب الموافقة إلى " + grant.peer + ". لن تُرسل الرسالة قبل الموافقة.", android.widget.Toast.LENGTH_LONG);
        c.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED).setPackage(c.getPackageName()));
        return true;
    }

        /** Sends a protocol message directly, without saving it as a conversation message. */

    static boolean sendControl(Context c, String to, String text) {
        String operation = "GENERIC";
        String operationId = "";
        SponsorProtocol.Msg parsed = SponsorProtocol.parse(text);
        if (parsed != null && parsed.args.length > 0) {
            operationId = parsed.args[0];
            if (SponsorProtocol.MESSAGE_REQUEST.equals(parsed.type)) operation = "MESSAGE_OUT";
            else if (SponsorProtocol.MESSAGE_ACCEPT.equals(parsed.type)) operation = "MESSAGE_ACCEPT";
            else if (SponsorProtocol.REQ.equals(parsed.type)) operation = "REQ";
            else if (SponsorProtocol.ACC.equals(parsed.type)) operation = "ACC";
        }
        try {
            SmsManager sm = SmsManager.getDefault();
            ArrayList<String> parts = sm.divideMessage(text);
            ArrayList<PendingIntent> sent = new ArrayList<>();
            int identity = (operation + "." + operationId + "." + to).hashCode();
            for (int i = 0; i < parts.size(); i++) {
                Intent callback = new Intent(c, SponsorControlSentReceiver.class)
                        .setAction(c.getPackageName() + ".SPONSOR_CONTROL_SENT."
                                + operation + "." + identity + "." + i)
                        .putExtra("operation", operation)
                        .putExtra("operationId", operationId)
                        .putExtra("requestId", operationId)
                        .putExtra("peer", to)
                        .putExtra("partCount", parts.size())
                        .putExtra("partIndex", i);
                sent.add(PendingIntent.getBroadcast(c, 72000 + Math.abs((identity + i) % 100000),
                        callback, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            }
            sm.sendMultipartTextMessage(to, null, parts, sent, null);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Unable to send sponsor control message", e);
            return false;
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

    static boolean sendRequest(Context c, String peer, int count) {
        SponsorStore.Entry e = new SponsorStore.Entry();
        e.role = SponsorStore.OUT; e.id = SponsorProtocol.newToken(6); e.peer = peer.trim();
        e.state = "sending"; e.limit = SponsorGrant.clampLimit(count); e.created = System.currentTimeMillis();
        new SponsorStore(c).put(e);
        boolean queued = sendControl(c, e.peer, SponsorProtocol.request(e.id, e.limit) + "\n" + c.getString(R.string.sponsor_request_text));
        if (!queued) onControlSendImmediateFailure(c, "REQ", e.id, e.peer);
        return queued;
    }

    static void accept(Context c, String id, int count) {
        SponsorStore store = new SponsorStore(c);
        SponsorStore.Entry e = store.find(SponsorStore.IN, id, null);
        if (e == null || !SponsorStore.PENDING.equals(e.state)) return;
        e.limit = SponsorGrant.clampLimit(count);
        e.expiry = System.currentTimeMillis() + SponsorProtocol.MAX_DURATION_MS;
        e.secret = SponsorProtocol.newToken(10); e.state = "accepting";
        store.put(e);
        boolean queued = sendControl(c, e.peer, SponsorProtocol.accept(e.id, e.limit, e.expiry, e.secret));
        if (!queued) onControlSendImmediateFailure(c, "ACC", e.id, e.peer);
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

}
