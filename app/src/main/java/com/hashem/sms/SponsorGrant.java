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

    /** Compare complete canonical numbers; never accept an arbitrary matching suffix. */
    static boolean samePhone(String a, String b) {
        String x = normalizedDigits(a);
        String y = normalizedDigits(b);
        return x.length() >= 7 && x.equals(y);
    }

    private static String normalizedDigits(String value) {
        String result = digits(value);
        if (result.startsWith("00")) result = result.substring(2);
        // Saudi national format 05xxxxxxxx is equivalent to international 9665xxxxxxxx.
        if (result.matches("05[0-9]{8}")) result = "966" + result.substring(1);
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
