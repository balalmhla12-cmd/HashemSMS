package com.hashem.sms;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import java.util.*;

public class ForwardShareActivity extends AppCompatActivity {
    private static final int REQUEST_CONTACTS=801;
    private static final String EXTRA_BODY="forward_body";
    private Db db;
    private LinearLayout root,toolbar,tabRow,chipRow,list;
    private HorizontalScrollView chipsScroll;
    private EditText search;
    private TextView title,contactsTab,groupsTab,selectAll;
    private boolean searching=false,showGroups=false;
    private final LinkedHashMap<String,String> selected=new LinkedHashMap<>();
    private final ArrayList<Person> contacts=new ArrayList<>(),groups=new ArrayList<>();
    private String query="";
    private int primary,onPrimary,surface,text,muted,outline,container;
    private String body="";

    static final class Person {
        final String name,address; final boolean group;
        Person(String n,String a,boolean g){name=n;address=a;group=g;}
    }

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        UiResources.configureSystemBars(this);
        db=new Db(getApplicationContext());
        body=getIntent().getStringExtra(EXTRA_BODY);
        if(body==null)body="";
        primary=UiResources.color(this,R.color.primary);
        onPrimary=UiResources.color(this,R.color.on_primary);
        surface=UiResources.color(this,R.color.surface);
        text=UiResources.color(this,R.color.on_surface);
        muted=UiResources.color(this,R.color.on_surface_variant);
        outline=UiResources.color(this,R.color.outline);
        container=UiResources.color(this,R.color.primary_container);
        build();
        if(ContextCompat.checkSelfPermission(this,Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED)loadContacts();
        else requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},REQUEST_CONTACTS);
        loadGroups();
        render();
    }

    private GradientDrawable shape(int color,int stroke,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(UiResources.dp(this,radius));
        if(stroke!=0)d.setStroke(UiResources.dp(this,1),stroke);return d;
    }
    private TextView label(String value,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        t.setGravity(Gravity.CENTER);return t;
    }
    private LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w<0?w:UiResources.dp(this,w),h<0?h:UiResources.dp(this,h));}

    private void build(){
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(surface);setContentView(root);
        toolbar=new LinearLayout(this);toolbar.setGravity(Gravity.CENTER_VERTICAL);toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);toolbar.setPadding(UiResources.dp(this,8),0,UiResources.dp(this,8),0);
        toolbar.setBackgroundColor(primary);toolbar.setMinimumHeight(UiResources.dp(this,60));root.addView(toolbar,lp(-1,60));
        buildToolbar(false);
        tabRow=new LinearLayout(this);tabRow.setOrientation(LinearLayout.HORIZONTAL);tabRow.setPadding(UiResources.dp(this,12),UiResources.dp(this,10),UiResources.dp(this,12),UiResources.dp(this,8));root.addView(tabRow,lp(-1,58));
        chipsScroll=new HorizontalScrollView(this);chipsScroll.setHorizontalScrollBarEnabled(false);chipsScroll.setFillViewport(false);
        chipRow=new LinearLayout(this);chipRow.setGravity(Gravity.CENTER_VERTICAL);chipRow.setPadding(UiResources.dp(this,10),UiResources.dp(this,5),UiResources.dp(this,10),UiResources.dp(this,5));
        chipsScroll.addView(chipRow);chipsScroll.setVisibility(View.GONE);root.addView(chipsScroll,lp(-1,56));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);list.setPadding(UiResources.dp(this,12),0,UiResources.dp(this,12),UiResources.dp(this,8));scroll.addView(list);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout bottom=new LinearLayout(this);bottom.setOrientation(LinearLayout.HORIZONTAL);bottom.setGravity(Gravity.CENTER_VERTICAL);bottom.setPadding(UiResources.dp(this,12),UiResources.dp(this,8),UiResources.dp(this,12),UiResources.dp(this,12));root.addView(bottom,lp(-1,68));
        Button cancel=actionButton("إلغاء",false),send=actionButton("إرسال",true);
        LinearLayout.LayoutParams half=new LinearLayout.LayoutParams(0,UiResources.dp(this,48),1);half.setMargins(UiResources.dp(this,4),0,UiResources.dp(this,4),0);
        bottom.addView(cancel,half);bottom.addView(send,half);
        cancel.setOnClickListener(v->setResult(Activity.RESULT_CANCELED));
        cancel.setOnClickListener(v->finish());
        send.setOnClickListener(v->{
            if(selected.isEmpty()){Toast.makeText(this,"حدد مستلماً واحداً على الأقل",Toast.LENGTH_SHORT).show();return;}
            Intent result=new Intent();result.putStringArrayListExtra("forward_recipients",new ArrayList<>(selected.keySet()));
            setResult(Activity.RESULT_OK,result);finish();
        });
    }

    private Button actionButton(String value,boolean filled){
        Button b=new Button(this);b.setText(value);b.setAllCaps(false);b.setTextSize(16);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        b.setTextColor(filled?onPrimary:UiResources.color(this,R.color.primary_variant));
        b.setBackground(shape(filled?primary:container,filled?0:outline,24));b.setStateListAnimator(null);return b;
    }

    private void buildToolbar(boolean searchMode){
        toolbar.removeAllViews();
        if(searchMode){
            TextView close=label("×",30,onPrimary,false);toolbar.addView(close,lp(44,52));
            close.setOnClickListener(v->{searching=false;query="";buildToolbar(false);render();});
            search=new EditText(this);search.setSingleLine(true);search.setTextSize(16);search.setTextColor(onPrimary);search.setHintTextColor(0xCCFFFFFF);
            search.setHint("بحث بالاسم أو الرقم");search.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            search.setGravity(Gravity.CENTER_VERTICAL|Gravity.RIGHT);search.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            toolbar.addView(search,new LinearLayout.LayoutParams(0,UiResources.dp(this,52),1));
            search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){query=s.toString();render();}public void afterTextChanged(Editable e){}});
        }else{
            TextView searchButton=label("⌕",32,onPrimary,false);toolbar.addView(searchButton,lp(48,52));
            searchButton.setOnClickListener(v->{searching=true;buildToolbar(true);search.requestFocus();((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(search,InputMethodManager.SHOW_IMPLICIT);});
            title=label("مشاركة",21,onPrimary,true);toolbar.addView(title,new LinearLayout.LayoutParams(0,UiResources.dp(this,52),1));
        }
        TextView back=label("➜",30,onPrimary,true);toolbar.addView(back,lp(48,52));back.setOnClickListener(v->finish());
    }

    private void loadContacts(){
        contacts.clear();Cursor c=null;HashSet<String> seen=new HashSet<>();
        try{
            Uri uri=ContactsContract.CommonDataKinds.Phone.CONTENT_URI;
            c=getContentResolver().query(uri,new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME+" COLLATE NOCASE ASC");
            if(c!=null)while(c.moveToNext()){
                String name=c.getString(0),number=c.getString(1);if(number==null)continue;
                number=number.trim();if(number.isEmpty())continue;
                String key=number.replaceAll("[\\s()\\-]","");
                if(seen.add(key))contacts.add(new Person(name==null||name.trim().isEmpty()?number:name.trim(),number,false));
            }
        }catch(Exception e){Toast.makeText(this,"تعذر قراءة جهات الاتصال",Toast.LENGTH_SHORT).show();}
        finally{if(c!=null)c.close();}
        render();
    }

    private void loadGroups(){
        groups.clear();Cursor c=null;
        try{c=db.listGroups();while(c.moveToNext())groups.add(new Person(c.getString(c.getColumnIndexOrThrow("name")),String.valueOf(c.getLong(c.getColumnIndexOrThrow("id"))),true));}
        catch(Exception e){android.util.Log.e("HashemSMS","Unable to load forwarding groups",e);}
        finally{if(c!=null)c.close();}
    }

    private void render(){
        if(tabRow==null||list==null)return;
        tabRow.removeAllViews();
        contactsTab=tab("جهات الاتصال",!showGroups);groupsTab=tab("المجموعات",showGroups);
        tabRow.addView(contactsTab,new LinearLayout.LayoutParams(0,UiResources.dp(this,46),1));
        tabRow.addView(groupsTab,new LinearLayout.LayoutParams(0,UiResources.dp(this,46),1));
        contactsTab.setOnClickListener(v->{showGroups=false;render();});groupsTab.setOnClickListener(v->{showGroups=true;render();});
        renderChips();
        list.removeAllViews();
        ArrayList<Person> source=showGroups?groups:contacts;
        String q=query==null?"":query.trim().toLowerCase(Locale.ROOT);
        ArrayList<Person> filtered=new ArrayList<>();
        for(Person p:source)if(q.isEmpty()||p.name.toLowerCase(Locale.ROOT).contains(q)||p.address.toLowerCase(Locale.ROOT).contains(q))filtered.add(p);
        if(!q.isEmpty()&&!showGroups){
            selectAll=label("تحديد الكل  ✓",14,onPrimary,true);selectAll.setBackground(shape(primary,0,22));
            selectAll.setPadding(UiResources.dp(this,14),0,UiResources.dp(this,14),0);
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL|Gravity.LEFT);row.addView(selectAll,lp(-2,38));list.addView(row,lp(-1,46));
            selectAll.setOnClickListener(v->{for(Person p:filtered)selected.put(p.address,p.name);render();});
        }
        if(filtered.isEmpty()){TextView empty=label(showGroups?"لا توجد مجموعات محفوظة":"لا توجد نتائج",15,muted,false);list.addView(empty,lp(-1,90));return;}
        for(Person p:filtered)addPersonRow(p);
    }

    private TextView tab(String value,boolean active){
        TextView t=label(value,15,active?UiResources.color(this,R.color.primary_variant):muted,true);
        t.setBackground(shape(active?container:UiResources.color(this,R.color.surface_variant),active?primary:0,18));return t;
    }

    private void renderChips(){
        chipRow.removeAllViews();chipsScroll.setVisibility(selected.isEmpty()?View.GONE:View.VISIBLE);
        for(Map.Entry<String,String> entry:selected.entrySet()){
            LinearLayout chip=new LinearLayout(this);chip.setGravity(Gravity.CENTER_VERTICAL);chip.setOrientation(LinearLayout.HORIZONTAL);chip.setBackground(shape(container,0,22));chip.setPadding(UiResources.dp(this,9),0,UiResources.dp(this,9),0);
            TextView x=label("×",20,UiResources.color(this,R.color.primary_variant),true);chip.addView(x,lp(22,34));
            TextView name=label(entry.getValue(),13,text,true);name.setMaxWidth(UiResources.dp(this,110));name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);chip.addView(name,lp(-2,34));
            x.setOnClickListener(v->{selected.remove(entry.getKey());render();});
            LinearLayout.LayoutParams cp=lp(-2,38);cp.setMargins(UiResources.dp(this,4),0,UiResources.dp(this,4),0);chipRow.addView(chip,cp);
        }
    }

    private void addPersonRow(Person p){
        boolean checked=p.group?isGroupFullySelected(p):selected.containsKey(p.address);
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setOrientation(LinearLayout.HORIZONTAL);row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView avatar=label(p.group?"👥":p.name.substring(0,1),18,UiResources.color(this,R.color.primary_variant),true);avatar.setBackground(shape(container,0,28));row.addView(avatar,lp(46,46));
        LinearLayout info=new LinearLayout(this);info.setOrientation(LinearLayout.VERTICAL);info.setGravity(Gravity.CENTER_VERTICAL);info.setPadding(UiResources.dp(this,12),0,UiResources.dp(this,8),0);
        TextView name=label(p.name,16,text,true);name.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);info.addView(name,lp(-1,27));
        TextView detail=label(p.group?groupCount(p.address)+" أعضاء":p.address,12,muted,false);detail.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);info.addView(detail,lp(-1,22));
        row.addView(info,new LinearLayout.LayoutParams(0,UiResources.dp(this,60),1));
        TextView check=label(checked?"✓":"○",25,checked?onPrimary:muted,true);if(checked)check.setBackground(shape(primary,0,22));
        row.addView(check,lp(42,42));
        row.setPadding(UiResources.dp(this,5),UiResources.dp(this,5),UiResources.dp(this,5),UiResources.dp(this,5));
        row.setOnClickListener(v->{if(p.group)toggleGroup(p);else togglePerson(p);});
        list.addView(row,lp(-1,68));View line=new View(this);line.setBackgroundColor(UiResources.color(this,R.color.outline));list.addView(line,lp(-1,1));
    }

    private boolean isGroupFullySelected(Person group){
        Cursor c=null;boolean found=false;
        try{
            c=db.groupMembers(Long.parseLong(group.address));
            if(!c.moveToFirst())return false;
            do{String memberAddress=c.getString(c.getColumnIndexOrThrow("address"));if(memberAddress==null||!selected.containsKey(memberAddress))return false;found=true;}while(c.moveToNext());
            return found;
        }catch(Exception e){return false;}
        finally{if(c!=null)c.close();}
    }

    private int groupCount(String id){
        Cursor c=null;try{c=db.groupMembers(Long.parseLong(id));return c.getCount();}catch(Exception e){return 0;}finally{if(c!=null)c.close();}
    }
    private void togglePerson(Person p){if(selected.containsKey(p.address))selected.remove(p.address);else selected.put(p.address,p.name);render();}
    private void toggleGroup(Person group){
        Cursor c=null;try{
            c=db.groupMembers(Long.parseLong(group.address));ArrayList<Person> members=new ArrayList<>();
            while(c.moveToNext()){String a=c.getString(c.getColumnIndexOrThrow("address")),n=c.getString(c.getColumnIndexOrThrow("name"));if(a!=null&&!a.trim().isEmpty())members.add(new Person(n==null||n.trim().isEmpty()?a:n,a,false));}
            boolean all=!members.isEmpty();for(Person p:members)if(!selected.containsKey(p.address)){all=false;break;}
            for(Person p:members){if(all)selected.remove(p.address);else selected.put(p.address,p.name);}
        }catch(Exception e){Toast.makeText(this,"تعذر تحميل أعضاء المجموعة",Toast.LENGTH_SHORT).show();}
        finally{if(c!=null)c.close();}
        render();
    }

    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==REQUEST_CONTACTS){if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)loadContacts();else Toast.makeText(this,"يلزم السماح بقراءة جهات الاتصال لاختيار المستلمين",Toast.LENGTH_LONG).show();}
    }
}
