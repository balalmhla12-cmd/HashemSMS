package com.hashem.sms;

import static org.junit.Assert.*;

import android.content.Context;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public final class Approval711StoreTest {
    private Context context;
    private Approval711Store store;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.deleteDatabase("sms_control.db");
        context.getSharedPreferences("hashem_711", Context.MODE_PRIVATE).edit().clear().commit();
        store = new Approval711Store(context);
    }

    @After public void tearDown() {
        if (store != null) store.close();
    }

    private Approval711Store.Entry entry(String id, String state, long created) {
        Approval711Store.Entry e = new Approval711Store.Entry();
        e.role = Approval711Store.OUT;
        e.id = id;
        e.token = "ABCDEFGH2345";
        e.peer = "+15551230002";
        e.body = "رسالة اختبار";
        e.state = state;
        e.created = created;
        return e;
    }

    @Test public void storesRequestsInSeparateDatabaseAndRejectsDuplicateIds() {
        Approval711Store.Entry e = entry("AB12CD34", Approval711Store.PENDING,
                System.currentTimeMillis());
        assertTrue(store.insertIfAbsent(e));
        assertFalse(store.insertIfAbsent(e));
        Approval711Store.Entry loaded = store.find(Approval711Store.OUT, e.id, e.peer);
        assertNotNull(loaded);
        assertEquals(e.body, loaded.body);
        assertEquals(e.state, loaded.state);
        assertTrue(context.getDatabasePath("sms_control.db").isFile());
    }

    @Test public void stateTransitionCanOnlyBeClaimedOnce() {
        Approval711Store.Entry e = entry("AB12CD35", Approval711Store.PENDING,
                System.currentTimeMillis());
        assertTrue(store.insertIfAbsent(e));
        assertTrue(store.transitionState(Approval711Store.OUT, e.id,
                Approval711Store.PENDING, Approval711Store.SENDING));
        assertFalse(store.transitionState(Approval711Store.OUT, e.id,
                Approval711Store.PENDING, Approval711Store.SENDING));
        assertTrue(store.finishSending(e.id, true));
        assertFalse(store.finishSending(e.id, false));
        assertEquals(Approval711Store.SENT,
                store.find(Approval711Store.OUT, e.id, null).state);
    }

    @Test public void oldRecordsAreDeletedAutomaticallyAfterThirtyDays() {
        long old = System.currentTimeMillis() - Approval711Store.RETENTION_MS - 1000L;
        Approval711Store.Entry e = entry("AB12CD36", Approval711Store.SENT, old);
        store.put(e);
        assertNull(store.find(Approval711Store.OUT, e.id, null));
    }

    @Test public void migratesExistingSharedPreferencesWithoutLosingRecentRecords() {
        store.close();
        context.deleteDatabase("sms_control.db");
        context.getSharedPreferences("hashem_711", Context.MODE_PRIVATE).edit()
                .putString("items", "[{\"role\":\"out\",\"id\":\"AB12CD37\","
                        + "\"token\":\"ABCDEFGH2345\",\"peer\":\"+15551230002\","
                        + "\"body\":\"رسالة قديمة\",\"state\":\"pending\","
                        + "\"created\":" + System.currentTimeMillis() + "}]")
                .commit();
        store = new Approval711Store(context);
        Approval711Store.Entry migrated = store.find(Approval711Store.OUT, "AB12CD37", null);
        assertNotNull(migrated);
        assertEquals("رسالة قديمة", migrated.body);
        assertFalse(context.getSharedPreferences("hashem_711", Context.MODE_PRIVATE)
                .contains("items"));
    }
}
