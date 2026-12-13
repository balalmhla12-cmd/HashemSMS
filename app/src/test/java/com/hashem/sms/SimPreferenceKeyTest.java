package com.hashem.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import android.content.Context;
import android.content.SharedPreferences;
import android.telephony.PhoneNumberUtils;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SimPreferenceKeyTest {
    @Test
    public void equivalentPhoneNumberFormattingUsesSamePreferenceKey() {
        assertEquals(
                SimPreferenceKey.forAddress("+1 (415) 555-0123"),
                SimPreferenceKey.forAddress("+1-415-555-0123"));
    }

    @Test
    public void YemeniLocalAndInternationalFormsUseSamePreferenceKey() {
        String local = SimPreferenceKey.forAddress("0771234567");
        assertEquals(local, SimPreferenceKey.forAddress("771234567"));
        assertEquals(local, SimPreferenceKey.forAddress("+967771234567"));
        assertEquals(local, SimPreferenceKey.forAddress("00967771234567"));
        assertEquals(local, SimPreferenceKey.forAddress("967771234567"));
    }

    @Test
    public void readsLegacyYemeniSimPreferenceWithoutDeletingIt() {
        Context context = org.robolectric.RuntimeEnvironment.getApplication();
        SharedPreferences preferences = context.getSharedPreferences("hashem_ui", Context.MODE_PRIVATE);
        preferences.edit().clear().commit();
        String address = "0771234567";
        String oldKey = "preferred_sms_subscription_" + PhoneNumberUtils.normalizeNumber(address);
        preferences.edit().putInt(oldKey, 3).commit();

        assertEquals(3, SimPreferenceKey.readSubscriptionId(preferences, address, -1));
        assertTrue(preferences.contains(oldKey));
        assertEquals(3, preferences.getInt(oldKey, -1));
    }

    @Test
    public void canonicalSimPreferenceTakesPriorityOverLegacyValue() {
        Context context = org.robolectric.RuntimeEnvironment.getApplication();
        SharedPreferences preferences = context.getSharedPreferences("hashem_ui", Context.MODE_PRIVATE);
        preferences.edit().clear().commit();
        String address = "0771234567";
        preferences.edit()
                .putInt(SimPreferenceKey.legacyForAddress(address), 2)
                .putInt(SimPreferenceKey.forAddress(address), 5)
                .commit();

        assertEquals(5, SimPreferenceKey.readSubscriptionId(preferences, address, -1));
        assertTrue(preferences.contains(SimPreferenceKey.legacyForAddress(address)));
    }

    @Test
    public void nullAndEmptyAddressDoNotThrow() {
        assertEquals(
                SimPreferenceKey.forAddress(null),
                SimPreferenceKey.forAddress(""));
    }
}
