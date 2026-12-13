package com.hashem.sms;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/** Receives the actual SmsManager sent callback for sponsor protocol control SMS parts. */
public final class SponsorControlSentReceiver extends BroadcastReceiver {
    private static final Object LOCK = new Object();
    private static final String PREFS = "hashem_sponsor_control_callbacks";

    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String requestId = intent.getStringExtra("requestId");
        if (requestId == null || requestId.trim().isEmpty()) return;
        int count = Math.max(1, intent.getIntExtra("partCount", 1));
        int index = intent.getIntExtra("partIndex", 0);
        if (index < 0 || index >= count) return;
        synchronized (LOCK) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String prefix = requestId + ".";
            String partKey = prefix + index;
            if (prefs.contains(partKey)) return;
            boolean success = getResultCode() == Activity.RESULT_OK;
            int received = prefs.getInt(prefix + "count", 0) + 1;
            boolean failed = prefs.getBoolean(prefix + "failed", false) || !success;
            SharedPreferences.Editor progress = prefs.edit().putBoolean(partKey, success)
                    .putInt(prefix + "count", received).putBoolean(prefix + "failed", failed);
            if (received < count) { progress.apply(); return; }
            progress.apply();
            for (int i = 0; i < count; i++) prefs.edit().remove(prefix + i).apply();
            prefs.edit().remove(prefix + "count").remove(prefix + "failed").apply();
            SponsorStore store = new SponsorStore(context);
            SponsorStore.Entry request = store.find(SponsorStore.MESSAGE_OUT, requestId, null);
            if (request == null || !SponsorStore.PENDING.equals(request.state)) return;
            if (failed) {
                request.state = "failed";
                store.put(request);
                if (request.localMessageId > 0)
                    new Db(context).status(request.localMessageId, "فشل إرسال الطلب (قد يكون الرصيد غير كافٍ)");
            } else if (request.localMessageId > 0) {
                new Db(context).status(request.localMessageId, "تم إرسال طلب الموافقة إلى " + request.peer);
            }
            context.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED).setPackage(context.getPackageName()));
        }
    }
}
