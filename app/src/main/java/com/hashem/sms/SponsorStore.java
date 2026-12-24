package com.hashem.sms;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Persists sponsor/requester entries in SharedPreferences (no database schema change). */
final class SponsorStore {
    static final String IN = "in", OUT = "out", MESSAGE_IN = "message_in", MESSAGE_OUT = "message_out", BLOCKED = "blocked";
    static final String PENDING = "pending", ACTIVE = "active", REJECTED = "rejected", REVOKED = "revoked";
    private static final String PREFS = "hashem_sponsor", KEY = "entries";
    private static final int MAX_ENTRIES = 200;
    private static final Object LOCK = new Object();

    static final class Entry {
        String role, id, peer, state, secret = "", grantId = "", recipient = "", body = "";
        boolean ownLineMatched, autoAccepted, createdGrantForSend, hadGrantBeforeSend;
        String priorGrantState = "";
        int priorGrantLimit, priorGrantUsed;
        long priorGrantExpiry;
        int limit, used; long expiry, created, localMessageId;
        boolean isActive(long now) { return ACTIVE.equals(state) && now < expiry && (limit == 0 || used < limit); }
    }

    private final SharedPreferences prefs;
    SponsorStore(Context c) { prefs = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    ArrayList<Entry> all() {
        synchronized (LOCK) {
        ArrayList<Entry> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Entry e = new Entry();
                e.role = o.optString("role"); e.id = o.optString("id"); e.peer = o.optString("peer");
                e.state = o.optString("state"); e.secret = o.optString("secret");
                e.grantId = o.optString("grantId"); e.recipient = o.optString("recipient"); e.body = o.optString("body");
                e.limit = o.optInt("limit"); e.used = o.optInt("used");
                e.expiry = o.optLong("expiry"); e.created = o.optLong("created"); e.localMessageId = o.optLong("localMessageId");
                e.ownLineMatched = o.optBoolean("ownLineMatched", false);
                e.autoAccepted = o.optBoolean("autoAccepted", false);
                e.createdGrantForSend = o.optBoolean("createdGrantForSend", false);
                e.hadGrantBeforeSend = o.optBoolean("hadGrantBeforeSend", false);
                e.priorGrantState = o.optString("priorGrantState", "");
                e.priorGrantLimit = o.optInt("priorGrantLimit");
                e.priorGrantUsed = o.optInt("priorGrantUsed");
                e.priorGrantExpiry = o.optLong("priorGrantExpiry");
                out.add(e);
            }
        } catch (JSONException ignored) { }
        return out;
    
        }
    }

    private boolean isPrunable(Entry entry) {
        if (entry == null || BLOCKED.equals(entry.role)) return false;
        return "sent".equals(entry.state) || "failed".equals(entry.state)
                || "expired".equals(entry.state) || REJECTED.equals(entry.state)
                || REVOKED.equals(entry.state);
    }

    private void save(ArrayList<Entry> list) {
        synchronized (LOCK) {
            for (int i = 0; list.size() > MAX_ENTRIES && i < list.size();) {
                if (isPrunable(list.get(i))) list.remove(i);
                else i++;
            }
            if (list.size() > MAX_ENTRIES)
                android.util.Log.w("HashemSMS", "Sponsor store limit exceeded; preserving active grants and pending requests");
            JSONArray a = new JSONArray();
            try {
                for (Entry e : list) {
                    JSONObject o = new JSONObject();
                    o.put("role", e.role).put("id", e.id).put("peer", e.peer).put("state", e.state)
                            .put("secret", e.secret).put("grantId", e.grantId).put("recipient", e.recipient).put("body", e.body)
                            .put("limit", e.limit).put("used", e.used).put("expiry", e.expiry)
                            .put("created", e.created).put("localMessageId", e.localMessageId)
                            .put("ownLineMatched", e.ownLineMatched)
                            .put("autoAccepted", e.autoAccepted)
                            .put("createdGrantForSend", e.createdGrantForSend)
                            .put("hadGrantBeforeSend", e.hadGrantBeforeSend)
                            .put("priorGrantState", e.priorGrantState)
                            .put("priorGrantLimit", e.priorGrantLimit)
                            .put("priorGrantUsed", e.priorGrantUsed)
                            .put("priorGrantExpiry", e.priorGrantExpiry);
                    a.put(o);
                }
            } catch (JSONException ignored) { }
            prefs.edit().putString(KEY, a.toString()).apply();
        }
    }

    private Entry findInList(ArrayList<Entry> list, String role, String id, String peer) {
        for (Entry e : list) {
            if (role.equals(e.role) && id.equals(e.id)
                    && (peer == null || SponsorGrant.samePhone(e.peer, peer))) return e;
        }
        return null;
    }

    private void putInList(ArrayList<Entry> list, Entry entry) {
        for (int i = 0; i < list.size(); i++) {
            Entry current = list.get(i);
            if (entry.role.equals(current.role) && entry.id.equals(current.id)) {
                list.set(i, entry);
                return;
            }
        }
        list.add(entry);
    }

    Entry find(String role, String id, String peer) {
        synchronized (LOCK) {
            return findInList(all(), role, id, peer);
        }
    }

    void put(Entry entry) {
        synchronized (LOCK) {
            ArrayList<Entry> list = all();
            putInList(list, entry);
            save(list);
        }
    }

    void remove(String role, String id) {
        synchronized (LOCK) {
            ArrayList<Entry> list = all();
            for (int i = list.size() - 1; i >= 0; i--)
                if (list.get(i).role.equals(role) && list.get(i).id.equals(id)) list.remove(i);
            save(list);
        }
    }

    /** Number of requests received from this sender in the last 24 hours. */
    int incomingRequestsToday(String peer, long now) {
        synchronized (LOCK) {
        int n = 0;
        for (Entry e : all()) {
            if ((IN.equals(e.role) || MESSAGE_IN.equals(e.role))
                    && SponsorGrant.samePhone(e.peer, peer)
                    && now - e.created < SponsorProtocol.MAX_DURATION_MS) n++;
        }
        return n;
    
        }
    }

    boolean isBlocked(String peer) {
        synchronized (LOCK) {
        for (Entry e : all()) if (BLOCKED.equals(e.role) && SponsorGrant.samePhone(e.peer, peer)) return true;
        return false;
    
        }
    }

    void blockPeer(String peer) {
        synchronized (LOCK) {
        if (peer == null || peer.trim().isEmpty() || isBlocked(peer)) return;
        Entry e = new Entry(); e.role = BLOCKED; e.id = SponsorProtocol.newToken(8);
        e.peer = peer.trim(); e.state = REVOKED; e.created = System.currentTimeMillis(); put(e);
    
        }
    }

    /** Atomically reserves one request and, when applicable, one grant use. */
    boolean beginMessageSend(String requestId, String peer, String secret,
                                           String mode, int count, long now) {
        synchronized (LOCK) {
            ArrayList<Entry> list = all();
            Entry request = findInList(list, MESSAGE_IN, requestId, peer);
            if (request == null || !PENDING.equals(request.state)
                    || !request.secret.equals(secret) || now >= request.expiry) return false;
            Entry grant = findInList(list, IN, request.grantId, peer);
            if (grant != null && !grant.secret.equals(secret)) return false;
            request.hadGrantBeforeSend = grant != null;
            if (grant != null) {
                request.priorGrantState = grant.state;
                request.priorGrantLimit = grant.limit;
                request.priorGrantUsed = grant.used;
                request.priorGrantExpiry = grant.expiry;
            }
            if ("auto".equals(mode)) {
                if (!request.ownLineMatched || grant == null || !grant.isActive(now)) return false;
                grant.used++;
                putInList(list, grant);
            } else if ("always".equals(mode) || "count".equals(mode)) {
                if ("count".equals(mode) && !SponsorGrant.validMessageLimit(count)) return false;
                if (grant == null) {
                    grant = new Entry();
                    grant.role = IN; grant.id = request.grantId; grant.peer = request.peer;
                    grant.secret = secret; grant.created = now;
                    request.createdGrantForSend = true;
                }
                grant.state = ACTIVE;
                grant.limit = "always".equals(mode) ? 0 : count;
                grant.used = 1;
                grant.expiry = Long.MAX_VALUE;
                putInList(list, grant);
            } else if (!"once".equals(mode)) {
                return false;
            }
            request.state = "sending";
            putInList(list, request);
            save(list);
            return true;
        }
    }

    /** Completes a send once; a failed send restores the reserved grant use. */
    boolean finishMessageSend(String requestId, String peer, boolean success) {
        synchronized (LOCK) {
            ArrayList<Entry> list = all();
            Entry request = findInList(list, MESSAGE_IN, requestId, peer);
            if (request == null || !"sending".equals(request.state)) return false;
            if (!success) {
                Entry grant = findInList(list, IN, request.grantId, peer);
                if (request.createdGrantForSend) {
                    if (grant != null && grant.secret.equals(request.secret))
                        list.remove(grant);
                } else if (request.hadGrantBeforeSend && grant != null
                        && grant.secret.equals(request.secret)) {
                    grant.state = request.priorGrantState;
                    grant.limit = request.priorGrantLimit;
                    grant.used = request.priorGrantUsed;
                    grant.expiry = request.priorGrantExpiry;
                    putInList(list, grant);
                }
            }
            request.createdGrantForSend = false;
            request.hadGrantBeforeSend = false;
            request.priorGrantState = "";
            request.state = success ? "sent" : "failed";
            putInList(list, request);
            save(list);
            return true;
        }
    }

    int pendingIncomingCount() {
        synchronized (LOCK) {
        int n = 0;
        for (Entry e : all()) if (IN.equals(e.role) && PENDING.equals(e.state)) n++;
        return n;
    
        }
    }
}
