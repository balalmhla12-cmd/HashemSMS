package com.hashem.sms;

import java.security.SecureRandom;

/** SMS wire format for "message on my account". Pure Java, no Android dependencies. */
final class SponsorProtocol {
    static final String REQ = "HSMSREQ", ACC = "HSMSACC", REJ = "HSMSREJ",
            SEND = "HSMSSEND", RES = "HSMSRES", REV = "HSMSREV",
            MESSAGE_REQUEST = "HSMSMREQ", MESSAGE_ACCEPT = "HSMSMOK",
            MESSAGE_REJECT = "HSMSMNO", MESSAGE_RESULT = "HSMSMRS", MESSAGE_EXPIRED = "HSMSMEX";
    static final int MAX_MESSAGES = 100;
    static final long MAX_DURATION_MS = 24L * 60 * 60 * 1000;
    static final int MAX_REQUESTS_PER_DAY = 5;
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    static final class Msg {
        final String type; final String[] args;
        Msg(String type, String[] args) { this.type = type; this.args = args; }
    }

    private SponsorProtocol() { }

    static String newToken(int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length; i++) sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    static String request(String id, int count) { return REQ + ":" + id + ":" + count; }
    static String accept(String id, int count, long expiry, String secret) {
        return ACC + ":" + id + ":" + count + ":" + expiry + ":" + secret;
    }
    static String reject(String id) { return REJ + ":" + id; }
    static String send(String id, String secret, String recipient, String body) {
        return SEND + ":" + id + ":" + secret + ":" + recipient + ":" + body;
    }
    static String result(String id, boolean ok, int used) { return RES + ":" + id + ":" + (ok ? "1" : "0") + ":" + used; }
    static String revoke(String id) { return REV + ":" + id; }

    /** One SMS awaiting the sponsor's explicit decision; body is the final field. */
    static String messageRequest(String requestId, String grantId, String secret, String recipient, String body) {
        return MESSAGE_REQUEST + ":" + requestId + ":" + grantId + ":" + secret + ":" + recipient + ":" + body;
    }
    static String messageDecision(String requestId, String secret, boolean accepted,
                                  int limit, long expiry, int used) {
        return (accepted ? MESSAGE_ACCEPT : MESSAGE_REJECT) + ":" + requestId + ":"
                + secret + ":" + limit + ":" + expiry + ":" + used;
    }
    static String messageExpired(String requestId, String secret) {
        return MESSAGE_EXPIRED + ":" + requestId + ":" + secret;
    }
    static String messageResult(String requestId, String secret, boolean sent,
                                int limit, long expiry, int used) {
        return MESSAGE_RESULT + ":" + requestId + ":" + secret + ":" + (sent ? "1" : "0")
                + ":" + limit + ":" + expiry + ":" + used;
    }

    /** Parses the first line of a message; returns null if it is not a protocol message. */
    static Msg parse(String body) {
        if (body == null) return null;
        String text = body.trim();
        int nl = text.indexOf('\n');
        String head = nl >= 0 && !text.startsWith(SEND) && !text.startsWith(MESSAGE_REQUEST) ? text.substring(0, nl).trim() : text;
        int colon = head.indexOf(':');
        if (colon <= 0) return null;
        String type = head.substring(0, colon);
        int fields;
        switch (type) {
            case REQ: fields = 2; break;
            case ACC: fields = 4; break;
            case REJ: case REV: fields = 1; break;
            case SEND: fields = 4; break;
            case RES: fields = 3; break;
            case MESSAGE_REQUEST: fields = 5; break;
            case MESSAGE_ACCEPT: case MESSAGE_REJECT: fields = 5; break;
            case MESSAGE_EXPIRED: fields = 2; break;
            case MESSAGE_RESULT: fields = 6; break;
            default: return null;
        }
        String[] parts = head.substring(colon + 1).split(":", fields);
        if (parts.length != fields) return null;
        for (int i = 0; i < parts.length; i++) {
            if (i < fields - 1 || (!SEND.equals(type) && !MESSAGE_REQUEST.equals(type))) parts[i] = parts[i].trim();
            if (parts[i].isEmpty()) return null;
        }
        if (!parts[0].matches("[A-Z0-9]{4,12}")) return null;
        if (MESSAGE_REQUEST.equals(type)) {
            if (!parts[1].matches("[A-Z0-9]{4,12}") || !parts[2].matches("[A-Z0-9]{8,32}")
                    || !SponsorGrant.validRecipient(parts[3]) || parts[4].trim().isEmpty()) return null;
        }
        if (MESSAGE_ACCEPT.equals(type) || MESSAGE_REJECT.equals(type)) {
            if (!parts[1].matches("[A-Z0-9]{8,32}")) return null;
            try { Integer.parseInt(parts[2]); Long.parseLong(parts[3]); Integer.parseInt(parts[4]); }
            catch (NumberFormatException ex) { return null; }
        }
        if (MESSAGE_EXPIRED.equals(type) && !parts[1].matches("[A-Z0-9]{8,32}")) return null;
        if (MESSAGE_RESULT.equals(type)) {
            if (!parts[1].matches("[A-Z0-9]{8,32}") || (!"0".equals(parts[2]) && !"1".equals(parts[2]))) return null;
            try { Integer.parseInt(parts[3]); Long.parseLong(parts[4]); Integer.parseInt(parts[5]); }
            catch (NumberFormatException ex) { return null; }
        }
        return new Msg(type, parts);
    }

    static boolean isProtocol(String body) { return parse(body) != null; }
}
