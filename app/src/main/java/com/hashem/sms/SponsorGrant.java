package com.hashem.sms;

/** One authorization given by a sponsor to a requester. Pure Java policy. */
final class SponsorGrant {
    static final int OK = 0, EXPIRED = 1, EXHAUSTED = 2, BAD_SECRET = 3, BAD_SENDER = 4,
            REVOKED = 5, BAD_RECIPIENT = 6, EMPTY = 7;

    final String id, peer, secret;
    final int limit; final long expiry;
    int used; boolean revoked;

    SponsorGrant(String id, String peer, String secret, int limit, long expiry, int used, boolean revoked) {
        this.id = id; this.peer = peer; this.secret = secret;
        this.limit = limit; this.expiry = expiry; this.used = used; this.revoked = revoked;
    }

    int remaining() { return limit == 0 ? Integer.MAX_VALUE : Math.max(0, limit - used); }

    static int clampLimit(int requested) { return Math.max(1, Math.min(SponsorProtocol.MAX_MESSAGES, requested)); }

    static boolean validMessageLimit(int requested) {
        return requested >= 1 && requested <= SponsorProtocol.MAX_MESSAGES;
    }

    static boolean samePhone(String a, String b) {
        String x = digits(a), y = digits(b);
        if (x.isEmpty() || y.isEmpty()) return false;
        int n = Math.min(9, Math.min(x.length(), y.length()));
        return n >= 7 && x.substring(x.length() - n).equals(y.substring(y.length() - n));
    }

    static String digits(String s) { return s == null ? "" : s.replaceAll("[^0-9]", ""); }

    static boolean validRecipient(String r) {
        String d = digits(r);
        return r != null && r.trim().matches("\\+?[0-9 ()-]{5,20}") && d.length() >= 5 && d.length() <= 15;
    }

    /** Checks whether a relay request may be executed. */
    int check(String sender, String givenSecret, String recipient, String body, long now) {
        if (revoked) return REVOKED;
        if (!samePhone(sender, peer)) return BAD_SENDER;
        if (secret == null || !secret.equals(givenSecret)) return BAD_SECRET;
        if (now >= expiry) return EXPIRED;
        if (limit > 0 && used >= limit) return EXHAUSTED;
        if (!validRecipient(recipient)) return BAD_RECIPIENT;
        if (body == null || body.trim().isEmpty()) return EMPTY;
        return OK;
    }
}
