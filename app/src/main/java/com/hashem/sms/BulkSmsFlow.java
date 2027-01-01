package com.hashem.sms;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Set;

/** Recipient selection and review screens for the existing bulk SMS flow. */
final class BulkSmsFlow {
    final MainActivity activity;
    final LinkedHashMap<String, String[]> selected = new LinkedHashMap<>();
    final ArrayList<String[]> contacts = new ArrayList<>();
    final ArrayList<String[]> visibleContacts = new ArrayList<>();
    int step = 0;
    boolean loaded = false;
    boolean dragging = false;
    boolean selectionMode = false;
    boolean dragSelectValue = true;
    boolean contactsExpanded = false;
    TextView pickerCardTitle;
    LinearLayout pickerListHeading;
    int lastDragPosition = RecyclerView.NO_POSITION;
    float dragStartY;
    String queryText = "";
    String groupName = "";
    String campaignName = "";
    long savedGroupId = -1;

    LinearLayout flowRoot, selectedPreview, reviewRows;
    FrameLayout selectedPanel;
    AccessibleRecyclerView recycler;
    ContactAdapter adapter;
    EditText query, groupNameField, campaignNameField;
    LinearLayout footer;
    TextView contactState, selectedCountLabel;

    BulkSmsFlow(MainActivity activity) { this.activity = activity; }

    void begin() {
        step = 1;
        selectionMode = false;
        contactsExpanded = true;
        dragging = false;
        dragSelectValue = true;
        lastDragPosition = RecyclerView.NO_POSITION;
        selected.clear();
        queryText = "";
        groupName = activity.bulkDraftGroup == null ? "" : activity.bulkDraftGroup;
        campaignName = activity.bulkDraftName == null ? "" : activity.bulkDraftName;
        savedGroupId = -1;
        seedFromNumbers(activity.pendingBulkNumbers);
        activity.pendingBulkNumbers = "";
        render();
        loadContacts();
    }

    void seedFromNumbers(String raw) {
        BulkRecipientIdentity.addLines(selected, raw);
    }

    void loadContacts() {
        if (activity.checkSelfPermission("android.permission.READ_CONTACTS")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            showContactsPermissionState();
            return;
        }
        final long requestStartedAt = android.os.SystemClock.uptimeMillis();
        new Thread(() -> {
            ArrayList<String[]> result = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            android.database.Cursor cursor = null;
            Exception failure = null;
            try {
                cursor = activity.getContentResolver().query(
                        android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                                android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER},
                        null, null,
                        android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC");
                if (cursor != null) while (cursor.moveToNext())
                    addContact(result, seen, cursor.getString(0), cursor.getString(1));
            } catch (Exception error) {
                failure = error;
                android.util.Log.e("HashemSMS", "Unable to load bulk contacts", error);
            } finally { if (cursor != null) try { cursor.close(); } catch (Exception ignored) {} }
            final Exception loadFailure = failure;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                contacts.clear(); contacts.addAll(result); loaded = true;
                if (step == 1 && flowRoot != null && flowRoot.getVisibility() == View.VISIBLE) {
                    applyFilter(queryText);
                    if (contactState != null) {
                        boolean empty = contacts.isEmpty();
                        contactState.setVisibility(contactsExpanded && empty ? View.VISIBLE : View.GONE);
                        contactState.setText(loadFailure != null
                                ? "تعذّر تحميل جهات الاتصال. اضغط هنا للمحاولة مجددًا."
                                : empty ? "لا توجد جهات اتصال بأرقام هاتف" : "");
                        contactState.setOnClickListener(v -> loadContacts());
                    }
                }
                if (loadFailure != null)
                    Toast.makeText(activity, "تعذّر تحميل جهات الاتصال؛ حاول تحديث القائمة أو تحقق من الإذن.", Toast.LENGTH_LONG).show();
                android.util.Log.d("HashemSMS", "Bulk contacts loaded in "
                        + (android.os.SystemClock.uptimeMillis() - requestStartedAt) + " ms; count=" + result.size());
            });
        }, "hashem-bulk-contacts").start();
    }

    void showContactsPermissionState() {
        if (contactState == null) return;
        contactState.setText("يلزم إذن جهات الاتصال لعرض الأسماء والأرقام. يمكنك منح الإذن ثم متابعة اختيار المستلمين.");
        contactState.setVisibility(contactsExpanded ? View.VISIBLE : View.GONE);
        contactState.setClickable(true);
        contactState.setOnClickListener(v -> requestBulkContactsPermission());
    }

    void requestBulkContactsPermission() {
        final String permission = "android.permission.READ_CONTACTS";
        if (activity.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            loadContacts();
            return;
        }
        android.content.SharedPreferences prefs = activity.getSharedPreferences("runtime_permissions", android.content.Context.MODE_PRIVATE);
        boolean asked = prefs.getBoolean("bulk_contacts_permission_requested", false);
        if (asked && !activity.shouldShowRequestPermissionRationale(permission)) {
            new AlertDialog.Builder(activity)
                    .setTitle("إذن جهات الاتصال")
                    .setMessage("لم يعد طلب الإذن يظهر. افتح إعدادات التطبيق وفعّل إذن جهات الاتصال لعرض أسماء المستلمين.")
                    .setNegativeButton("ليس الآن", null)
                    .setPositiveButton("فتح الإعدادات", (dialog, which) -> {
                        android.content.Intent intent = new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.parse("package:" + activity.getPackageName()));
                        activity.startActivity(intent);
                    }).show();
            return;
        }
        new AlertDialog.Builder(activity)
                .setTitle("السماح بجهات الاتصال")
                .setMessage("يحتاج اختيار المستلمين إلى قراءة أسماء وأرقام جهات الاتصال لعرض الأسماء الصحيحة. لن نعدّل جهات الاتصال.")
                .setNegativeButton("ليس الآن", null)
                .setPositiveButton("منح الإذن", (dialog, which) -> {
                    prefs.edit().putBoolean("bulk_contacts_permission_requested", true).apply();
                    activity.requestPermissions(new String[]{permission}, 82);
                }).show();
    }

    void addContact(ArrayList<String[]> target, Set<String> seen, String name, String number) {
        BulkRecipientIdentity.addContact(target, seen, name, number);
    }

    String key(String number) { return SponsorGrant.identityKey(number); }

    boolean sameNumber(String first, String second) {
        return SponsorGrant.samePhone(first, second)
                || (!key(first).isEmpty() && key(first).equals(key(second)));
    }

    void render() {
        if (step == 0) { restoreShell(); return; }
        hideShell();
        if (flowRoot == null) {
            flowRoot = new LinearLayout(activity);
            flowRoot.setOrientation(LinearLayout.VERTICAL);
            flowRoot.setBackgroundColor(UiResources.color(activity, R.color.surface));
            activity.contentHost.addView(flowRoot, new FrameLayout.LayoutParams(-1, -1));
        }
        flowRoot.setVisibility(View.VISIBLE);
        flowRoot.removeAllViews();
        if (step == 1) { flowRoot.addView(buildHeader(), new LinearLayout.LayoutParams(-1, UiResources.dp(activity, 76))); buildPicker(); }
        else { flowRoot.addView(buildHeader(), new LinearLayout.LayoutParams(-1, UiResources.dp(activity, 76))); buildReview(); }
        buildFooter();
    }

    void hideShell() {
        activity.headerBand.setVisibility(View.GONE);
        activity.filtersScroll.setVisibility(View.GONE);
        activity.otherScroll.setVisibility(View.GONE);
        activity.threadsRecycler.setVisibility(View.GONE);
        activity.emptyThreadsView.setVisibility(View.GONE);
        activity.contactsScreen.setVisibility(View.GONE);
        activity.composeButton.setVisibility(View.GONE);
        activity.bottomNavigation.setVisibility(View.GONE);
    }

    void restoreShell() {
        if (flowRoot != null) flowRoot.setVisibility(View.GONE);
        if (footer != null && footer.getParent() == activity.root) activity.root.removeView(footer);
        activity.headerBand.setVisibility(View.VISIBLE);
        activity.filtersScroll.setVisibility(View.VISIBLE);
        activity.bottomNavigation.setVisibility(View.VISIBLE);
        activity.composeButton.setVisibility(View.VISIBLE);
        activity.otherScroll.setVisibility(View.VISIBLE);
    }

    void buildBackButton() {
        FrameLayout bar = new FrameLayout(activity);
        TextView back = new TextView(activity); back.setText("→"); back.setTextSize(28);
        back.setTextColor(UiResources.color(activity, R.color.on_surface)); back.setGravity(Gravity.CENTER);
        back.setContentDescription("رجوع"); back.setClickable(true); back.setFocusable(true);
        back.setOnClickListener(v -> { step = 0; render(); activity.render(); });
        bar.addView(back, new FrameLayout.LayoutParams(UiResources.dp(activity, 48), -1, Gravity.END | Gravity.CENTER_VERTICAL));
        flowRoot.addView(bar, new LinearLayout.LayoutParams(-1, UiResources.dp(activity, 42)));
    }

    View buildHeader() {
        FrameLayout header = new FrameLayout(activity);
        header.setBackground(activity.rounded(UiResources.color(activity, R.color.bulk_header), 0, UiResources.dp(activity, 18)));
        TextView back = new TextView(activity);
        back.setText("→");
        back.setTextSize(25);
        back.setTextColor(UiResources.color(activity, R.color.on_surface));
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("رجوع");
        back.setClickable(true);
        back.setFocusable(true);
        back.setOnClickListener(v -> {
            if (step == 2) {
                if (groupNameField != null) {
                    groupName = groupNameField.getText().toString().trim();
                    activity.bulkDraftGroup = groupName;
                    activity.saveBulkDraft();
                }
                if (campaignNameField != null) {
                    campaignName = campaignNameField.getText().toString().trim();
                    activity.bulkDraftName = campaignName;
                    activity.saveBulkDraft();
                }
                step = 1;
                render();
            } else {
                step = 0;
                activity.bulkUiStep = 0;
                render();
                activity.render();
            }
        });
        FrameLayout.LayoutParams backLp = new FrameLayout.LayoutParams(
                UiResources.dp(activity, 48), -1, Gravity.END | Gravity.CENTER_VERTICAL);
        header.addView(back, backLp);
        TextView title = label(step == 1 ? "اختيار المستلمين" : "مراجعة المستلمين", 17, true);
        title.setTextColor(UiResources.color(activity, R.color.on_surface));
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        FrameLayout.LayoutParams titleLp = new FrameLayout.LayoutParams(
                -1, -1, Gravity.CENTER);
        titleLp.leftMargin = UiResources.dp(activity, 48);
        titleLp.rightMargin = UiResources.dp(activity, 48);
        header.addView(title, titleLp);
        return header;
    }

    void buildPicker() {
        query = new EditText(activity); query.setSingleLine(true); query.setTextSize(15); query.setText(queryText);
        query.setHint("ابحث بالاسم أو رقم الهاتف"); query.setTextColor(UiResources.color(activity, R.color.on_surface));
        query.setHintTextColor(UiResources.color(activity, R.color.on_surface_variant));
        query.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        query.setPadding(UiResources.dp(activity, 16), 0, UiResources.dp(activity, 16), 0);
        query.setBackground(activity.rounded(UiResources.color(activity, R.color.card_surface), UiResources.color(activity, R.color.search_border), UiResources.dp(activity, 18)));
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(-1, UiResources.dp(activity, 50));
        searchLp.setMargins(UiResources.dp(activity, 16), 0, UiResources.dp(activity, 16), UiResources.dp(activity, 6));
        flowRoot.addView(query, searchLp);
        query.setVisibility(View.VISIBLE);

        selectedPanel = new FrameLayout(activity); selectedPanel.setBackground(activity.rounded(UiResources.color(activity, R.color.card_surface), UiResources.color(activity, R.color.card_stroke), UiResources.dp(activity, 20)));
        LinearLayout selectedContent = new LinearLayout(activity); selectedContent.setOrientation(LinearLayout.VERTICAL); selectedContent.setPadding(UiResources.dp(activity, 12), UiResources.dp(activity, 8), UiResources.dp(activity, 12), UiResources.dp(activity, 6));
        LinearLayout summary = new LinearLayout(activity); summary.setGravity(Gravity.CENTER_VERTICAL); summary.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        pickerCardTitle = label("اضغط هنا لاختيار المستلمين", 15, true); summary.addView(pickerCardTitle, new LinearLayout.LayoutParams(0, -2, 1));
        selectedCountLabel = label(selected.size() + " محددة", 13, true); selectedCountLabel.setTextColor(UiResources.color(activity, R.color.primary_variant));
        summary.addView(selectedCountLabel); selectedContent.addView(summary);
        HorizontalScrollView chipScroll = new HorizontalScrollView(activity); chipScroll.setHorizontalScrollBarEnabled(false); chipScroll.setFillViewport(false);
        selectedPreview = new LinearLayout(activity); selectedPreview.setOrientation(LinearLayout.HORIZONTAL); selectedPreview.setGravity(Gravity.CENTER_VERTICAL); selectedPreview.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); chipScroll.addView(selectedPreview);
        selectedContent.addView(chipScroll, new LinearLayout.LayoutParams(-1, UiResources.dp(activity, 58)));
        selectedPanel.addView(selectedContent, new FrameLayout.LayoutParams(-1, -1));
        selectedPanel.setClickable(true);
        selectedPanel.setFocusable(true);
        selectedPanel.setOnClickListener(v -> toggleContactsPicker());
        LinearLayout.LayoutParams selectedLp = new LinearLayout.LayoutParams(-1, UiResources.dp(activity, 84));
        selectedLp.setMargins(UiResources.dp(activity, 16), 0, UiResources.dp(activity, 16), UiResources.dp(activity, 6)); flowRoot.addView(selectedPanel, selectedLp);
        updateSelectedPreview();

        LinearLayout listHeading = new LinearLayout(activity); pickerListHeading = listHeading; listHeading.setGravity(Gravity.CENTER_VERTICAL); listHeading.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView allButton = label("□  تحديد الكل", 14, true); allButton.setTextColor(UiResources.color(activity, R.color.primary_variant)); allButton.setPadding(UiResources.dp(activity, 8), 0, UiResources.dp(activity, 8), 0);
        allButton.setOnClickListener(v -> toggleAllVisible());
        TextView contactsTitle = label("جهات الاتصال", 14, true); listHeading.addView(contactsTitle, new LinearLayout.LayoutParams(0, UiResources.dp(activity, 34), 1)); listHeading.addView(allButton);
        LinearLayout.LayoutParams headingLp = new LinearLayout.LayoutParams(-1, UiResources.dp(activity, 34)); headingLp.setMargins(UiResources.dp(activity, 18), 0, UiResources.dp(activity, 18), 0); flowRoot.addView(listHeading, headingLp);
        listHeading.setVisibility(View.VISIBLE);

        recycler = new AccessibleRecyclerView(activity); recycler.setLayoutManager(new LinearLayoutManager(activity));
        adapter = new ContactAdapter(); recycler.setAdapter(adapter); recycler.setBackground(activity.rounded(UiResources.color(activity, R.color.card_surface), UiResources.color(activity, R.color.card_stroke), UiResources.dp(activity, 20)));
        recycler.setClipToPadding(false); recycler.setPadding(UiResources.dp(activity, 8), UiResources.dp(activity, 4), UiResources.dp(activity, 8), UiResources.dp(activity, 4));
        recycler.addItemDecoration(new RecyclerView.ItemDecoration() {
            private final android.graphics.Paint dividerPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            {
                dividerPaint.setColor(UiResources.color(activity, R.color.card_stroke));
                dividerPaint.setStrokeWidth(Math.max(1, UiResources.dp(activity, 1)));
            }
            @Override public void onDraw(android.graphics.Canvas canvas, RecyclerView parent, RecyclerView.State state) {
                int left = UiResources.dp(activity, 18);
                int right = parent.getWidth() - UiResources.dp(activity, 18);
                for (int i = 0; i < parent.getChildCount(); i++) {
                    View child = parent.getChildAt(i);
                    if (parent.getChildAdapterPosition(child) < state.getItemCount() - 1) {
                        float y = child.getBottom();
                        canvas.drawLine(left, y, right, y, dividerPaint);
                    }
                }
            }
        });
        LinearLayout.LayoutParams recyclerLp = new LinearLayout.LayoutParams(-1, 0, 1); recyclerLp.setMargins(UiResources.dp(activity, 16), 0, UiResources.dp(activity, 16), UiResources.dp(activity, 8)); flowRoot.addView(recycler, recyclerLp);
        recycler.setVisibility(View.VISIBLE);
        applyFilter("");
        query.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            public void onTextChanged(CharSequence s, int st, int before, int count) { queryText = s.toString(); applyFilter(queryText); }
            public void afterTextChanged(android.text.Editable e) {}
        });
        recycler.setOnTouchListener((view, event) -> {
            boolean wasDragging = dragging;
            boolean handled = handleDrag(event);
            if (event.getAction() == MotionEvent.ACTION_UP && !wasDragging) view.performClick();
            return handled;
        });
        contactState = label(contacts.isEmpty() ? "جار تحميل جهات الاتصال..." : "", 14, false);
        contactState.setGravity(Gravity.CENTER);
        if (!contacts.isEmpty()) contactState.setVisibility(View.GONE);
        flowRoot.addView(contactState, new LinearLayout.LayoutParams(-1, UiResources.dp(activity, 64)));
        contactState.setVisibility(View.GONE);
    }

    void toggleContactsPicker() {
        // Keep the recipient picker expanded to match the reference layout.
        contactsExpanded = true;
        if (pickerCardTitle != null) pickerCardTitle.setText("جهات الاتصال المحددة");
        if (query != null) query.setVisibility(View.VISIBLE);
        if (pickerListHeading != null) pickerListHeading.setVisibility(View.VISIBLE);
        if (recycler != null) recycler.setVisibility(visibleContacts.isEmpty() ? View.GONE : View.VISIBLE);
        if (contactState != null) {
            boolean needsPermission = activity.checkSelfPermission("android.permission.READ_CONTACTS")
                    != android.content.pm.PackageManager.PERMISSION_GRANTED;
            contactState.setVisibility(needsPermission || visibleContacts.isEmpty() ? View.VISIBLE : View.GONE);
        }
        if (activity.checkSelfPermission("android.permission.READ_CONTACTS")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) requestBulkContactsPermission();
    }

    void showManualEntryDialog() {
        EditText entries = new EditText(activity);
        entries.setHint("رقم الهاتف, الاسم — رقم في كل سطر");
        entries.setMinLines(5);
        entries.setGravity(Gravity.TOP | Gravity.END);
        entries.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        int padding = UiResources.dp(activity, 12);
        entries.setPadding(padding, padding, padding, padding);
        new AlertDialog.Builder(activity)
                .setTitle("إدخال الأرقام يدويًا")
                .setView(entries)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("إضافة المحددين", (dialog, which) -> {
                    int added = addImportedLines(entries.getText().toString());
                    Toast.makeText(activity, added > 0 ? "تمت إضافة " + added + " أرقام دون تكرار" : "لم تتم إضافة أرقام صالحة أو أن الأرقام موجودة مسبقًا", Toast.LENGTH_LONG).show();
                }).show();
    }

    boolean handleDrag(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            dragging = false; dragStartY = event.getY(); lastDragPosition = RecyclerView.NO_POSITION;
            View child = recycler.findChildViewUnder(event.getX(), event.getY());
            if (child != null) { lastDragPosition = recycler.getChildAdapterPosition(child); if(lastDragPosition>=0) dragSelectValue = !isSelected(visibleContacts.get(lastDragPosition)); }
        } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
            if (Math.abs(event.getY() - dragStartY) > ViewConfiguration.get(activity).getScaledTouchSlop()) {
                dragging = true;
                if (!selectionMode) { selectionMode = true; if(lastDragPosition>=0) applySelectionAt(lastDragPosition, dragSelectValue); }
            }
            if (dragging) {
                View child = recycler.findChildViewUnder(event.getX(), event.getY());
                if (child != null) { int pos = recycler.getChildAdapterPosition(child); if (pos != RecyclerView.NO_POSITION && pos != lastDragPosition) { lastDragPosition = pos; applySelectionAt(pos, dragSelectValue); } }
            }
        } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
            dragging = false; selectionMode = false; lastDragPosition = RecyclerView.NO_POSITION;
        }
        return false;
    }

    void applyFilter(String value) {
        if (adapter == null) return;
        String q = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        ArrayList<String[]> previous = new ArrayList<>(visibleContacts);
        visibleContacts.clear();
        for (String[] item : contacts) if (q.isEmpty() || item[0].toLowerCase(Locale.ROOT).contains(q) || item[1].toLowerCase(Locale.ROOT).contains(q)) visibleContacts.add(item);
        androidx.recyclerview.widget.DiffUtil.DiffResult diff = androidx.recyclerview.widget.DiffUtil.calculateDiff(new androidx.recyclerview.widget.DiffUtil.Callback() {
            @Override public int getOldListSize() { return previous.size(); }
            @Override public int getNewListSize() { return visibleContacts.size(); }
            @Override public boolean areItemsTheSame(int oldPosition, int newPosition) {
                return sameNumber(previous.get(oldPosition)[1], visibleContacts.get(newPosition)[1]);
            }
            @Override public boolean areContentsTheSame(int oldPosition, int newPosition) {
                return java.util.Arrays.equals(previous.get(oldPosition), visibleContacts.get(newPosition));
            }
        });
        diff.dispatchUpdatesTo(adapter);
        if (recycler != null) recycler.setVisibility(visibleContacts.isEmpty() ? View.GONE : View.VISIBLE);
        if (contactState != null) {
            boolean noMatches = visibleContacts.isEmpty();
            contactState.setText(contacts.isEmpty() ? "لا توجد جهات اتصال بأرقام هاتف" : "لا توجد جهات اتصال مطابقة");
            contactState.setVisibility(contactsExpanded && noMatches ? View.VISIBLE : View.GONE);
        }
    }

    boolean isSelected(String[] contact) {
        for (String[] person : selected.values()) {
            if (person != null && person.length > 1 && sameNumber(person[1], contact[1])) return true;
        }
        return false;
    }
    void applySelectionAt(int position, boolean checked) {
        if (position < 0 || position >= visibleContacts.size()) return;
        String[] item = visibleContacts.get(position);
        if (checked) BulkRecipientIdentity.put(selected, item);
        else BulkRecipientIdentity.remove(selected, item[1]);
        if (adapter != null) adapter.notifyItemChanged(position);
        updateSelectedPreview(); updateFooter();
    }
    void toggleAllVisible() {
        boolean allSelected = !visibleContacts.isEmpty();
        for (String[] item : visibleContacts) if (!isSelected(item)) { allSelected = false; break; }
        for (String[] item : visibleContacts) {
            if (allSelected) BulkRecipientIdentity.remove(selected, item[1]);
            else BulkRecipientIdentity.put(selected, item);
        }
        if (adapter != null && !visibleContacts.isEmpty()) adapter.notifyItemRangeChanged(0, visibleContacts.size());
        updateSelectedPreview(); updateFooter();
    }

    void updateSelectedPreview() {
        if (selectedCountLabel != null) selectedCountLabel.setText(activity.getString(R.string.pick_selected_bar, selected.size()));
        if (selectedPreview == null) return;
        selectedPreview.removeAllViews();
        for (String[] person : selected.values()) {
            FrameLayout item = new FrameLayout(activity);
            LinearLayout body = new LinearLayout(activity); body.setOrientation(LinearLayout.VERTICAL); body.setGravity(Gravity.CENTER);
            FrameLayout portrait = new FrameLayout(activity);
            portrait.setBackground(activity.rounded(UiResources.color(activity, R.color.avatar_container), 0, UiResources.dp(activity, 28)));
            ImageView personIcon = new ImageView(activity);
            personIcon.setImageResource(R.drawable.ic_contact_person);
            personIcon.setColorFilter(UiResources.color(activity, R.color.primary_variant));
            int iconPadding = UiResources.dp(activity, 10);
            personIcon.setPadding(iconPadding, iconPadding, iconPadding, iconPadding);
            portrait.addView(personIcon, new FrameLayout.LayoutParams(UiResources.dp(activity, 48), UiResources.dp(activity, 48)));
            body.addView(portrait, new LinearLayout.LayoutParams(UiResources.dp(activity, 48), UiResources.dp(activity, 48)));
            TextView name = label(person[0] == null || person[0].isEmpty() ? person[1] : person[0], 11, true);
            name.setSingleLine(); name.setEllipsize(TextUtils.TruncateAt.END); name.setGravity(Gravity.CENTER);
            body.addView(name, new LinearLayout.LayoutParams(UiResources.dp(activity, 68), UiResources.dp(activity, 22)));
            item.addView(body, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            TextView remove = label("×", 16, true); remove.setTextColor(0xFFFFFFFF); remove.setGravity(Gravity.CENTER);
            remove.setBackground(activity.rounded(0xFFE53945, 0, UiResources.dp(activity, 12)));
            item.addView(remove, new FrameLayout.LayoutParams(UiResources.dp(activity, 22), UiResources.dp(activity, 22), Gravity.TOP | Gravity.END));
            item.setOnClickListener(v -> { BulkRecipientIdentity.remove(selected, person[1]); if (adapter != null && !visibleContacts.isEmpty()) adapter.notifyItemRangeChanged(0, visibleContacts.size()); updateSelectedPreview(); updateFooter(); });
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(UiResources.dp(activity, 76), UiResources.dp(activity, 70));
            chipLp.setMargins(UiResources.dp(activity, 3), 0, UiResources.dp(activity, 3), 0);
            selectedPreview.addView(item, chipLp);
        }
        if (selectedPreview.getParent() instanceof View) {
            View scrollContainer = (View) selectedPreview.getParent();
            scrollContainer.post(() -> scrollContainer.scrollTo(selectedPreview.getWidth(), 0));
        }
        persistSelectedDraft();
    }

    void persistSelectedDraft() {
        StringBuilder numbers = new StringBuilder();
        for (String[] person : selected.values()) {
            if (numbers.length() > 0) numbers.append('\n');
            numbers.append(person[1]);
            if (person[0] != null && !person[0].trim().isEmpty()) numbers.append(", ").append(person[0].trim());
        }
        activity.bulkDraftNumbers = numbers.toString();
        activity.saveBulkDraft();
    }

    FrameLayout avatar() {
        FrameLayout frame = new FrameLayout(activity); frame.setBackground(activity.rounded(UiResources.color(activity, R.color.avatar_container), 0, UiResources.dp(activity, 40)));
        ImageView icon = new ImageView(activity); icon.setImageResource(R.drawable.ic_contact_person); icon.setColorFilter(UiResources.color(activity, R.color.primary_variant));
        int p = UiResources.dp(activity, 10); icon.setPadding(p, p, p, p); frame.addView(icon, new FrameLayout.LayoutParams(-1, -1)); return frame;
    }

    void buildReview() {
        ScrollView body = new ScrollView(activity); body.setFillViewport(false);
        LinearLayout content = new LinearLayout(activity); content.setOrientation(LinearLayout.VERTICAL); content.setPadding(UiResources.dp(activity, 16), UiResources.dp(activity, 12), UiResources.dp(activity, 16), UiResources.dp(activity, 10)); body.addView(content);
        LinearLayout recipientsCard = card();
        LinearLayout top = new LinearLayout(activity); top.setGravity(Gravity.CENTER_VERTICAL); top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView title = label("جهات الاتصال المحددة", 17, true); top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView count = label(String.valueOf(selected.size()), 25, true); count.setTextColor(UiResources.color(activity, R.color.primary_variant)); top.addView(count); recipientsCard.addView(top);
        TextView description = label("يمكنك مراجعة القائمة وحذف أي مستلم قبل المتابعة.", 13, false); description.setTextColor(UiResources.color(activity, R.color.on_surface_variant)); recipientsCard.addView(description);
        ScrollView selectedScroll = new ScrollView(activity); reviewRows = new LinearLayout(activity); reviewRows.setOrientation(LinearLayout.VERTICAL); selectedScroll.addView(reviewRows);
        recipientsCard.addView(selectedScroll, new LinearLayout.LayoutParams(-1, UiResources.dp(activity, Math.min(330, Math.max(90, selected.size() * 68)))));
        for (String[] person : new ArrayList<>(selected.values())) addReviewRow(person);
        TextView more = label("⌄  مرر لمراجعة بقية المستلمين", 13, false); more.setGravity(Gravity.CENTER); more.setTextColor(UiResources.color(activity, R.color.on_surface_variant)); recipientsCard.addView(more);
        LinearLayout.LayoutParams recLp = new LinearLayout.LayoutParams(-1, -2); recLp.bottomMargin = UiResources.dp(activity, 12); content.addView(recipientsCard, recLp);

        LinearLayout naming = card();
        TextView groupLabel = label("اسم المجموعة (اختياري)", 16, true); naming.addView(groupLabel);
        LinearLayout groupRow = new LinearLayout(activity); groupRow.setGravity(Gravity.CENTER_VERTICAL); groupRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        groupNameField = field("مثال: الأصدقاء");
        groupNameField.setText(groupName);
        groupNameField.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                groupName = s.toString();
                activity.bulkDraftGroup = groupName;
                activity.saveBulkDraft();
            }
            public void afterTextChanged(android.text.Editable editable) {}
        });
        groupRow.addView(groupNameField, new LinearLayout.LayoutParams(0, UiResources.dp(activity, 50), 1));
        Button save = activity.button(savedGroupId > 0 ? "تم الحفظ" : "حفظ المستلمين كمجموعة"); save.setTextSize(12); save.setOnClickListener(v -> saveSelectedGroup());
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(UiResources.dp(activity, 148), UiResources.dp(activity, 50)); saveLp.setMargins(UiResources.dp(activity, 8), 0, 0, 0); groupRow.addView(save, saveLp); naming.addView(groupRow);
        View divider = new View(activity); divider.setBackgroundColor(UiResources.color(activity, R.color.divider)); LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(-1, UiResources.dp(activity, 1)); dividerLp.topMargin = UiResources.dp(activity, 10); dividerLp.bottomMargin = UiResources.dp(activity, 8); naming.addView(divider, dividerLp);
        TextView campaignLabel = label("اسم الحملة", 16, true); naming.addView(campaignLabel);
        campaignNameField = field("مثال: حملة التوعية"); campaignNameField.setText(campaignName);
        campaignNameField.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { campaignName = s.toString(); activity.bulkDraftName = campaignName; activity.saveBulkDraft(); }
            public void afterTextChanged(android.text.Editable editable) {}
        });
        naming.addView(campaignNameField, new LinearLayout.LayoutParams(-1, UiResources.dp(activity, 50)));
        LinearLayout.LayoutParams namingLp = new LinearLayout.LayoutParams(-1, -2); namingLp.bottomMargin = UiResources.dp(activity, 12); content.addView(naming, namingLp);
        flowRoot.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    void addReviewRow(String[] person) {
        LinearLayout row = new LinearLayout(activity); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); row.setPadding(UiResources.dp(activity, 6), UiResources.dp(activity, 4), UiResources.dp(activity, 6), UiResources.dp(activity, 4));
        row.addView(avatar(), new LinearLayout.LayoutParams(UiResources.dp(activity, 46), UiResources.dp(activity, 46)));
        LinearLayout details = new LinearLayout(activity); details.setOrientation(LinearLayout.VERTICAL); details.setPadding(UiResources.dp(activity, 10), 0, UiResources.dp(activity, 8), 0);
        details.addView(label(person[0].isEmpty() ? "جهة اتصال" : person[0], 15, true)); TextView number = label(person[1], 13, false); number.setTextColor(UiResources.color(activity, R.color.on_surface_variant)); details.addView(number);
        row.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
        TextView remove = label("×", 26, true); remove.setTextColor(UiResources.color(activity, R.color.error)); remove.setGravity(Gravity.CENTER); row.addView(remove, new LinearLayout.LayoutParams(UiResources.dp(activity, 38), UiResources.dp(activity, 44)));
        remove.setOnClickListener(v -> { BulkRecipientIdentity.remove(selected, person[1]); persistSelectedDraft(); if (savedGroupId > 0 && !syncSavedGroup()) Toast.makeText(activity, "تعذّر تحديث المجموعة المحفوظة؛ أعد المحاولة.", Toast.LENGTH_LONG).show(); step = 2; render(); });
        reviewRows.addView(row); View line = new View(activity); line.setBackgroundColor(UiResources.color(activity, R.color.divider)); reviewRows.addView(line, new LinearLayout.LayoutParams(-1, UiResources.dp(activity, 1)));
    }

    void saveSelectedGroup() {
        groupName = groupNameField == null ? groupName : groupNameField.getText().toString().trim();
        if (groupName.isEmpty()) { Toast.makeText(activity, "أدخل اسم المجموعة أولاً", Toast.LENGTH_SHORT).show(); return; }
        long saved = activity.db.saveGroupWithMembers(savedGroupId, groupName, new ArrayList<>(selected.values()));
        if (saved <= 0) {
            Toast.makeText(activity, "تعذّر حفظ المجموعة وأعضائها؛ لم يتم اعتماد أي جزء من التغييرات.", Toast.LENGTH_LONG).show();
            return;
        }
        savedGroupId = saved;
        Toast.makeText(activity, "تم حفظ المجموعة", Toast.LENGTH_SHORT).show();
    }

    boolean syncSavedGroup() {
        return savedGroupId > 0
                && activity.db.saveGroupWithMembers(savedGroupId, null, new ArrayList<>(selected.values())) > 0;
    }

    void addReviewRowAndRender(String[] person) { addReviewRow(person); }

    void buildFooter() {
        if (footer != null && footer.getParent() == activity.root) activity.root.removeView(footer);
        footer = new LinearLayout(activity); footer.setOrientation(LinearLayout.HORIZONTAL); footer.setGravity(Gravity.CENTER_VERTICAL); footer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        footer.setPadding(UiResources.dp(activity, 12), UiResources.dp(activity, 8), UiResources.dp(activity, 12), UiResources.dp(activity, 8));
        footer.setBackground(activity.rounded(UiResources.color(activity, R.color.card_surface), UiResources.color(activity, R.color.card_stroke), UiResources.dp(activity, 22)));
        TextView summary = label(step == 1 ? selected.size() + " جهة اتصال محددة" : "جاهز للمتابعة", 15, true); summary.setTextColor(UiResources.color(activity, R.color.primary_variant));
        footer.addView(summary, new LinearLayout.LayoutParams(0, -2, 1));
        Button next = activity.button("التالي"); next.setTextColor(UiResources.color(activity, R.color.on_primary)); next.setBackground(activity.rounded(UiResources.color(activity, R.color.primary), 0, UiResources.dp(activity, 32))); next.setTextSize(17);
        footer.addView(next, new LinearLayout.LayoutParams(UiResources.dp(activity, 156), UiResources.dp(activity, 56)));
        next.setOnClickListener(v -> {
            if (step == 1) {
                if (selected.isEmpty()) { Toast.makeText(activity, "حدد مستلمًا واحدًا على الأقل", Toast.LENGTH_SHORT).show(); return; }
                step = 2; render();
            } else {
                groupName = groupNameField == null ? groupName : groupNameField.getText().toString().trim();
                campaignName = campaignNameField == null ? campaignName : campaignNameField.getText().toString().trim();
                if (campaignName.isEmpty()) { Toast.makeText(activity, "أدخل اسم الحملة للمتابعة", Toast.LENGTH_SHORT).show(); return; }
                activity.bulkDraftName = campaignName; activity.saveBulkDraft();
                if (selected.isEmpty()) { step = 1; render(); return; }
                ArrayList<String[]> recipients = new ArrayList<>(selected.values());
                activity.openBulkCampaignMessageComposer(campaignName, recipients);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, UiResources.dp(activity, 76)); lp.setMargins(UiResources.dp(activity, 12), UiResources.dp(activity, 8), UiResources.dp(activity, 12), UiResources.dp(activity, 8));
        activity.root.addView(footer, lp);
    }

    void updateFooter() {
        if (footer == null || footer.getChildCount() == 0) return;
        View v = footer.getChildAt(0); if (v instanceof TextView) ((TextView) v).setText(activity.getString(R.string.bulk_selected_contacts_count, selected.size()));
    }

    LinearLayout card() {
        LinearLayout card = new LinearLayout(activity); card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(UiResources.dp(activity, 14), UiResources.dp(activity, 12), UiResources.dp(activity, 14), UiResources.dp(activity, 10));
        card.setBackground(activity.rounded(UiResources.color(activity, R.color.card_surface), UiResources.color(activity, R.color.card_stroke), UiResources.dp(activity, 22))); return card;
    }

    EditText field(String hint) {
        EditText field = new EditText(activity); field.setSingleLine(true); field.setTextSize(14); field.setHint(hint); field.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        field.setTextColor(UiResources.color(activity, R.color.on_surface)); field.setHintTextColor(UiResources.color(activity, R.color.on_surface_variant));
        field.setPadding(UiResources.dp(activity, 12), 0, UiResources.dp(activity, 12), 0);
        field.setBackground(activity.rounded(UiResources.color(activity, R.color.card_surface), UiResources.color(activity, R.color.search_border), UiResources.dp(activity, 24))); return field;
    }

    TextView label(String text, int size, boolean bold) {
        TextView view = activity.tv(text, size); view.setPadding(UiResources.dp(activity, 4), UiResources.dp(activity, 4), UiResources.dp(activity, 4), UiResources.dp(activity, 4));
        if (bold) view.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(activity, R.font.almarai_bold)); return view;
    }

    static final class AccessibleRecyclerView extends RecyclerView {
        AccessibleRecyclerView(android.content.Context context) { super(context); }
        @Override public boolean performClick() {
            super.performClick();
            return true;
        }
    }

    final class ContactAdapter extends RecyclerView.Adapter<ContactHolder> {
        @Override public ContactHolder onCreateViewHolder(ViewGroup parent, int type) {
            LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); row.setPadding(UiResources.dp(activity, 8), UiResources.dp(activity, 7), UiResources.dp(activity, 8), UiResources.dp(activity, 7));
            FrameLayout avatar = avatar(); row.addView(avatar, new LinearLayout.LayoutParams(UiResources.dp(activity, 48), UiResources.dp(activity, 48)));
            LinearLayout details = new LinearLayout(activity); details.setOrientation(LinearLayout.VERTICAL); details.setGravity(Gravity.CENTER_VERTICAL); details.setPadding(UiResources.dp(activity, 10), 0, UiResources.dp(activity, 8), 0);
            TextView name = label("", 15, true); TextView number = label("", 13, false); number.setTextColor(UiResources.color(activity, R.color.on_surface_variant)); details.addView(name); details.addView(number);
            android.widget.CheckBox check = new android.widget.CheckBox(activity); check.setButtonTintList(android.content.res.ColorStateList.valueOf(UiResources.color(activity, R.color.primary_variant))); check.setVisibility(View.INVISIBLE); row.addView(check, new LinearLayout.LayoutParams(UiResources.dp(activity, 48), UiResources.dp(activity, 48)));
            row.addView(details, 1, new LinearLayout.LayoutParams(0, -2, 1));
            return new ContactHolder(row, name, number, check);
        }
        @Override public void onBindViewHolder(ContactHolder holder, int position) {
            String[] person = visibleContacts.get(position); holder.name.setText(person[0].isEmpty() ? "جهة اتصال" : person[0]); holder.number.setText(person[1]); holder.check.setChecked(isSelected(person)); holder.check.setVisibility(View.VISIBLE);
            holder.itemView.setBackgroundColor(UiResources.color(activity, R.color.card_surface));
            holder.itemView.setOnLongClickListener(v -> {
                int adapterPosition = holder.getBindingAdapterPosition();
                if (adapterPosition == RecyclerView.NO_POSITION) return true;
                selectionMode = true;
                if (getItemCount() > 0) notifyItemRangeChanged(0, getItemCount());
                applySelectionAt(adapterPosition, true);
                return true;
            });
            holder.itemView.setOnClickListener(v -> { if (selectionMode) applySelectionAt(holder.getBindingAdapterPosition(), !isSelected(person)); });
            holder.check.setOnClickListener(v -> applySelectionAt(holder.getBindingAdapterPosition(), holder.check.isChecked()));
        }
        @Override public int getItemCount() { return visibleContacts.size(); }
    }

    final class ContactHolder extends RecyclerView.ViewHolder {
        final TextView name, number; final android.widget.CheckBox check;
        ContactHolder(View row, TextView name, TextView number, android.widget.CheckBox check) { super(row); this.name=name; this.number=number; this.check=check; }
    }

    int addImportedLines(String raw) {
        int added = BulkRecipientIdentity.addLines(selected, raw);
        updateSelectedPreview(); updateFooter();
        if (adapter != null && !visibleContacts.isEmpty()) adapter.notifyItemRangeChanged(0, visibleContacts.size());
        return added;
    }
}
