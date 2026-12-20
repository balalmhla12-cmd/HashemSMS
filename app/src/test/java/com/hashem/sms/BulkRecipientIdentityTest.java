package com.hashem.sms;

import org.junit.Test;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import static org.junit.Assert.*;

public class BulkRecipientIdentityTest {
    @Test public void selectionUsesFullCanonicalYemeniIdentity() {
        LinkedHashMap<String, String[]> selected = new LinkedHashMap<>();
        assertTrue(BulkRecipientIdentity.put(selected, new String[]{"أحمد", "771234567"}));
        assertFalse(BulkRecipientIdentity.put(selected, new String[]{"أحمد", "0771234567"}));
        assertFalse(BulkRecipientIdentity.put(selected, new String[]{"أحمد", "+967 771234567"}));
        assertEquals(1, selected.size());
        assertTrue(BulkRecipientIdentity.contains(selected, "00967 771 234 567"));
        assertFalse(BulkRecipientIdentity.contains(selected, "771234568"));
    }

    @Test public void removesTheSelectedCanonicalNumberWithoutSuffixMatching() {
        LinkedHashMap<String, String[]> selected = new LinkedHashMap<>();
        BulkRecipientIdentity.put(selected, new String[]{"أحمد", "771234567"});
        BulkRecipientIdentity.remove(selected, "+967771234567");
        assertTrue(selected.isEmpty());

        BulkRecipientIdentity.put(selected, new String[]{"شخص", "+967771234567"});
        assertFalse(BulkRecipientIdentity.contains(selected, "1234567"));
    }

    @Test public void contactListDeduplicatesFormattedYemeniForms() {
        ArrayList<String[]> contacts = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        assertTrue(BulkRecipientIdentity.addContact(contacts, seen, "أحمد", "0771234567"));
        assertFalse(BulkRecipientIdentity.addContact(contacts, seen, "أحمد", "+967 771-234-567"));
        assertTrue(BulkRecipientIdentity.addContact(contacts, seen, "سارة", "0771234568"));
        assertEquals(2, contacts.size());
    }

    @Test public void identicalNonYemeniDigitsDeduplicateButSuffixesDoNot() {
        LinkedHashMap<String, String[]> selected = new LinkedHashMap<>();
        assertTrue(BulkRecipientIdentity.put(selected, new String[]{"Contact", "+12025550123"}));
        assertFalse(BulkRecipientIdentity.put(selected, new String[]{"Contact", "0012025550123"}));
        assertFalse(BulkRecipientIdentity.contains(selected, "2025550123"));
        assertEquals(1, selected.size());
    }
    @Test public void importedAndManualLinesUseCanonicalIdentityAndDeduplicate() {
        LinkedHashMap<String, String[]> selected = new LinkedHashMap<>();
        String entries = "Phone, Name\\n0771234567, أحمد\\n+967 771-234-567, أحمد مكرر\\n771234568, سارة\\n";
        assertEquals(2, BulkRecipientIdentity.addLines(selected, entries));
        assertEquals(2, selected.size());
        assertTrue(BulkRecipientIdentity.contains(selected, "00967 771 234 567"));
        assertTrue(BulkRecipientIdentity.contains(selected, "0771234568"));
        assertEquals(0, BulkRecipientIdentity.addLines(selected, "0771234567, أحمد\\n"));
    }

}
