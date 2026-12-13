package com.hashem.sms;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public final class SentReceiver extends BroadcastReceiver {
    private static final String TAG = "HashemSMSSentReceiver";
    private static final String APPROVAL_TAG_PREFIX = "APPROVAL_711:";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        long id = intent.getLongExtra("messageId", intent.getLongExtra("id", -1L));
        int partCount = intent.getIntExtra("partCount", 1);
        int partIndex = intent.getIntExtra("partIndex", 0);
        if (id <= 0 || partCount < 1 || partIndex < 0 || partIndex >= partCount) return;

        final int resultCode = getResultCode();
        final String tag = intent.getStringExtra("tag");
        final String address = intent.getStringExtra(NotificationHelper.EXTRA_ADDRESS);
        final Context app = context.getApplicationContext();
        final PendingResult pending = goAsync();
        try {
            SmsSending.RECEIVER_EXECUTOR.execute(() -> {
                try {
                    process(app, id, partCount, partIndex, resultCode, tag, address);
                } catch (Exception e) {
                    Log.e(TAG, "Unable to process sent callback", e);
                } finally {
                    pending.finish();
                }
            });
        } catch (RuntimeException e) {
            Log.e(TAG, "Unable to queue sent callback", e);
            pending.finish();
        }
    }

    static void applyFinalResult(Context context, Db db, long id, boolean success) {
        db.status(id, success ? "تم الإرسال" : "لم يتم الإرسال");
        db.updateSystemProviderStatus(context, id, success);
    }

    void process(Context context, long messageId, int partCount, int partIndex,
                 int resultCode, String tag, String address) {
        boolean success = resultCode == Activity.RESULT_OK;
        SmsPartResultTracker.Result result = SmsPartResultTracker.record(
                context, "sent", messageId, partIndex, partCount, success);
        if (!result.accepted || !result.complete) return;

        Db db = new Db(context);
        boolean finalSuccess = !result.failed;
        if (result.failed) Log.e(TAG, "Multipart SMS send failed for message id=" + messageId);
        applyFinalResult(context, db, messageId, finalSuccess);
        db.updateBulkRecipientStatus(messageId,
                finalSuccess ? "تم الإرسال" : "لم يتم الإرسال");

        if (tag != null && tag.startsWith(APPROVAL_TAG_PREFIX)) {
            String requestId = tag.substring(APPROVAL_TAG_PREFIX.length());
            boolean updated = new Approval711Store(context).finishSending(requestId, finalSuccess);
            if (!updated) {
                Log.w(TAG, "No active *711 sending record matched callback for request " + requestId);
            } else {
                Approval711Service.notifyFinalSendResult(context, requestId, finalSuccess);
            }
        }

        context.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED)
                .setPackage(context.getPackageName()));
        if (tag != null && tag.startsWith("SPONSOR_MESSAGE_")) {
            db.removeSponsorSelfOutgoing(context, messageId);
            SponsorService.onSponsorSmsFinal(context, tag.substring("SPONSOR_MESSAGE_".length()), finalSuccess);
        }
        if (finalSuccess && address != null && !address.trim().isEmpty()
                && NotificationHelper.isConversationNotificationActive(context, address)) {
            NotificationHelper.showConversationNotification(context, address);
        }
    }
}
