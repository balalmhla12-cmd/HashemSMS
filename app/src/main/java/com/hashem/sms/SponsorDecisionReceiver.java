package com.hashem.sms;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Handles explicit approve/reject actions for one sponsor SMS request. */
public final class SponsorDecisionReceiver extends BroadcastReceiver {
    static final String ACTION_APPROVE = "com.hashem.sms.SPONSOR_MESSAGE_APPROVE";
    static final String ACTION_REJECT = "com.hashem.sms.SPONSOR_MESSAGE_REJECT";
    static final String ACTION_BLOCK = "com.hashem.sms.SPONSOR_MESSAGE_BLOCK";
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String id = intent.getStringExtra("requestId");
        if (id == null || id.trim().isEmpty()) return;
        if (ACTION_APPROVE.equals(intent.getAction())) SponsorService.decideMessage(context, id, true, "once", 0);
        else if (ACTION_REJECT.equals(intent.getAction())) SponsorService.decideMessage(context, id, false, "once", 0);
        else if (ACTION_BLOCK.equals(intent.getAction())) SponsorService.blockMessage(context, id);
    }
}
