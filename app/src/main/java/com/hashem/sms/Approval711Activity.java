package com.hashem.sms;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Explicit approval screen for an incoming *711 message. */
public class Approval711Activity extends Activity {
    private String requestId;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);UiResources.configureSystemBars(this);getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        requestId=getIntent().getStringExtra("request_id");
        Approval711Store.Entry e=requestId==null?null:new Approval711Store(this).find(Approval711Store.IN,requestId,null);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(20),dp(20),dp(20),dp(20));root.setBackgroundResource(R.drawable.bg_hashem_gradient);
        TextView title=new TextView(this);title.setText("موافقة على إرسال رسالة");title.setTextSize(22);title.setTextColor(UiResources.color(this,R.color.on_surface));title.setGravity(Gravity.CENTER);root.addView(title);
        ScrollView scroll=new ScrollView(this);TextView details=new TextView(this);details.setTextColor(UiResources.color(this,R.color.on_surface));details.setTextSize(17);details.setPadding(dp(14),dp(18),dp(14),dp(18));
        if(e==null){details.setText("هذا الطلب غير موجود أو سبق التعامل معه.");}else{details.setText("من: "+e.peer+"\n\nنص الرسالة:\n"+e.body+"\n\nإذا وافقت، سيُرسل أحمد الرسالة من هاتفه إلى رقمك. لن تُستخدم شريحتك.");}
        scroll.addView(details);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout actions=new LinearLayout(this);Button yes=new Button(this);yes.setText("موافقة");Button no=new Button(this);no.setText("رفض");
        yes.setOnClickListener(v->finishDecision(true));no.setOnClickListener(v->finishDecision(false));
        actions.addView(yes,new LinearLayout.LayoutParams(0,-2,1));actions.addView(no,new LinearLayout.LayoutParams(0,-2,1));root.addView(actions);
        if(e==null||!Approval711Store.PENDING.equals(e.state)||System.currentTimeMillis()-e.created>86400000L){yes.setEnabled(false);no.setEnabled(false);if(e!=null&&Approval711Store.PENDING.equals(e.state))details.append(" (انتهت صلاحية الطلب)");}
        setContentView(root);
    }
    private void finishDecision(boolean yes){
        boolean sent=Approval711Service.decide(this,requestId,yes);if(!sent){Toast.makeText(this,"تعذّر إرسال الرد أو انتهت صلاحية الطلب؛ حاول مجدداً.",Toast.LENGTH_LONG).show();return;}
        Toast.makeText(this,yes?"تم إرسال الموافقة إلى أحمد":"تم إرسال الرفض إلى أحمد",Toast.LENGTH_SHORT).show();finish();
    }
    private int dp(int n){return UiResources.dp(this,n);}
}
