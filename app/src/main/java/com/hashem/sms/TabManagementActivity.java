package com.hashem.sms;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public final class TabManagementActivity extends AppCompatActivity {
    private static final String PREFS = "main_tab_preferences";
    private static final String[] DEFAULT_KEYS = {"all", "unread", "failed", "bulk", "unknown", "scheduled"};
    private final String[] labels = new String[6];
    private final int[] icons = {R.drawable.ic_chip_all, R.drawable.ic_chip_eye, R.drawable.ic_chip_warning,
            R.drawable.ic_group, R.drawable.ic_block, R.drawable.ic_schedule};
    private final ArrayList<String> order = new ArrayList<>();
    private final Set<String> hidden = new HashSet<>();
    private LinearLayout rows;
    private boolean locked = true;
    private ImageButton lockButton;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        labels[0] = getString(R.string.chip_all);
        labels[1] = getString(R.string.chip_unread);
        labels[2] = "لم يتم الإرسال";
        labels[3] = getString(R.string.chip_bulk);
        labels[4] = getString(R.string.chip_unknown);
        labels[5] = "مجدولة";
        loadPreferences();
        build();
    }

    private void loadPreferences() {
        android.content.SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String savedOrder = prefs.getString("order", "");
        if (!savedOrder.trim().isEmpty()) {
            for (String key : savedOrder.split(",")) {
                if (Arrays.asList(DEFAULT_KEYS).contains(key) && !order.contains(key)) order.add(key);
            }
        }
        for (String key : DEFAULT_KEYS) if (!order.contains(key)) order.add(key);
        order.remove("all");
        order.add(0, "all");
        String savedHidden = prefs.getString("hidden", "");
        if (!savedHidden.trim().isEmpty()) {
            for (String key : savedHidden.split(",")) {
                if (Arrays.asList(DEFAULT_KEYS).contains(key) && !"all".equals(key)) hidden.add(key);
            }
        }
        ensureMinimumVisible();
        locked = prefs.getBoolean("locked", true);
    }

    private void ensureMinimumVisible() {
        int visible = DEFAULT_KEYS.length - hidden.size();
        for (String key : order) {
            if (visible >= 3) break;
            if (!"all".equals(key) && hidden.remove(key)) visible++;
        }
        saveHidden();
    }

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(16), dp(12), dp(16), dp(16));
        root.setBackgroundColor(UiResources.color(this, R.color.surface));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);
        ImageButton back = new ImageButton(this);
        back.setImageResource(R.drawable.ic_arrow_back_right);
        back.setContentDescription("رجوع");
        back.setColorFilter(UiResources.color(this, R.color.primary_variant));
        back.setBackground(round(UiResources.color(this, R.color.surface_variant), 0, dp(22)));
        header.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));
        back.setOnClickListener(v -> finish());

        TextView title = text("ترتيب وإظهار التبويبات", 18, true);
        title.setPaddingRelative(dp(10), 0, dp(6), 0);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

        lockButton = new ImageButton(this);
        lockButton.setScaleType(ImageView.ScaleType.CENTER);
        lockButton.setPadding(0, 0, 0, 0);
        lockButton.setBackground(round(UiResources.color(this, R.color.surface_variant), 0, dp(20)));
        lockButton.setOnClickListener(v -> {
            locked = !locked;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("locked", locked).apply();
            updateLockButton();
            Toast.makeText(this, locked ? "تم قفل ترتيب التبويبات" : "يمكنك الآن إعادة ترتيب التبويبات", Toast.LENGTH_SHORT).show();
        });
        header.addView(lockButton, new LinearLayout.LayoutParams(dp(34), dp(34)));
        root.addView(header);

        TextView hint = text("اضغط مطولاً على التبويب واسحبه لترتيبه. استخدم رمز العين للإظهار أو الإخفاء.", 12, false);
        hint.setTextColor(UiResources.color(this, R.color.on_surface_variant));
        hint.setPadding(0, dp(8), 0, dp(12));
        root.addView(hint);

        ScrollView scroll = new ScrollView(this);
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.addView(rows, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView reset = text("استعادة الوضع الافتراضي", 14, true);
        reset.setGravity(Gravity.CENTER);
        reset.setTextColor(UiResources.color(this, R.color.primary_variant));
        reset.setBackground(round(UiResources.color(this, R.color.surface_variant), UiResources.color(this, R.color.card_stroke), dp(14)));
        LinearLayout.LayoutParams resetLp = new LinearLayout.LayoutParams(-1, dp(46));
        resetLp.topMargin = dp(12);
        root.addView(reset, resetLp);
        reset.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setMessage("استعادة ترتيب وإظهار جميع التبويبات كما كانت افتراضياً؟")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("استعادة", (dialog, which) -> resetDefaults()).show());

        setContentView(root);
        updateLockButton();
        renderRows();
    }

    private void renderRows() {
        rows.removeAllViews();
        for (String key : order) {
            int index = Arrays.asList(DEFAULT_KEYS).indexOf(key);
            if (index < 0) continue;
            boolean visible = !hidden.contains(key);
            LinearLayout row = new LinearLayout(this);
            row.setTag(key);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            row.setPadding(dp(12), dp(8), dp(10), dp(8));
            row.setBackground(round(UiResources.color(this, R.color.card_surface),
                    UiResources.color(this, R.color.card_stroke), dp(14)));

            ImageButton eye = new ImageButton(this);
            eye.setImageResource(visible ? R.drawable.ic_visibility : R.drawable.ic_visibility_off);
            eye.setContentDescription(visible ? "إخفاء " + labels[index] : "إظهار " + labels[index]);
            eye.setScaleType(ImageView.ScaleType.CENTER);
            eye.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            eye.setColorFilter(UiResources.color(this, visible ? R.color.primary_variant : R.color.on_surface_variant));
            eye.setEnabled(!"all".equals(key));
            row.addView(eye, new LinearLayout.LayoutParams(dp(34), dp(34)));
            eye.setOnClickListener(v -> toggleVisibility(key));

            TextView label = text(labels[index], 15, "all".equals(key));
            label.setAlpha(visible ? 1f : 0.55f);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));

            ImageView drag = new ImageView(this);
            drag.setImageResource(android.R.drawable.ic_menu_sort_by_size);
            drag.setColorFilter(UiResources.color(this, locked || "all".equals(key)
                    ? R.color.on_surface_variant : R.color.primary_variant));
            drag.setAlpha(locked || "all".equals(key) ? 0.35f : 0.9f);
            row.addView(drag, new LinearLayout.LayoutParams(dp(28), dp(28)));

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, dp(56));
            rowLp.bottomMargin = dp(7);
            rows.addView(row, rowLp);
            installDrag(row, key);
        }
    }

    private void toggleVisibility(String key) {
        if ("all".equals(key)) return;
        if (hidden.contains(key)) {
            hidden.remove(key);
        } else {
            if (DEFAULT_KEYS.length - hidden.size() <= 3) {
                Toast.makeText(this, "يجب إبقاء ثلاثة تبويبات ظاهرة على الأقل", Toast.LENGTH_SHORT).show();
                return;
            }
            hidden.add(key);
        }
        saveHidden();
        renderRows();
    }

    private void installDrag(LinearLayout row, String key) {
        row.setOnLongClickListener(v -> {
            if (locked || "all".equals(key)) {
                Toast.makeText(this, "ترتيب التبويبات مقفل", Toast.LENGTH_SHORT).show();
                return true;
            }
            android.content.ClipData data = android.content.ClipData.newPlainText("tab_key", key);
            return v.startDragAndDrop(data, new View.DragShadowBuilder(v), v, 0);
        });
        row.setOnDragListener((target, event) -> {
            if (locked) return false;
            switch (event.getAction()) {
                case android.view.DragEvent.ACTION_DRAG_STARTED:
                    return event.getClipDescription() != null
                            && event.getClipDescription().hasMimeType(android.content.ClipDescription.MIMETYPE_TEXT_PLAIN);
                case android.view.DragEvent.ACTION_DRAG_ENTERED:
                    target.setAlpha(0.7f);
                    return true;
                case android.view.DragEvent.ACTION_DRAG_EXITED:
                    target.setAlpha(1f);
                    return true;
                case android.view.DragEvent.ACTION_DROP:
                    target.setAlpha(1f);
                    Object state = event.getLocalState();
                    if (!(state instanceof View) || "all".equals(target.getTag())) return true;
                    String draggedKey = String.valueOf(((View) state).getTag());
                    String targetKey = String.valueOf(target.getTag());
                    if ("all".equals(draggedKey) || draggedKey.equals(targetKey)) return true;
                    order.remove(draggedKey);
                    int targetIndex = order.indexOf(targetKey);
                    if (event.getY() >= target.getHeight() / 2f) targetIndex++;
                    order.add(Math.max(1, Math.min(targetIndex, order.size())), draggedKey);
                    saveOrder();
                    renderRows();
                    return true;
                case android.view.DragEvent.ACTION_DRAG_ENDED:
                    target.setAlpha(1f);
                    return true;
                default:
                    return true;
            }
        });
    }

    private void resetDefaults() {
        order.clear();
        order.addAll(Arrays.asList(DEFAULT_KEYS));
        hidden.clear();
        locked = true;
        saveOrder();
        saveHidden();
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("locked", true).apply();
        updateLockButton();
        renderRows();
        Toast.makeText(this, "تمت استعادة الوضع الافتراضي", Toast.LENGTH_SHORT).show();
    }

    private void saveOrder() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("order", join(order)).apply();
    }

    private void saveHidden() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("hidden", join(hiddenInOrder())).apply();
    }

    private ArrayList<String> hiddenInOrder() {
        ArrayList<String> result = new ArrayList<>();
        for (String key : order) if (hidden.contains(key)) result.add(key);
        return result;
    }

    private String join(Iterable<String> values) {
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            if (result.length() > 0) result.append(',');
            result.append(value);
        }
        return result.toString();
    }

    private void updateLockButton() {
        lockButton.setImageResource(locked ? R.drawable.ic_lock : R.drawable.ic_lock_open);
        lockButton.setContentDescription(locked ? "فتح ترتيب التبويبات" : "قفل ترتيب التبويبات");
        lockButton.setColorFilter(UiResources.color(this, locked ? R.color.primary_variant : R.color.on_surface));
    }

    private TextView text(String value, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(UiResources.color(this, R.color.on_surface));
        view.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) view.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        return view;
    }

    private android.graphics.drawable.GradientDrawable round(int fill, int stroke, int radius) {
        android.graphics.drawable.GradientDrawable drawable = new android.graphics.drawable.GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radius);
        if (stroke != 0) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private int dp(float value) { return UiResources.dp(this, value); }
}
