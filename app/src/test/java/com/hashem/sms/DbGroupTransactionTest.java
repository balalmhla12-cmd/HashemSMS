package com.hashem.sms;

import static org.junit.Assert.*;

import android.content.Context;
import android.database.Cursor;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class DbGroupTransactionTest {
    @Test
    public void invalidMemberRollsBackGroupNameAndPreviousMembers() {
        Context context = RuntimeEnvironment.getApplication();
        context.deleteDatabase("hashem.db");
        Db db = new Db(context);
        long groupId = db.createGroup("المجموعة الأصلية");
        assertTrue(groupId > 0);
        assertTrue(db.addGroupMember(groupId, "+967771234567", "عضو قديم"));

        ArrayList<String[]> invalidMembers = new ArrayList<>();
        invalidMembers.add(new String[]{"عضو جديد", "+967770000000"});
        invalidMembers.add(new String[]{"رقم غير صالح", ""});

        assertEquals(-1, db.saveGroupWithMembers(groupId, "اسم جديد", invalidMembers));

        try (Cursor groups = db.listGroups()) {
            assertTrue(groups.moveToFirst());
            assertEquals("المجموعة الأصلية", groups.getString(groups.getColumnIndexOrThrow("name")));
        }
        try (Cursor members = db.groupMembers(groupId)) {
            assertTrue(members.moveToFirst());
            assertEquals("+967771234567", members.getString(members.getColumnIndexOrThrow("address")));
            assertFalse(members.moveToNext());
        }
        db.close();
    }

    @Test
    public void newGroupAndAllMembersAreSavedTogether() {
        Context context = RuntimeEnvironment.getApplication();
        context.deleteDatabase("hashem.db");
        Db db = new Db(context);
        ArrayList<String[]> members = new ArrayList<>();
        members.add(new String[]{"أحمد", "+967771234567"});
        members.add(new String[]{"محمد", "+967770000000"});

        long groupId = db.saveGroupWithMembers(-1, "مجموعة جديدة", members);
        assertTrue(groupId > 0);
        try (Cursor groups = db.listGroups()) {
            assertTrue(groups.moveToFirst());
            assertEquals("مجموعة جديدة", groups.getString(groups.getColumnIndexOrThrow("name")));
        }
        try (Cursor saved = db.groupMembers(groupId)) {
            assertEquals(2, saved.getCount());
        }
        db.close();
    }
}
