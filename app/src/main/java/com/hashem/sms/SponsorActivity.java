package com.hashem.sms;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.content.ContextCompat;
import java.text.DateFormat;
import java.util.Date;

/** "راسل على حسابي": lets a friend send SMS charged to this phone's line, with consent and limits. */
public class SponsorActivity extends Activity {
    private LinearLayout content;
    private final BroadcastReceiver updated = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { render(); }
    };
    private String draftPeer = "", draftCount = "10";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        UiResources.configureSystemBars(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.bg_hashem_gradient);
        root.setPadding(dp(16), dp(10), dp(16), dp(10));
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton back = new ImageButton(this);
        back.setImageResource(R.drawable.ic_arrow_back_right);
        back.setContentDescription(getString(R.string.sponsor_title));
        back.setColorFilter(col(R.color.primary_variant));
        back.setBackground(box(col(R.color.surface_variant), 0, dp(24)));
        back.setOnClickListener(v -> finish());
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView title = txt(getString(R.string.sponsor_title), 22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(dp(10), 0, 0, 0);
        header.addView(title);
        root.addView(header);
        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        ContextCompat.registerReceiver(this, updated, new IntentFilter(SmsReceiver.ACTION_SMS_UPDATED),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        render();
    }

    @Override protected void onPause() {
        super.onPause();
        try { unregisterReceiver(updated); } catch (IllegalArgumentException ignored) { }
    }

    private void render() {
        content.removeAllViews();
        SponsorService.expirePending(this);
        long now = System.currentTimeMillis();
        SponsorStore store = new SponsorStore(this);
        java.util.ArrayList<SponsorStore.Entry> all = store.all();
        content.addView(note(getString(R.string.sponsor_intro)));
        addRequestCard();
        for (int i = all.size() - 1; i >= 0; i--) {
            SponsorStore.Entry e = all.get(i);
            if (SponsorStore.MESSAGE_IN.equals(e.role) && (SponsorStore.PENDING.equals(e.state)
                    || "failed".equals(e.state))) addMessageRequestCard(e);
        }
        for (int i = all.size() - 1; i >= 0; i--) {
            SponsorStore.Entry e = all.get(i);
            if (SponsorStore.BLOCKED.equals(e.role)) addBlockedPeerCard(e);
        }
        for (int i = all.size() - 1; i >= 0; i--) {
            SponsorStore.Entry e = all.get(i);
            if (SponsorStore.IN.equals(e.role) && (SponsorStore.PENDING.equals(e.state)
                    || "accepting".equals(e.state))) addIncomingCard(e);
        }
        for (int i = all.size() - 1; i >= 0; i--) {
            SponsorStore.Entry e = all.get(i);
            if (SponsorStore.IN.equals(e.role) && SponsorStore.ACTIVE.equals(e.state) && e.isActive(now)) addGrantedCard(e);
        }
        for (int i = all.size() - 1; i >= 0; i--) {
            SponsorStore.Entry e = all.get(i);
            if (SponsorStore.MESSAGE_OUT.equals(e.role)) addOutgoingMessageCard(e);
        }
        for (int i = all.size() - 1; i >= 0; i--) {
            SponsorStore.Entry e = all.get(i);
            if (SponsorStore.OUT.equals(e.role)) addOutgoingCard(e, now);
        }
    }

    private void addRequestCard() {
        LinearLayout card = card();
        card.addView(txt(getString(R.string.sponsor_ask_title), 17));
        EditText peer = field(getString(R.string.sponsor_peer_hint), InputType.TYPE_CLASS_PHONE);
        peer.setText(draftPeer);
        EditText count = field(getString(R.string.sponsor_count_hint), InputType.TYPE_CLASS_NUMBER);
        count.setText(draftCount);
        card.addView(peer);
        card.addView(count);
        Button send = button(getString(R.string.sponsor_send_request));
        send.setOnClickListener(v -> {
            String p = peer.getText().toString().trim();
            int n = 0;
            try { n = Integer.parseInt(count.getText().toString().trim()); } catch (NumberFormatException ignored) { }
            if (!SponsorGrant.validRecipient(p) || n < 1) {
                Toast.makeText(this, R.string.sponsor_invalid_input, Toast.LENGTH_SHORT).show();
                return;
            }
            boolean queued = SponsorService.sendRequest(this, p, n);
            if (queued) {
                draftPeer = "";
                Toast.makeText(this, "جارٍ إرسال طلب التصريح؛ لن يُعد مرسلاً قبل تأكيد الشبكة.", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "تعذّر بدء إرسال الطلب. تحقق من الشريحة والرصيد ثم أعد المحاولة.", Toast.LENGTH_LONG).show();
            }
            render();
        });
        card.addView(send);
        content.addView(card);
    }



    private void addBlockedPeerCard(SponsorStore.Entry e) {
        LinearLayout card = card();
        card.addView(txt("محظور: " + e.peer, 15));
        Button unblock = button("إلغاء الحظر");
        unblock.setOnClickListener(v -> {
            new SponsorStore(this).remove(SponsorStore.BLOCKED, e.id);
            render();
        });
        card.addView(unblock);
        content.addView(card);
    }

    private void addMessageRequestCard(SponsorStore.Entry e) {
        LinearLayout card = card();
        if ("failed".equals(e.state)) {
            card.addView(txt("تعذّر إرسال الموافقة إلى " + e.peer, 16));
            card.addView(note("لم تُرسل الرسالة الأصلية، ولم يُفعّل التصريح. لم تُخصم الحصة المحجوزة."));
            content.addView(card);
            return;
        }
        card.addView(txt("طلب إرسال رسالة على حسابك", 17));
        card.addView(txt("من: " + e.peer, 14));
        card.addView(txt("إلى: " + e.recipient, 14));
        String warning = SponsorService.ownLineWarning(e.recipient, e.ownLineMatched);
        if (warning != null) card.addView(note(warning));
        TextView body = txt(e.body, 16);
        body.setPadding(0, dp(8), 0, dp(8));
        card.addView(body);
        card.addView(note("اختر نوع التصريح. الافتراضي: هذه الرسالة فقط. الطلب صالح لمدة 24 ساعة."));
        RadioGroup choices = new RadioGroup(this);
        choices.setOrientation(RadioGroup.VERTICAL);
        RadioButton once = new RadioButton(this); once.setId(View.generateViewId());
        once.setText(getString(R.string.sponsor_decision_once)); once.setChecked(true);
        RadioButton always = new RadioButton(this); always.setId(View.generateViewId());
        always.setText("دائمًا — بلا حد حتى إلغاء التصريح");
        RadioButton fixed = new RadioButton(this); fixed.setId(View.generateViewId());
        fixed.setText("عدد محدد من الرسائل");
        choices.addView(once); choices.addView(always); choices.addView(fixed);
        card.addView(choices);
        EditText count = field("عدد الرسائل (1–100)", InputType.TYPE_CLASS_NUMBER);
        count.setText("10"); count.setVisibility(View.GONE);
        card.addView(count);
        choices.setOnCheckedChangeListener((group, checkedId) ->
                count.setVisibility(checkedId == fixed.getId() ? View.VISIBLE : View.GONE));
        LinearLayout row = new LinearLayout(this);
        Button yes = button("موافق وإرسال");
        yes.setOnClickListener(v -> {
            String mode = choices.getCheckedRadioButtonId() == always.getId() ? "always"
                    : choices.getCheckedRadioButtonId() == fixed.getId() ? "count" : "once";
            int n = 0;
            if ("count".equals(mode)) {
                try { n = Integer.parseInt(count.getText().toString().trim()); }
                catch (NumberFormatException ignored) { }
                if (!SponsorGrant.validMessageLimit(n)) {
                    Toast.makeText(this, "أدخل عددًا صحيحًا من 1 إلى 100.", Toast.LENGTH_LONG).show();
                    return;
                }
            }
            if (SponsorService.decideMessage(this, e.id, true, mode, n)) render();
        });
        Button no = button("رفض");
        no.setOnClickListener(v -> { SponsorService.decideMessage(this, e.id, false, "once", 0); render(); });
        Button block = button("رفض وحظر");
        block.setOnClickListener(v -> { SponsorService.blockMessage(this, e.id); render(); });
        row.addView(yes, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(no, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(row);
        card.addView(block);
        content.addView(card);
    }

    private void addIncomingCard(SponsorStore.Entry e) {
        LinearLayout card = card();
        if ("accepting".equals(e.state)) {
            card.addView(txt("جارٍ إرسال الموافقة إلى " + e.peer, 16));
            card.addView(note("لن يصبح التصريح نشطًا حتى يتأكد إرسال رسالة الموافقة."));
            content.addView(card);
            return;
        }
        card.addView(txt(getString(R.string.sponsor_incoming, e.peer, e.limit), 16));
        card.addView(note(getString(R.string.sponsor_incoming_warning)));
        EditText count = field(getString(R.string.sponsor_count_hint), InputType.TYPE_CLASS_NUMBER);
        count.setText(String.valueOf(e.limit));
        card.addView(count);
        LinearLayout row = new LinearLayout(this);
        Button ok = button(getString(R.string.sponsor_accept));
        ok.setOnClickListener(v -> {
            int n = e.limit;
            try { n = Integer.parseInt(count.getText().toString().trim()); } catch (NumberFormatException ignored) { }
            SponsorService.accept(this, e.id, n);
            render();
        });
        Button no = button(getString(R.string.sponsor_reject));
        no.setOnClickListener(v -> { SponsorService.reject(this, e.id); render(); });
        row.addView(ok, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(no, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(row);
        content.addView(card);
    }

    private void addGrantedCard(SponsorStore.Entry e) {
        LinearLayout card = card();
        card.addView(txt(getString(R.string.sponsor_granted, e.peer), 16));
        card.addView(note(e.limit == 0 ? "تصريح دائم بلا حد — " + e.used + " رسالة مستخدمة"
                : getString(R.string.sponsor_usage, e.used, e.limit, fmt(e.expiry))));
        Button stop = button(getString(R.string.sponsor_revoke));
        stop.setOnClickListener(v -> { SponsorService.revoke(this, e.id); render(); });
        card.addView(stop);
        content.addView(card);
    }


    private void addOutgoingMessageCard(SponsorStore.Entry e) {
        LinearLayout card = card();
        String status;
        if (SponsorStore.PENDING.equals(e.state)) status = "بانتظار موافقة " + e.peer;
        else if (SponsorStore.REJECTED.equals(e.state)) status = "رفض " + e.peer + " الطلب";
        else if ("sent".equals(e.state)) status = "تم الإرسال على حساب " + e.peer;
        else if ("failed".equals(e.state)) status = "تعذّر الإرسال من هاتف " + e.peer;
        else if ("expired".equals(e.state)) status = "انتهت مهلة الموافقة بعد 24 ساعة";
        else status = "وافق " + e.peer + "؛ جارٍ الإرسال";
        card.addView(txt(status, 16));
        card.addView(txt("إلى: " + e.recipient, 14));
        card.addView(note(e.body));
        content.addView(card);
    }

    private void addOutgoingCard(SponsorStore.Entry e, long now) {
        LinearLayout card = card();
        boolean active = e.isActive(now);
        int stateRes = active ? R.string.sponsor_state_active
                : SponsorStore.PENDING.equals(e.state) ? R.string.sponsor_state_pending
                : SponsorStore.REJECTED.equals(e.state) ? R.string.sponsor_state_rejected
                : SponsorStore.REVOKED.equals(e.state) ? R.string.sponsor_state_revoked : R.string.sponsor_state_ended;
        card.addView(txt(getString(R.string.sponsor_outgoing, e.peer, getString(stateRes)), 16));
        if ("sending".equals(e.state)) {
            card.addView(note("جارٍ إرسال طلب التصريح؛ بانتظار تأكيد الشبكة."));
        } else if ("failed".equals(e.state)) {
            card.addView(note("فشل إرسال طلب التصريح. لم يُرسل الطلب إلى الطرف الآخر."));
        } else if (active) {
            card.addView(note(e.limit == 0 ? "تصريح دائم بلا حد — " + e.used + " رسالة مستخدمة"
                    : getString(R.string.sponsor_usage, e.used, e.limit, fmt(e.expiry))));
            card.addView(note("التصريح محفوظ؛ استخدم *711 لإرسال طلب الرسالة عبر المسار المعتمد."));
        } else {
            Button del = button(getString(R.string.sponsor_remove));
            del.setOnClickListener(v -> { new SponsorStore(this).remove(SponsorStore.OUT, e.id); render(); });
            card.addView(del);
        }
        content.addView(card);
    }

    // ---- small view helpers ----
    private String fmt(long t) { return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(t)); }
    private int dp(int v) { return UiResources.dp(this, v); }
    private int col(int id) { return UiResources.color(this, id); }
    private GradientDrawable box(int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill); d.setCornerRadius(radius);
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }
    private TextView txt(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(col(R.color.on_surface));
        return t;
    }
    private TextView note(String s) {
        TextView t = txt(s, 13);
        t.setTextColor(col(R.color.on_surface_variant));
        t.setPadding(0, dp(6), 0, dp(6));
        return t;
    }
    private EditText field(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setInputType(type); e.setTextColor(col(R.color.on_surface));
        e.setHintTextColor(col(R.color.on_surface_variant));
        return e;
    }
    private Button button(String s) {
        Button b = new Button(this);
        b.setText(s);
        return b;
    }
    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(12), dp(16), dp(12));
        c.setBackground(box(col(R.color.card_surface), col(R.color.card_stroke), dp(18)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }
}
