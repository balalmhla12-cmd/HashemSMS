package com.hashem.sms;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Locale;

final class ConversationContactActions {
    private final ConversationActivity activity;
    private final String address;
    private final String displayName;
    private Dialog dialog;
    private TextView simName;

    private ConversationContactActions(ConversationActivity activity, String address, String displayName) {
        this.activity = activity;
        this.address = address == null ? "" : address;
        this.displayName = displayName == null || displayName.trim().isEmpty() ? this.address : displayName.trim();
    }

    static void show(ConversationActivity activity, String address, String displayName) {
        new ConversationContactActions(activity, address, displayName).show();
    }

    private int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private int color(int id) {
        return UiResources.color(activity, id);
    }

    private GradientDrawable rounded(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radius));
        if (stroke != 0) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private TextView text(String value, float size, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color(R.color.on_surface));
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(activity);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return view;
    }

    private void show() {
        dialog = new Dialog(activity);
        LinearLayout panel = column();
        panel.setPadding(dp(18), dp(10), dp(18), dp(16));
        panel.setBackground(rounded(color(R.color.surface), color(R.color.outline), 22));

        View handle = new View(activity);
        handle.setBackground(rounded(color(R.color.outline), 0, 8));
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(42), dp(4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.bottomMargin = dp(14);
        panel.addView(handle, handleLp);

        buildContactHeader(panel);
        addDivider(panel, 12);
        buildQuickActions(panel);
        addDivider(panel, 12);
        buildSimRow(panel);
        addDivider(panel, 8);
        buildOptions(panel);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.addView(panel, new ScrollView.LayoutParams(-1, -2));
        dialog.setContentView(scroll);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setGravity(Gravity.BOTTOM);
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    Math.min((int) (activity.getResources().getDisplayMetrics().heightPixels * 0.88f), dp(720)));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.dimAmount = 0.38f;
            window.setAttributes(attributes);
        }
        dialog.show();
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    Math.min((int) (activity.getResources().getDisplayMetrics().heightPixels * 0.88f), dp(720)));
            window.setWindowAnimations(android.R.style.Animation_InputMethod);
        }
    }

    private void buildContactHeader(LinearLayout panel) {
        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout identity = column();
        TextView name = text(displayName, 19, true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        identity.addView(name);
        TextView number = text(address, 14, false);
        number.setTextColor(color(R.color.on_surface_variant));
        number.setTextDirection(View.TEXT_DIRECTION_LTR);
        number.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        identity.addView(number);
        header.addView(identity, new LinearLayout.LayoutParams(0, -2, 1));

        TextView copy = text("نسخ الرقم", 12, true);
        copy.setGravity(Gravity.CENTER);
        copy.setTextColor(color(R.color.primary));
        copy.setPadding(dp(12), dp(8), dp(12), dp(8));
        copy.setBackground(rounded(color(R.color.primary_container), color(R.color.outline), 18));
        copy.setOnClickListener(v -> {
            android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                    activity.getSystemService(Activity.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("phone", address));
                Toast.makeText(activity, "تم نسخ الرقم", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(-2, dp(38));
        copyLp.leftMargin = dp(8);
        header.addView(copy, copyLp);
        panel.addView(header);
    }

    private void buildQuickActions(LinearLayout panel) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        addQuickAction(row, android.R.drawable.ic_menu_call, "اتصال", this::call);
        addQuickAction(row, android.R.drawable.ic_menu_info_details, "معلومات جهة الاتصال", this::openContactInfo);
        addQuickAction(row, android.R.drawable.ic_menu_edit, "تعديل", this::editContact);
        addQuickAction(row, android.R.drawable.ic_menu_search, "بحث", this::openSearch);
        panel.addView(row, new LinearLayout.LayoutParams(-1, dp(82)));
    }

    private void addQuickAction(LinearLayout row, int icon, String label, Runnable action) {
        LinearLayout item = column();
        item.setGravity(Gravity.CENTER);
        item.setClickable(true);
        item.setFocusable(true);
        ImageView image = new ImageView(activity);
        image.setImageResource(icon);
        image.setColorFilter(color(R.color.primary));
        LinearLayout.LayoutParams imageLp = new LinearLayout.LayoutParams(dp(27), dp(27));
        imageLp.gravity = Gravity.CENTER;
        item.addView(image, imageLp);
        TextView caption = text(label, 10.5f, false);
        caption.setGravity(Gravity.CENTER);
        caption.setMaxLines(2);
        caption.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        item.addView(caption, new LinearLayout.LayoutParams(-1, dp(34)));
        item.setOnClickListener(v -> action.run());
        row.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
    }

    private void buildSimRow(LinearLayout panel) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setPadding(dp(4), dp(4), dp(4), dp(4));

        LinearLayout labels = column();
        labels.addView(text("الإرسال باستخدام", 14, true));
        simName = text(activity.currentConversationSimLabel(), 12, false);
        simName.setTextColor(color(R.color.on_surface_variant));
        labels.addView(simName);
        row.addView(labels, new LinearLayout.LayoutParams(0, dp(48), 1));

        View spacer = new View(activity);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));

        TextView switcher = text("⇄", 24, true);
        switcher.setTextColor(color(R.color.primary));
        switcher.setGravity(Gravity.CENTER);
        switcher.setContentDescription("تبديل شريحة الإرسال");
        switcher.setBackground(rounded(color(R.color.primary_container), color(R.color.outline), 18));
        row.addView(switcher, new LinearLayout.LayoutParams(dp(46), dp(42)));
        switcher.setOnClickListener(v -> {
            activity.switchConversationSimFromSheet();
            simName.setText(activity.currentConversationSimLabel());
        });
        panel.addView(row);
    }

    private void buildOptions(LinearLayout panel) {
        addOption(panel, android.R.drawable.ic_menu_gallery, "مظهر المحادثة", () ->
                Toast.makeText(activity, "سيتم بناء مظهر المحادثة لاحقًا", Toast.LENGTH_SHORT).show());
        addOption(panel, android.R.drawable.ic_lock_idle_alarm, "الإشعارات", this::openNotificationSettings);
        boolean locked = ConversationLockStore.isLocked(activity, address);
        addOption(panel, android.R.drawable.ic_lock_lock, locked ? "إلغاء قفل الدردشة" : "قفل الدردشة",
                () -> toggleLock(locked));
        addOption(panel, android.R.drawable.ic_menu_save, "أرشفة", this::archiveConversation);
        boolean blocked = activity.db.isConversationBlocked(address);
        addOption(panel, android.R.drawable.ic_delete, blocked ? "إلغاء حظر جهة الاتصال" : "حظر جهة الاتصال",
                () -> toggleBlock(blocked));
        addOption(panel, android.R.drawable.ic_menu_delete, "حذف", this::confirmDelete);
        addOption(panel, android.R.drawable.ic_menu_add, "إضافة إلى مجموعة", this::addToGroup);
        addOption(panel, android.R.drawable.ic_menu_share, "إرسال إلى", this::shareContact);
    }

    private void addOption(LinearLayout panel, int icon, String label, Runnable action) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setMinimumHeight(dp(48));
        row.setPadding(dp(4), 0, dp(4), 0);

        ImageView image = new ImageView(activity);
        image.setImageResource(icon);
        image.setColorFilter(color(R.color.on_surface_variant));
        LinearLayout.LayoutParams imageLp = new LinearLayout.LayoutParams(dp(23), dp(23));
        imageLp.leftMargin = dp(14);
        row.addView(image, imageLp);

        TextView title = text(label, 14, false);
        row.addView(title, new LinearLayout.LayoutParams(0, -1, 1));

        TextView arrow = text("‹", 25, false);
        arrow.setTextColor(color(R.color.on_surface_variant));
        arrow.setGravity(Gravity.CENTER);
        row.addView(arrow, new LinearLayout.LayoutParams(dp(24), -1));
        row.setBackgroundResource(android.R.drawable.list_selector_background);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> action.run());
        panel.addView(row, new LinearLayout.LayoutParams(-1, dp(49)));
    }

    private void addDivider(LinearLayout panel, int topMargin) {
        View divider = new View(activity);
        divider.setBackgroundColor(color(R.color.outline));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.topMargin = dp(topMargin);
        lp.bottomMargin = dp(6);
        panel.addView(divider, lp);
    }

    private Uri contactLookupUri() {
        if (activity.checkSelfPermission("android.permission.READ_CONTACTS") != android.content.pm.PackageManager.PERMISSION_GRANTED)
            return null;
        Cursor cursor = null;
        try {
            Uri lookup = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address));
            cursor = activity.getContentResolver().query(lookup,
                    new String[]{ContactsContract.PhoneLookup._ID, ContactsContract.PhoneLookup.LOOKUP_KEY},
                    null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                long id = cursor.getLong(0);
                String key = cursor.getString(1);
                if (key != null && !key.trim().isEmpty())
                    return ContactsContract.Contacts.getLookupUri(id, key);
            }
        } catch (RuntimeException error) {
            android.util.Log.w("HashemSMS", "Unable to resolve contact URI", error);
        } finally {
            if (cursor != null) cursor.close();
        }
        return null;
    }

    private void call() {
        try {
            activity.startActivity(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", address, null)));
        } catch (Exception error) {
            Toast.makeText(activity, "تعذّر فتح الاتصال", Toast.LENGTH_SHORT).show();
        }
    }

    private void openContactInfo() {
        Uri uri = contactLookupUri();
        if (uri == null) {
            Toast.makeText(activity, "لم يتم العثور على جهة الاتصال في الهاتف", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (Exception error) {
            Toast.makeText(activity, "تعذّر فتح معلومات جهة الاتصال", Toast.LENGTH_SHORT).show();
        }
    }

    private void editContact() {
        Uri uri = contactLookupUri();
        if (uri == null) {
            Toast.makeText(activity, "لم يتم العثور على جهة الاتصال في الهاتف", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_EDIT);
            intent.setDataAndType(uri, ContactsContract.Contacts.CONTENT_ITEM_TYPE);
            activity.startActivity(intent);
        } catch (Exception error) {
            Toast.makeText(activity, "تعذّر تعديل جهة الاتصال", Toast.LENGTH_SHORT).show();
        }
    }

    private void openSearch() {
        close();
        if (activity.search != null) {
            activity.search.setVisibility(View.VISIBLE);
            activity.search.requestFocus();
            activity.search.post(() -> {
                android.view.inputmethod.InputMethodManager keyboard = (android.view.inputmethod.InputMethodManager)
                        activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
                if (keyboard != null) keyboard.showSoftInput(activity.search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            });
        }
    }

    private void openNotificationSettings() {
        close();
        try {
            Intent intent;
            if (Build.VERSION.SDK_INT >= 26) {
                intent = new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName())
                        .putExtra(Settings.EXTRA_CHANNEL_ID, NotificationHelper.CHANNEL_ID);
            } else {
                intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", activity.getPackageName(), null));
            }
            activity.startActivity(intent);
        } catch (Exception error) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", activity.getPackageName(), null)));
            } catch (Exception ignored) {
                Toast.makeText(activity, "تعذّر فتح إعدادات الإشعارات", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void toggleLock(boolean locked) {
        close();
        if (locked) {
            ConversationLockStore.setLocked(activity, address, false);
            Toast.makeText(activity, "تم إلغاء قفل الدردشة", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ConversationLockStore.setLocked(activity, address, true)) {
            Toast.makeText(activity, "يجب إعداد قفل شاشة آمن للهاتف أولًا.", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(activity, "تم قفل الدردشة", Toast.LENGTH_SHORT).show();
        Intent home = new Intent(activity, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        activity.startActivity(home);
        activity.finish();
    }

    private void archiveConversation() {
        close();
        activity.db.setConversationFlag(address, "archived", true);
        Toast.makeText(activity, "تمت أرشفة المحادثة", Toast.LENGTH_SHORT).show();
        activity.finish();
    }

    private void toggleBlock(boolean blocked) {
        close();
        String title = blocked ? "إلغاء حظر جهة الاتصال؟" : "حظر جهة الاتصال؟";
        String message = blocked
                ? "ستعود المحادثة إلى قائمة المحادثات العادية."
                : "سيتم إخفاء المحادثة ومنع إشعاراتها. يمكنك إلغاء الحظر لاحقًا.";
        new AlertDialog.Builder(activity).setTitle(title).setMessage(message)
                .setPositiveButton(blocked ? "إلغاء الحظر" : "حظر", (d, w) -> {
                    activity.db.setConversationFlag(address, "blocked", !blocked);
                    if (!blocked) NotificationHelper.cancelConversationNotification(activity, address);
                    Toast.makeText(activity, blocked ? "تم إلغاء الحظر" : "تم حظر جهة الاتصال", Toast.LENGTH_SHORT).show();
                    activity.finish();
                }).setNegativeButton("إلغاء", null).show();
    }

    private void confirmDelete() {
        close();
        new AlertDialog.Builder(activity).setTitle("حذف المحادثة؟")
                .setMessage("سيتم نقل رسائل هذه المحادثة إلى سلة المحذوفات.")
                .setPositiveButton("حذف", (d, w) -> {
                    activity.db.deleteThread(address);
                    Toast.makeText(activity, "تم حذف المحادثة", Toast.LENGTH_SHORT).show();
                    activity.finish();
                }).setNegativeButton("إلغاء", null).show();
    }

    private void addToGroup() {
        close();
        ArrayList<Long> ids = new ArrayList<>();
        ArrayList<String> names = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = activity.db.listGroups();
            while (cursor != null && cursor.moveToNext()) {
                ids.add(cursor.getLong(0));
                names.add(cursor.getString(1));
            }
        } catch (RuntimeException error) {
            android.util.Log.e("HashemSMS", "Unable to load contact groups", error);
        } finally {
            if (cursor != null) cursor.close();
        }
        if (names.isEmpty()) {
            Toast.makeText(activity, "لا توجد مجموعات. أنشئ مجموعة أولًا.", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] choices = names.toArray(new String[0]);
        new AlertDialog.Builder(activity).setTitle("إضافة إلى مجموعة")
                .setItems(choices, (d, which) -> {
                    boolean saved = activity.db.addGroupMember(ids.get(which), address, displayName);
                    Toast.makeText(activity, saved ? "تمت إضافة جهة الاتصال إلى المجموعة" : "تعذّرت إضافة جهة الاتصال", Toast.LENGTH_SHORT).show();
                }).setNegativeButton("إلغاء", null).show();
    }

    private void shareContact() {
        close();
        Uri lookupUri = contactLookupUri();
        if (lookupUri == null) {
            String vcard = "BEGIN:VCARD\nVERSION:3.0\nFN:" + displayName + "\nTEL;TYPE=CELL:" + address + "\nEND:VCARD";
            Intent fallback = new Intent(Intent.ACTION_SEND);
            fallback.setType("text/x-vcard");
            fallback.putExtra(Intent.EXTRA_TEXT, vcard);
            try {
                activity.startActivity(Intent.createChooser(fallback, "إرسال جهة الاتصال"));
            } catch (Exception error) {
                Toast.makeText(activity, "تعذّر مشاركة جهة الاتصال", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        Cursor cursor = null;
        String lookupKey = null;
        try {
            cursor = activity.getContentResolver().query(lookupUri,
                    new String[]{ContactsContract.Contacts.LOOKUP_KEY}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) lookupKey = cursor.getString(0);
        } catch (RuntimeException error) {
            android.util.Log.w("HashemSMS", "Unable to read contact lookup key for sharing", error);
        } finally {
            if (cursor != null) cursor.close();
        }
        if (lookupKey == null || lookupKey.trim().isEmpty()) {
            Toast.makeText(activity, "تعذّر تجهيز بطاقة جهة الاتصال", Toast.LENGTH_SHORT).show();
            return;
        }
        Uri vcardUri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI, Uri.encode(lookupKey));
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/x-vcard");
        share.putExtra(Intent.EXTRA_STREAM, vcardUri);
        share.setClipData(ClipData.newUri(activity.getContentResolver(), "contact", vcardUri));
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(Intent.createChooser(share, "إرسال جهة الاتصال"));
        } catch (Exception error) {
            Toast.makeText(activity, "تعذّر مشاركة بطاقة جهة الاتصال", Toast.LENGTH_SHORT).show();
        }
    }

    private void close() {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }
}
