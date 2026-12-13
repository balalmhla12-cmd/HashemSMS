package com.hashem.sms;

/** Shared sponsor authorization limits and phone validation helpers. */
final class SponsorGrant {
    private SponsorGrant() { }

    static int clampLimit(int requested) {
        return Math.max(1, Math.min(SponsorProtocol.MAX_MESSAGES, requested));
    }

    static boolean validMessageLimit(int requested) {
        return requested >= 1 && requested <= SponsorProtocol.MAX_MESSAGES;
    }

    /** Compare complete canonical Yemeni mobile numbers only. */
    static boolean samePhone(String a, String b) {
        String x = normalizedDigits(a);
        String y = normalizedDigits(b);
        return validIdentity(a, x) && validIdentity(b, y) && x.equals(y);
    }

    /** Stable full-number key for contact identity; never performs suffix matching. */
    static String identityKey(String value) {
        return normalizedDigits(value);
    }

    private static boolean validIdentity(String original, String normalized) {
        if (normalized.matches("9677[0-9]{8}")) return true;
        String raw = digits(original);
        boolean explicitInternational = (original != null && original.trim().startsWith("+"))
                || raw.startsWith("00") || raw.startsWith("967");
        return explicitInternational && normalized.length() >= 10 && normalized.length() <= 15;
    }

    private static String normalizedDigits(String value) {
        String result = digits(value);
        if (result.startsWith("00")) result = result.substring(2);
        if (result.matches("7[0-9]{8}")) result = "967" + result;
        else if (result.matches("07[0-9]{8}")) result = "967" + result.substring(1);
        return result;
    }

    static String digits(String value) {
        return value == null ? "" : value.replaceAll("[^0-9]", "");
    }

    static boolean validRecipient(String recipient) {
        String d = digits(recipient);
        return recipient != null && recipient.trim().matches("\\+?[0-9 ()-]{5,20}")
                && d.length() >= 5 && d.length() <= 15;
    }
}
