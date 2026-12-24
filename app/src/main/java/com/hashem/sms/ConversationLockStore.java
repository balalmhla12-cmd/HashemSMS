package com.hashem.sms;

import android.content.Context;
import android.util.Base64;
import java.nio.charset.StandardCharsets;

final class ConversationLockStore {
    private static final String PREFS = "conversation_privacy";
    private static final String PREFIX = "locked_";

    private ConversationLockStore() {}

    private static String key(String address) {
        return PREFIX + Base64.encodeToString(
                address.getBytes(StandardCharsets.UTF_8),
                Base64.NO_WRAP | Base64.URL_SAFE);
    }

    static boolean isLocked(Context context, String address) {
        if (context == null || address == null || address.trim().isEmpty()) return false;
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(key(address), false);
    }

    static boolean setLocked(Context context, String address, boolean locked) {
        if (context == null || address == null || address.trim().isEmpty()) return false;
        if (locked) {
            android.app.KeyguardManager keyguard = (android.app.KeyguardManager)
                    context.getSystemService(Context.KEYGUARD_SERVICE);
            if (keyguard == null || !keyguard.isDeviceSecure()) return false;
        }
        android.content.SharedPreferences.Editor editor = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        if (locked) editor.putBoolean(key(address), true);
        else editor.remove(key(address));
        editor.apply();
        ConversationListCache.invalidateAll();
        if (locked) NotificationHelper.cancelConversationNotification(context, address);
        return true;
    }
}
