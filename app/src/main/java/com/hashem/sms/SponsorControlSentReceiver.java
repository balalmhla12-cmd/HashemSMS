package com.hashem.sms;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/** Aggregates actual SmsManager sent callbacks and applies each control operation once. */
public final class SponsorControlSentReceiver extends BroadcastReceiver {
    private static final Object LOCK = new Object();
    private static final String PREFS = "hashem_sponsor_control_callbacks";

    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String operation = intent.getStringExtra("operation");
        String operationId = intent.getStringExtra("operationId");
        String peer = intent.getStringExtra("peer");
        // Compatibility with callbacks created before operation-aware correlation.
        if (operation == null || operation.isEmpty()) operation = "MESSAGE_OUT";
        if (operationId == null || operationId.isEmpty())
            operationId = intent.getStringExtra("requestId");
        if (operationId == null || operationId.trim().isEmpty()) return;

        int count = Math.max(1, intent.getIntExtra("partCount", 1));
        int index = intent.getIntExtra("partIndex", 0);
        if (index < 0 || index >= count) return;

        synchronized (LOCK) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String prefix = operation + "." + operationId + ".";
            if (prefs.getBoolean(prefix + "done", false)) return;
            int expected = prefs.getInt(prefix + "expected", count);
            if (expected != count) return;
            String partKey = prefix + "part." + index;
            if (prefs.contains(partKey)) return;

            boolean success = getResultCode() == Activity.RESULT_OK;
            int received = prefs.getInt(prefix + "received", 0) + 1;
            boolean failed = prefs.getBoolean(prefix + "failed", false) || !success;
            SharedPreferences.Editor progress = prefs.edit()
                    .putBoolean(partKey, success)
                    .putInt(prefix + "expected", count)
                    .putInt(prefix + "received", received)
                    .putBoolean(prefix + "failed", failed);
            if (received < count) {
                progress.apply();
                return;
            }

            progress.putBoolean(prefix + "done", true).apply();
            for (int i = 0; i < count; i++) prefs.edit().remove(prefix + "part." + i).apply();
            prefs.edit().remove(prefix + "received").remove(prefix + "failed")
                    .remove(prefix + "expected").apply();

            boolean allSucceeded = !failed;
            if ("MESSAGE_OUT".equals(operation)) {
                SponsorStore store = new SponsorStore(context);
                SponsorStore.Entry request = store.find(SponsorStore.MESSAGE_OUT, operationId, peer);
                if (request == null || !SponsorStore.PENDING.equals(request.state)) return;
                if (!allSucceeded) {
                    request.state = "failed";
                    store.put(request);
                    if (request.localMessageId > 0)
                        new Db(context).status(request.localMessageId,
                                "فشل إرسال الطلب (قد يكون الرصيد غير كافٍ)");
                } else if (request.localMessageId > 0) {
                    new Db(context).status(request.localMessageId,
                            "تم إرسال طلب الموافقة إلى " + request.peer);
                }
                context.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED)
                        .setPackage(context.getPackageName()));
                return;
            }

            SponsorService.onControlSendResult(context, operation, operationId, peer, allSucceeded);
        }
    }
}
