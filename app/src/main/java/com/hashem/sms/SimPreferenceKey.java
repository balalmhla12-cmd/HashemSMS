package com.hashem.sms;

import android.content.SharedPreferences;
import android.telephony.PhoneNumberUtils;

/** Stable per-recipient preference key for the selected SMS subscription. */
final class SimPreferenceKey {
    private static final String PREFIX = "preferred_sms_subscription_";

    private SimPreferenceKey() {}

    static String forAddress(String address) {
        return PREFIX + SponsorGrant.identityKey(address == null ? "" : address.trim());
    }

    /** Exact key format used before Yemeni identity normalization was centralized. */
    static String legacyForAddress(String address) {
        String raw = address == null ? "" : address.trim();
        String normalized = PhoneNumberUtils.normalizeNumber(raw);
        if (normalized == null || normalized.isEmpty()) normalized = raw.replaceAll("[^0-9]", "");
        return PREFIX + normalized;
    }

    /** Prefer the canonical key, then read the legacy key without migrating or deleting it. */
    static int readSubscriptionId(SharedPreferences preferences, String address, int fallback) {
        if (preferences == null) return fallback;
        String currentKey = forAddress(address);
        if (preferences.contains(currentKey)) return preferences.getInt(currentKey, fallback);
        return preferences.getInt(legacyForAddress(address), fallback);
    }
}
