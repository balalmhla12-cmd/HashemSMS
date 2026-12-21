package com.hashem.sms;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;

public final class ConversationUnlockActivity extends AppCompatActivity {
    static final String EXTRA_ADDRESS = "conversation_lock_address";
    static final String EXTRA_AUTHORIZED = "conversation_lock_authorized";
    private static final int REQUEST_CREDENTIAL = 8042;
    private String address = "";
    private boolean authenticationStarted;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        address = getIntent().getStringExtra(EXTRA_ADDRESS);
        if (address == null || address.trim().isEmpty()
                || !ConversationLockStore.isLocked(this, address)) {
            finish();
            return;
        }
        KeyguardManager keyguard =
                (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (keyguard == null || !keyguard.isDeviceSecure()) {
            Toast.makeText(this, "يجب إعداد قفل شاشة آمن للهاتف لفتح هذه المحادثة.",
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        buildScreen();
        new android.os.Handler(getMainLooper()).post(this::authenticate);
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        int padding = UiResources.dp(this, 28);
        root.setPadding(padding, padding, padding, padding);
        root.setBackgroundColor(UiResources.color(this, R.color.surface));
        TextView title = new TextView(this);
        title.setText("محادثة مقفلة");
        title.setTextSize(24);
        title.setGravity(Gravity.CENTER);
        title.setTextColor(UiResources.color(this, R.color.on_surface));
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView description = new TextView(this);
        description.setText("تحقق من هويتك لعرض الرسائل.");
        description.setTextSize(16);
        description.setGravity(Gravity.CENTER);
        description.setTextColor(UiResources.color(this, R.color.on_surface_variant));
        LinearLayout.LayoutParams descriptionParams =
                new LinearLayout.LayoutParams(-1, -2);
        descriptionParams.topMargin = UiResources.dp(this, 18);
        root.addView(description, descriptionParams);
        Button retry = new Button(this);
        retry.setText("إعادة المحاولة");
        retry.setAllCaps(false);
        LinearLayout.LayoutParams retryParams =
                new LinearLayout.LayoutParams(-1, -2);
        retryParams.topMargin = UiResources.dp(this, 26);
        root.addView(retry, retryParams);
        retry.setOnClickListener(view -> authenticate());
        Button cancel = new Button(this);
        cancel.setText("إلغاء");
        cancel.setAllCaps(false);
        root.addView(cancel, new LinearLayout.LayoutParams(-1, -2));
        cancel.setOnClickListener(view -> finish());
        setContentView(root);
    }

    @SuppressWarnings("deprecation")
    private void authenticate() {
        if (isFinishing() || authenticationStarted) return;
        authenticationStarted = true;
        if (Build.VERSION.SDK_INT < 28) {
            KeyguardManager keyguard =
                    (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            Intent credential = keyguard == null ? null
                    : keyguard.createConfirmDeviceCredentialIntent(
                            "فتح المحادثة", "تحقق من هويتك لعرض الرسائل.");
            if (credential == null) {
                authenticationStarted = false;
                Toast.makeText(this, "تعذّر تشغيل التحقق من قفل الهاتف.",
                        Toast.LENGTH_LONG).show();
                finish();
                return;
            }
            try {
                startActivityForResult(credential, REQUEST_CREDENTIAL);
            } catch (RuntimeException error) {
                authenticationStarted = false;
                android.util.Log.e("HashemSMS", "Conversation credential screen failed", error);
                Toast.makeText(this, "تعذّر بدء التحقق.", Toast.LENGTH_LONG).show();
            }
            return;
        }
        BiometricPrompt prompt = new BiometricPrompt(this,
                ContextCompat.getMainExecutor(this),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(
                            @NonNull BiometricPrompt.AuthenticationResult result) {
                        openConversation();
                    }

                    @Override public void onAuthenticationError(
                            int errorCode, @NonNull CharSequence message) {
                        authenticationStarted = false;
                        if (errorCode == BiometricPrompt.ERROR_USER_CANCELED
                                || errorCode == BiometricPrompt.ERROR_CANCELED
                                || errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                            finish();
                            return;
                        }
                        Toast.makeText(ConversationUnlockActivity.this,
                                "تعذّر التحقق. يمكنك إعادة المحاولة.",
                                Toast.LENGTH_SHORT).show();
                    }

                    @Override public void onAuthenticationFailed() {
                        Toast.makeText(ConversationUnlockActivity.this,
                                "لم يتم التعرف على البصمة.",
                                Toast.LENGTH_SHORT).show();
                    }
                });
        BiometricPrompt.PromptInfo.Builder builder =
                new BiometricPrompt.PromptInfo.Builder()
                        .setTitle("فتح المحادثة")
                        .setDescription("تحقق من هويتك لعرض الرسائل.");
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setAllowedAuthenticators(
                    androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
                            | androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        } else {
            builder.setDeviceCredentialAllowed(true);
        }
        try {
            prompt.authenticate(builder.build());
        } catch (RuntimeException error) {
            authenticationStarted = false;
            android.util.Log.e("HashemSMS", "Conversation biometric prompt failed", error);
            Toast.makeText(this, "تعذّر بدء التحقق.", Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_CREDENTIAL) return;
        authenticationStarted = false;
        if (resultCode == RESULT_OK) openConversation();
        else finish();
    }

    private void openConversation() {
        if (isFinishing() || !ConversationLockStore.isLocked(this, address)) {
            finish();
            return;
        }
        Intent intent = new Intent(this, ConversationActivity.class);
        intent.putExtra("address", address);
        intent.putExtra(EXTRA_AUTHORIZED, true);
        startActivity(intent);
        finish();
    }
}
