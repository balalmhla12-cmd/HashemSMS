package com.hashem.sms;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import java.util.Locale;

/** Shared persistent palette and accessible picker for all user-customizable colors. */
final class ColorSettings {
    static final int NO_OVERRIDE = Integer.MIN_VALUE;
    static final String INCOMING = "incoming_bubble";
    static final String OUTGOING = "outgoing_bubble";
    static final String CONVERSATION_BACKGROUND = "conversation_background";
    static final String SIM_ONE = "sim_one";
    static final String SIM_TWO = "sim_two";
    static final String BACKGROUND_IMAGE_PATH = "conversation_background_image_path";
    private static final String PREFS = "hashem_color_preferences";
    private static final String PREFIX = "color_";
    private static final int[] PRESETS = {
            0xFF006B91, 0xFF007EA8, 0xFF00A6A6, 0xFF2E7D32,
            0xFF558B2F, 0xFF8E24AA, 0xFF3949AB, 0xFF1E88E5,
            0xFFE65100, 0xFFC62828, 0xFF6D4C41, 0xFF455A64
    };

    private ColorSettings() {}

    static int get(Context context, String key, int defaultResource) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(PREFIX + key, ContextCompat.getColor(context, defaultResource));
    }

    static void save(Context context, String key, int color) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(PREFIX + key, color).apply();
    }

    static void reset(Context context, String key) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(PREFIX + key).apply();
    }

    static String backgroundImagePath(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(BACKGROUND_IMAGE_PATH, null);
    }

    static void saveBackgroundImagePath(Context context, String path) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(BACKGROUND_IMAGE_PATH, path).apply();
    }

    static void clearBackgroundImagePath(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(BACKGROUND_IMAGE_PATH).apply();
    }

    static int conversationBackground(Context context) {
        return get(context, CONVERSATION_BACKGROUND, R.color.conversation_background);
    }

    static int simColor(Context context, int slot) {
        return slot <= 0 ? get(context, SIM_ONE, R.color.primary_variant)
                : get(context, SIM_TWO, R.color.icon_orange);
    }

    static int colorOverride(Context context, int resourceId) {
        if (resourceId == R.color.bubble_in) return get(context, INCOMING, R.color.bubble_in);
        if (resourceId == R.color.bubble_out) return get(context, OUTGOING, R.color.bubble_out);
        if (resourceId == R.color.on_bubble_in) {
            return readableTextColor(get(context, INCOMING, R.color.bubble_in));
        }
        if (resourceId == R.color.on_bubble_out) {
            return readableTextColor(get(context, OUTGOING, R.color.bubble_out));
        }
        if (resourceId == R.color.conversation_text) {
            return readableTextColor(conversationBackground(context));
        }
        return NO_OVERRIDE;
    }

    static int readableTextColor(int background) {
        double white = contrastRatio(Color.WHITE, background);
        double black = contrastRatio(Color.BLACK, background);
        return white >= black ? Color.WHITE : Color.BLACK;
    }

    static double contrastRatio(int foreground, int background) {
        double first = luminance(foreground);
        double second = luminance(background);
        double lighter = Math.max(first, second);
        double darker = Math.min(first, second);
        return (lighter + 0.05d) / (darker + 0.05d);
    }

    private static double luminance(int color) {
        double red = linear(Color.red(color) / 255d);
        double green = linear(Color.green(color) / 255d);
        double blue = linear(Color.blue(color) / 255d);
        return 0.2126d * red + 0.7152d * green + 0.0722d * blue;
    }

    private static double linear(double value) {
        return value <= 0.04045d ? value / 12.92d
                : Math.pow((value + 0.055d) / 1.055d, 2.4d);
    }

    static void showPicker(Activity activity, String key, String label, int defaultResource) {
        showPickerInternal(activity, key, label, defaultResource, null, null, null);
    }

    static void showPicker(Activity activity, String key, String label, int defaultResource, Runnable onSaved) {
        showPickerInternal(activity, key, label, defaultResource, null, onSaved, null);
    }

    static void showPicker(Activity activity, String key, String label, int defaultResource,
                          java.util.function.IntConsumer onPreview, Runnable onDismiss) {
        showPickerInternal(activity, key, label, defaultResource, onPreview, null, onDismiss);
    }

    private static void showPickerInternal(Activity activity, String key, String label, int defaultResource,
                                           java.util.function.IntConsumer onPreview, Runnable onSaved,
                                           Runnable onDismiss) {
        final int defaultColor = ContextCompat.getColor(activity, defaultResource);
        final int[] selected = {get(activity, key, defaultResource)};

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(activity, 16), dp(activity, 8), dp(activity, 16), dp(activity, 8));

        TextView previewLabel = new TextView(activity);
        previewLabel.setText(R.string.color_picker_preview);
        previewLabel.setTextSize(14);
        content.addView(previewLabel);

        TextView preview = new TextView(activity);
        preview.setText(activity.getString(R.string.color_picker_preview_sample, label));
        preview.setGravity(Gravity.CENTER);
        preview.setTextSize(17);
        preview.setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8));
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(-1, dp(activity, 48));
        previewLp.topMargin = dp(activity, 4);
        previewLp.bottomMargin = dp(activity, 8);
        content.addView(preview, previewLp);

        TextView hueLabel = new TextView(activity);
        hueLabel.setText(R.string.color_picker_hue);
        content.addView(hueLabel);
        HuePicker huePicker = new HuePicker(activity);
        huePicker.setContentDescription(activity.getString(R.string.color_picker_hue));
        LinearLayout.LayoutParams hueLp = new LinearLayout.LayoutParams(-1, dp(activity, 24));
        hueLp.topMargin = dp(activity, 4);
        hueLp.bottomMargin = dp(activity, 8);
        content.addView(huePicker, hueLp);

        TextView shadeLabel = new TextView(activity);
        shadeLabel.setText(R.string.color_picker_shade);
        content.addView(shadeLabel);
        ShadePicker shadePicker = new ShadePicker(activity);
        shadePicker.setContentDescription(activity.getString(R.string.color_picker_shade));
        LinearLayout.LayoutParams shadeLp = new LinearLayout.LayoutParams(-1, dp(activity, 116));
        shadeLp.topMargin = dp(activity, 4);
        content.addView(shadePicker, shadeLp);

        TextView presetLabel = new TextView(activity);
        presetLabel.setText("ألوان جاهزة");
        LinearLayout.LayoutParams presetLabelLp = new LinearLayout.LayoutParams(-1, -2);
        presetLabelLp.topMargin = dp(activity, 8);
        content.addView(presetLabel, presetLabelLp);
        GridLayout presets = new GridLayout(activity);
        presets.setColumnCount(6);
        final EditText[] hexInputRef = {null};
        for (int color : PRESETS) {
            Button swatch = new Button(activity);
            swatch.setText("");
            swatch.setContentDescription(String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF));
            swatch.setBackground(tintDrawable(activity, color));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = 0;
            lp.height = dp(activity, 34);
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            lp.setMargins(dp(activity, 2), dp(activity, 2), dp(activity, 2), dp(activity, 2));
            presets.addView(swatch, lp);
            swatch.setOnClickListener(v -> {
                selected[0] = color;
                updatePreview(preview, label, color);
                updateHex(hexInputRef[0], color);
                shadePicker.setColor(color);
                huePicker.setColor(color);
                if (onPreview != null) onPreview.accept(color);
            });
        }
        content.addView(presets);

        TextView hexLabel = new TextView(activity);
        hexLabel.setText(R.string.color_picker_hex);
        LinearLayout.LayoutParams hexLabelLp = new LinearLayout.LayoutParams(-1, -2);
        hexLabelLp.topMargin = dp(activity, 6);
        content.addView(hexLabel, hexLabelLp);
        EditText hexInput = new EditText(activity);
        hexInputRef[0] = hexInput;
        hexInput.setSingleLine(true);
        hexInput.setText(String.format(Locale.ROOT, "#%06X", selected[0] & 0xFFFFFF));
        hexInput.setHint("#1A73E8");
        content.addView(hexInput, new LinearLayout.LayoutParams(-1, dp(activity, 44)));

        final boolean[] updatingHex = {false};
        Runnable[] sync = new Runnable[1];
        sync[0] = () -> {
            int color = shadePicker.getColor();
            selected[0] = color;
            updatePreview(preview, label, color);
            updateHex(hexInput, color);
            if (onPreview != null) onPreview.accept(color);
        };
        huePicker.setListener(hue -> { shadePicker.setHue(hue); sync[0].run(); });
        shadePicker.setListener(sync[0]);
        shadePicker.setColor(selected[0]);
        huePicker.setColor(selected[0]);
        updatePreview(preview, label, selected[0]);

        hexInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (updatingHex[0]) return;
                String value = s.toString().trim();
                if (value.matches("#?[0-9a-fA-F]{6}")) {
                    String digits = value.startsWith("#") ? value.substring(1) : value;
                    int color = 0xFF000000 | Integer.parseInt(digits, 16);
                    selected[0] = color;
                    updatePreview(preview, label, color);
                    shadePicker.setColor(color);
                    huePicker.setColor(color);
                    if (onPreview != null) onPreview.accept(color);
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        Button reset = new Button(activity);
        reset.setText(R.string.color_picker_reset);
        reset.setAllCaps(false);
        reset.setSingleLine(false);
        reset.setMinHeight(dp(activity, 48));
        reset.setMinimumWidth(0);
        reset.setPadding(dp(activity, 8), dp(activity, 6), dp(activity, 8), dp(activity, 6));
        reset.setTextColor(ContextCompat.getColor(activity, R.color.primary));
        reset.setBackground(tintDrawable(activity, ContextCompat.getColor(activity, R.color.primary_container)));
        LinearLayout.LayoutParams resetLp = new LinearLayout.LayoutParams(-1, -2);
        resetLp.topMargin = dp(activity, 8);
        content.addView(reset, resetLp);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));

        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        footer.setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 8));
        footer.setBackgroundColor(ContextCompat.getColor(activity, R.color.surface_variant));

        Button cancel = new Button(activity);
        cancel.setText(android.R.string.cancel);
        cancel.setAllCaps(false);
        cancel.setMinHeight(dp(activity, 44));
        cancel.setTextColor(ContextCompat.getColor(activity, R.color.on_surface));
        Button confirm = new Button(activity);
        confirm.setText(android.R.string.ok);
        confirm.setAllCaps(false);
        confirm.setMinHeight(dp(activity, 44));
        confirm.setTextColor(ContextCompat.getColor(activity, R.color.on_primary));
        confirm.setBackground(tintDrawable(activity, ContextCompat.getColor(activity, R.color.primary)));
        LinearLayout.LayoutParams footerButtonLp = new LinearLayout.LayoutParams(0, -2, 1f);
        footerButtonLp.setMargins(dp(activity, 4), 0, dp(activity, 4), 0);
        footer.addView(cancel, footerButtonLp);
        footer.addView(confirm, footerButtonLp);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable();
        surface.setColor(ContextCompat.getColor(activity, R.color.surface));
        surface.setCornerRadius(dp(activity, 20));
        surface.setStroke(dp(activity, 1), ContextCompat.getColor(activity, R.color.outline));
        root.setBackground(surface);
        root.setClipToOutline(true);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(footer, new LinearLayout.LayoutParams(-1, -2));

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.color_picker_title)
                .setView(root)
                .create();
        reset.setOnClickListener(v -> {
            selected[0] = defaultColor;
            shadePicker.setColor(defaultColor);
            huePicker.setColor(defaultColor);
            updatePreview(preview, label, defaultColor);
            updateHex(hexInput, defaultColor);
            if (onPreview != null) onPreview.accept(defaultColor);
        });
        cancel.setOnClickListener(v -> dialog.dismiss());
        confirm.setOnClickListener(v -> {
            save(activity, key, selected[0]);
            if (onSaved != null) onSaved.run();
            dialog.dismiss();
        });
        if (onDismiss != null) dialog.setOnDismissListener(d -> onDismiss.run());
        dialog.setOnShowListener(d -> {
            android.view.Window window = dialog.getWindow();
            if (window != null) {
                int screenHeight = activity.getResources().getDisplayMetrics().heightPixels;
                window.setBackgroundDrawableResource(android.R.color.transparent);
                window.setLayout(Math.min(screenWidth(activity) - dp(activity, 32), dp(activity, 520)),
                        Math.min(screenHeight - dp(activity, 48), dp(activity, 620)));
            }
        });
        dialog.show();
    }

    private static int screenWidth(Context context) {
        return context.getResources().getDisplayMetrics().widthPixels;
    }

    private static void updatePreview(TextView preview, String label, int color) {
        preview.setText(preview.getContext().getString(R.string.color_picker_preview_sample, label));
        preview.setTextColor(readableTextColor(color));
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(preview.getResources().getDisplayMetrics().density * 14);
        preview.setBackground(background);
    }

    private static void updateHex(EditText input, int color) {
        if (input == null) return;
        String value = String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF);
        if (!value.contentEquals(input.getText())) input.setText(value);
        input.setSelection(input.length());
    }

    private static android.graphics.drawable.GradientDrawable tintDrawable(Context context, int color) {
        android.graphics.drawable.GradientDrawable drawable = new android.graphics.drawable.GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, 8));
        drawable.setStroke(dp(context, 1), 0x55777777);
        return drawable;
    }

    private static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static final class HuePicker extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] colors = {0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF,
                0xFF0000FF, 0xFFFF00FF, 0xFFFF0000};
        private float hue;
        private java.util.function.Consumer<Float> listener;
        private LinearGradient hueGradient;

        HuePicker(Context context) {
            super(context);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            setFocusable(true);
        }
        void setListener(java.util.function.Consumer<Float> listener) { this.listener = listener; }
        void setColor(int color) { float[] hsv = new float[3]; Color.colorToHSV(color, hsv); hue = hsv[0]; invalidate(); }
        @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            super.onSizeChanged(width, height, oldWidth, oldHeight);
            hueGradient = width > 0 ? new LinearGradient(0, 0, width, 0, colors, null, Shader.TileMode.CLAMP) : null;
        }
        @Override public boolean performClick() {
            super.performClick();
            if (listener != null) listener.accept(hue);
            return true;
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            paint.setShader(hueGradient);
            canvas.drawRoundRect(0, 0, getWidth(), getHeight(), getHeight() / 2f, getHeight() / 2f, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(getContext(), 3));
            paint.setColor(Color.WHITE);
            float x = getWidth() * hue / 360f;
            canvas.drawCircle(x, getHeight() / 2f, getHeight() / 2f - dp(getContext(), 2), paint);
            paint.setStyle(Paint.Style.FILL);
        }
        @Override public boolean onTouchEvent(MotionEvent event) {
            if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE
                    || event.getAction() == MotionEvent.ACTION_UP) {
                hue = Math.max(0, Math.min(360, event.getX() / Math.max(1, getWidth()) * 360f));
                invalidate();
                if (event.getAction() == MotionEvent.ACTION_UP) performClick();
                else if (listener != null) listener.accept(hue);
                return true;
            }
            return event.getAction() == MotionEvent.ACTION_CANCEL;
        }
    }

    private static final class ShadePicker extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float hue;
        private float saturation = 0.65f;
        private float value = 0.9f;
        private Runnable listener;
        private LinearGradient saturationGradient;
        private LinearGradient valueGradient;
        ShadePicker(Context context) {
            super(context);
            setFocusable(true);
        }
        void setListener(Runnable listener) { this.listener = listener; }
        void setHue(float hue) { this.hue = hue; updateGradients(); invalidate(); }
        void setColor(int color) {
            float[] hsv = new float[3];
            Color.colorToHSV(color, hsv);
            hue = hsv[0]; saturation = hsv[1]; value = hsv[2];
            updateGradients();
            invalidate();
        }
        int getColor() { return Color.HSVToColor(new float[]{hue, saturation, value}); }
        @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            super.onSizeChanged(width, height, oldWidth, oldHeight);
            updateGradients();
        }
        private void updateGradients() {
            if (getWidth() <= 0 || getHeight() <= 0) {
                saturationGradient = null;
                valueGradient = null;
                return;
            }
            int pure = Color.HSVToColor(new float[]{hue, 1f, 1f});
            saturationGradient = new LinearGradient(0, 0, getWidth(), 0,
                    Color.WHITE, pure, Shader.TileMode.CLAMP);
            valueGradient = new LinearGradient(0, 0, 0, getHeight(),
                    0x00000000, Color.BLACK, Shader.TileMode.CLAMP);
        }
        @Override public boolean performClick() {
            super.performClick();
            if (listener != null) listener.run();
            return true;
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            paint.setShader(saturationGradient);
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
            paint.setShader(valueGradient);
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(getContext(), 2));
            paint.setColor(Color.WHITE);
            canvas.drawCircle(saturation * getWidth(), (1f - value) * getHeight(), dp(getContext(), 7), paint);
            paint.setStyle(Paint.Style.FILL);
        }
        @Override public boolean onTouchEvent(MotionEvent event) {
            if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE
                    || event.getAction() == MotionEvent.ACTION_UP) {
                saturation = Math.max(0f, Math.min(1f, event.getX() / Math.max(1, getWidth())));
                value = 1f - Math.max(0f, Math.min(1f, event.getY() / Math.max(1, getHeight())));
                invalidate();
                if (event.getAction() == MotionEvent.ACTION_UP) performClick();
                else if (listener != null) listener.run();
                return true;
            }
            return event.getAction() == MotionEvent.ACTION_CANCEL;
        }
    }
}
