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

    /** Compare complete normalized numbers; never accept a matching suffix as identity. */
    static boolean samePhone(String a, String b) {
        String x = normalizedDigits(a);
        String y = normalizedDigits(b);
        return x.length() >= 7 && x.equals(y);
    }

    private static String normalizedDigits(String value) {
        String result = digits(value);
        return result.startsWith("00") ? result.substring(2) : result;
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
