package com.hashem.sms;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** Pure recipient identity and de-duplication helpers shared by the bulk flow. */
final class BulkRecipientIdentity {
    private BulkRecipientIdentity() { }

    static String key(String number) {
        return SponsorGrant.identityKey(number);
    }

    static boolean same(String first, String second) {
        String firstKey = key(first);
        String secondKey = key(second);
        return (!firstKey.isEmpty() && firstKey.equals(secondKey))
                || SponsorGrant.samePhone(first, second);
    }

    static boolean addContact(ArrayList<String[]> target, Set<String> seen,
                              String name, String number) {
        if (number == null || number.trim().isEmpty()) return false;
        String clean = number.trim();
        String identity = key(clean);
        if (identity.isEmpty()) return false;
        for (String[] existing : target) {
            if (existing != null && existing.length > 1 && same(existing[1], clean)) return false;
        }
        if (!seen.add(identity)) return false;
        target.add(new String[]{name == null ? "" : name.trim(), clean});
        return true;
    }

    static boolean put(Map<String, String[]> selected, String[] person) {
        if (selected == null || person == null || person.length < 2
                || person[1] == null || person[1].trim().isEmpty()) return false;
        String identity = key(person[1]);
        if (identity.isEmpty()) return false;
        for (String[] existing : selected.values()) {
            if (existing != null && existing.length > 1 && same(existing[1], person[1])) return false;
        }
        selected.put(identity, person);
        return true;
    }

    static int addLines(Map<String, String[]> selected, String raw) {
        if (selected == null || raw == null || raw.trim().isEmpty()) return 0;
        int added = 0;
        boolean firstLine = true;
        for (String line : raw.split("\\r?\\n")) {
            String[] part = line.trim().split(",", 2);
            String number = part[0].trim();
            if (firstLine && (number.toLowerCase(java.util.Locale.ROOT).contains("phone")
                    || number.toLowerCase(java.util.Locale.ROOT).contains("number")
                    || number.contains("رقم"))) {
                firstLine = false;
                continue;
            }
            firstLine = false;
            number = number.replaceAll("[\\s()\\-]", "");
            if (!number.matches("\\+?[0-9]{5,20}")) continue;
            String name = part.length > 1 ? part[1].trim() : "";
            if (put(selected, new String[]{name, number})) added++;
        }
        return added;
    }

    static boolean contains(Map<String, String[]> selected, String number) {
        if (selected == null || number == null || number.trim().isEmpty()) return false;
        for (String[] existing : selected.values()) {
            if (existing != null && existing.length > 1 && same(existing[1], number)) return true;
        }
        return false;
    }

    static void remove(Map<String, String[]> selected, String number) {
        if (selected == null || number == null || number.trim().isEmpty()) return;
        Iterator<Map.Entry<String, String[]>> iterator = selected.entrySet().iterator();
        while (iterator.hasNext()) {
            String[] existing = iterator.next().getValue();
            if (existing != null && existing.length > 1 && same(existing[1], number)) iterator.remove();
        }
    }
}
