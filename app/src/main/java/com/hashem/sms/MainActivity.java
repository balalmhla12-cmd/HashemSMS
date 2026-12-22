package com.hashem.sms;
import android.app.*;import android.app.role.RoleManager;import android.telephony.SmsManager;import android.os.*;import android.content.*;import android.content.pm.PackageManager;import android.provider.Telephony;import android.provider.ContactsContract;import android.net.Uri;import android.view.*;import androidx.appcompat.widget.PopupMenu;import android.widget.*;import android.graphics.Typeface;import android.graphics.drawable.GradientDrawable;import java.io.*;import java.util.*;

public class MainActivity extends androidx.appcompat.app.AppCompatActivity{
 BroadcastReceiver smsUpdatedReceiver=new BroadcastReceiver(){@Override public void onReceive(Context context,Intent intent){if(list!=null&&!isFinishing()&&!isDestroyed())onSmsUpdated();}}; boolean smsUpdatedReceiverRegistered=false; boolean basePermissionRequestPending=false;
 LinearLayout root,list,bulkCampaignHistory,headerBand,bulkPickBar; BulkSmsFlow bulkSmsFlow; String pendingBulkNumbers=""; String bulkDraftName="",bulkDraftNumbers="",bulkDraftBody="",bulkDraftGroup="",bulkPickQuery="",bulkGroupQuery=""; boolean bulkReviewExpanded=false,bulkTrackExpanded=false; long bulkTrackCampaignId=0L; ArrayList<String[]> bulkPickAll; final LinkedHashMap<String,String[]> bulkPickSelected=new LinkedHashMap<>(); boolean bulkPickSelectionMode=false,bulkPickDragActive=false,bulkPickDragValue=false; String bulkPickLastDragKey=""; ScrollView bulkPickScroll; LinearLayout bulkPickRows; EditText search,bulkCampaignName,bulkNumbers,bulkBody; Db db; SubscriptionChoiceCallback pendingSubscriptionAction; boolean pendingForceSimPicker=false; int purple; TextView title; int unreadMessageCount=0,failedMessageCount=0; long filterCountGeneration=0; String filter="all",selectedBottomTab="conversations"; int bulkUiStep=0; volatile boolean systemSynced=false; boolean syncStarted=false;
 static final java.util.concurrent.ExecutorService DATA_EXECUTOR=java.util.concurrent.Executors.newSingleThreadExecutor();
 static final java.util.concurrent.ExecutorService IMAGE_EXECUTOR=java.util.concurrent.Executors.newFixedThreadPool(2);
 final HashMap<String,ContactData> contactCache=new HashMap<>(); final android.util.LruCache<String,android.graphics.Bitmap> contactBitmapCache=new android.util.LruCache<String,android.graphics.Bitmap>(50){@Override protected int sizeOf(String key,android.graphics.Bitmap value){return 1;}}; final HashSet<String> contactPhotoPending=new HashSet<>(); final HashSet<String> contactLookupPending=new HashSet<>(); long contactCacheGeneration=0; boolean contactsObserverRegistered=false; final android.os.Handler contactsObserverHandler=new android.os.Handler(android.os.Looper.getMainLooper()); final Runnable contactsObserverDebounceRunnable=()->invalidateContactCaches(); final android.database.ContentObserver contactsObserver=new android.database.ContentObserver(new android.os.Handler(android.os.Looper.getMainLooper())){@Override public void onChange(boolean selfChange){contactsObserverHandler.removeCallbacks(contactsObserverDebounceRunnable);contactsObserverHandler.postDelayed(contactsObserverDebounceRunnable,600);}};
 android.os.Handler contactRefreshHandler=new android.os.Handler(android.os.Looper.getMainLooper()); Runnable contactRefreshRunnable=()->{if(list!=null&&!isFinishing()&&!isDestroyed()){if(bulkSmsFlow!=null&&bulkSmsFlow.step>0)return;if(isThreadListFilter(filter))applyThreadSearch();else render();}};
 FrameLayout contentHost; ScrollView otherScroll; LinearLayout bottomNavigation,conversationSelectionBar; TextView conversationSelectionCount; ImageButton conversationSelectionClose,conversationSelectAll; final LinkedHashSet<String> selectedConversationAddresses=new LinkedHashSet<>(); final ArrayList<String> pendingSelectionUnlockAddresses=new ArrayList<>(); static final int REQUEST_SELECTION_UNLOCK=8043; boolean conversationSelectionMode=false; String conversationSelectionFilter=""; androidx.recyclerview.widget.RecyclerView threadsRecycler,contactsRecycler; TextView emptyThreadsView; ThreadAdapter threadAdapter; ContactsAdapter contactsAdapter; LinearLayout contactsScreen,contactsState; TextView contactsStateText; Button contactsPermissionButton; HorizontalScrollView filtersScroll; ImageButton tabOrderLockButton,tabOrderResetButton; TextView tabOrderResetLabel; boolean tabOrderLocked=true,tabLockButtonTemporarilyVisible=false; final Handler tabLockVisibilityHandler=new Handler(Looper.getMainLooper()); final Runnable hideTabLockRunnable=()->{tabLockButtonTemporarilyVisible=false;if(tabOrderLockButton!=null)tabOrderLockButton.setVisibility(View.GONE);if(tabOrderResetButton!=null)tabOrderResetButton.setVisibility(View.GONE);if(tabOrderResetLabel!=null)tabOrderResetLabel.setVisibility(View.GONE);}; Button composeButton; boolean contactsLoaded=false,contactsLoadInProgress=false,composePermissionPending=false; volatile long contactsGeneration=0; final Handler contactsHandler=new Handler(Looper.getMainLooper()); final Runnable contactsSearchRunnable=()->filterContacts(search==null?"":search.getText().toString()); ArrayList<ContactsLogic.ContactRecord> allContacts=new ArrayList<>();
 final android.os.Handler threadHandler=new android.os.Handler(android.os.Looper.getMainLooper()); Runnable threadRefreshRunnable=()->loadThreadRows(); Runnable searchFilterRunnable=()->applyThreadSearch();
 java.util.concurrent.Future<?> pendingThreadsLoad,pendingFilterTask; volatile long threadGeneration=0,filterGeneration=0; ArrayList<ThreadItem> allThreadItems=new ArrayList<>();
 public void onCreate(Bundle b){super.onCreate(b);restoreBulkDraft();if(b!=null){filter=b.getString("main_filter","all");if("starred".equals(filter)||"rules".equals(filter))filter="all";selectedBottomTab=b.getString("main_bottom_tab","contacts".equals(filter)?"contacts":"more".equals(filter)?"more":"conversations");bulkDraftName=b.getString("bulk_draft_name",bulkDraftName);bulkDraftNumbers=b.getString("bulk_draft_numbers",bulkDraftNumbers);bulkDraftBody=b.getString("bulk_draft_body",bulkDraftBody);}UiResources.configureSystemBars(this);purple=UiResources.color(MainActivity.this,R.color.unread_accent);db=new Db(this);getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){@Override public void handleOnBackPressed(){if(bulkSmsFlow!=null&&bulkSmsFlow.step==2){if(bulkSmsFlow.groupNameField!=null)bulkSmsFlow.groupName=bulkSmsFlow.groupNameField.getText().toString().trim();if(bulkSmsFlow.campaignNameField!=null)bulkSmsFlow.campaignName=bulkSmsFlow.campaignNameField.getText().toString().trim();bulkSmsFlow.step=1;bulkSmsFlow.render();return;}if(bulkUiStep==3&&bulkSmsFlow!=null){returnToBulkReview();return;}if(bulkSmsFlow!=null&&bulkSmsFlow.step==1){bulkSmsFlow.step=0;bulkSmsFlow.render();bulkUiStep=0;render();return;}if(conversationSelectionMode){clearConversationSelection();return;}if(!"all".equals(filter)||!"conversations".equals(selectedBottomTab)){filter="all";selectedBottomTab="conversations";render();return;}finish();}});build();if(b!=null){search.setText(b.getString("main_search",""));search.setVisibility(View.VISIBLE);}requestPermissionsIfNeeded();}
 TextView tv(String s,int sp){TextView t=new TextView(this);try{t.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this,R.font.almarai_regular));}catch(Exception ignored){}t.setText(s);t.setTextSize(sp);t.setTextColor(UiResources.color(MainActivity.this,R.color.on_surface));int p=UiResources.dp(this,12);t.setPadding(UiResources.dp(this,18),p,UiResources.dp(this,18),p);t.setGravity(Gravity.CENTER_VERTICAL);return t;}
 GradientDrawable rounded(int color,int strokeColor,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);if(strokeColor!=0)d.setStroke(1,strokeColor);return d;}
 void styleScreenCard(LinearLayout card){int pad=UiResources.dp(this,12);card.setPadding(pad,pad,pad,pad);card.setBackground(rounded(UiResources.color(this,R.color.card_surface),UiResources.color(this,R.color.card_stroke),UiResources.dp(this,18)));}
 ImageButton headerIconButton(int iconRes,String description){ImageButton b=new ImageButton(this);b.setImageResource(iconRes);b.setContentDescription(description);b.setScaleType(ImageView.ScaleType.CENTER);b.setColorFilter(UiResources.color(MainActivity.this,R.color.primary_variant));b.setPadding(0,0,0,0);b.setBackground(rounded(UiResources.color(MainActivity.this,R.color.surface_variant),0,24));b.setStateListAnimator(null);int size=(int)(getResources().getDisplayMetrics().density*44);b.setLayoutParams(new LinearLayout.LayoutParams(size,size));return b;}
 Button button(String label){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(14);try{b.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this,R.font.almarai_bold));}catch(Exception ignored){b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);}b.setTextColor(UiResources.color(MainActivity.this,R.color.primary_variant));b.setPadding(UiResources.dp(this,16),UiResources.dp(this,8),UiResources.dp(this,16),UiResources.dp(this,8));b.setBackground(rounded(UiResources.color(MainActivity.this,R.color.primary_container),UiResources.color(MainActivity.this,R.color.outline),28));b.setStateListAnimator(null);return b;}
 @Override protected void onResume(){super.onResume();SponsorService.expirePending(this);AlarmScheduler.resolvePendingExactAlarm(this);requestNotificationPermissionIfNeeded();registerSmsUpdatedReceiver();registerContactsObserver();if(db!=null){if(list!=null&&(bulkSmsFlow==null||bulkSmsFlow.step==0))render();startSystemSyncInBackground();}}
 static final String BULK_DRAFT_PREFS="hashem_bulk_draft";
 void saveBulkDraft(){getSharedPreferences(BULK_DRAFT_PREFS,MODE_PRIVATE).edit().putString("campaign_name",bulkDraftName).putString("recipient_numbers",bulkDraftNumbers).putString("message_body",bulkDraftBody).apply();}
 void restoreBulkDraft(){android.content.SharedPreferences p=getSharedPreferences(BULK_DRAFT_PREFS,MODE_PRIVATE);bulkDraftName=p.getString("campaign_name","");bulkDraftNumbers=p.getString("recipient_numbers","");bulkDraftBody=p.getString("message_body","");}
 @Override protected void onSaveInstanceState(Bundle out){saveBulkDraft();super.onSaveInstanceState(out);out.putString("main_filter",filter);out.putString("main_bottom_tab",selectedBottomTab);out.putString("main_search",search==null?"":search.getText().toString());out.putBoolean("main_search_visible",search!=null&&search.getVisibility()==View.VISIBLE);out.putString("bulk_draft_name",bulkDraftName);out.putString("bulk_draft_numbers",bulkDraftNumbers);out.putString("bulk_draft_body",bulkDraftBody);}

 @Override protected void onPause(){saveBulkDraft();unregisterContactsObserver();unregisterSmsUpdatedReceiver();super.onPause();}
 void registerContactsObserver(){if(contactsObserverRegistered)return;try{getContentResolver().registerContentObserver(ContactsContract.Contacts.CONTENT_URI,true,contactsObserver);contactsObserverRegistered=true;}catch(Exception e){android.util.Log.e("HashemSMS","Unable to register contacts observer",e);}}
 void unregisterContactsObserver(){if(!contactsObserverRegistered)return;try{getContentResolver().unregisterContentObserver(contactsObserver);}catch(Exception e){android.util.Log.e("HashemSMS","Unable to unregister contacts observer",e);}finally{contactsObserverRegistered=false;}}
 void invalidateContactCaches(){ConversationListCache.invalidateAll();synchronized(contactCache){contactCache.clear();contactCacheGeneration++;}synchronized(contactBitmapCache){contactBitmapCache.evictAll();}synchronized(contactPhotoPending){contactPhotoPending.clear();}synchronized(contactLookupPending){contactLookupPending.clear();}contactsLoaded=false;contactsLoadInProgress=false;contactsGeneration++;if(list!=null&&!isFinishing()&&!isDestroyed()){if(isThreadListFilter(filter))loadThreadRows();else render();}}
 @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag") void registerSmsUpdatedReceiver(){if(smsUpdatedReceiverRegistered)return;IntentFilter filter=new IntentFilter(SmsReceiver.ACTION_SMS_UPDATED);if(Build.VERSION.SDK_INT>=33)registerReceiver(smsUpdatedReceiver,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(smsUpdatedReceiver,filter);smsUpdatedReceiverRegistered=true;}
 void unregisterSmsUpdatedReceiver(){if(!smsUpdatedReceiverRegistered)return;try{unregisterReceiver(smsUpdatedReceiver);}catch(IllegalArgumentException e){android.util.Log.e("HashemSMS","SMS update receiver was not registered",e);}finally{smsUpdatedReceiverRegistered=false;}}
 void startSystemSyncInBackground(){if(syncStarted||systemSynced||!getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(this)))return;syncStarted=true;new Thread(()->{boolean ok=syncSystemMessages();if(isFinishing()||isDestroyed())return;runOnUiThread(()->{if(ok){systemSynced=true;if(list!=null)render();}else syncStarted=false;});},"hashem-sms-sync").start();}
 boolean syncSystemMessages(){
  if(!getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(this)))return false;
  android.database.Cursor c=null;boolean ok=false;
  android.content.SharedPreferences prefs=getSharedPreferences("sms_sync",MODE_PRIVATE);
  long lastSync=prefs.getLong("last_successful_sync",0L);
  String selection=lastSync>0?Telephony.Sms.DATE+">=?":null;
  String[] args=lastSync>0?new String[]{String.valueOf(Math.max(0,lastSync-120000L))}:null;
  try{
   c=getContentResolver().query(Telephony.Sms.CONTENT_URI,new String[]{Telephony.Sms._ID,Telephony.Sms.ADDRESS,Telephony.Sms.BODY,Telephony.Sms.TYPE,Telephony.Sms.DATE,Telephony.Sms.READ},selection,args,Telephony.Sms.DATE+" DESC");
   if(c!=null){
    ArrayList<Object[]> batch=new ArrayList<>(500);
    while(c.moveToNext()){
     batch.add(new Object[]{c.getLong(0),c.getString(1),c.getString(2),c.getInt(3),c.getLong(4),c.getInt(5)});
     if(batch.size()==500){if(!db.importSystemMessageBatch(batch))return false;batch.clear();}
    }
    if(!batch.isEmpty()&&!db.importSystemMessageBatch(batch))return false;
    ok=true;
   }else android.util.Log.e("HashemSMS","Android SMS provider query returned null during sync");
  }catch(Exception e){android.util.Log.e("HashemSMS","System SMS synchronization failed",e);ok=false;}
  finally{try{if(c!=null)c.close();}catch(Exception e){android.util.Log.e("HashemSMS","Failed to close Android SMS provider cursor",e);}}
  if(ok)prefs.edit().putLong("last_successful_sync",System.currentTimeMillis()).apply();
  return ok;
 }
 @android.annotation.SuppressLint("RtlHardcoded")
 void build(){
  root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(0,0,0,UiResources.dp(this,8));root.setBackgroundColor(UiResources.color(this,R.color.surface));
  LinearLayout bar=new LinearLayout(this);bar.setOrientation(LinearLayout.HORIZONTAL);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(0,0,0,UiResources.dp(this,14));
  LinearLayout brand=new LinearLayout(this);brand.setOrientation(LinearLayout.VERTICAL);brand.setMinimumWidth(0);
  title=tv("هاشم SMS",22);try{title.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this,R.font.almarai_extrabold));}catch(Exception ignored){title.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));}android.text.SpannableString brandTitle=new android.text.SpannableString("هاشم SMS");brandTitle.setSpan(new android.text.style.ForegroundColorSpan(UiResources.color(MainActivity.this,R.color.on_surface)),0,4,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);brandTitle.setSpan(new android.text.style.ForegroundColorSpan(UiResources.color(MainActivity.this,R.color.on_surface)),5,8,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);title.setText(brandTitle);title.setSingleLine(true);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setIncludeFontPadding(false);title.setPadding(UiResources.dp(this,2),0,UiResources.dp(this,2),0);
  TextView subtitle=tv("تواصل أسهل .. دائماً",12);subtitle.setTextColor(UiResources.color(MainActivity.this,R.color.on_surface_variant));subtitle.setSingleLine(true);subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);subtitle.setPadding(2,1,2,0);
  brand.addView(title);brand.addView(subtitle);bar.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
  LinearLayout headerActions=new LinearLayout(this);headerActions.setOrientation(LinearLayout.HORIZONTAL);headerActions.setGravity(Gravity.CENTER_VERTICAL);
  ImageButton menuAction=headerIconButton(R.drawable.ic_menu,"القائمة");
  
  menuAction.setOnClickListener(v->{clearConversationSelection();filter="more";selectedBottomTab="more";render();});
  for(ImageButton hb:new ImageButton[]{menuAction}){hb.setBackground(rounded(UiResources.color(MainActivity.this,R.color.surface_variant),0,UiResources.dp(this,14)));LinearLayout.LayoutParams hbp=(LinearLayout.LayoutParams)hb.getLayoutParams();hbp.setMarginStart(UiResources.dp(this,8));hb.setLayoutParams(hbp);}headerActions.addView(menuAction);bar.addView(headerActions);bar.setTag("hashem_header_bar");headerBand=new LinearLayout(this);headerBand.setOrientation(LinearLayout.VERTICAL);headerBand.setBackgroundColor(android.graphics.Color.TRANSPARENT);headerBand.setPadding(UiResources.dp(this,16),UiResources.dp(this,20),UiResources.dp(this,16),UiResources.dp(this,14));headerBand.addView(bar,new LinearLayout.LayoutParams(-1,-2));root.addView(headerBand,new LinearLayout.LayoutParams(-1,-2));
  search=new EditText(this);search.setHint("ابحث في المحادثات أو الأرقام");search.setSingleLine();search.setTextSize(14);search.setPadding(UiResources.dp(this,16),0,UiResources.dp(this,16),0);search.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);search.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);search.setBackground(rounded(UiResources.color(MainActivity.this,R.color.surface_variant),0,UiResources.dp(this,22)));android.graphics.drawable.Drawable searchIcon=androidx.core.content.ContextCompat.getDrawable(this,R.drawable.ic_search);if(searchIcon!=null){searchIcon=searchIcon.mutate();searchIcon.setColorFilter(UiResources.color(this,R.color.on_surface_variant),android.graphics.PorterDuff.Mode.SRC_IN);int searchIconSize=UiResources.dp(this,18);searchIcon.setBounds(0,0,searchIconSize,searchIconSize);search.setCompoundDrawablesRelative(searchIcon,null,null,null);}search.setCompoundDrawablePadding(UiResources.dp(this,10));search.setTextColor(UiResources.color(this,R.color.on_surface));search.setHintTextColor(UiResources.color(this,R.color.on_surface_variant));search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int d){}public void onTextChanged(CharSequence s,int a,int b,int c){onSearchChanged();}public void afterTextChanged(android.text.Editable e){}});LinearLayout.LayoutParams searchLp=new LinearLayout.LayoutParams(-1,UiResources.dp(this,44));headerBand.addView(search,searchLp);
  LinearLayout tabs=new LinearLayout(this);tabs.setOrientation(LinearLayout.HORIZONTAL);tabs.setGravity(Gravity.CENTER_VERTICAL);tabs.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);String[] ts={getString(R.string.chip_all),getString(R.string.chip_unread),"لم يتم الإرسال",getString(R.string.chip_bulk),getString(R.string.chip_unknown),"مجدولة"};String[] fs={"all","unread","failed","bulk","unknown","scheduled"};int[] tabIcons={R.drawable.ic_chip_all,R.drawable.ic_chip_eye,R.drawable.ic_chip_warning,R.drawable.ic_group,R.drawable.ic_block,R.drawable.ic_schedule};
  ArrayList<String> savedTabOrder=loadTabOrder(fs);
  for(String tabKey:savedTabOrder){int i=Arrays.asList(fs).indexOf(tabKey);if(i<0)continue;Button x=button(ts[i]);final String f=fs[i];x.setOnClickListener(v->{filter=f;selectedBottomTab="conversations";render();});x.setTag(f);x.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);x.setTextDirection(View.TEXT_DIRECTION_RTL);android.graphics.drawable.Drawable tabIcon=androidx.core.content.ContextCompat.getDrawable(this,tabIcons[i]);if(tabIcon!=null){tabIcon=tabIcon.mutate();tabIcon.setTint(UiResources.color(this,R.color.primary_variant));tabIcon.setBounds(0,0,UiResources.dp(this,16),UiResources.dp(this,16));x.setCompoundDrawablesRelative(tabIcon,null,null,null);x.setCompoundDrawablePadding(UiResources.dp(this,5));}x.setMinWidth(0);x.setTextSize(12);x.setMaxLines(1);x.setSingleLine(true);x.setEllipsize(android.text.TextUtils.TruncateAt.END);x.setPadding(UiResources.dp(this,10),0,UiResources.dp(this,10),0);LinearLayout.LayoutParams xp=new LinearLayout.LayoutParams(-2,UiResources.dp(this,34));xp.setMargins(0,0,UiResources.dp(this,6),0);tabs.addView(x,xp);installTabDragHandlers(x,tabs);}
  filtersScroll=new HorizontalScrollView(this);filtersScroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);filtersScroll.setHorizontalScrollBarEnabled(false);filtersScroll.setClipToPadding(false);filtersScroll.addView(tabs);
  LinearLayout filterBar=new LinearLayout(this);filterBar.setOrientation(LinearLayout.HORIZONTAL);filterBar.setGravity(Gravity.TOP|Gravity.LEFT);filterBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);filterBar.setPadding(UiResources.dp(this,8),UiResources.dp(this,7),UiResources.dp(this,8),UiResources.dp(this,7));filterBar.setBackground(rounded(UiResources.color(this,R.color.surface_variant),0,UiResources.dp(this,16)));
  tabOrderLockButton=new ImageButton(this);tabOrderLockButton.setImageResource(R.drawable.ic_lock);tabOrderLockButton.setScaleType(ImageView.ScaleType.CENTER);tabOrderLockButton.setContentDescription("قفل ترتيب التبويبات");tabOrderLockButton.setPadding(0,0,0,0);tabOrderLockButton.setStateListAnimator(null);LinearLayout.LayoutParams lockLp=new LinearLayout.LayoutParams(UiResources.dp(this,24),UiResources.dp(this,24));lockLp.setMargins(0,UiResources.dp(this,1),UiResources.dp(this,6),0);tabOrderLockButton.setLayoutParams(lockLp);tabOrderLockButton.setVisibility(View.GONE);tabOrderLockButton.setOnClickListener(v->{tabOrderLocked=!tabOrderLocked;updateTabOrderLockButton();});filterBar.addView(tabOrderLockButton,lockLp);tabOrderResetLabel=new TextView(this);tabOrderResetLabel.setText("إعادة الافتراضي");tabOrderResetLabel.setTextSize(10);tabOrderResetLabel.setTextColor(UiResources.color(this,R.color.on_surface_variant));tabOrderResetLabel.setGravity(Gravity.CENTER);tabOrderResetLabel.setPadding(UiResources.dp(this,2),0,UiResources.dp(this,2),0);tabOrderResetLabel.setContentDescription("إعادة ترتيب التبويبات إلى الوضع الافتراضي");LinearLayout.LayoutParams resetLabelLp=new LinearLayout.LayoutParams(-2,UiResources.dp(this,24));resetLabelLp.setMargins(0,UiResources.dp(this,1),UiResources.dp(this,2),0);tabOrderResetLabel.setVisibility(View.GONE);tabOrderResetLabel.setOnClickListener(v->resetTabOrderToDefault());filterBar.addView(tabOrderResetLabel,resetLabelLp);tabOrderResetButton=new ImageButton(this);tabOrderResetButton.setImageResource(android.R.drawable.ic_menu_revert);tabOrderResetButton.setScaleType(ImageView.ScaleType.CENTER);tabOrderResetButton.setColorFilter(UiResources.color(this,R.color.on_surface_variant));tabOrderResetButton.setContentDescription("إعادة الافتراضي");tabOrderResetButton.setPadding(0,0,0,0);tabOrderResetButton.setBackgroundColor(android.graphics.Color.TRANSPARENT);tabOrderResetButton.setStateListAnimator(null);LinearLayout.LayoutParams resetButtonLp=new LinearLayout.LayoutParams(UiResources.dp(this,22),UiResources.dp(this,24));resetButtonLp.setMargins(0,UiResources.dp(this,1),UiResources.dp(this,5),0);tabOrderResetButton.setVisibility(View.GONE);tabOrderResetButton.setOnClickListener(v->resetTabOrderToDefault());filterBar.addView(tabOrderResetButton,resetButtonLp);
  LinearLayout.LayoutParams tabsLp=new LinearLayout.LayoutParams(0,UiResources.dp(this,40),1f);filterBar.addView(filtersScroll,tabsLp);root.addView(filterBar,new LinearLayout.LayoutParams(-1,-2));updateTabOrderLockButton();filtersScroll.post(()->filtersScroll.fullScroll(View.FOCUS_RIGHT));
  buildConversationSelectionBar();

  list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);otherScroll=new ScrollView(this);otherScroll.setFillViewport(true);otherScroll.addView(list);contentHost=new FrameLayout(this);contentHost.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);contentHost.addView(otherScroll,new FrameLayout.LayoutParams(-1,-1));
   threadsRecycler=new androidx.recyclerview.widget.RecyclerView(this);threadsRecycler.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(this));threadAdapter=new ThreadAdapter();threadsRecycler.setAdapter(threadAdapter);contentHost.addView(threadsRecycler,new FrameLayout.LayoutParams(-1,-1));
   emptyThreadsView=tv("لا توجد محادثات في هذا القسم",18);emptyThreadsView.setGravity(Gravity.CENTER);contentHost.addView(emptyThreadsView,new FrameLayout.LayoutParams(-1,-1));contactsScreen=new LinearLayout(this);contactsScreen.setOrientation(LinearLayout.VERTICAL);contactsScreen.setVisibility(View.GONE);TextView contactsHeading=tv("جهات الاتصال",21);contactsScreen.addView(contactsHeading,new LinearLayout.LayoutParams(-1,-2));TextView contactsSubtitle=tv("اختر جهة اتصال لبدء محادثة",13);contactsSubtitle.setTextColor(UiResources.color(this,R.color.on_surface_variant));contactsScreen.addView(contactsSubtitle,new LinearLayout.LayoutParams(-1,-2));contactsState=new LinearLayout(this);contactsState.setOrientation(LinearLayout.VERTICAL);contactsState.setGravity(Gravity.CENTER);contactsState.setPadding(20,20,20,20);contactsStateText=tv("",15);contactsStateText.setGravity(Gravity.CENTER);contactsState.addView(contactsStateText,new LinearLayout.LayoutParams(-1,-2));contactsPermissionButton=button("منح الإذن");contactsPermissionButton.setOnClickListener(v->onContactsPermissionAction());contactsState.addView(contactsPermissionButton,new LinearLayout.LayoutParams(-1,-2));contactsScreen.addView(contactsState,new LinearLayout.LayoutParams(-1,-2));contactsRecycler=new androidx.recyclerview.widget.RecyclerView(this);contactsRecycler.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(this));contactsAdapter=new ContactsAdapter();contactsRecycler.setAdapter(contactsAdapter);contactsScreen.addView(contactsRecycler,new LinearLayout.LayoutParams(-1,0,1));contentHost.addView(contactsScreen,new FrameLayout.LayoutParams(-1,-1));
  composeButton=button("＋");composeButton.setTextSize(28);composeButton.setTextColor(UiResources.color(this,R.color.on_primary));composeButton.setGravity(Gravity.CENTER);composeButton.setPadding(0,0,0,0);composeButton.setMinWidth(0);composeButton.setMinimumWidth(0);composeButton.setMinHeight(0);composeButton.setMinimumHeight(0);composeButton.setContentDescription(getString(R.string.compose_start));
  GradientDrawable fabBackground=new GradientDrawable();fabBackground.setShape(GradientDrawable.OVAL);fabBackground.setColor(UiResources.color(this,R.color.fab));fabBackground.setStroke(UiResources.dp(this,1),UiResources.color(this,R.color.search_border));composeButton.setBackground(fabBackground);composeButton.setElevation(UiResources.dp(this,6));composeButton.setOnClickListener(v->openNewConversationScreen());
  FrameLayout.LayoutParams fabLp=new FrameLayout.LayoutParams(UiResources.dp(this,56),UiResources.dp(this,56),Gravity.BOTTOM|Gravity.START);fabLp.setMargins(0,0,UiResources.dp(this,16),UiResources.dp(this,14));contentHost.addView(composeButton,fabLp);
  LinearLayout.LayoutParams contentLp=new LinearLayout.LayoutParams(-1,0,1);contentLp.setMargins(UiResources.dp(this,8),0,UiResources.dp(this,8),0);root.addView(contentHost,contentLp);buildBottomNavigation();setContentView(root);render();
 }
 void buildConversationSelectionBar(){conversationSelectionBar=new LinearLayout(this);conversationSelectionBar.setOrientation(LinearLayout.HORIZONTAL);conversationSelectionBar.setGravity(Gravity.CENTER_VERTICAL);conversationSelectionBar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);conversationSelectionBar.setPadding(UiResources.dp(this,8),0,UiResources.dp(this,8),0);conversationSelectionBar.setBackground(rounded(UiResources.color(this,R.color.surface_variant),UiResources.color(this,R.color.card_stroke),UiResources.dp(this,12)));conversationSelectionBar.setVisibility(View.GONE);conversationSelectionClose=new ImageButton(this);conversationSelectionClose.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);conversationSelectionClose.setContentDescription("إلغاء التحديد");conversationSelectionClose.setBackgroundColor(android.graphics.Color.TRANSPARENT);conversationSelectionClose.setColorFilter(UiResources.color(this,R.color.on_surface));conversationSelectionClose.setOnClickListener(v->clearConversationSelection());conversationSelectionBar.addView(conversationSelectionClose,new LinearLayout.LayoutParams(UiResources.dp(this,34),UiResources.dp(this,34)));conversationSelectionCount=tv("0",12);conversationSelectionCount.setGravity(Gravity.CENTER);conversationSelectionCount.setPadding(0,0,0,0);conversationSelectionBar.addView(conversationSelectionCount,new LinearLayout.LayoutParams(UiResources.dp(this,34),-2));conversationSelectAll=new ImageButton(this);conversationSelectAll.setImageResource(android.R.drawable.checkbox_on_background);conversationSelectAll.setContentDescription("تحديد الكل");conversationSelectAll.setBackgroundColor(android.graphics.Color.TRANSPARENT);conversationSelectAll.setColorFilter(UiResources.color(this,R.color.primary));conversationSelectAll.setOnClickListener(v->toggleSelectAllConversations());conversationSelectionBar.addView(conversationSelectAll,new LinearLayout.LayoutParams(UiResources.dp(this,34),UiResources.dp(this,34)));conversationSelectionBar.addView(selectionActionButton(android.R.drawable.ic_menu_myplaces,"تثبيت",v->toggleSelectedPinned()),new LinearLayout.LayoutParams(UiResources.dp(this,30),UiResources.dp(this,34)));conversationSelectionBar.addView(selectionActionButton(android.R.drawable.ic_menu_save,"أرشفة",v->toggleSelectedArchived()),new LinearLayout.LayoutParams(UiResources.dp(this,30),UiResources.dp(this,34)));conversationSelectionBar.addView(selectionActionButton(android.R.drawable.ic_lock_lock,"قفل",v->toggleSelectedLocked()),new LinearLayout.LayoutParams(UiResources.dp(this,30),UiResources.dp(this,34)));conversationSelectionBar.addView(selectionActionButton(android.R.drawable.ic_menu_delete,"حذف",v->confirmDeleteSelectedConversations()),new LinearLayout.LayoutParams(UiResources.dp(this,30),UiResources.dp(this,34)));conversationSelectionBar.addView(selectionActionButton(android.R.drawable.ic_menu_more,"المزيد",v->showSelectedConversationMore(v)),new LinearLayout.LayoutParams(UiResources.dp(this,30),UiResources.dp(this,34)));root.addView(conversationSelectionBar,new LinearLayout.LayoutParams(-1,UiResources.dp(this,42)));}
 void buildBottomNavigation(){
  bottomNavigation=new LinearLayout(this);bottomNavigation.setOrientation(LinearLayout.HORIZONTAL);bottomNavigation.setGravity(Gravity.CENTER);bottomNavigation.setPadding(UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,2));bottomNavigation.setBackground(rounded(UiResources.color(this,R.color.card_surface),UiResources.color(this,R.color.card_stroke),24));
  addNavigationItem("المحادثات","conversations",R.drawable.ic_nav_messages);
  addNavigationItem("جهات الاتصال","contacts",R.drawable.ic_nav_contacts);
  
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,UiResources.dp(this,52));lp.setMargins(UiResources.dp(this,8),UiResources.dp(this,8),UiResources.dp(this,8),0);root.addView(bottomNavigation,lp);
 }
 void addNavigationItem(String label,String destination,int iconRes){
  LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.VERTICAL);item.setGravity(Gravity.CENTER);item.setPadding(UiResources.dp(this,4),UiResources.dp(this,2),UiResources.dp(this,4),UiResources.dp(this,2));
  ImageView icon=new ImageView(this);icon.setImageResource(iconRes);icon.setContentDescription(label);icon.setColorFilter(UiResources.color(this,R.color.primary_variant));icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);LinearLayout.LayoutParams iconLp=new LinearLayout.LayoutParams(UiResources.dp(this,24),UiResources.dp(this,24));iconLp.bottomMargin=2;
  TextView text= new TextView(this);text.setText(label);text.setTextSize(11);try{text.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this,R.font.almarai_bold));}catch(Exception ignored){}text.setGravity(Gravity.CENTER);text.setTextColor(UiResources.color(this,R.color.on_surface_variant));
  item.addView(icon,iconLp);item.addView(text);item.setBackground(rounded(UiResources.color(this,R.color.card_surface),0,22));item.setOnClickListener(v->{selectedBottomTab=destination;filter=destination.equals("conversations")?"all":destination;updateBottomNavigation();render();});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.setMargins(UiResources.dp(this,3),0,UiResources.dp(this,3),0);bottomNavigation.addView(item,lp);item.setTag(destination);
 }
 ArrayList<String> loadTabOrder(String[] defaultKeys){android.content.SharedPreferences prefs=getSharedPreferences("main_tab_preferences",MODE_PRIVATE);String stored=prefs.getString("order","");ArrayList<String> result=new ArrayList<>();if(!stored.trim().isEmpty()){for(String key:stored.split(",")){for(String allowed:defaultKeys){if(allowed.equals(key)&&!result.contains(key)){result.add(key);break;}}}}for(String key:defaultKeys)if(!result.contains(key))result.add(key);return result;}
 void saveTabOrder(LinearLayout row){StringBuilder order=new StringBuilder();for(int i=0;i<row.getChildCount();i++){Object tag=row.getChildAt(i).getTag();if(tag==null)continue;if(order.length()>0)order.append(',');order.append(tag.toString());}getSharedPreferences("main_tab_preferences",MODE_PRIVATE).edit().putString("order",order.toString()).apply();}
 void updateTabOrderLockButton(){if(tabOrderLockButton==null)return;tabOrderLockButton.setImageResource(tabOrderLocked?R.drawable.ic_lock:R.drawable.ic_lock_open);tabOrderLockButton.setContentDescription(tabOrderLocked?"فتح ترتيب التبويبات":"قفل ترتيب التبويبات");tabOrderLockButton.setColorFilter(UiResources.color(this,tabOrderLocked?R.color.primary_variant:R.color.on_surface));tabOrderLockButton.setBackgroundColor(android.graphics.Color.TRANSPARENT);updateTabOrderResetVisibility();}
  void updateTabOrderResetVisibility(){int visibility=tabLockButtonTemporarilyVisible&&!tabOrderLocked&&filtersScroll!=null&&filtersScroll.getVisibility()==View.VISIBLE?View.VISIBLE:View.GONE;if(tabOrderResetButton!=null)tabOrderResetButton.setVisibility(visibility);if(tabOrderResetLabel!=null)tabOrderResetLabel.setVisibility(visibility);}
  void resetTabOrderToDefault(){if(tabOrderLocked)return;if(filtersScroll==null||filtersScroll.getChildCount()==0||!(filtersScroll.getChildAt(0) instanceof LinearLayout))return;LinearLayout row=(LinearLayout)filtersScroll.getChildAt(0);String[] defaults={"all","unread","failed","bulk","unknown","scheduled"};HashMap<String,View> tabs=new HashMap<>();for(int i=0;i<row.getChildCount();i++){View child=row.getChildAt(i);Object tag=child.getTag();if(tag!=null)tabs.put(tag.toString(),child);}getSharedPreferences("main_tab_preferences",MODE_PRIVATE).edit().remove("order").apply();row.removeAllViews();for(String key:defaults){View tab=tabs.get(key);if(tab!=null)row.addView(tab);}updateFilterTabs();}
 void showTabOrderLockTemporarily(){if(tabOrderLockButton==null||filtersScroll==null||filtersScroll.getVisibility()!=View.VISIBLE)return;tabLockButtonTemporarilyVisible=true;tabOrderLockButton.setVisibility(View.VISIBLE);updateTabOrderResetVisibility();tabLockVisibilityHandler.removeCallbacks(hideTabLockRunnable);tabLockVisibilityHandler.postDelayed(hideTabLockRunnable,5L*60L*1000L);}
 void installTabDragHandlers(Button tab,LinearLayout row){tab.setOnLongClickListener(v->{showTabOrderLockTemporarily();if(tabOrderLocked){Toast.makeText(MainActivity.this,"شريط التبويبات مقفل",Toast.LENGTH_SHORT).show();return true;}row.setBackground(rounded(UiResources.color(MainActivity.this,R.color.primary_container),UiResources.color(MainActivity.this,R.color.primary),UiResources.dp(MainActivity.this,16)));v.setScaleX(1.04f);v.setScaleY(1.04f);v.setElevation(UiResources.dp(MainActivity.this,6));Toast.makeText(MainActivity.this,"وضع ترتيب التبويبات: اسحب التبويب إلى موضعه",Toast.LENGTH_SHORT).show();android.content.ClipData data=android.content.ClipData.newPlainText("tab_order",String.valueOf(v.getTag()));View.DragShadowBuilder shadow=new View.DragShadowBuilder(v);boolean started=v.startDragAndDrop(data,shadow,v,0);if(!started){v.setScaleX(1f);v.setScaleY(1f);v.setElevation(0f);row.setBackgroundColor(android.graphics.Color.TRANSPARENT);}return true;});tab.setOnDragListener((target,event)->{if(tabOrderLocked)return false;switch(event.getAction()){case android.view.DragEvent.ACTION_DRAG_STARTED:return event.getClipDescription()!=null&&event.getClipDescription().hasMimeType(android.content.ClipDescription.MIMETYPE_TEXT_PLAIN);case android.view.DragEvent.ACTION_DRAG_ENTERED:target.setAlpha(0.65f);return true;case android.view.DragEvent.ACTION_DRAG_EXITED:target.setAlpha(1f);return true;case android.view.DragEvent.ACTION_DROP:target.setAlpha(1f);View dragged=(View)event.getLocalState();if(dragged==null||dragged==target||dragged.getParent()!=row)return true;row.removeView(dragged);int targetIndex=row.indexOfChild(target);boolean insertBefore=row.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL?event.getX()>=target.getWidth()/2f:event.getX()<target.getWidth()/2f;if(!insertBefore)targetIndex++;targetIndex=Math.max(0,Math.min(targetIndex,row.getChildCount()));row.addView(dragged,targetIndex);saveTabOrder(row);updateFilterTabs();return true;case android.view.DragEvent.ACTION_DRAG_ENDED:target.setAlpha(1f);View finished=(View)event.getLocalState();if(finished!=null){finished.setAlpha(1f);finished.setScaleX(1f);finished.setScaleY(1f);finished.setElevation(0f);}row.setBackgroundColor(android.graphics.Color.TRANSPARENT);return true;default:return true;}});}
 static class RoundedCountSpan extends android.text.style.ReplacementSpan{
  final int textColor,backgroundColor,padH,padV,radius;RoundedCountSpan(int textColor,int backgroundColor,int padH,int padV,int radius){this.textColor=textColor;this.backgroundColor=backgroundColor;this.padH=padH;this.padV=padV;this.radius=radius;}
  @Override public int getSize(android.graphics.Paint paint,CharSequence text,int start,int end,android.graphics.Paint.FontMetricsInt fm){if(fm!=null){android.graphics.Paint.FontMetricsInt metrics=paint.getFontMetricsInt();fm.ascent=metrics.ascent-padV;fm.descent=metrics.descent+padV;fm.top=metrics.top-padV;fm.bottom=metrics.bottom+padV;}return (int)Math.ceil(paint.measureText(text,start,end))+padH*2;}
  @Override public void draw(android.graphics.Canvas canvas,CharSequence text,int start,int end,float x,int top,int y,int bottom,android.graphics.Paint paint){float width=paint.measureText(text,start,end);float centerY=(top+bottom)/2f;android.graphics.Paint.Style oldStyle=paint.getStyle();int oldColor=paint.getColor();android.graphics.Paint.Align oldAlign=paint.getTextAlign();canvas.drawRoundRect(x,centerY-(bottom-top)/2f,x+width+padH*2,centerY+(bottom-top)/2f,radius,radius,new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG){{setColor(backgroundColor);}});paint.setColor(textColor);canvas.drawText(text,start,end,x+padH,y,paint);paint.setColor(oldColor);paint.setStyle(oldStyle);paint.setTextAlign(oldAlign);}
 }
 void updateFilterTabs(){
  if(filtersScroll==null||filtersScroll.getChildCount()==0||!(filtersScroll.getChildAt(0) instanceof LinearLayout))return;LinearLayout row=(LinearLayout)filtersScroll.getChildAt(0);
  for(int i=0;i<row.getChildCount();i++){View v=row.getChildAt(i);if(!(v instanceof Button))continue;Button b=(Button)v;String key=String.valueOf(b.getTag());boolean selected=filter.equals(key);int textColor=UiResources.color(this,selected?R.color.on_primary:R.color.on_surface);b.setBackground(rounded(UiResources.color(this,selected?R.color.primary:R.color.card_surface),UiResources.color(this,selected?R.color.primary:R.color.card_stroke),UiResources.dp(this,18)));String label="";int count=0;if("all".equals(key))label=getString(R.string.chip_all);else if("unread".equals(key)){label=getString(R.string.chip_unread);count=unreadMessageCount;}else if("failed".equals(key)){label=getString(R.string.chip_failed);count=failedMessageCount;}else if("bulk".equals(key))label=getString(R.string.chip_bulk);else if("unknown".equals(key))label=getString(R.string.chip_unknown);else if("scheduled".equals(key))label="مجدولة";boolean hasCount="unread".equals(key)||"failed".equals(key);String value=hasCount?label+" "+count:label;android.text.SpannableString styled=new android.text.SpannableString(value);if(hasCount){int countColor=UiResources.color(this,"failed".equals(key)?R.color.error:(selected?R.color.on_primary:R.color.primary_variant));int bubbleColor=UiResources.color(this,R.color.surface);styled.setSpan(new RoundedCountSpan(countColor,bubbleColor,UiResources.dp(this,5),UiResources.dp(this,1),UiResources.dp(this,10)),label.length()+1,value.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}b.setText(styled);b.setTextColor(textColor);android.graphics.drawable.Drawable[] icons=b.getCompoundDrawablesRelative();if(icons[0]!=null)icons[0].setTint(UiResources.color(this,selected?R.color.on_primary:R.color.primary_variant));b.invalidate();}
 }
 void refreshFilterCounts(){if(db==null)return;final long generation=++filterCountGeneration;DATA_EXECUTOR.execute(()->{int unread=0,failed=0;android.database.Cursor c=null;try{c=db.getReadableDatabase().rawQuery("SELECT COUNT(*) FROM messages WHERE type='in' AND read=0 AND trash=0",null);if(c.moveToFirst())unread=c.getInt(0);}catch(Exception e){android.util.Log.w("HashemSMS","Unable to count unread messages",e);}finally{if(c!=null)try{c.close();}catch(Exception ignored){}}c=null;try{c=db.list("failed");while(c.moveToNext())failed++;}catch(Exception e){android.util.Log.w("HashemSMS","Unable to count failed messages",e);}finally{if(c!=null)try{c.close();}catch(Exception ignored){}}final int unreadResult=unread,failedResult=failed;runOnUiThread(()->{if(generation!=filterCountGeneration||isFinishing()||isDestroyed())return;unreadMessageCount=unreadResult;failedMessageCount=failedResult;updateFilterTabs();});});}
 void updateBottomNavigation(){
  if(bottomNavigation==null)return;for(int i=0;i<bottomNavigation.getChildCount();i++){View child=bottomNavigation.getChildAt(i);Object tag=child.getTag();boolean selected=tag!=null&&tag.equals(selectedBottomTab);child.setBackground(rounded(UiResources.color(this,selected?R.color.primary_container:R.color.card_surface),0,22));if(child instanceof LinearLayout){LinearLayout box=(LinearLayout)child;for(int j=0;j<box.getChildCount();j++){View childView=box.getChildAt(j);if(childView instanceof TextView)((TextView)childView).setTextColor(UiResources.color(this,selected?R.color.primary_variant:R.color.on_surface_variant));else if(childView instanceof ImageView)((ImageView)childView).setColorFilter(UiResources.color(this,selected?R.color.primary_variant:R.color.on_surface_variant));}}}
 }
 void showContactsScreen(){
  threadHandler.removeCallbacks(threadRefreshRunnable);threadHandler.removeCallbacks(searchFilterRunnable);threadsRecycler.setVisibility(View.GONE);emptyThreadsView.setVisibility(View.GONE);otherScroll.setVisibility(View.GONE);contactsScreen.setVisibility(View.VISIBLE);updateBottomNavigation();
  if(checkSelfPermission("android.permission.READ_CONTACTS")!=PackageManager.PERMISSION_GRANTED){contactsRecycler.setVisibility(View.GONE);showContactsPermissionState();promptContactsPermissionExplanationOnce();return;}
  contactsState.setVisibility(View.GONE);contactsRecycler.setVisibility(View.VISIBLE);if(!contactsLoaded)loadContactsAsync();else filterContacts(search==null?"":search.getText().toString());
 }
 void showContactsPermissionState(){contactsState.setVisibility(View.VISIBLE);contactsRecycler.setVisibility(View.GONE);contactsStateText.setText("يلزم إذن جهات الاتصال لعرض الأسماء والأرقام. يمكنك منح الإذن أو فتح إعدادات التطبيق؛ لن نغيّر جهات الاتصال أو الرسائل.");boolean asked=getSharedPreferences("runtime_permissions",MODE_PRIVATE).getBoolean("contacts_permission_requested",false);boolean canAsk=!asked||shouldShowRequestPermissionRationale("android.permission.READ_CONTACTS");contactsPermissionButton.setVisibility(View.VISIBLE);contactsPermissionButton.setText(canAsk?"منح الإذن":"فتح الإعدادات");}
 void promptContactsPermissionExplanationOnce(){android.content.SharedPreferences prefs=getSharedPreferences("runtime_permissions",MODE_PRIVATE);if(prefs.getBoolean("contacts_permission_explained",false))return;prefs.edit().putBoolean("contacts_permission_explained",true).apply();new AlertDialog.Builder(this).setTitle("السماح بجهات الاتصال").setMessage("يحتاج هذا التبويب إلى إذن قراءة جهات الاتصال لعرض الأسماء والأرقام وربطها بالمحادثات الموجودة. لا يغيّر هذا الإذن جهات الاتصال ولا عناوين الرسائل المخزنة.").setNegativeButton("ليس الآن",null).setPositiveButton("متابعة",(d,w)->requestContactsPermission()).show();}
 void onContactsPermissionAction(){if(checkSelfPermission("android.permission.READ_CONTACTS")==PackageManager.PERMISSION_GRANTED){showContactsScreen();return;}android.content.SharedPreferences prefs=getSharedPreferences("runtime_permissions",MODE_PRIVATE);boolean asked=prefs.getBoolean("contacts_permission_requested",false);if(asked&&!shouldShowRequestPermissionRationale("android.permission.READ_CONTACTS")){new AlertDialog.Builder(this).setTitle("إعدادات إذن جهات الاتصال").setMessage("يبدو أن طلب الإذن لم يعد يظهر. افتح إعدادات التطبيق وفعّل إذن جهات الاتصال يدويًا.").setNegativeButton("إلغاء",null).setPositiveButton("فتح الإعدادات",(d,w)->{Intent i=new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()));startActivity(i);}).show();return;}new AlertDialog.Builder(this).setTitle("إذن جهات الاتصال").setMessage("يُستخدم الإذن لقراءة الأسماء والأرقام فقط حتى تظهر القائمة وتُفتح المحادثة الصحيحة.").setNegativeButton("ليس الآن",null).setPositiveButton("منح الإذن",(d,w)->requestContactsPermission()).show();}
 void requestContactsPermission(){getSharedPreferences("runtime_permissions",MODE_PRIVATE).edit().putBoolean("contacts_permission_requested",true).apply();requestPermissions(new String[]{"android.permission.READ_CONTACTS"},81);}

 static final class ContactBuilder{long id;String name,photo;ArrayList<String> numbers=new ArrayList<>();ContactBuilder(long id,String name,String photo){this.id=id;this.name=name==null?"":name;this.photo=photo==null?"":photo;}}
 void loadContactsAsync(){if(contactsLoadInProgress||isFinishing()||isDestroyed())return;contactsLoadInProgress=true;final long generation=++contactsGeneration;contactsState.setVisibility(View.VISIBLE);contactsStateText.setText("جارٍ تحميل جهات الاتصال…");contactsPermissionButton.setVisibility(View.GONE);contactsRecycler.setVisibility(View.VISIBLE);DATA_EXECUTOR.execute(()->{ArrayList<ContactsLogic.ContactRecord> loaded=new ArrayList<>();android.database.Cursor c=null;try{c=getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,new String[]{ContactsContract.CommonDataKinds.Phone.CONTACT_ID,ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER,ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI},null,null,ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME+" COLLATE NOCASE ASC");LinkedHashMap<Long,ContactBuilder> grouped=new LinkedHashMap<>();if(c!=null)while(c.moveToNext()){if(Thread.currentThread().isInterrupted())return;long id=c.getLong(0);String name=c.getString(1),number=c.getString(2),photo=c.getString(3);if(number==null||number.trim().isEmpty())continue;ContactBuilder b=grouped.get(id);if(b==null){b=new ContactBuilder(id,name,photo);grouped.put(id,b);}else if((b.name==null||b.name.trim().isEmpty())&&name!=null)b.name=name;if((b.photo==null||b.photo.isEmpty())&&photo!=null)b.photo=photo;b.numbers.add(number.trim());}for(ContactBuilder b:grouped.values()){ContactsLogic.ContactRecord record=new ContactsLogic.ContactRecord(b.id,b.name,b.numbers,b.photo);if(record.numbers.isEmpty())continue;loaded.add(record);Uri photoUri=record.photoUri.isEmpty()?null:Uri.parse(record.photoUri);synchronized(contactCache){for(String number:record.numbers)contactCache.put(number,new ContactData(record.name,photoUri,null));}}}catch(SecurityException e){android.util.Log.w("HashemSMS","Contacts permission unavailable",e);}catch(Exception e){android.util.Log.e("HashemSMS","Unable to load contacts",e);}finally{if(c!=null)try{c.close();}catch(Exception e){android.util.Log.w("HashemSMS","Unable to close contacts cursor",e);}}ArrayList<ContactsLogic.ContactRecord> sorted=new ArrayList<>(ContactsLogic.sortByName(loaded));runOnUiThread(()->{if(generation!=contactsGeneration||isFinishing()||isDestroyed())return;contactsLoadInProgress=false;contactsLoaded=true;allContacts=sorted;contactsPermissionButton.setVisibility(View.VISIBLE);if(checkSelfPermission("android.permission.READ_CONTACTS")!=PackageManager.PERMISSION_GRANTED){showContactsPermissionState();return;}if(sorted.isEmpty()){contactsState.setVisibility(View.VISIBLE);contactsStateText.setText("لا توجد جهات اتصال تحتوي على أرقام.");contactsPermissionButton.setVisibility(View.GONE);}else contactsState.setVisibility(View.GONE);contactsRecycler.setVisibility(View.VISIBLE);filterContacts(search==null?"":search.getText().toString());});});}
 void filterContacts(String query){if(!"contacts".equals(filter)||contactsAdapter==null||!contactsLoaded)return;final String requested=query==null?"":query;final long generation=++contactsGeneration;DATA_EXECUTOR.execute(()->{List<ContactsLogic.ContactRecord> result=ContactsLogic.filter(allContacts,requested);runOnUiThread(()->{if(generation!=contactsGeneration||!"contacts".equals(filter)||isFinishing()||isDestroyed())return;contactsAdapter.submitList(new ArrayList<>(result));if(result.isEmpty()){contactsState.setVisibility(View.VISIBLE);contactsStateText.setText(requested.trim().isEmpty()?"لا توجد جهات اتصال تحتوي على أرقام.":"لا توجد نتائج مطابقة.");contactsPermissionButton.setVisibility(View.GONE);contactsRecycler.setVisibility(View.GONE);}else{contactsState.setVisibility(View.GONE);contactsRecycler.setVisibility(View.VISIBLE);}});});}
 void openContactConversation(String number){DATA_EXECUTOR.execute(()->{String matched=number;android.database.Cursor c=null;try{c=db.getReadableDatabase().rawQuery("SELECT address,MAX(ts) latest FROM messages WHERE address IS NOT NULL AND address!='' AND trash=0 AND type!='trash' GROUP BY address ORDER BY latest DESC",null);while(c.moveToNext()){String stored=c.getString(0);if(ContactsLogic.matchesNumber(number,stored)){matched=stored;break;}}}catch(Exception e){android.util.Log.w("HashemSMS","Unable to match contact with existing conversations",e);}finally{if(c!=null)try{c.close();}catch(Exception ignored){}}final String address=matched;runOnUiThread(()->{if(isFinishing()||isDestroyed())return;Intent intent=new Intent(MainActivity.this,ConversationActivity.class);intent.putExtra("address",address);startActivity(intent);});});}
 final class ContactViewHolder extends androidx.recyclerview.widget.RecyclerView.ViewHolder{final LinearLayout row;final ImageView photo;final TextView fallback,name,numbers;ContactViewHolder(LinearLayout outer,LinearLayout row,ImageView photo,TextView fallback,TextView name,TextView numbers){super(outer);this.row=row;this.photo=photo;this.fallback=fallback;this.name=name;this.numbers=numbers;}}
 final class ContactsAdapter extends androidx.recyclerview.widget.ListAdapter<ContactsLogic.ContactRecord,ContactViewHolder>{ContactsAdapter(){super(new androidx.recyclerview.widget.DiffUtil.ItemCallback<ContactsLogic.ContactRecord>(){@Override public boolean areItemsTheSame(ContactsLogic.ContactRecord a,ContactsLogic.ContactRecord b){return a.id==b.id;}@Override public boolean areContentsTheSame(ContactsLogic.ContactRecord a,ContactsLogic.ContactRecord b){return a.name.equals(b.name)&&a.numbers.equals(b.numbers)&&a.photoUri.equals(b.photoUri);}});}
 @Override public ContactViewHolder onCreateViewHolder(android.view.ViewGroup parent,int type){LinearLayout outer=new LinearLayout(MainActivity.this);outer.setOrientation(LinearLayout.VERTICAL);outer.setPadding(0,UiResources.dp(MainActivity.this,3),0,UiResources.dp(MainActivity.this,3));outer.setBackground(rounded(UiResources.color(MainActivity.this,R.color.card_surface),UiResources.color(MainActivity.this,R.color.card_stroke),18));LinearLayout row=new LinearLayout(MainActivity.this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(UiResources.dp(MainActivity.this,8),UiResources.dp(MainActivity.this,7),UiResources.dp(MainActivity.this,8),UiResources.dp(MainActivity.this,7));FrameLayout avatar=new FrameLayout(MainActivity.this);int size=UiResources.dp(MainActivity.this,52);avatar.setBackground(rounded(UiResources.color(MainActivity.this,R.color.avatar_container),0,size/2));avatar.setClipToOutline(true);ImageView photo=new ImageView(MainActivity.this);photo.setScaleType(ImageView.ScaleType.CENTER_CROP);avatar.addView(photo,new FrameLayout.LayoutParams(-1,-1));TextView fallback=tv("?",18);fallback.setGravity(Gravity.CENTER);fallback.setTypeface(Typeface.DEFAULT,Typeface.BOLD);fallback.setTextColor(UiResources.color(MainActivity.this,R.color.primary_variant));avatar.addView(fallback,new FrameLayout.LayoutParams(-1,-1));row.addView(avatar,new LinearLayout.LayoutParams(size,size));LinearLayout details=new LinearLayout(MainActivity.this);details.setOrientation(LinearLayout.VERTICAL);TextView name=tv("",16);name.setTypeface(Typeface.DEFAULT,Typeface.BOLD);name.setPadding(UiResources.dp(MainActivity.this,12),UiResources.dp(MainActivity.this,3),UiResources.dp(MainActivity.this,12),UiResources.dp(MainActivity.this,2));TextView numbers=tv("",13);numbers.setTextColor(UiResources.color(MainActivity.this,R.color.on_surface_variant));numbers.setPadding(UiResources.dp(MainActivity.this,12),UiResources.dp(MainActivity.this,1),UiResources.dp(MainActivity.this,12),UiResources.dp(MainActivity.this,3));details.addView(name);details.addView(numbers);row.addView(details,new LinearLayout.LayoutParams(0,-2,1));View divider=new View(MainActivity.this);divider.setBackgroundColor(UiResources.color(MainActivity.this,R.color.divider));outer.addView(row);outer.addView(divider,new LinearLayout.LayoutParams(-1,1));return new ContactViewHolder(outer,row,photo,fallback,name,numbers);}
 @Override public void onBindViewHolder(ContactViewHolder h,int position){ContactsLogic.ContactRecord item=getItem(position);h.name.setText(item.name.isEmpty()?(item.numbers.isEmpty()?"جهة اتصال":item.numbers.get(0)):item.name);String primary=item.numbers.isEmpty()?"":item.numbers.get(0);h.numbers.setText(item.numbers.size()>1?primary+" · "+item.numbers.size()+" أرقام":primary);h.fallback.setText(item.name.isEmpty()?(primary.isEmpty()?"?":primary.substring(0,1)):item.name.substring(0,1));h.photo.setTag(primary);h.photo.setImageDrawable(null);h.photo.setVisibility(View.GONE);h.fallback.setVisibility(View.VISIBLE);Uri photoUri=item.photoUri.isEmpty()?null:Uri.parse(item.photoUri);android.graphics.Bitmap cached=contactBitmapCache.get(primary);if(cached!=null){h.photo.setImageBitmap(cached);h.photo.setVisibility(View.VISIBLE);h.fallback.setVisibility(View.GONE);}else if(photoUri!=null&&!primary.isEmpty())loadContactPhotoAsync(primary,photoUri,h.photo,h.fallback);h.row.setOnClickListener(v->{if(item.numbers.size()==1)openContactConversation(item.numbers.get(0));else if(item.numbers.size()>1){String[] choices=item.numbers.toArray(new String[0]);new AlertDialog.Builder(MainActivity.this).setTitle("اختر رقمًا لبدء المحادثة").setItems(choices,(dialog,which)->openContactConversation(choices[which])).setNegativeButton("إلغاء",null).show();}});}
 }
 void showMoreScreen(){
  threadHandler.removeCallbacks(threadRefreshRunnable);threadHandler.removeCallbacks(searchFilterRunnable);
  threadsRecycler.setVisibility(View.GONE);emptyThreadsView.setVisibility(View.GONE);otherScroll.setVisibility(View.VISIBLE);list.removeAllViews();
  View topSpace=new View(this);list.addView(topSpace,new LinearLayout.LayoutParams(1,UiResources.dp(this,12)));
  String[][] sections={{"المحادثات المؤرشفة","archived","archive"},{"المهملات","trash","delete"},{"الرسائل غير المرغوب فيها والأرقام المحظورة","blocked","block"},{"الرسائل التي تعذّر إرسالها","failed","warning"},{"الرسائل المجدولة","scheduled","schedule"},{"إعدادات الرسائل","message_settings","settings"},{"قفل التطبيق","app_lock","lock"},{"النسخ الاحتياطي والاستعادة","backup","delete"},{getString(R.string.sponsor_more_label),"sponsor","forward"},{"المساعدة والملاحظات","help","settings"}};
  for(String[] section:sections){
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
   int pad=UiResources.dp(this,16);row.setPadding(pad,UiResources.dp(this,10),pad,UiResources.dp(this,10));
   row.setBackground(rounded(UiResources.color(this,R.color.card_surface),UiResources.color(this,R.color.card_stroke),UiResources.dp(this,18)));
   ImageView icon=new ImageView(this);icon.setImageResource(moreSectionIcon(section[2]));icon.setContentDescription(section[0]);
   icon.setColorFilter(UiResources.color(this,R.color.primary_variant));
   row.addView(icon,new LinearLayout.LayoutParams(UiResources.dp(this,26),UiResources.dp(this,26)));
   View gap=new View(this);row.addView(gap,new LinearLayout.LayoutParams(UiResources.dp(this,12),1));
   TextView label=tv(section[0],16);label.setPadding(0,0,0,0);row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
   row.setContentDescription(section[0]);row.setClickable(true);row.setFocusable(true);
   row.setOnClickListener(v->{if("message_settings".equals(section[1])){openApplicationSettings();return;}if("app_lock".equals(section[1])){Intent intent=new Intent(this,SettingsActivity.class);intent.putExtra("open_app_lock_settings",true);startActivity(intent);return;}if("backup".equals(section[1])){startActivity(new Intent(this,BackupActivity.class));return;}if("sponsor".equals(section[1])){startActivity(new Intent(this,SponsorActivity.class));return;}if("help".equals(section[1])){new AlertDialog.Builder(this).setTitle("المساعدة والملاحظات").setMessage("هاشم SMS\\nللملاحظات، استخدم قناة الدعم التي يوفرها مطوّر التطبيق.").setPositiveButton("حسنًا",null).show();return;}filter=section[1];selectedBottomTab="more";render();});
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,UiResources.dp(this,64));lp.bottomMargin=UiResources.dp(this,8);list.addView(row,lp);
  }
  updateBottomNavigation();
 }
 int moreSectionIcon(String key){
  switch(key){case "messages":return R.drawable.ic_nav_messages;case "settings":return R.drawable.ic_settings;case "lock":return R.drawable.ic_lock;case "warning":return R.drawable.ic_chip_warning;case "schedule":return R.drawable.ic_schedule;case "archive":return R.drawable.ic_archive;case "star":return R.drawable.ic_star;case "block":return R.drawable.ic_block;case "delete":return R.drawable.ic_delete;case "forward":return R.drawable.ic_forward;default:return R.drawable.ic_settings;}
 }
 void openApplicationSettings(){
  try{startActivity(new Intent(this,SettingsActivity.class));}
  catch(Exception e){Toast.makeText(this,"تعذّر فتح الإعدادات",Toast.LENGTH_SHORT).show();}
 }
  boolean isThreadListFilter(String value){return "all".equals(value)||"unread".equals(value)||"failed".equals(value)||"archived".equals(value)||"blocked".equals(value)||"unknown".equals(value);}
  void onSmsUpdated(){ConversationListCache.invalidateAll();refreshFilterCounts();if(bulkSmsFlow!=null&&bulkSmsFlow.step>0)return;if(isThreadListFilter(filter)){threadHandler.removeCallbacks(threadRefreshRunnable);threadHandler.postDelayed(threadRefreshRunnable,250);}else if("bulk-history".equals(filter))renderBulkCampaignHistory();else render();}
  void onSearchChanged(){if("contacts".equals(filter)){contactsHandler.removeCallbacks(contactsSearchRunnable);contactsHandler.postDelayed(contactsSearchRunnable,200);}else if(isThreadListFilter(filter)){threadHandler.removeCallbacks(searchFilterRunnable);threadHandler.postDelayed(searchFilterRunnable,200);}else render();}
  void render(){if(bulkSmsFlow!=null&&bulkSmsFlow.step>0)return;if(list==null)return;if(conversationSelectionMode&&(!isThreadListFilter(filter)||!conversationSelectionFilter.equals(filter)))clearConversationSelection();updateConversationSelectionBar();updateBottomNavigation();updateFilterTabs();refreshFilterCounts();boolean picking="bulk-pick".equals(filter)||"bulk-review".equals(filter)||"bulk-track".equals(filter)||"groups".equals(filter);if(!picking&&bulkPickBar!=null){if(contentHost!=null)contentHost.removeView(bulkPickBar);bulkPickBar=null;}if(headerBand!=null)headerBand.setVisibility(picking?View.GONE:View.VISIBLE);if(bottomNavigation!=null)bottomNavigation.setVisibility(picking?View.GONE:View.VISIBLE);boolean special="contacts".equals(filter)||"more".equals(filter)||picking;boolean hideComposeButton=special||"bulk-compose".equals(filter)||"bulk-history".equals(filter)||"bulk-templates".equals(filter);if(filtersScroll!=null)filtersScroll.setVisibility(special?View.GONE:View.VISIBLE);if(tabOrderLockButton!=null)tabOrderLockButton.setVisibility(special||!tabLockButtonTemporarilyVisible?View.GONE:View.VISIBLE);updateTabOrderResetVisibility();if(composeButton!=null)composeButton.setVisibility(hideComposeButton?View.GONE:View.VISIBLE);if("contacts".equals(filter)){showContactsScreen();return;}if("more".equals(filter)){contactsScreen.setVisibility(View.GONE);showMoreScreen();return;}contactsScreen.setVisibility(View.GONE);if(isThreadListFilter(filter)){otherScroll.setVisibility(View.GONE);threadsRecycler.setVisibility(View.VISIBLE);emptyThreadsView.setVisibility(View.GONE);loadThreadRows();return;}threadHandler.removeCallbacks(threadRefreshRunnable);threadHandler.removeCallbacks(searchFilterRunnable);threadsRecycler.setVisibility(View.GONE);emptyThreadsView.setVisibility(View.GONE);otherScroll.setVisibility(View.VISIBLE);list.removeAllViews();if("trash".equals(filter)){trashScreen();styleSecondaryScreen();return;}if("bulk".equals(filter)){bulkScreen();styleSecondaryScreen();return;}if("bulk-compose".equals(filter)){bulkComposeScreen();styleSecondaryScreen();return;}if("bulk-pick".equals(filter)){renderBulkPicker();return;}if("bulk-review".equals(filter)){renderBulkReview();return;}if("bulk-track".equals(filter)){renderBulkTrack();return;}if("bulk-history".equals(filter)){renderBulkCampaignHistory();styleSecondaryScreen();return;}if("bulk-templates".equals(filter)){bulkTemplatesScreen();styleSecondaryScreen();return;}if("groups".equals(filter)){groupsScreen();return;}if("scheduled".equals(filter)){scheduledScreen();styleSecondaryScreen();return;}if("failed".equals(filter)){failedScreen();styleSecondaryScreen();return;}}

 ImageButton selectionActionButton(int icon,String description,android.view.View.OnClickListener listener){ImageButton b=new ImageButton(this);b.setImageResource(icon);b.setContentDescription(description);b.setBackgroundColor(android.graphics.Color.TRANSPARENT);b.setColorFilter(UiResources.color(this,R.color.on_surface));b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);b.setPadding(UiResources.dp(this,3),UiResources.dp(this,3),UiResources.dp(this,3),UiResources.dp(this,3));b.setOnClickListener(listener);return b;}
 ArrayList<String> selectedConversationSnapshot(){return new ArrayList<>(selectedConversationAddresses);}
 void finishSelectionAction(){clearConversationSelection();ConversationListCache.invalidateAll();if(isThreadListFilter(filter))loadThreadRows();else render();}
 void toggleSelectedPinned(){ArrayList<String>a=selectedConversationSnapshot();if(a.isEmpty())return;boolean value=!db.isConversationPinned(a.get(0));for(String address:a)db.setConversationPinned(address,value);Toast.makeText(this,value?"تم تثبيت المحادثات المحددة":"تمت إزالة تثبيت المحادثات المحددة",Toast.LENGTH_SHORT).show();finishSelectionAction();}
 void toggleSelectedArchived(){ArrayList<String>a=selectedConversationSnapshot();if(a.isEmpty())return;boolean value=!db.isConversationArchived(a.get(0));for(String address:a)db.setConversationFlag(address,"archived",value);Toast.makeText(this,value?"تمت أرشفة المحادثات المحددة":"تم إلغاء أرشفة المحادثات المحددة",Toast.LENGTH_SHORT).show();finishSelectionAction();}
 void toggleSelectedLocked(){ArrayList<String>a=selectedConversationSnapshot();if(a.isEmpty())return;boolean unlock=ConversationLockStore.isLocked(this,a.get(0));if(!unlock){android.app.KeyguardManager k=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);if(k==null||!k.isDeviceSecure()){new AlertDialog.Builder(this).setTitle("تعذّر قفل المحادثات").setMessage("يجب إعداد قفل شاشة آمن للهاتف أولًا.").setPositiveButton("حسنًا",null).show();return;}for(String address:a)ConversationLockStore.setLocked(this,address,true);finishSelectionAction();return;}android.app.KeyguardManager k=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);if(k==null||!k.isDeviceSecure()){Toast.makeText(this,"لا يمكن إلغاء القفل دون قفل شاشة آمن للهاتف.",Toast.LENGTH_LONG).show();return;}Intent auth=k.createConfirmDeviceCredentialIntent("إلغاء قفل المحادثات","تحقق من هويتك لإلغاء قفل المحادثات المحددة.");if(auth==null){Toast.makeText(this,"تعذّر تشغيل التحقق من الهوية.",Toast.LENGTH_LONG).show();return;}pendingSelectionUnlockAddresses.clear();pendingSelectionUnlockAddresses.addAll(a);try{startActivityForResult(auth,REQUEST_SELECTION_UNLOCK);}catch(RuntimeException e){pendingSelectionUnlockAddresses.clear();Toast.makeText(this,"تعذّر بدء التحقق.",Toast.LENGTH_LONG).show();}}
 void confirmDeleteSelectedConversations(){ArrayList<String>a=selectedConversationSnapshot();if(a.isEmpty())return;int count=a.size();new AlertDialog.Builder(this).setTitle("حذف المحادثات").setMessage(count==1?"هل تريد حذف هذه المحادثة؟ سيتم نقل رسائلها إلى المهملات.":"هل تريد حذف "+count+" محادثات؟ سيتم نقل رسائلها إلى المهملات.").setNegativeButton("إلغاء",null).setPositiveButton("حذف",(d,w)->{for(String address:a)db.deleteThread(address);finishSelectionAction();}).show();}
 void showSelectedConversationMore(View anchor){
 ArrayList<String> addresses=selectedConversationSnapshot();if(addresses.isEmpty())return;
 String first=addresses.get(0);boolean unread=db.hasUnreadIncomingMessages(first);boolean blocked=db.isConversationBlocked(first);
 PopupMenu menu=new PopupMenu(this,anchor);
 menu.getMenu().add(0,1,0,unread?"تمييز كمقروءة":"تمييز كغير مقروءة");
 menu.getMenu().add(0,2,1,blocked?"إلغاء الحظر":"حظر");
 menu.getMenu().add(0,3,2,"حذف جهة الاتصال");
 menu.setOnMenuItemClickListener(item->{
  if(item.getItemId()==1){setSelectedReadState(addresses,unread);return true;}
  if(item.getItemId()==2){for(String address:addresses)db.setConversationFlag(address,"blocked",!blocked);finishSelectionAction();return true;}
  if(item.getItemId()==3){showSelectedContactDeletionChooser(addresses);return true;}
  return false;
 });menu.show();
}
void setSelectedReadState(ArrayList<String> addresses,boolean markRead){
 boolean isDefault=getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(this));
 for(String address:addresses){
  db.setThreadReadState(address,markRead);
  if(isDefault){ContentValues values=new ContentValues();values.put(Telephony.Sms.READ,markRead?1:0);values.put(Telephony.Sms.SEEN,markRead?1:0);
   try{getContentResolver().update(Telephony.Sms.CONTENT_URI,values,Telephony.Sms.ADDRESS+"=? AND "+Telephony.Sms.TYPE+"=?",new String[]{address,String.valueOf(Telephony.Sms.MESSAGE_TYPE_INBOX)});}
   catch(Exception error){android.util.Log.e("HashemSMS","Unable to synchronize selected conversation read state with Android SMS provider",error);}
  }
 }
 finishSelectionAction();
}
void showSelectedContactDeletionChooser(ArrayList<String> addresses){
 if(checkSelfPermission("android.permission.READ_CONTACTS")!=PackageManager.PERMISSION_GRANTED){Toast.makeText(this,"يلزم السماح بقراءة جهات الاتصال للعثور على جهة الاتصال.",Toast.LENGTH_LONG).show();return;}
 ArrayList<String> numbers=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();
 for(String address:addresses){if(address==null||address.trim().isEmpty()||numbers.contains(address))continue;numbers.add(address);String name=contactName(address);labels.add(name==null||name.trim().isEmpty()?address:name+" · "+address);}
 if(numbers.isEmpty())return;
 new AlertDialog.Builder(this).setTitle("اختر جهة الاتصال").setItems(labels.toArray(new String[0]),(dialog,which)->launchSystemContactDelete(numbers.get(which))).setNegativeButton("إلغاء",null).show();
}
void launchSystemContactDelete(String address){
 android.database.Cursor cursor=null;
 try{
  Uri lookup=Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI,Uri.encode(address));
  cursor=getContentResolver().query(lookup,new String[]{ContactsContract.PhoneLookup._ID,ContactsContract.Contacts.LOOKUP_KEY},null,null,null);
  if(cursor==null||!cursor.moveToFirst()){Toast.makeText(this,"لم يتم العثور على جهة اتصال لهذا الرقم.",Toast.LENGTH_LONG).show();return;}
  long contactId=cursor.getLong(0);String lookupKey=cursor.getString(1);Uri contactUri=ContactsContract.Contacts.getLookupUri(contactId,lookupKey);
  if(contactUri==null){Toast.makeText(this,"تعذّر فتح جهة الاتصال.",Toast.LENGTH_LONG).show();return;}
  startActivity(new Intent(Intent.ACTION_DELETE,contactUri));
 }catch(Exception error){android.util.Log.e("HashemSMS","Unable to launch Android contact deletion confirmation",error);Toast.makeText(this,"تعذّر فتح شاشة حذف جهة الاتصال.",Toast.LENGTH_LONG).show();}
 finally{if(cursor!=null)cursor.close();}
}
  void toggleConversationSelection(String address){if(address==null||address.isEmpty())return;if(selectedConversationAddresses.contains(address))selectedConversationAddresses.remove(address);else selectedConversationAddresses.add(address);if(selectedConversationAddresses.isEmpty()){conversationSelectionMode=false;conversationSelectionFilter="";}updateConversationSelectionBar();notifyConversationRowsChanged(java.util.Collections.singletonList(address));}
 void clearConversationSelection(){ArrayList<String> changed=new ArrayList<>(selectedConversationAddresses);conversationSelectionMode=false;conversationSelectionFilter="";selectedConversationAddresses.clear();updateConversationSelectionBar();notifyConversationRowsChanged(changed);}
 void toggleSelectAllConversations(){if(!conversationSelectionMode||threadAdapter==null)return;ArrayList<String> changed=new ArrayList<>(selectedConversationAddresses);boolean allSelected=!threadAdapter.getCurrentList().isEmpty();for(ThreadItem item:threadAdapter.getCurrentList())if(!selectedConversationAddresses.contains(item.address)){allSelected=false;break;}if(allSelected)selectedConversationAddresses.clear();else for(ThreadItem item:threadAdapter.getCurrentList())selectedConversationAddresses.add(item.address);for(ThreadItem item:threadAdapter.getCurrentList())changed.add(item.address);if(selectedConversationAddresses.isEmpty()){conversationSelectionMode=false;conversationSelectionFilter="";}updateConversationSelectionBar();notifyConversationRowsChanged(changed);}
 void notifyConversationRowsChanged(java.util.Collection<String> addresses){if(threadAdapter==null||addresses==null||addresses.isEmpty())return;java.util.LinkedHashSet<String> unique=new java.util.LinkedHashSet<>(addresses);List<ThreadItem> visible=threadAdapter.getCurrentList();for(String address:unique){for(int i=0;i<visible.size();i++){if(address.equals(visible.get(i).address)){threadAdapter.notifyItemChanged(i);break;}}}} void updateConversationSelectionBar(){if(conversationSelectionBar==null)return;boolean visible=conversationSelectionMode&&isThreadListFilter(filter);conversationSelectionBar.setVisibility(visible?View.VISIBLE:View.GONE);if(conversationSelectionCount!=null)conversationSelectionCount.setText(String.valueOf(selectedConversationAddresses.size()));if(conversationSelectAll!=null&&threadAdapter!=null){boolean all=!threadAdapter.getCurrentList().isEmpty();for(ThreadItem item:threadAdapter.getCurrentList())if(!selectedConversationAddresses.contains(item.address)){all=false;break;}conversationSelectAll.setImageResource(all?android.R.drawable.checkbox_off_background:android.R.drawable.checkbox_on_background);conversationSelectAll.setContentDescription(all?"إلغاء تحديد الكل":"تحديد الكل");}}
  void loadThreadRows(){
   if(!isThreadListFilter(filter)||isFinishing()||isDestroyed())return;
   final String requestedFilter=filter;
   ArrayList<ThreadItem> cachedRows=ConversationListCache.get(requestedFilter);
   if(cachedRows!=null){allThreadItems=cachedRows;applyThreadSearch();}
   final long generation=++threadGeneration;
   if(pendingThreadsLoad!=null)pendingThreadsLoad.cancel(true);
   pendingThreadsLoad=DATA_EXECUTOR.submit(()->{
    ArrayList<ThreadItem> rows=new ArrayList<>();android.database.Cursor c=null;
    try{
     java.util.Set<String> unreadAddresses=db.unreadIncomingConversationAddresses();
     c=db.listThreads(requestedFilter);
     while(c.moveToNext()){
      if(Thread.currentThread().isInterrupted())return;
      String address=c.getString(c.getColumnIndexOrThrow("address"));
      String body=c.getString(c.getColumnIndexOrThrow("body"));
      String status=c.getString(c.getColumnIndexOrThrow("status"));
      long stamp=0;try{stamp=Long.parseLong(c.getString(c.getColumnIndexOrThrow("ts")));}catch(Exception ignored){}
      ContactData contact=loadContactData(address);
      if("unknown".equals(requestedFilter)&&!contact.name.trim().isEmpty())continue;
      boolean unread=unreadAddresses.contains(address);
      rows.add(new ThreadItem(address,body==null?"":body,status==null?"":status,stamp,contact.name,contact.photoUri,contact.photo,unread,ConversationLockStore.isLocked(MainActivity.this,address),c.getInt(c.getColumnIndexOrThrow("conversation_pinned"))==1));
     }
    }catch(Exception e){android.util.Log.e("HashemSMS","Unable to load conversation list; keeping the previous list",e);return;}
    finally{if(c!=null)try{c.close();}catch(Exception e){android.util.Log.w("HashemSMS","Unable to close conversation cursor",e);}}
    if(Thread.currentThread().isInterrupted())return;
    runOnUiThread(()->{
     if(generation!=threadGeneration||!isThreadListFilter(filter)||!requestedFilter.equals(filter)||isFinishing()||isDestroyed())return;
     boolean changed=!sameThreadRows(allThreadItems,rows);
     ConversationListCache.put(requestedFilter,rows);
     if(changed){allThreadItems=rows;applyThreadSearch();}
    });
   });
  }
  boolean sameThreadRows(List<ThreadItem> first,List<ThreadItem> second){
   if(first==null||second==null||first.size()!=second.size())return false;
   for(int i=0;i<first.size();i++){
    ThreadItem a=first.get(i),b=second.get(i);
    if(!Objects.equals(a.address,b.address)||!Objects.equals(a.body,b.body)||!Objects.equals(a.status,b.status)
      ||a.timestamp!=b.timestamp||!Objects.equals(a.contact,b.contact)||!Objects.equals(a.photoUri,b.photoUri)
      ||!Objects.equals(a.photo,b.photo)||a.unread!=b.unread||a.locked!=b.locked||a.pinned!=b.pinned)return false;
   }
   return true;
  }
  void applyThreadSearch(){if(!isThreadListFilter(filter)||isFinishing()||isDestroyed())return;final String query=search.getText().toString().trim().toLowerCase(Locale.ROOT);final long generation=++filterGeneration;final ArrayList<ThreadItem> snapshot=new ArrayList<>(allThreadItems);if(pendingFilterTask!=null)pendingFilterTask.cancel(true);pendingFilterTask=DATA_EXECUTOR.submit(()->{ArrayList<ThreadItem> result=new ArrayList<>();for(ThreadItem item:snapshot){if(Thread.currentThread().isInterrupted())return;if(query.isEmpty()||item.address.toLowerCase(Locale.ROOT).contains(query)||(!item.locked&&item.body.toLowerCase(Locale.ROOT).contains(query))||item.contact.toLowerCase(Locale.ROOT).contains(query))result.add(item);}runOnUiThread(()->{if(generation!=filterGeneration||!isThreadListFilter(filter)||isFinishing()||isDestroyed())return;threadAdapter.submitList(result,()->{if(!isFinishing()&&!isDestroyed())updateConversationSelectionBar();});emptyThreadsView.setVisibility(result.isEmpty()?View.VISIBLE:View.GONE);});});}
  ContactData loadContactData(String number){synchronized(contactCache){ContactData cached=contactCache.get(number);if(cached!=null)return new ContactData(cached.name,cached.photoUri,contactBitmapCache.get(number));}String name="";Uri photoUri=null;android.database.Cursor cursor=null;try{Uri uri=Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI,Uri.encode(number));cursor=getContentResolver().query(uri,new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME,ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI},null,null,null);if(cursor!=null&&cursor.moveToFirst()){String found=cursor.getString(0);name=found==null?"":found;String raw=cursor.getString(1);if(raw!=null&&!raw.trim().isEmpty())photoUri=Uri.parse(raw);}}catch(Exception e){android.util.Log.w("HashemSMS","Contact lookup failed",e);}finally{if(cursor!=null)try{cursor.close();}catch(Exception e){android.util.Log.w("HashemSMS","Unable to close contact cursor",e);}}ContactData loaded=new ContactData(name,photoUri,null);synchronized(contactCache){ContactData raced=contactCache.get(number);if(raced!=null)loaded=raced;else contactCache.put(number,loaded);}return new ContactData(loaded.name,loaded.photoUri,contactBitmapCache.get(number));}
  void loadContactPhotoAsync(String number,Uri photoUri,ImageView image,TextView fallback){if(photoUri==null)return;android.graphics.Bitmap cached=contactBitmapCache.get(number);if(cached!=null){if(number.equals(image.getTag())){image.setImageBitmap(cached);image.setVisibility(View.VISIBLE);fallback.setVisibility(View.GONE);}return;}final long generation;synchronized(contactCache){generation=contactCacheGeneration;}synchronized(contactPhotoPending){if(!contactPhotoPending.add(number))return;}IMAGE_EXECUTOR.execute(()->{android.graphics.Bitmap bitmap=null;java.io.InputStream in=null;try{in=getContentResolver().openInputStream(photoUri);if(in!=null)bitmap=android.graphics.BitmapFactory.decodeStream(in);}catch(Exception e){android.util.Log.w("HashemSMS","Contact thumbnail decode failed",e);}finally{if(in!=null)try{in.close();}catch(Exception ignored){}}synchronized(contactPhotoPending){contactPhotoPending.remove(number);}if(bitmap==null)return;synchronized(contactCache){ContactData current=contactCache.get(number);if(generation!=contactCacheGeneration||current==null||!java.util.Objects.equals(current.photoUri,photoUri))return;}contactBitmapCache.put(number,bitmap);final android.graphics.Bitmap loaded=bitmap;runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()&&number.equals(image.getTag())){image.setImageBitmap(loaded);image.setVisibility(View.VISIBLE);fallback.setVisibility(View.GONE);}if(threadsRecycler!=null){for(int i=0;i<threadsRecycler.getChildCount();i++){View child=threadsRecycler.getChildAt(i);androidx.recyclerview.widget.RecyclerView.ViewHolder vh=threadsRecycler.getChildViewHolder(child);if(vh instanceof ThreadViewHolder){ThreadViewHolder th=(ThreadViewHolder)vh;if(number.equals(th.photo.getTag())){th.photo.setImageBitmap(loaded);th.photo.setVisibility(View.VISIBLE);th.fallback.setVisibility(View.GONE);}}}}});});}
  void loadContactPhotoAsync(String number,Uri photoUri,ThreadViewHolder holder){loadContactPhotoAsync(number,photoUri,holder.photo,holder.fallback);}
  static final class ContactData{final String name;final Uri photoUri;final android.graphics.Bitmap photo;ContactData(String name,Uri photoUri,android.graphics.Bitmap photo){this.name=name==null?"":name;this.photoUri=photoUri;this.photo=photo;}}
  String threadStatusLabel(String status){if(status==null)return "";switch(status.toLowerCase(Locale.ROOT)){case "received":return getString(R.string.thread_status_received);case "sent":return getString(R.string.thread_status_sent);case "failed":return getString(R.string.thread_status_failed);case "pending":return getString(R.string.thread_status_pending);case "queued":return getString(R.string.thread_status_queued);case "sending":return getString(R.string.thread_status_sending);default:return status;}}
  static final class ThreadItem{final String address,body,status,contact;final long timestamp;final Uri photoUri;final android.graphics.Bitmap photo;final boolean unread,locked,pinned;ThreadItem(String address,String body,String status,long timestamp,String contact,Uri photoUri,android.graphics.Bitmap photo,boolean unread,boolean locked,boolean pinned){this.address=address;this.body=body;this.status=status;this.timestamp=timestamp;this.contact=contact==null?"":contact;this.photoUri=photoUri;this.photo=photo;this.unread=unread;this.locked=locked;this.pinned=pinned;}}
  final class ThreadViewHolder extends androidx.recyclerview.widget.RecyclerView.ViewHolder{final LinearLayout row,details,meta,container;final FrameLayout avatar;final ImageView photo;final TextView fallback,name,body,status,time,pinIndicator,selectionIndicator;ThreadViewHolder(LinearLayout outer,LinearLayout row,FrameLayout avatar,ImageView photo,TextView fallback,TextView name,TextView body,LinearLayout meta,TextView status,TextView time,TextView pinIndicator,TextView selectionIndicator){super(outer);this.container=outer;this.row=row;this.avatar=avatar;this.photo=photo;this.fallback=fallback;this.name=name;this.body=body;this.meta=meta;this.status=status;this.time=time;this.pinIndicator=pinIndicator;this.selectionIndicator=selectionIndicator;this.details=(LinearLayout)row.getChildAt(1);}}
  final class ThreadAdapter extends androidx.recyclerview.widget.ListAdapter<ThreadItem,ThreadViewHolder>{ThreadAdapter(){super(new androidx.recyclerview.widget.DiffUtil.ItemCallback<ThreadItem>(){@Override public boolean areItemsTheSame(ThreadItem a,ThreadItem b){return a.address.equals(b.address);}@Override public boolean areContentsTheSame(ThreadItem a,ThreadItem b){return a.body.equals(b.body)&&a.status.equals(b.status)&&a.timestamp==b.timestamp&&a.contact.equals(b.contact)&&a.unread==b.unread&&a.locked==b.locked&&a.pinned==b.pinned&&java.util.Objects.equals(a.photoUri,b.photoUri)&&java.util.Objects.equals(a.photo,b.photo);}});}
   @Override public ThreadViewHolder onCreateViewHolder(android.view.ViewGroup parent,int type){LinearLayout outer=new LinearLayout(MainActivity.this);outer.setOrientation(LinearLayout.VERTICAL);LinearLayout row=new LinearLayout(MainActivity.this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(UiResources.dp(MainActivity.this,6),UiResources.dp(MainActivity.this,6),UiResources.dp(MainActivity.this,6),UiResources.dp(MainActivity.this,6));FrameLayout avatar=new FrameLayout(MainActivity.this);avatar.setForegroundGravity(Gravity.CENTER);int avatarSize=(int)(getResources().getDisplayMetrics().density*48);avatar.setBackground(rounded(UiResources.color(MainActivity.this,R.color.avatar_container),0,avatarSize/2));avatar.setClipToOutline(true);ImageView photo=new ImageView(MainActivity.this);photo.setScaleType(ImageView.ScaleType.CENTER_CROP);avatar.addView(photo,new FrameLayout.LayoutParams(-1,-1));TextView fallback=new TextView(MainActivity.this);fallback.setGravity(Gravity.CENTER);fallback.setTextSize(9);try{fallback.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(MainActivity.this,R.font.almarai_bold));}catch(Exception ignored){fallback.setTypeface(Typeface.DEFAULT,Typeface.BOLD);}fallback.setTextColor(UiResources.color(MainActivity.this,R.color.on_surface));fallback.setMaxLines(3);fallback.setSingleLine(false);fallback.setEllipsize(android.text.TextUtils.TruncateAt.END);fallback.setPadding(2,2,2,2);fallback.setVisibility(View.VISIBLE);avatar.addView(fallback,new FrameLayout.LayoutParams(-1,-1));TextView pinIndicator=new TextView(MainActivity.this);pinIndicator.setText("📌");pinIndicator.setTextSize(9);pinIndicator.setGravity(Gravity.CENTER);pinIndicator.setPadding(UiResources.dp(MainActivity.this,1),0,UiResources.dp(MainActivity.this,1),0);pinIndicator.setBackground(rounded(UiResources.color(MainActivity.this,R.color.card_surface),UiResources.color(MainActivity.this,R.color.card_stroke),UiResources.dp(MainActivity.this,8)));pinIndicator.setVisibility(View.GONE);FrameLayout.LayoutParams pinLp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.START);pinLp.setMargins(UiResources.dp(MainActivity.this,1),UiResources.dp(MainActivity.this,1),0,0);avatar.addView(pinIndicator,pinLp);TextView selectionIndicator=new TextView(MainActivity.this);selectionIndicator.setText("✓");selectionIndicator.setTextSize(11);selectionIndicator.setTextColor(UiResources.color(MainActivity.this,R.color.on_primary));selectionIndicator.setGravity(Gravity.CENTER);selectionIndicator.setBackground(rounded(UiResources.color(MainActivity.this,R.color.primary),0,UiResources.dp(MainActivity.this,10)));selectionIndicator.setVisibility(View.GONE);FrameLayout.LayoutParams selectionLp=new FrameLayout.LayoutParams(UiResources.dp(MainActivity.this,19),UiResources.dp(MainActivity.this,19),Gravity.TOP|Gravity.END);selectionLp.setMargins(0,UiResources.dp(MainActivity.this,1),UiResources.dp(MainActivity.this,1),0);avatar.addView(selectionIndicator,selectionLp);LinearLayout details=new LinearLayout(MainActivity.this);details.setOrientation(LinearLayout.VERTICAL);details.setGravity(Gravity.CENTER_VERTICAL);details.setLayoutDirection(View.LAYOUT_DIRECTION_LOCALE);TextView name=tv("",15);name.setTypeface(Typeface.DEFAULT,Typeface.BOLD);name.setTextColor(UiResources.color(MainActivity.this,R.color.on_surface_emphasis));name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setPadding(UiResources.dp(MainActivity.this,2),UiResources.dp(MainActivity.this,2),UiResources.dp(MainActivity.this,2),UiResources.dp(MainActivity.this,2));TextView body=tv("",13);body.setTextColor(UiResources.color(MainActivity.this,R.color.on_surface_subtle));body.setSingleLine(true);body.setEllipsize(android.text.TextUtils.TruncateAt.END);body.setPadding(UiResources.dp(MainActivity.this,2),UiResources.dp(MainActivity.this,2),UiResources.dp(MainActivity.this,2),UiResources.dp(MainActivity.this,2));details.addView(name,new LinearLayout.LayoutParams(-1,-2));details.addView(body,new LinearLayout.LayoutParams(-1,-2));LinearLayout meta=new LinearLayout(MainActivity.this);meta.setOrientation(LinearLayout.VERTICAL);meta.setGravity(Gravity.CENTER_HORIZONTAL);TextView status=tv("",10);status.setTextColor(purple);status.setPadding(UiResources.dp(MainActivity.this,3),UiResources.dp(MainActivity.this,2),UiResources.dp(MainActivity.this,3),UiResources.dp(MainActivity.this,2));TextView time=tv("",11);time.setTextColor(UiResources.color(MainActivity.this,R.color.timestamp));time.setPadding(UiResources.dp(MainActivity.this,3),UiResources.dp(MainActivity.this,2),UiResources.dp(MainActivity.this,3),UiResources.dp(MainActivity.this,2));meta.addView(status);meta.addView(time);LinearLayout.LayoutParams avatarLp=new LinearLayout.LayoutParams(avatarSize,avatarSize);avatarLp.setMargins(0,0,UiResources.dp(MainActivity.this,12),0);row.addView(avatar,avatarLp);row.addView(details,new LinearLayout.LayoutParams(0,-2,1));row.addView(meta);row.setMinimumHeight((int)(getResources().getDisplayMetrics().density*60));outer.addView(row);View divider=new View(MainActivity.this);divider.setBackgroundColor(UiResources.color(MainActivity.this,R.color.divider));outer.addView(divider,new LinearLayout.LayoutParams(-1,1));return new ThreadViewHolder(outer,row,avatar,photo,fallback,name,body,meta,status,time,pinIndicator,selectionIndicator);}
   @Override public void onBindViewHolder(ThreadViewHolder h,int position){ThreadItem item=getItem(position);boolean selected=selectedConversationAddresses.contains(item.address);h.selectionIndicator.setVisibility(selected?View.VISIBLE:View.GONE);h.row.setBackground(selected?rounded(UiResources.color(MainActivity.this,R.color.primary_container),UiResources.color(MainActivity.this,R.color.primary),UiResources.dp(MainActivity.this,12)):null);h.pinIndicator.setVisibility(item.pinned?View.VISIBLE:View.GONE);h.name.setText(item.contact.isEmpty()?item.address:item.contact);h.name.setCompoundDrawablesRelativeWithIntrinsicBounds(item.locked?R.drawable.ic_lock:0,0,0,0);h.name.setCompoundDrawablePadding(UiResources.dp(MainActivity.this,5));h.body.setText(item.locked?"":item.body);h.body.setVisibility(item.locked?View.GONE:View.VISIBLE);if("failed".equals(filter)){h.status.setText("↻");h.status.setTextSize(24);h.status.setTextColor(0xFFE53935);}else{h.status.setText(threadStatusLabel(item.status));h.status.setTextSize(10);h.status.setTextColor(purple); }h.time.setText(item.timestamp>0?new java.text.SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date(item.timestamp)):"");h.status.setVisibility(item.locked?View.GONE:View.VISIBLE);h.time.setVisibility(item.locked?View.GONE:View.VISIBLE);h.photo.setTag(item.address);h.photo.setImageDrawable(null);h.photo.setVisibility(View.GONE);String avatarLabel=item.contact.isEmpty()?item.address:item.contact;h.fallback.setText(avatarLabel.isEmpty()?"?":avatarLabel);h.fallback.setVisibility(View.VISIBLE);int[] avatarPalette={R.color.avatar_palette_1,R.color.avatar_palette_2,R.color.avatar_palette_3,R.color.avatar_palette_4,R.color.avatar_palette_5,R.color.avatar_palette_6};int avatarIndex=Math.floorMod(item.address.hashCode(),avatarPalette.length);h.avatar.setBackground(rounded(UiResources.color(MainActivity.this,avatarPalette[avatarIndex]),0,UiResources.dp(MainActivity.this,24)));h.fallback.setTextColor(UiResources.color(MainActivity.this,R.color.on_surface));h.row.setOnClickListener(v->{if(conversationSelectionMode){toggleConversationSelection(item.address);return;}Intent i;if(item.locked){i=new Intent(MainActivity.this,ConversationUnlockActivity.class);i.putExtra(ConversationUnlockActivity.EXTRA_ADDRESS,item.address);}else{i=new Intent(MainActivity.this,ConversationActivity.class);i.putExtra("address",item.address);}startActivity(i);});h.row.setOnLongClickListener(v->{if(!conversationSelectionMode){conversationSelectionMode=true;conversationSelectionFilter=filter;}toggleConversationSelection(item.address);return true;});}
  }

 /**
  * Applies shared spacing and input sizing only to secondary management screens.
  * The conversations home, contacts tab, and More landing page are intentionally untouched.
  */
 void styleSecondaryScreen(){
  if(list==null)return;
  for(int i=0;i<list.getChildCount();i++){
   View child=list.getChildAt(i);
   if(child instanceof EditText){
    EditText field=(EditText)child;
    field.setTextColor(UiResources.color(this,R.color.on_surface));
    field.setHintTextColor(UiResources.color(this,R.color.on_surface_variant));
    field.setPadding(UiResources.dp(this,14),UiResources.dp(this,10),UiResources.dp(this,14),UiResources.dp(this,10));
    field.setBackground(rounded(UiResources.color(this,R.color.surface_variant),UiResources.color(this,R.color.search_border),14));
    field.setMinHeight(UiResources.dp(this,48));
   }else if(child instanceof Button){
    Button action=(Button)child;
    action.setAllCaps(false);
    action.setMinHeight(UiResources.dp(this,44));
    action.setPadding(UiResources.dp(this,14),UiResources.dp(this,8),UiResources.dp(this,14),UiResources.dp(this,8));
    action.setStateListAnimator(null);
   }else if(child instanceof LinearLayout && child.getBackground()==null){
    LinearLayout card=(LinearLayout)child;
    int pad=UiResources.dp(this,12);
    card.setPadding(pad,pad,pad,pad);
    card.setBackground(rounded(UiResources.color(this,R.color.card_surface),UiResources.color(this,R.color.card_stroke),UiResources.dp(this,16)));
   }
   ViewGroup.LayoutParams raw=child.getLayoutParams();
   if(raw instanceof LinearLayout.LayoutParams){
    LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)raw;
    if(lp.bottomMargin<UiResources.dp(this,6))lp.bottomMargin=UiResources.dp(this,6);
    child.setLayoutParams(lp);
   }
  }
 }

 void trashScreen(){list.addView(tv("المهملات",22));list.addView(tv("استعد الرسائل المحذوفة أو احذفها نهائيًا.",14));android.database.Cursor c=db.listTrash();int n=0;while(c.moveToNext()){long id=c.getLong(c.getColumnIndexOrThrow("id"));String a=c.getString(c.getColumnIndexOrThrow("address")),body=c.getString(c.getColumnIndexOrThrow("body")),status=c.getString(c.getColumnIndexOrThrow("status"));if(!search.getText().toString().trim().isEmpty()&&!a.contains(search.getText().toString().trim())&&!body.contains(search.getText().toString().trim()))continue;LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);styleScreenCard(card);card.addView(tv("من/إلى: "+a,16));card.addView(tv(body,16));card.addView(tv("الحالة السابقة: "+status,13));LinearLayout actions=new LinearLayout(this);Button restore=button("استعادة");restore.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("استعادة الرسالة").setMessage("ستعود الرسالة إلى المحادثة الأصلية.").setNegativeButton("إلغاء",null).setPositiveButton("استعادة",(d,w)->{db.restoreTrashMessage(id);render();}).show());Button remove=button("حذف نهائي");remove.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("حذف نهائي").setMessage("لا يمكن التراجع عن حذف هذه الرسالة نهائيًا.").setNegativeButton("إلغاء",null).setPositiveButton("حذف نهائي",(d,w)->{db.permanentlyDeleteTrashMessage(id);render();}).show());actions.addView(restore,new LinearLayout.LayoutParams(0,-2,1));actions.addView(remove,new LinearLayout.LayoutParams(0,-2,1));card.addView(actions);list.addView(card);View line=new View(this);line.setBackgroundColor(UiResources.color(MainActivity.this,R.color.divider));list.addView(line,new LinearLayout.LayoutParams(-1,1));n++;}c.close();if(n==0)list.addView(tv("المهملات فارغة",17));}
 void failedScreen(){
  list.addView(tv("الرسائل التي تعذّر إرسالها",22));
  list.addView(tv("تُجمع الرسائل حسب المحادثة، وتُرتّب المحادثات حسب أحدث رسالة فاشلة.",14));
  android.database.Cursor c=db.list("failed");
  LinkedHashMap<String,ArrayList<String[]>> grouped=new LinkedHashMap<>();
  String query=search.getText().toString().trim().toLowerCase(Locale.ROOT);
  try{
   while(c.moveToNext()){
    String address=c.getString(c.getColumnIndexOrThrow("address"));
    String body=c.getString(c.getColumnIndexOrThrow("body"));
    String status=c.getString(c.getColumnIndexOrThrow("status"));
    String stamp=c.getString(c.getColumnIndexOrThrow("ts"));
    long messageId=c.getLong(c.getColumnIndexOrThrow("id"));
    if(address==null)address="";
    if(body==null)body="";
    if(!query.isEmpty()&&!address.toLowerCase(Locale.ROOT).contains(query)&&!body.toLowerCase(Locale.ROOT).contains(query))continue;
    ArrayList<String[]> rows=grouped.get(address);
    if(rows==null){rows=new ArrayList<>();grouped.put(address,rows);}
    rows.add(new String[]{body,status==null?"":status,stamp==null?"":stamp,String.valueOf(messageId)});
   }
  }finally{c.close();}
  android.database.Cursor rulesCursor=db.listForwardRules();
  boolean hasSavedForwardRules;
  try{hasSavedForwardRules=rulesCursor.moveToFirst();}finally{rulesCursor.close();}
  ArrayList<java.util.Map.Entry<String,ArrayList<String[]>>> conversations=new ArrayList<>(grouped.entrySet());
  conversations.sort((left,right)->{
   long leftLatest=0L,rightLatest=0L;
   for(String[] row:left.getValue())try{leftLatest=Math.max(leftLatest,Long.parseLong(row[2]));}catch(Exception ignored){}
   for(String[] row:right.getValue())try{rightLatest=Math.max(rightLatest,Long.parseLong(row[2]));}catch(Exception ignored){}
   return Long.compare(rightLatest,leftLatest);
  });
  for(java.util.Map.Entry<String,ArrayList<String[]>> entry:conversations){
   String address=entry.getKey();
   ArrayList<String[]> rows=entry.getValue();
   ContactData contact=loadContactData(address);
   String displayName=contact.name==null||contact.name.trim().isEmpty()?address:contact.name.trim();
   LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);styleScreenCard(card);
   LinearLayout header=new LinearLayout(this);header.setOrientation(LinearLayout.HORIZONTAL);header.setGravity(Gravity.CENTER_VERTICAL);header.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
   int avatarSize=UiResources.dp(this,48);
   GradientDrawable avatarBg=new GradientDrawable();avatarBg.setShape(GradientDrawable.OVAL);avatarBg.setColor(UiResources.color(this,R.color.avatar_container));
   android.widget.FrameLayout avatarFrame=new android.widget.FrameLayout(this);
   ImageView avatar=new ImageView(this);avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);avatar.setBackground(avatarBg);avatar.setClipToOutline(true);
   avatarFrame.addView(avatar,new android.widget.FrameLayout.LayoutParams(avatarSize,avatarSize));
   TextView fallback=tv(displayName.isEmpty()?"؟":displayName.substring(0,1),17);fallback.setGravity(Gravity.CENTER);fallback.setPadding(0,0,0,0);fallback.setBackground(avatarBg);
   avatarFrame.addView(fallback,new android.widget.FrameLayout.LayoutParams(avatarSize,avatarSize));
   header.addView(avatarFrame,new LinearLayout.LayoutParams(avatarSize,avatarSize));
   if(contact.photoUri!=null)loadContactPhotoAsync(address,contact.photoUri,avatar,fallback);
   LinearLayout details=new LinearLayout(this);details.setOrientation(LinearLayout.VERTICAL);details.setPadding(UiResources.dp(this,10),0,UiResources.dp(this,10),0);
   TextView name=tv(displayName,16);name.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this,R.font.almarai_bold));
   TextView number=tv(address,12);number.setPadding(0,0,0,0);number.setTextColor(UiResources.color(this,R.color.timestamp));
   TextView count=tv("عدد الرسائل الفاشلة: "+rows.size(),12);count.setPadding(0,0,0,0);count.setTextColor(UiResources.color(this,R.color.error));
   details.addView(name);if(!displayName.equals(address))details.addView(number);details.addView(count);
   header.addView(details,new LinearLayout.LayoutParams(0,-2,1));
   header.setOnClickListener(v->{Intent intent=new Intent(this,ConversationActivity.class);intent.putExtra("address",address);startActivity(intent);});
   card.addView(header);
   for(String[] failed:rows){
    String body=failed[0],status=failed[1];
    long timestamp=0L;try{timestamp=Long.parseLong(failed[2]);}catch(Exception ignored){}
    LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.VERTICAL);item.setPadding(UiResources.dp(this,6),UiResources.dp(this,8),UiResources.dp(this,6),UiResources.dp(this,6));
    TextView preview=tv(body,14);preview.setMaxLines(3);preview.setEllipsize(android.text.TextUtils.TruncateAt.END);preview.setPadding(0,0,0,UiResources.dp(this,4));item.addView(preview);
    TextView meta=tv("الحالة: "+status+(timestamp>0?" · "+android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date(timestamp)):""),12);
    meta.setPadding(0,0,0,UiResources.dp(this,5));meta.setTextColor(UiResources.color(this,R.color.error));item.addView(meta);
    LinearLayout actions=new LinearLayout(this);actions.setOrientation(LinearLayout.HORIZONTAL);actions.setGravity(Gravity.CENTER_VERTICAL);
    Button retry=button("إعادة الإرسال");retry.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("إعادة إرسال الرسالة؟").setMessage("سيتم إرسال الرسالة مرة أخرى إلى "+address).setNegativeButton("إلغاء",null).setPositiveButton("إرسال",(d,w)->retryFailedMessage(Long.parseLong(failed[3]),address,body)).show());
    actions.addView(retry,new LinearLayout.LayoutParams(0,-2,1));
    if(hasSavedForwardRules){Button forward=button("توجيه عبر قاعدة محفوظة");forward.setOnClickListener(v->forwardFailedWithRule(address,body));LinearLayout.LayoutParams forwardLp=new LinearLayout.LayoutParams(0,-2,1);forwardLp.setMargins(UiResources.dp(this,6),0,0,0);actions.addView(forward,forwardLp);}
    item.addView(actions);card.addView(item);
    View line=new View(this);line.setBackgroundColor(UiResources.color(MainActivity.this,R.color.divider));card.addView(line,new LinearLayout.LayoutParams(-1,UiResources.dp(this,1)));
   }
   list.addView(card);
   View divider=new View(this);divider.setBackgroundColor(UiResources.color(MainActivity.this,R.color.divider));list.addView(divider,new LinearLayout.LayoutParams(-1,UiResources.dp(this,1)));
  }
  if(conversations.isEmpty())list.addView(tv("لا توجد رسائل فاشلة حاليًا",17));
 }
 void retryFailedMessage(long messageId,String recipient,String body){
  android.database.Cursor attachments=null;
  try{
   attachments=db.mmsAttachments(messageId);
   if(attachments==null||!attachments.moveToFirst()){
    if(body.startsWith("مرفق صورة")||body.startsWith("ملف مرفق")){
     Toast.makeText(this,"بيانات المرفق الأصلي غير موجودة؛ لن نرسل وصفه كنص SMS.",Toast.LENGTH_LONG).show();
     return;
    }
    send(recipient,body);return;
   }
   String path=attachments.getString(attachments.getColumnIndexOrThrow("local_path"));
   String mime=attachments.getString(attachments.getColumnIndexOrThrow("content_type"));
   java.io.File file=new java.io.File(path);
   if(!file.isFile()||file.length()<=0){Toast.makeText(this,"ملف المرفق الأصلي غير متاح؛ لن نرسل نصًا بديلًا عنه.",Toast.LENGTH_LONG).show();return;}
   int split=body.indexOf('\n');
   String caption=split>=0?body.substring(split+1):"";
   choosePreferredOrPrompt(recipient,new SubscriptionChoiceCallback(){
    public void onSelected(int subscriptionId){
     android.content.Context appContext=getApplicationContext();
     SmsSending.SEND_EXECUTOR.execute(()->MmsSending.retryAttachment(appContext,new Db(appContext),messageId,recipient,file,mime,subscriptionId,caption));
    }
    public void onCancelled(){}
   });
  }catch(Exception e){
   android.util.Log.e("HashemSMS","Unable to retry failed message "+messageId,e);
   Toast.makeText(this,"تعذّرت إعادة المحاولة: "+e.getMessage(),Toast.LENGTH_LONG).show();
  }finally{if(attachments!=null)attachments.close();}
 }
 void forwardFailedWithRule(String originalAddress,String body){android.database.Cursor c=db.listForwardRules();ArrayList<Long> ids=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();ArrayList<String> destinations=new ArrayList<>();while(c.moveToNext()){ids.add(c.getLong(c.getColumnIndexOrThrow("id")));labels.add(c.getString(c.getColumnIndexOrThrow("name"))+" — "+c.getString(c.getColumnIndexOrThrow("destination")));destinations.add(c.getString(c.getColumnIndexOrThrow("destination")));}c.close();if(ids.isEmpty()){new AlertDialog.Builder(this).setMessage("لا توجد قواعد توجيه").setPositiveButton("حسنًا",null).show();return;}new AlertDialog.Builder(this).setTitle("اختر قاعدة التوجيه").setItems(labels.toArray(new String[0]),(dialog,which)->new AlertDialog.Builder(this).setTitle("تأكيد التوجيه").setMessage("ستُرسل نسخة من نص الرسالة الفاشلة إلى "+destinations.get(which)+" عبر القاعدة: "+labels.get(which)+". لن تُرسل إلى المستلم الأصلي بهذه الخطوة.").setNegativeButton("إلغاء",null).setPositiveButton("توجيه الآن",(d,w)->send(destinations.get(which),body)).show()).setNegativeButton("إلغاء",null).show();}
  void openNewConversationScreen(){new ComposeFlow("").show();}
  void composeDialog(){openNewConversationScreen();}
  void composeDialog(String addr){new ComposeFlow(addr).show();}
  final class ComposeFlow{
   final android.app.Dialog dlg=new android.app.Dialog(MainActivity.this);final LinkedHashMap<String,Person> selected=new LinkedHashMap<>();final ArrayList<Person> people=new ArrayList<>(),visible=new ArrayList<>();
   LinearLayout panel,header,rows,chips,bottomBar;ScrollView scroll;HorizontalScrollView chipScroll;EditText query,body,groupName;TextView heading,count,summary;Button allButton,action,groupButton;int step=0;String groupNameSaved="";long groupId=-1;boolean dragging=false,dragValue=true;float dragDownX=0f,dragDownY=0f;
   ComposeFlow(String addr){if(addr!=null)for(String n:addr.split("[,;\\n]"))if(!n.trim().isEmpty())selected.put(phoneKey(n),new Person("",n.trim()));}
   void show(){loadPeople();dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);panel=new LinearLayout(MainActivity.this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(UiResources.dp(MainActivity.this,14),UiResources.dp(MainActivity.this,10),UiResources.dp(MainActivity.this,14),UiResources.dp(MainActivity.this,8));panel.setBackgroundResource(R.drawable.bg_hashem_gradient);panel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    header=new LinearLayout(MainActivity.this);header.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);header.setGravity(Gravity.CENTER_VERTICAL);ImageButton back=headerIconButton(R.drawable.ic_arrow_back_right,"رجوع");back.setOnClickListener(v->back());header.addView(back,new LinearLayout.LayoutParams(UiResources.dp(MainActivity.this,44),UiResources.dp(MainActivity.this,44)));heading=tv("محادثة جديدة",19);header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));count=tv("0 محددة",13);header.addView(count);panel.addView(header);
    query=new EditText(MainActivity.this);query.setSingleLine(true);query.setHint("ابحث بالاسم أو الرقم");query.setTextSize(15);query.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(MainActivity.this,R.font.almarai_regular));query.setTextColor(UiResources.color(MainActivity.this,R.color.on_surface));query.setHintTextColor(UiResources.color(MainActivity.this,R.color.on_surface_variant));query.setBackground(rounded(UiResources.color(MainActivity.this,R.color.surface_variant),UiResources.color(MainActivity.this,R.color.search_border),UiResources.dp(MainActivity.this,14)));LinearLayout.LayoutParams qlp=new LinearLayout.LayoutParams(-1,UiResources.dp(MainActivity.this,46));qlp.topMargin=UiResources.dp(MainActivity.this,8);panel.addView(query,qlp);
    groupButton=button("إنشاء مجموعة");groupButton.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_group,0,0,0);groupButton.setCompoundDrawablePadding(UiResources.dp(MainActivity.this,7));LinearLayout wrap=new LinearLayout(MainActivity.this);wrap.setGravity(Gravity.CENTER);wrap.addView(groupButton,new LinearLayout.LayoutParams(-2,UiResources.dp(MainActivity.this,42)));panel.addView(wrap,new LinearLayout.LayoutParams(-1,-2));groupButton.setOnClickListener(v->{step=1;render();});
    chipScroll=new HorizontalScrollView(MainActivity.this);chipScroll.setHorizontalScrollBarEnabled(false);chips=new LinearLayout(MainActivity.this);chips.setOrientation(LinearLayout.HORIZONTAL);chipScroll.addView(chips);panel.addView(chipScroll,new LinearLayout.LayoutParams(-1,-2));
    LinearLayout resultBar=new LinearLayout(MainActivity.this);resultBar.setGravity(Gravity.CENTER_VERTICAL);summary=tv("",12);resultBar.addView(summary,new LinearLayout.LayoutParams(0,-2,1));allButton=button("تحديد الكل");allButton.setTextSize(12);resultBar.addView(allButton);panel.addView(resultBar);
    rows=new LinearLayout(MainActivity.this);rows.setOrientation(LinearLayout.VERTICAL);scroll=new ScrollView(MainActivity.this);scroll.addView(rows);panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
    body=new EditText(MainActivity.this);body.setHint("اكتب رسالة");body.setMinLines(1);body.setMaxLines(4);body.setTextColor(UiResources.color(MainActivity.this,R.color.on_surface));body.setHintTextColor(UiResources.color(MainActivity.this,R.color.on_surface_variant));body.setBackground(rounded(UiResources.color(MainActivity.this,R.color.surface_variant),UiResources.color(MainActivity.this,R.color.search_border),UiResources.dp(MainActivity.this,18)));action=button("إرسال");bottomBar=new LinearLayout(MainActivity.this);bottomBar.setGravity(Gravity.CENTER_VERTICAL);bottomBar.addView(body,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams alp=new LinearLayout.LayoutParams(-2,UiResources.dp(MainActivity.this,48));alp.setMargins(UiResources.dp(MainActivity.this,7),0,0,0);bottomBar.addView(action,alp);panel.addView(bottomBar);
    action.setOnClickListener(v->act());action.setOnLongClickListener(v->{if(step!=0&&step!=4)return true;PopupMenu scheduleMenu=new PopupMenu(MainActivity.this,action);scheduleMenu.getMenu().add("جدولة");scheduleMenu.setOnMenuItemClickListener(item->{if(!"جدولة".contentEquals(item.getTitle()))return false;if(selected.size()!=1){Toast.makeText(MainActivity.this,selected.isEmpty()?"اختر مستلمًا أولاً":"اختر مستلمًا واحدًا لجدولة الرسالة",Toast.LENGTH_SHORT).show();return true;}String message=body.getText().toString().trim();if(message.isEmpty()){Toast.makeText(MainActivity.this,"اكتب نص الرسالة",Toast.LENGTH_SHORT).show();return true;}Person recipient=selected.values().iterator().next();dlg.dismiss();schedule(dialNumber(recipient.number),message);return true;});scheduleMenu.show();return true;});allButton.setOnClickListener(v->selectAll());query.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int c){renderRows();}public void afterTextChanged(android.text.Editable e){}});
    dlg.setContentView(panel);dlg.setOnKeyListener((d,k,e)->{if(k==android.view.KeyEvent.KEYCODE_BACK&&e.getAction()==android.view.KeyEvent.ACTION_UP){back();return true;}return false;});dlg.show();if(dlg.getWindow()!=null){dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);dlg.getWindow().setLayout(-1,-1);}render();
   }
   void loadPeople(){if(checkSelfPermission("android.permission.READ_CONTACTS")==PackageManager.PERMISSION_GRANTED){android.database.Cursor c=null;try{c=getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME+" COLLATE NOCASE ASC");if(c!=null)while(c.moveToNext()){String n=c.getString(0),p=c.getString(1);if(p!=null&&!p.trim().isEmpty())people.add(new Person(n==null?"":n,p.trim()));}}catch(Exception e){android.util.Log.e("HashemSMS","Compose contacts query failed",e);}finally{if(c!=null)c.close();}}
    if(people.isEmpty()){android.database.Cursor c=null;try{c=db.listThreads("all");while(c.moveToNext()){String n=c.getString(c.getColumnIndexOrThrow("address"));if(n!=null&&!n.trim().isEmpty())people.add(new Person("",n.trim()));}}catch(Exception ignored){}finally{if(c!=null)c.close();}}
    LinkedHashMap<String,Person> unique=new LinkedHashMap<>();for(Person p:people)unique.putIfAbsent(phoneKey(p.number),p);people.clear();people.addAll(unique.values());}
   String norm(String x){StringBuilder b=new StringBuilder();String s=x==null?"":x.toLowerCase(Locale.ROOT);for(int i=0;i<s.length();i++){char c=s.charAt(i);if(c==0x0640||(c>=0x064B&&c<=0x065F)||c==0x0670)continue;if("أإآٱ".indexOf(c)>=0)c='ا';else if(c=='ة')c='ه';else if(c=='ى')c='ي';else if(c>='٠'&&c<='٩')c=(char)('0'+c-'٠');else if(c>='۰'&&c<='۹')c=(char)('0'+c-'۰');b.append(c);}return b.toString();}
   String dialNumber(String x){String n=norm(x);StringBuilder b=new StringBuilder();for(int i=0;i<n.length();i++){char c=n.charAt(i);if(Character.isDigit(c)||c=='+')b.append(c);}return b.toString();}
   String phoneKey(String x){return SponsorGrant.identityKey(x);} String phoneSearchKey(String x){String n=norm(x);StringBuilder b=new StringBuilder();for(int i=0;i<n.length();i++)if(Character.isDigit(n.charAt(i)))b.append(n.charAt(i));return b.toString();}
   ArrayList<String> tokens(){ArrayList<String> t=new ArrayList<>();for(String x:norm(query.getText().toString()).trim().split("\\s+"))if(!x.isEmpty())t.add(x);return t;}
   boolean match(Person p,ArrayList<String> ts){String n=norm(p.name),num=phoneSearchKey(p.number);for(String t:ts)if(!n.contains(t)&&(phoneSearchKey(t).isEmpty()||!num.contains(phoneSearchKey(t))))return false;return true;}
   ArrayList<Person> results(){ArrayList<Person> r=new ArrayList<>();ArrayList<String> ts=tokens();for(Person p:people)if(match(p,ts))r.add(p);return r;}
   boolean phoneQuery(){String q=norm(query.getText().toString()).trim();return q.matches("[+0-9٠-٩۰-۹()\\s.-]+")&&phoneSearchKey(q).length()>=6;}
   void render(){heading.setText(step==1?"مجموعة جديدة":step==2?"تفاصيل المجموعة":step==3?"تم إنشاء المجموعة":step==4?"إرسال رسالة للمجموعة":"محادثة جديدة");groupButton.setVisibility(step==0?View.VISIBLE:View.GONE);query.setVisibility(step==0||step==1?View.VISIBLE:View.GONE);chipScroll.setVisibility(step==0||step==1?View.VISIBLE:View.GONE);allButton.setVisibility(step==0||step==1?View.VISIBLE:View.GONE);summary.setVisibility(step==0||step==1?View.VISIBLE:View.GONE);scroll.setVisibility(step==0||step==1?View.VISIBLE:View.GONE);body.setVisibility(step==0||step==4?View.VISIBLE:View.GONE);action.setText(step==1?"التالي":step==2?"إنشاء المجموعة":"إرسال");bottomBar.setVisibility(step==3?View.GONE:View.VISIBLE);renderChips();if(step==2){details();return;}if(step==3){confirmation();return;}renderRows();}
   void renderChips(){chips.removeAllViews();for(Map.Entry<String,Person> e:selected.entrySet()){LinearLayout chip=new LinearLayout(MainActivity.this);chip.setGravity(Gravity.CENTER_VERTICAL);chip.setBackground(rounded(UiResources.color(MainActivity.this,R.color.primary_container),UiResources.color(MainActivity.this,R.color.outline),UiResources.dp(MainActivity.this,20)));TextView label=tv(e.getValue().name.isEmpty()?e.getValue().number:e.getValue().name,12);chip.addView(label);TextView x=tv("×",18);x.setGravity(Gravity.CENTER);x.setOnClickListener(v->{selected.remove(e.getKey());render();});chip.addView(x,new LinearLayout.LayoutParams(UiResources.dp(MainActivity.this,30),UiResources.dp(MainActivity.this,36)));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,UiResources.dp(MainActivity.this,36));lp.setMargins(0,4,UiResources.dp(MainActivity.this,5),4);chips.addView(chip,lp);}count.setText(getString(R.string.compose_selected_count_short,selected.size()));count.setVisibility(selected.isEmpty()?View.GONE:View.VISIBLE);updateComposeControls();}
   void updateComposeControls(){boolean hasRecipient=!selected.isEmpty();boolean composing=step==4||(step==0&&hasRecipient);body.setVisibility(composing?View.VISIBLE:View.GONE);action.setVisibility(step==0&&!hasRecipient?View.GONE:View.VISIBLE);bottomBar.setVisibility(step==3||(step==0&&!hasRecipient)?View.GONE:View.VISIBLE);}
   void renderRows(){if(rows==null||dragging)return;rows.removeAllViews();visible.clear();ArrayList<Person> found=results();if(step==0&&query.getText().toString().trim().isEmpty()&&checkSelfPermission("android.permission.READ_CONTACTS")==PackageManager.PERMISSION_GRANTED)renderSuggestions();if(checkSelfPermission("android.permission.READ_CONTACTS")!=PackageManager.PERMISSION_GRANTED&&step==0){LinearLayout permissionCard=new LinearLayout(MainActivity.this);permissionCard.setOrientation(LinearLayout.VERTICAL);permissionCard.setPadding(UiResources.dp(MainActivity.this,12),UiResources.dp(MainActivity.this,10),UiResources.dp(MainActivity.this,12),UiResources.dp(MainActivity.this,10));permissionCard.setBackground(rounded(UiResources.color(MainActivity.this,R.color.card_surface),UiResources.color(MainActivity.this,R.color.card_stroke),UiResources.dp(MainActivity.this,16)));permissionCard.addView(tv("اسمح بالوصول إلى جهات الاتصال",15));permissionCard.addView(tv("يمكنك متابعة إدخال الأرقام يدويًا دون منح الإذن.",12));Button grant=button("منح الإذن");grant.setOnClickListener(v->{dlg.dismiss();composePermissionPending=true;requestContactsPermission();});permissionCard.addView(grant);rows.addView(permissionCard,new LinearLayout.LayoutParams(-1,-2));}if(step==0&&phoneQuery()){String q=query.getText().toString().trim(),key=phoneKey(q);boolean exists=false;for(Person p:people)if(phoneKey(p.number).equals(key)){exists=true;break;}if(!exists){Person p=new Person("",q);visible.add(p);row(p,true);}}
    String section="";for(Person p:found){if(step==0&&phoneQuery()&&phoneKey(p.number).equals(phoneKey(query.getText().toString())))continue;String letter=p.name.trim().isEmpty()?"#":p.name.trim().substring(0,1).toUpperCase(Locale.ROOT);if(!letter.equals(section)){section=letter;TextView heading=tv(section,13);heading.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(MainActivity.this,R.font.almarai_bold));heading.setTextColor(UiResources.color(MainActivity.this,R.color.on_surface_variant));heading.setPadding(UiResources.dp(MainActivity.this,14),UiResources.dp(MainActivity.this,8),UiResources.dp(MainActivity.this,14),UiResources.dp(MainActivity.this,4));rows.addView(heading,new LinearLayout.LayoutParams(-1,-2));}visible.add(p);row(p,false);}
    if(found.isEmpty()&&visible.isEmpty()&&checkSelfPermission("android.permission.READ_CONTACTS")==PackageManager.PERMISSION_GRANTED){TextView empty=tv("لا توجد نتائج",16);empty.setGravity(Gravity.CENTER);rows.addView(empty,new LinearLayout.LayoutParams(-1,UiResources.dp(MainActivity.this,60)));rows.addView(tv("جرّب اسماً آخر أو أدخل الرقم كاملاً",13));}
    summary.setText(getString(R.string.compose_results_for,visible.size(),query.getText().toString().trim()));boolean showSummary=visible.size()>=2;summary.setVisibility(showSummary?View.VISIBLE:View.GONE);allButton.setVisibility(showSummary?View.VISIBLE:View.GONE);boolean all=!visible.isEmpty();for(Person p:visible)if(!selected.containsKey(phoneKey(p.number))){all=false;break;}allButton.setText(all?"إلغاء تحديد الكل":"تحديد الكل");}
   void renderSuggestions(){ArrayList<Person> recent=new ArrayList<>();android.database.Cursor c=null;try{c=db.getReadableDatabase().rawQuery("SELECT address,MAX(ts) latest FROM messages WHERE address IS NOT NULL AND address!='' AND trash=0 AND type!='trash' GROUP BY address ORDER BY latest DESC LIMIT 5",null);while(c.moveToNext()){String address=c.getString(0);if(address==null||address.trim().isEmpty())continue;Person found=null;for(Person person:people)if(phoneKey(person.number).equals(phoneKey(address))){found=person;break;}recent.add(found==null?new Person("",address):found);}}catch(Exception e){android.util.Log.w("HashemSMS","Unable to load recent compose suggestions",e);}finally{if(c!=null)c.close();}if(recent.isEmpty())return;TextView label=tv("جهات اتصال مقترحة",14);label.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(MainActivity.this,R.font.almarai_bold));label.setTextColor(UiResources.color(MainActivity.this,R.color.on_surface_variant));rows.addView(label);HorizontalScrollView strip=new HorizontalScrollView(MainActivity.this);strip.setHorizontalScrollBarEnabled(false);LinearLayout items=new LinearLayout(MainActivity.this);items.setOrientation(LinearLayout.HORIZONTAL);for(Person person:recent){LinearLayout item=new LinearLayout(MainActivity.this);item.setOrientation(LinearLayout.VERTICAL);item.setGravity(Gravity.CENTER);item.addView(createContactAvatar(person.number,person.name));TextView name=tv(person.name.isEmpty()?person.number:person.name,11);name.setGravity(Gravity.CENTER);name.setMaxWidth(UiResources.dp(MainActivity.this,84));name.setMaxLines(1);name.setEllipsize(android.text.TextUtils.TruncateAt.END);item.addView(name);item.setOnClickListener(v->{if(selected.isEmpty()){dlg.dismiss();openContactConversation(person.number);}else toggle(person);});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(UiResources.dp(MainActivity.this,92),-2);lp.setMargins(0,0,UiResources.dp(MainActivity.this,4),0);items.addView(item,lp);}strip.addView(items);rows.addView(strip,new LinearLayout.LayoutParams(-1,-2));}
   @android.annotation.SuppressLint("ClickableViewAccessibility") void row(Person p,boolean direct){final boolean[] dragGesture={false};LinearLayout r=new LinearLayout(MainActivity.this);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);r.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);CheckBox cb=new CheckBox(MainActivity.this);cb.setButtonTintList(android.content.res.ColorStateList.valueOf(UiResources.color(MainActivity.this,R.color.primary_variant)));cb.setChecked(selected.containsKey(phoneKey(p.number)));r.addView(cb,new LinearLayout.LayoutParams(UiResources.dp(MainActivity.this,50),UiResources.dp(MainActivity.this,50)));LinearLayout info=new LinearLayout(MainActivity.this);info.setOrientation(LinearLayout.VERTICAL);info.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);info.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);TextView name=tv(direct?"إرسال إلى "+p.number:(p.name.isEmpty()?p.number:p.name),15);if(!direct)highlight(name,p.name,tokens());info.addView(name);TextView num=tv(direct?"رقم غير محفوظ":p.number,12);num.setTextColor(UiResources.color(MainActivity.this,R.color.on_surface_variant));info.addView(num);r.addView(info,new LinearLayout.LayoutParams(0,-2,1));r.setTag(p);r.setOnClickListener(v->{if(selected.isEmpty()&&!direct){dlg.dismiss();openContactConversation(p.number);}else toggle(p);});cb.setOnCheckedChangeListener((v,checked)->{if(dragging)return;if(checked)selected.put(phoneKey(p.number),p);else selected.remove(phoneKey(p.number));renderChips();renderRows();});cb.setOnTouchListener((v,e)->{if(e.getAction()==android.view.MotionEvent.ACTION_DOWN){dragging=false;dragGesture[0]=false;dragDownX=e.getRawX();dragDownY=e.getRawY();dragValue=!selected.containsKey(phoneKey(p.number));}else if(e.getAction()==android.view.MotionEvent.ACTION_MOVE){float dy=Math.abs(e.getRawY()-dragDownY),dx=Math.abs(e.getRawX()-dragDownX);if(dy>UiResources.dp(MainActivity.this,8)&&dy>dx){dragging=true;dragGesture[0]=true;scroll.requestDisallowInterceptTouchEvent(true);}if(dragging){int y=rows.getScrollY()+r.getTop()+(int)e.getY();for(int childIndex=0;childIndex<rows.getChildCount();childIndex++){View target=rows.getChildAt(childIndex);if(target instanceof LinearLayout&&target.getTag() instanceof Person&&y>=target.getTop()&&y<=target.getBottom()){Person q=(Person)target.getTag();if(dragValue)selected.put(phoneKey(q.number),q);else selected.remove(phoneKey(q.number));((CheckBox)((LinearLayout)target).getChildAt(0)).setChecked(dragValue);break;}}}}else if(e.getAction()==android.view.MotionEvent.ACTION_UP||e.getAction()==android.view.MotionEvent.ACTION_CANCEL){if(dragging){dragging=false;scroll.requestDisallowInterceptTouchEvent(false);renderChips();}}return dragGesture[0];});rows.addView(r,new LinearLayout.LayoutParams(-1,UiResources.dp(MainActivity.this,54)));View line=new View(MainActivity.this);line.setBackgroundColor(UiResources.color(MainActivity.this,R.color.divider));rows.addView(line,new LinearLayout.LayoutParams(-1,UiResources.dp(MainActivity.this,1)));}
   void highlight(TextView tv,String raw,ArrayList<String> ts){android.text.SpannableString sp=new android.text.SpannableString(raw);StringBuilder n=new StringBuilder();ArrayList<Integer> map=new ArrayList<>();for(int i=0;i<raw.length();i++){String ch=norm(raw.substring(i,i+1));if(ch.isEmpty())continue;for(int j=0;j<ch.length();j++){n.append(ch.charAt(j));map.add(i);}}for(String t:ts){int at=n.indexOf(t);if(at>=0&&at+t.length()<=map.size()){sp.setSpan(new android.text.style.BackgroundColorSpan(UiResources.color(MainActivity.this,R.color.primary_container)),map.get(at),map.get(at+t.length()-1)+1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}}tv.setText(sp);}
   void toggle(Person p){String k=phoneKey(p.number);if(selected.containsKey(k))selected.remove(k);else selected.put(k,p);render();}
   void selectAll(){boolean all=!visible.isEmpty();for(Person p:visible)if(!selected.containsKey(phoneKey(p.number))){all=false;break;}for(Person p:visible){if(all)selected.remove(phoneKey(p.number));else selected.put(phoneKey(p.number),p);}renderChips();renderRows();}
   void act(){if(step==1){if(selected.size()<2){Toast.makeText(MainActivity.this,"اختر عضوين على الأقل",Toast.LENGTH_SHORT).show();return;}step=2;render();return;}if(step==2){String n=groupName.getText().toString().trim();if(n.isEmpty()){Toast.makeText(MainActivity.this,"أدخل اسم المجموعة",Toast.LENGTH_SHORT).show();return;}groupId=db.createGroup(n);if(groupId<0){Toast.makeText(MainActivity.this,"تعذر حفظ المجموعة؛ قد يكون الاسم مستخدمًا",Toast.LENGTH_LONG).show();return;}groupNameSaved=n;for(Person p:selected.values())db.addGroupMember(groupId,p.number,p.name);step=3;render();return;}if(step==3){selected.clear();query.setText("");step=1;render();return;}if(selected.isEmpty()){String rawQuery=query.getText().toString().trim();if(rawQuery.matches("[+0-9٠-٩۰-۹()\\s.,;\\-]+")){for(String token:rawQuery.split("[,;\\n]")){String number=dialNumber(token).trim();if(number.matches("\\+?[0-9]{5,20}"))selected.put(phoneKey(number),new Person("",number));}}}if(selected.isEmpty()){Toast.makeText(MainActivity.this,"اختر مستلماً أولاً",Toast.LENGTH_SHORT).show();return;}String text=body.getText().toString();if(text.trim().isEmpty()){Toast.makeText(MainActivity.this,"اكتب نص الرسالة أولاً",Toast.LENGTH_SHORT).show();return;}StringBuilder nums=new StringBuilder();for(Person p:selected.values()){if(nums.length()>0)nums.append('\n');nums.append(dialNumber(p.number));}dlg.dismiss();sendToComposeRecipients(nums.toString(),text);}
   void details(){String previousName=groupName==null?"":groupName.getText().toString();rows.removeAllViews();groupName=new EditText(MainActivity.this);groupName.setHint("اسم المجموعة");groupName.setText(previousName);rows.addView(groupName,new LinearLayout.LayoutParams(-1,UiResources.dp(MainActivity.this,52)));rows.addView(tv(selected.size()+" أعضاء. تُحفظ في «مجموعات المستلمين»، وتُرسل الرسالة لكل عضو على حدة",13));for(Map.Entry<String,Person> e:new ArrayList<>(selected.entrySet())){LinearLayout r=new LinearLayout(MainActivity.this);r.setGravity(Gravity.CENTER_VERTICAL);r.addView(tv(e.getValue().name.isEmpty()?e.getValue().number:e.getValue().name,15),new LinearLayout.LayoutParams(0,-2,1));Button rm=button("إزالة");rm.setOnClickListener(v->{selected.remove(e.getKey());if(selected.size()<2)step=1;render();});r.addView(rm);rows.addView(r);}}
   void confirmation(){rows.removeAllViews();TextView done=tv("تم إنشاء «"+groupNameSaved+"»",20);done.setGravity(Gravity.CENTER);rows.addView(done,new LinearLayout.LayoutParams(-1,UiResources.dp(MainActivity.this,80)));TextView members=tv(selected.size()+" أعضاء",15);members.setGravity(Gravity.CENTER);rows.addView(members);Button sendGroup=button("إرسال رسالة للمجموعة");sendGroup.setOnClickListener(v->{step=4;body.setText("");render();});rows.addView(sendGroup);Button another=button("مجموعة أخرى");another.setOnClickListener(v->{selected.clear();query.setText("");step=1;render();});rows.addView(another);}
   void back(){if(step==3){step=2;render();}else if(step==2){step=1;render();}else if(step==1){step=0;selected.clear();render();}else if(step==4){step=3;render();}else dlg.dismiss();}
   final class Person{final String name,number;Person(String n,String p){name=n==null?"":n;number=p==null?"":p;}}
  }
@android.annotation.SuppressLint("ClickableViewAccessibility")
void pickContactsForCompose(EditText destination){
  if(checkSelfPermission("android.permission.READ_CONTACTS")!=PackageManager.PERMISSION_GRANTED){Toast.makeText(this,"امنح إذن جهات الاتصال أولًا، أو أدخل الرقم يدويًا.",Toast.LENGTH_LONG).show();return;}
  ArrayList<String[]> people=new ArrayList<>();android.database.Cursor c=null;
  try{c=getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME+" COLLATE NOCASE ASC");if(c!=null)while(c.moveToNext()){String n=c.getString(0),num=c.getString(1);if(num!=null&&!num.trim().isEmpty())people.add(new String[]{n==null?"":n,num.trim()});}}
  catch(Exception e){android.util.Log.e("HashemSMS","Unable to load contacts for compose",e);Toast.makeText(this,"تعذّر تحميل جهات الاتصال.",Toast.LENGTH_LONG).show();return;}finally{if(c!=null)try{c.close();}catch(Exception ignored){}}
  if(people.isEmpty()){Toast.makeText(this,"لا توجد أرقام جهات اتصال.",Toast.LENGTH_SHORT).show();return;}
  LinkedHashMap<String,String[]> selected=new LinkedHashMap<>();for(String token:destination.getText().toString().split("[,;\\n]")){String n=token.trim().replaceAll("[\\s()\\-]","");if(!n.isEmpty())selected.put(n,new String[]{"",n});}
  LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);EditText query=new EditText(this);query.setSingleLine(true);query.setHint("ابحث بالاسم أو الرقم");panel.addView(query);TextView count=tv("",14);panel.addView(count);
  LinearLayout actionRow=new LinearLayout(this);Button allButton=button("تحديد النتائج الظاهرة");Button clearButton=button("مسح التحديد");actionRow.addView(allButton,new LinearLayout.LayoutParams(0,-2,1));actionRow.addView(clearButton,new LinearLayout.LayoutParams(0,-2,1));panel.addView(actionRow);
  LinearLayout rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);ScrollView scroll=new ScrollView(this);scroll.addView(rows);panel.addView(scroll,new LinearLayout.LayoutParams(-1,UiResources.dp(this,360)));
  final ArrayList<CheckBox> visibleChecks=new ArrayList<>();final String[] q={""};final boolean[] dragging={false};final boolean[] dragValue={true};
  Runnable refresh=()->{rows.removeAllViews();visibleChecks.clear();q[0]=query.getText().toString().trim().toLowerCase(Locale.ROOT);for(String[] person:people){String name=person[0],number=person[1],key=number.replaceAll("[\\s()\\-]","");if(!q[0].isEmpty()&&!name.toLowerCase(Locale.ROOT).contains(q[0])&&!number.toLowerCase(Locale.ROOT).contains(q[0]))continue;CheckBox cb=new CheckBox(this);cb.setText(name.isEmpty()?number:name+" · "+number);cb.setTextSize(14);cb.setChecked(selected.containsKey(key));cb.setOnCheckedChangeListener((v,checked)->{if(checked)selected.put(key,new String[]{name,key});else selected.remove(key);count.setText(getString(R.string.compose_selected_count,selected.size()));});final float[] downY={0f};cb.setOnTouchListener((v,event)->{if(event.getAction()==android.view.MotionEvent.ACTION_DOWN){dragging[0]=false;dragValue[0]=!cb.isChecked();downY[0]=event.getY();}else if(event.getAction()==android.view.MotionEvent.ACTION_MOVE){if(Math.abs(event.getY()-downY[0])>android.view.ViewConfiguration.get(MainActivity.this).getScaledTouchSlop()){dragging[0]=true;scroll.requestDisallowInterceptTouchEvent(true);}if(dragging[0])cb.setChecked(dragValue[0]);}else if(event.getAction()==android.view.MotionEvent.ACTION_UP||event.getAction()==android.view.MotionEvent.ACTION_CANCEL){dragging[0]=false;scroll.requestDisallowInterceptTouchEvent(false);}return false;});visibleChecks.add(cb);rows.addView(cb);View line=new View(this);line.setBackgroundColor(UiResources.color(MainActivity.this,R.color.divider));rows.addView(line,new LinearLayout.LayoutParams(-1,1));}if(visibleChecks.isEmpty())rows.addView(tv("لا توجد نتائج مطابقة",14));count.setText(getString(R.string.compose_contacts_count,selected.size(),visibleChecks.size()));};
  query.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c0,int a){}public void onTextChanged(CharSequence s,int st,int before,int count0){refresh.run();}public void afterTextChanged(android.text.Editable e){}});
  allButton.setOnClickListener(v->{for(String[] person:people){String name=person[0],number=person[1];if(!q[0].isEmpty()&&!name.toLowerCase(Locale.ROOT).contains(q[0])&&!number.toLowerCase(Locale.ROOT).contains(q[0]))continue;String key=number.replaceAll("[\\s()\\-]","");selected.put(key,new String[]{name,key});}refresh.run();});
  clearButton.setOnClickListener(v->{selected.clear();refresh.run();});refresh.run();
  AlertDialog dlg=new AlertDialog.Builder(this).setTitle("اختيار المستلمين").setView(panel).setNegativeButton("إلغاء",null).setPositiveButton("إضافة المحددين",null).create();dlg.setOnShowListener(v->dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(btn->{if(selected.isEmpty()){Toast.makeText(this,"حدد مستلمًا واحدًا على الأقل",Toast.LENGTH_SHORT).show();return;}StringBuilder result=new StringBuilder();for(String[] item:selected.values()){if(result.length()>0)result.append("\\n");result.append(item[1]);}destination.setText(result.toString());dlg.dismiss();}));dlg.show();
 }
 void sendToComposeRecipients(String raw,String body){String[] tokens=(raw==null?"":raw.trim()).split("[,;\\n]");LinkedHashMap<String,String[]> unique=new LinkedHashMap<>();for(String token:tokens){String number=token.trim().replaceAll("[\\s()\\-]","");if(number.isEmpty())continue;if(!number.matches("\\+?[0-9]{5,20}")){Toast.makeText(this,"رقم غير صالح: "+token.trim(),Toast.LENGTH_LONG).show();return;}String key=SponsorGrant.identityKey(number);unique.putIfAbsent(key,new String[]{number,""});}if(unique.isEmpty()||body==null||body.trim().isEmpty()){Toast.makeText(this,"أدخل رقمًا واحدًا على الأقل ونص الرسالة",Toast.LENGTH_SHORT).show();return;}if(unique.size()==1){String only=unique.values().iterator().next()[0];send(only,body);openContactConversation(only);return;}ArrayList<String[]> recipients=new ArrayList<>(unique.values());final android.content.Context appContext=getApplicationContext();final Db appDb=new Db(appContext);chooseSmsSubscription(new SubscriptionChoiceCallback(){public void onSelected(int subId){bulkDraftName="";bulkDraftNumbers="";bulkDraftBody="";bulkDraftGroup="";rememberSimForRecipients(recipients,subId);SmsSending.enqueueBulkSend(appContext,appDb,recipients,body,subId);}public void onCancelled(){}});}

 private void rememberSimForRecipients(ArrayList<String[]> recipients,int subscriptionId){
  if(recipients==null||recipients.isEmpty())return;
  android.content.SharedPreferences.Editor editor=getSharedPreferences("hashem_ui",MODE_PRIVATE).edit();
  for(String[] recipient:recipients){
   if(recipient==null||recipient.length==0||recipient[0]==null||recipient[0].trim().isEmpty())continue;
   if(subscriptionId>=0)editor.putInt(SimPreferenceKey.forAddress(recipient[0]),subscriptionId);
  }
  editor.apply();
 }
 void send(String a,String b){
  final String recipient=a==null?"":a.trim(),body=b==null?"":b;if(recipient.isEmpty()||body.trim().isEmpty()){Toast.makeText(this,"أدخل رقم الهاتف ونص الرسالة",Toast.LENGTH_SHORT).show();return;}
  final android.content.Context appContext=getApplicationContext();final Db appDb=new Db(appContext);choosePreferredOrPrompt(recipient,new SubscriptionChoiceCallback(){public void onSelected(int subId){SmsSending.SEND_EXECUTOR.execute(()->SmsSending.sendSmsInBackground(appContext,appDb,recipient,body,"MAIN",1000,2000,subId,true));}public void onCancelled(){}});
 }
 private void choosePreferredOrPrompt(String recipient,SubscriptionChoiceCallback callback){
  android.content.SharedPreferences prefs=getSharedPreferences("hashem_ui",MODE_PRIVATE);
  String key=SimPreferenceKey.forAddress(recipient);
  SimPreferenceStore store=new SimPreferenceStore(prefs);
  if(prefs.contains(key)){
   if(checkSelfPermission("android.permission.READ_PHONE_STATE")!=PackageManager.PERMISSION_GRANTED){
    chooseSmsSubscription(store.remember(key,callback),true);return;
   }
   try{
    java.util.List<android.telephony.SubscriptionInfo> active=android.telephony.SubscriptionManager.from(this).getActiveSubscriptionInfoList();
    java.util.Set<Integer> activeIds=active==null?null:new java.util.HashSet<>();
    if(active!=null)for(android.telephony.SubscriptionInfo info:active)activeIds.add(info.getSubscriptionId());
    SimPreferenceStore.RestoreResult restored=store.resolve(key,activeIds);
    if(restored.isAvailable()){callback.onSelected(restored.subscriptionId);return;}
    if(restored.state==SimPreferenceStore.State.SYSTEM_DEFAULT){callback.onSelected(-1);return;}
    if(restored.requiresExplicitSelection()){
     Toast.makeText(this,restored.wasRemoved()?"الشريحة المحفوظة لم تعد متاحة؛ اختر شريحة أخرى.":"تعذّر التحقق من الشريحة المحفوظة؛ اختر شريحة الإرسال.",Toast.LENGTH_SHORT).show();
     chooseSmsSubscription(store.remember(key,callback),true);return;
    }
   }catch(Exception e){
    android.util.Log.w("HashemSMS","Unable to validate preferred SIM",e);
    chooseSmsSubscription(store.remember(key,callback),true);return;
   }
  }
  DefaultSimPreferenceStore.Result defaultSim=DefaultSimPreferenceStore.resolve(this,prefs);
  if(defaultSim.state==DefaultSimPreferenceStore.State.SYSTEM_DEFAULT){callback.onSelected(-1);return;}
  if(defaultSim.state==DefaultSimPreferenceStore.State.AVAILABLE){callback.onSelected(defaultSim.subscriptionId);return;}
  if(defaultSim.state==DefaultSimPreferenceStore.State.UNVERIFIED){callback.onSelected(-1);return;}
  if(defaultSim.state==DefaultSimPreferenceStore.State.REMOVED)Toast.makeText(this,"الشريحة الافتراضية المحفوظة لم تعد متاحة؛ اختر شريحة أخرى.",Toast.LENGTH_SHORT).show();
  chooseSmsSubscription(store.remember(key,callback));
 }
 void chooseSmsSubscription(SubscriptionChoiceCallback action){chooseSmsSubscription(action,false);}
 private void chooseSmsSubscription(SubscriptionChoiceCallback action,boolean forcePicker){
  if(checkSelfPermission("android.permission.READ_PHONE_STATE")!=PackageManager.PERMISSION_GRANTED){
   pendingSubscriptionAction=action;pendingForceSimPicker=forcePicker;
   requestPermissions(new String[]{"android.permission.READ_PHONE_STATE"},61);return;
  }
  try{
   android.telephony.TelephonyManager tm=(android.telephony.TelephonyManager)getSystemService(TELEPHONY_SERVICE);
   if(!forcePicker&&(tm==null||tm.getPhoneCount()<=1)){action.onSelected(-1);return;}
  }catch(SecurityException e){android.util.Log.w("HashemSMS","Unable to inspect SIM count",e);action.onCancelled();return;}
  showSmsSubscriptionChoices(action,forcePicker);
 }
 @android.annotation.SuppressLint("MissingPermission") void showSmsSubscriptionChoices(SubscriptionChoiceCallback callback){showSmsSubscriptionChoices(callback,false);}
 @android.annotation.SuppressLint("MissingPermission") private void showSmsSubscriptionChoices(SubscriptionChoiceCallback callback,boolean forcePicker){
  final java.util.concurrent.atomic.AtomicBoolean resolved=new java.util.concurrent.atomic.AtomicBoolean(false);
  SubscriptionChoiceCallback once=new SubscriptionChoiceCallback(){public void onSelected(int id){if(resolved.compareAndSet(false,true))callback.onSelected(id);}public void onCancelled(){if(resolved.compareAndSet(false,true))callback.onCancelled();}};
  try{
   java.util.List<android.telephony.SubscriptionInfo> infos=android.telephony.SubscriptionManager.from(this).getActiveSubscriptionInfoList();
   if(infos==null||infos.isEmpty()){android.util.Log.w("HashemSMS","No active SIM list; cancelling send rather than silently using default");Toast.makeText(this,"لا توجد شريحة SIM نشطة؛ أُلغي الإرسال.",Toast.LENGTH_SHORT).show();once.onCancelled();return;}
   if(infos.size()==1&&!forcePicker){once.onSelected(infos.get(0).getSubscriptionId());return;}
   String[] labels=new String[infos.size()];
   for(int i=0;i<infos.size();i++){
    android.telephony.SubscriptionInfo info=infos.get(i);String name;
    try{CharSequence display=info.getDisplayName();name=display==null||display.toString().trim().isEmpty()?"SIM "+(info.getSimSlotIndex()+1):display.toString();}
    catch(RuntimeException e){name="SIM "+(info.getSimSlotIndex()+1);}
    String number="";try{String value=info.getNumber();if(value!=null)number=value.trim();}
    catch(RuntimeException e){android.util.Log.w("HashemSMS","Could not read SIM phone number for slot "+(info.getSimSlotIndex()+1),e);}
    labels[i]=name+(number.isEmpty()?"":" · "+number);
   }
   new AlertDialog.Builder(this).setTitle("اختر شريحة الإرسال").setItems(labels,(dialog,which)->{
    if(which>=0&&which<infos.size())once.onSelected(infos.get(which).getSubscriptionId());else once.onCancelled();
   }).setNegativeButton("إرسال بالشريحة الافتراضية",(dialog,which)->once.onSelected(-1))
     .setOnCancelListener(dialog->once.onCancelled()).show();
  }catch(SecurityException e){android.util.Log.w("HashemSMS","SIM list permission denied; cancelling send",e);Toast.makeText(this,"تعذّرت قراءة الشرائح؛ أُلغي الإرسال.",Toast.LENGTH_SHORT).show();once.onCancelled();}
   catch(RuntimeException e){android.util.Log.w("HashemSMS","SIM list could not be fetched; cancelling send",e);Toast.makeText(this,"تعذّر جلب قائمة الشرائح؛ أُلغي الإرسال.",Toast.LENGTH_SHORT).show();once.onCancelled();}
 }
@Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grantResults){
  super.onRequestPermissionsResult(requestCode,permissions,grantResults);if(requestCode==82){if(bulkSmsFlow!=null&&bulkSmsFlow.step==1){if(grantResults!=null&&grantResults.length>0&&grantResults[0]==PackageManager.PERMISSION_GRANTED)bulkSmsFlow.loadContacts();else bulkSmsFlow.showContactsPermissionState();}return;}if(requestCode==81){if(composePermissionPending){composePermissionPending=false;new ComposeFlow("").show();return;}if(grantResults.length>0&&grantResults[0]==PackageManager.PERMISSION_GRANTED){ConversationListCache.invalidateAll();synchronized(contactCache){contactCache.clear();contactCacheGeneration++;}synchronized(contactBitmapCache){contactBitmapCache.evictAll();}contactsLoaded=false;showContactsScreen();}else showContactsPermissionState();requestNotificationPermissionIfNeeded();return;}if(requestCode==5){basePermissionRequestPending=false;if(!requestContactsPermissionAtStartupOnce())requestNotificationPermissionIfNeeded();return;}if(requestCode==70){if(grantResults==null||grantResults.length==0||grantResults[0]!=PackageManager.PERMISSION_GRANTED)Toast.makeText(this,"لن تظهر إشعارات الرسائل دون الإذن.",Toast.LENGTH_SHORT).show();return;}if(requestCode!=61)return;SubscriptionChoiceCallback callback=pendingSubscriptionAction;pendingSubscriptionAction=null;boolean forcePicker=pendingForceSimPicker;pendingForceSimPicker=false;if(callback==null)return;
   if(grantResults!=null&&grantResults.length>0&&grantResults[0]==PackageManager.PERMISSION_GRANTED)showSmsSubscriptionChoices(callback,forcePicker);else if(forcePicker){Toast.makeText(this,"لم يُمنح إذن قراءة حالة الهاتف؛ أُلغي الإرسال لأن الشريحة المحفوظة لم تُتحقق.",Toast.LENGTH_SHORT).show();callback.onCancelled();}else{Toast.makeText(this,"لم يُمنح إذن قراءة حالة الهاتف؛ سيتم الإرسال بالشريحة الافتراضية.",Toast.LENGTH_SHORT).show();callback.onSelected(-1);}
 }
 void schedule(String a,String b){Calendar cal=Calendar.getInstance();cal.add(Calendar.MINUTE,5);DatePickerDialog datePicker=new DatePickerDialog(this,(view,year,month,day)->{cal.set(Calendar.YEAR,year);cal.set(Calendar.MONTH,month);cal.set(Calendar.DAY_OF_MONTH,day);TimePickerDialog timePicker=new TimePickerDialog(this,(timeView,hour,minute)->{cal.set(Calendar.HOUR_OF_DAY,hour);cal.set(Calendar.MINUTE,minute);cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);long when=cal.getTimeInMillis();if(when<=System.currentTimeMillis()){Toast.makeText(this,"اختر موعدًا في المستقبل",Toast.LENGTH_LONG).show();return;}confirmSchedule(a,b,when);},cal.get(Calendar.HOUR_OF_DAY),cal.get(Calendar.MINUTE),true);timePicker.setTitle("اختر وقت الإرسال");timePicker.show();},cal.get(Calendar.YEAR),cal.get(Calendar.MONTH),cal.get(Calendar.DAY_OF_MONTH));datePicker.setTitle("اختر تاريخ الإرسال");datePicker.getDatePicker().setMinDate(System.currentTimeMillis());datePicker.show();}
 void confirmSchedule(String a,String b,long when){
  String whenText=new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault()).format(new Date(when));
  new AlertDialog.Builder(MainActivity.this).setTitle("تأكيد جدولة الرسالة")
   .setMessage("سيتم إرسال الرسالة إلى "+a+" في "+whenText+".")
   .setNegativeButton("إلغاء",null)
   .setPositiveButton("تأكيد الجدولة",(dialog,which)->choosePreferredOrPrompt(a,new SubscriptionChoiceCallback(){
    @Override public void onSelected(int subscriptionId){
     long messageId=db.addMessage(a,b,"out","scheduled");
     if(messageId<=0){Toast.makeText(MainActivity.this,"تعذّر حفظ الرسالة المجدولة",Toast.LENGTH_LONG).show();return;}
     db.saveSchedule(messageId,a,b,when);
     boolean exact=AlarmScheduler.scheduleBestEffort(MainActivity.this,messageId,a,b,when);
     if(Build.VERSION.SDK_INT>=31&&!exact){
      AlarmScheduler.rememberPendingExactRequest(MainActivity.this,messageId);
      new AlertDialog.Builder(MainActivity.this).setTitle("إذن المنبّه الدقيق")
       .setMessage("لم يُمنح إذن المنبّه الدقيق. ستعمل الرسالة الآن بموعد تقريبي. يمكنك فتح إعدادات الإذن لتحسين دقة الموعد.")
       .setPositiveButton("فتح إعدادات المنبّه الدقيق",(d,w)->{
        try{MainActivity.this.startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:"+MainActivity.this.getPackageName())));}
        catch(Exception e){AlarmScheduler.clearPendingExactRequest(MainActivity.this);Toast.makeText(MainActivity.this,"تعذّر فتح إعدادات الإذن؛ ستبقى الجدولة تقريبية",Toast.LENGTH_LONG).show();}
       })
       .setNegativeButton("استخدام موعد تقريبي",(d,w)->{AlarmScheduler.clearPendingExactRequest(MainActivity.this);Toast.makeText(MainActivity.this,"تمت الجدولة بموعد تقريبي",Toast.LENGTH_LONG).show();})
       .setOnCancelListener(d->{AlarmScheduler.clearPendingExactRequest(MainActivity.this);Toast.makeText(MainActivity.this,"تمت الجدولة بموعد تقريبي",Toast.LENGTH_LONG).show();})
       .show();
     }else Toast.makeText(MainActivity.this,"تمت جدولة الرسالة بالمنبّه الدقيق",Toast.LENGTH_LONG).show();
     MainActivity.this.render();
    }
    @Override public void onCancelled(){}
   }))
   .show();
 }
 void scheduledScreen(){list.addView(tv("الرسائل المجدولة",22));list.addView(tv("راجع الرسائل التي تنتظر الإرسال أو ألغِ جدولتها قبل موعدها.",14));android.database.Cursor c=db.listSchedules();int n=0;while(c.moveToNext()){long id=c.getLong(c.getColumnIndexOrThrow("id"));String a=c.getString(c.getColumnIndexOrThrow("address"));String body=c.getString(c.getColumnIndexOrThrow("body"));long at=c.getLong(c.getColumnIndexOrThrow("at"));LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);styleScreenCard(card);card.addView(tv("إلى: "+a,16));card.addView(tv(body,16));card.addView(tv("الموعد: "+new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault()).format(new Date(at)),13));Button cancel=button("إلغاء الجدولة");cancel.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("إلغاء الرسالة المجدولة").setMessage("لن تُرسل هذه الرسالة في الموعد المحدد.").setNegativeButton("العودة",null).setPositiveButton("إلغاء الجدولة",(d,w)->{if(db.cancelSchedule(id)){AlarmScheduler.cancel(this,id,a,body);render();Toast.makeText(this,"تم إلغاء الجدولة",Toast.LENGTH_SHORT).show();}else Toast.makeText(this,"تم تنفيذ الرسالة أو إلغاء جدولتها بالفعل",Toast.LENGTH_LONG).show();}).show());card.addView(cancel);list.addView(card);View line=new View(this);line.setBackgroundColor(UiResources.color(MainActivity.this,R.color.divider));list.addView(line,new LinearLayout.LayoutParams(-1,1));n++;}c.close();if(n==0)list.addView(tv("لا توجد رسائل مجدولة حاليًا.",16));}
 void addBulkScreenHeader(String heading,String backFilter){
  LinearLayout bar=new LinearLayout(this);bar.setOrientation(LinearLayout.HORIZONTAL);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
  ImageButton back=headerIconButton(R.drawable.ic_arrow_back_right,"رجوع");
  back.setOnClickListener(v->{filter=backFilter;selectedBottomTab="conversations";render();});
  bar.addView(back,new LinearLayout.LayoutParams(UiResources.dp(this,44),UiResources.dp(this,44)));
  TextView label=tv(heading,22);label.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);label.setPadding(UiResources.dp(this,10),0,UiResources.dp(this,8),0);
  try{label.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this,R.font.almarai_bold));}catch(Exception ignored){label.setTypeface(Typeface.DEFAULT,Typeface.BOLD);}
  bar.addView(label,new LinearLayout.LayoutParams(0,-2,1));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=UiResources.dp(this,10);list.addView(bar,lp);
 }
 void bulkScreen(){
  list.setPadding(UiResources.dp(this,8),UiResources.dp(this,10),UiResources.dp(this,8),UiResources.dp(this,16));
  threadHandler.removeCallbacks(bulkActiveRefresh);
  if(addActiveBulkCampaignCard())threadHandler.postDelayed(bulkActiveRefresh,1000L);
  addBulkHomeCard("إنشاء رسالة جماعية","إرسال رسالة إلى عدة مستلمين",R.drawable.ic_bulk_groups,()->beginBulkRecipientSelection());
  addBulkHomeCard("مجموعاتي","إدارة مجموعات جهات الاتصال",R.drawable.ic_group,()->{filter="groups";render();});
  addBulkHomeCard("سجل الحملات السابقة","عرض الحملات السابقة",R.drawable.ic_bulk_history,()->{filter="bulk-history";render();});
  addBulkHomeCard("المسودات والقوالب","الرسائل المحفوظة",R.drawable.ic_bulk_draft,()->{filter="bulk-templates";render();});
 }
 final Runnable bulkActiveRefresh=()->{if("bulk".equals(filter)&&list!=null)render();};
 boolean addActiveBulkCampaignCard(){
  long activeId=SmsSending.firstActiveBulkCampaignId();if(activeId<=0)return false;
  String name=null;int total=0,sent=0,failed=0;android.database.Cursor c=db.listBulkCampaigns();
  try{while(c.moveToNext()){if(c.getLong(c.getColumnIndexOrThrow("id"))==activeId){name=c.getString(c.getColumnIndexOrThrow("name"));total=c.getInt(c.getColumnIndexOrThrow("recipient_count"));sent=c.getInt(c.getColumnIndexOrThrow("sent_count"));failed=c.getInt(c.getColumnIndexOrThrow("failed_count"));break;}}}finally{c.close();}
  if(name==null||total<=0)return false;
  final String campaignName=name;final long campaignId=activeId;int done=Math.min(total,sent+failed);int pct=Math.round(done*100f/total);
  int green=UiResources.color(this,R.color.bulk_success),blue=UiResources.color(this,R.color.primary_variant);
  LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);card.setPadding(UiResources.dp(this,16),UiResources.dp(this,14),UiResources.dp(this,16),UiResources.dp(this,12));card.setBackground(rounded(UiResources.color(this,R.color.card_surface),UiResources.color(this,R.color.card_stroke),UiResources.dp(this,22)));
  LinearLayout top=new LinearLayout(this);top.setOrientation(LinearLayout.HORIZONTAL);top.setGravity(Gravity.CENTER_VERTICAL);
  LinearLayout iconBox=new LinearLayout(this);iconBox.setGravity(Gravity.CENTER);iconBox.setBackground(rounded(UiResources.color(this,R.color.primary_container),0,UiResources.dp(this,14)));ImageView ic=new ImageView(this);ic.setImageResource(R.drawable.ic_send);iconBox.addView(ic,new LinearLayout.LayoutParams(UiResources.dp(this,28),UiResources.dp(this,28)));top.addView(iconBox,new LinearLayout.LayoutParams(UiResources.dp(this,52),UiResources.dp(this,52)));
  LinearLayout labels=new LinearLayout(this);labels.setOrientation(LinearLayout.VERTICAL);labels.setPadding(UiResources.dp(this,12),0,UiResources.dp(this,8),0);TextView title=tv("حملة نشطة",18);title.setGravity(Gravity.START);try{title.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this,R.font.almarai_bold));}catch(Exception ignored){title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);}TextView sub=tv(campaignName,14);sub.setTextColor(UiResources.color(this,R.color.on_surface_variant));sub.setGravity(Gravity.START);labels.addView(title);labels.addView(sub);top.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
  TextView pill=tv("جارِ الإرسال",14);pill.setTextColor(0xFFFFFFFF);pill.setGravity(Gravity.CENTER);pill.setPadding(UiResources.dp(this,14),UiResources.dp(this,6),UiResources.dp(this,14),UiResources.dp(this,6));pill.setBackground(rounded(green,0,UiResources.dp(this,20)));top.addView(pill,new LinearLayout.LayoutParams(-2,-2));
  card.addView(top,new LinearLayout.LayoutParams(-1,-2));
  LinearLayout stats=new LinearLayout(this);stats.setOrientation(LinearLayout.HORIZONTAL);stats.setGravity(Gravity.CENTER_VERTICAL);
  TextView counts=tv(done+" من "+total+" رسالة",16);counts.setTextColor(blue);counts.setGravity(Gravity.START);stats.addView(counts,new LinearLayout.LayoutParams(0,-2,1));
  TextView percent=tv(pct+"%",26);percent.setTextColor(blue);percent.setGravity(Gravity.END);stats.addView(percent,new LinearLayout.LayoutParams(-2,-2));
  LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.topMargin=UiResources.dp(this,10);card.addView(stats,sp);
  LinearLayout bar=new LinearLayout(this);bar.setOrientation(LinearLayout.HORIZONTAL);bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);bar.setBackground(rounded(UiResources.color(this,R.color.primary_container),0,UiResources.dp(this,8)));
  View fill=new View(this);fill.setBackground(rounded(blue,0,UiResources.dp(this,8)));bar.addView(fill,new LinearLayout.LayoutParams(0,-1,Math.max(pct,0)));bar.addView(new View(this),new LinearLayout.LayoutParams(0,-1,Math.max(100-pct,0)));
  LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,UiResources.dp(this,10));bp.topMargin=UiResources.dp(this,6);card.addView(bar,bp);
  LinearLayout foot=new LinearLayout(this);foot.setOrientation(LinearLayout.HORIZONTAL);foot.setGravity(Gravity.CENTER_VERTICAL);
  TextView details=tv("التفاصيل",16);details.setTextColor(blue);details.setGravity(Gravity.START);details.setPadding(0,UiResources.dp(this,6),0,UiResources.dp(this,6));details.setOnClickListener(v->{bulkUiStep=0;bulkTrackCampaignId=campaignId;bulkTrackExpanded=false;filter="bulk-track";render();});foot.addView(details,new LinearLayout.LayoutParams(0,-2,1));
  TextView ok=tv("✔ "+sent+" ناجحة",16);ok.setTextColor(green);foot.addView(ok,new LinearLayout.LayoutParams(0,-2,1));
  TextView bad=tv("✖ "+failed+" فاشلة",16);bad.setTextColor(UiResources.color(this,R.color.error));bad.setGravity(Gravity.END);foot.addView(bad,new LinearLayout.LayoutParams(0,-2,1));
  LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);fp.topMargin=UiResources.dp(this,10);card.addView(foot,fp);
  LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.setMargins(UiResources.dp(this,8),UiResources.dp(this,5),UiResources.dp(this,8),UiResources.dp(this,9));list.addView(card,cp);
  return true;
 }
 void addBulkHomeCard(String heading,String subtitle,int iconRes,Runnable action){
  LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.HORIZONTAL);card.setGravity(Gravity.CENTER_VERTICAL);card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);card.setPadding(UiResources.dp(this,8),UiResources.dp(this,6),UiResources.dp(this,10),UiResources.dp(this,6));card.setBackground(rounded(UiResources.color(this,R.color.card_surface),UiResources.color(this,R.color.card_stroke),UiResources.dp(this,16)));card.setClickable(true);card.setFocusable(true);card.setOnClickListener(v->action.run());
  LinearLayout iconBox=new LinearLayout(this);iconBox.setGravity(Gravity.CENTER);iconBox.setBackground(rounded(UiResources.color(this,R.color.primary_container),0,UiResources.dp(this,18)));ImageView icon=new ImageView(this);icon.setImageResource(iconRes);iconBox.addView(icon,new LinearLayout.LayoutParams(UiResources.dp(this,28),UiResources.dp(this,28)));int iconSize=UiResources.dp(this,46);card.addView(iconBox,new LinearLayout.LayoutParams(iconSize,iconSize));
  LinearLayout labels=new LinearLayout(this);labels.setOrientation(LinearLayout.VERTICAL);labels.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);labels.setPadding(UiResources.dp(this,12),0,UiResources.dp(this,8),0);TextView titleText=tv(heading,16);titleText.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);titleText.setPadding(0,0,0,UiResources.dp(this,3));try{titleText.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this,R.font.almarai_bold));}catch(Exception ignored){titleText.setTypeface(Typeface.DEFAULT,Typeface.BOLD);}TextView detail=tv(subtitle,13);detail.setTextColor(UiResources.color(this,R.color.on_surface_variant));detail.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);detail.setPadding(0,0,0,0);labels.addView(titleText);labels.addView(detail);card.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
  LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,UiResources.dp(this,64));cp.setMargins(0,UiResources.dp(this,2),0,UiResources.dp(this,2));list.addView(card,cp);
 }
 void bulkComposeScreen(){
  list.setPadding(UiResources.dp(this,8),UiResources.dp(this,8),UiResources.dp(this,8),UiResources.dp(this,16));
  list.addView(bulkProgressHeader(3,"كتابة الرسالة",()->returnToBulkReview()),new LinearLayout.LayoutParams(-1,UiResources.dp(this,78)));
  bulkCampaignName=new EditText(this);bulkCampaignName.setText(bulkDraftName);bulkCampaignName.addTextChangedListener(draftWatcher(0));
  bulkNumbers=new EditText(this);bulkNumbers.setText(bulkDraftNumbers);bulkNumbers.addTextChangedListener(draftWatcher(1));
  LinearLayout messageCard=new LinearLayout(this);messageCard.setOrientation(LinearLayout.VERTICAL);styleScreenCard(messageCard);
  messageCard.addView(tv("المستلمون: "+countBulkDraftRecipients(),15));
  messageCard.addView(tv("الحملة: "+(bulkDraftName.trim().isEmpty()?"حملة جديدة":bulkDraftName.trim()),14));
  bulkBody=new EditText(this);bulkBody.setHint("نص الرسالة. مثال: مرحبًا {name}");bulkBody.setMinLines(6);bulkBody.setGravity(Gravity.TOP|Gravity.START);bulkBody.setText(bulkDraftBody);bulkBody.addTextChangedListener(draftWatcher(2));messageCard.addView(bulkBody,new LinearLayout.LayoutParams(-1,-2));
  Button confirm=button("متابعة إلى تأكيد الإرسال");confirm.setOnClickListener(v->confirmBulk());messageCard.addView(confirm);
  list.addView(messageCard);
 }
 int countBulkDraftRecipients(){
  if(bulkDraftNumbers==null||bulkDraftNumbers.trim().isEmpty())return 0;
  int count=0;for(String line:bulkDraftNumbers.split("\\r?\\n"))if(!line.trim().isEmpty())count++;return count;
 }
 View bulkProgressHeader(int stage,String heading,Runnable backAction){
  FrameLayout header=new FrameLayout(this);header.setBackground(rounded(UiResources.color(this,R.color.bulk_header),0,UiResources.dp(this,20)));
  TextView back=tv("←",28);back.setGravity(Gravity.CENTER);back.setContentDescription("رجوع");back.setVisibility(backAction==null?View.INVISIBLE:View.VISIBLE);if(backAction!=null)back.setOnClickListener(v->backAction.run());
  header.addView(back,new FrameLayout.LayoutParams(UiResources.dp(this,52),-1,Gravity.START|Gravity.CENTER_VERTICAL));
  LinearLayout center=new LinearLayout(this);center.setOrientation(LinearLayout.VERTICAL);center.setGravity(Gravity.CENTER);
  TextView titleText=tv(heading,19);titleText.setGravity(Gravity.CENTER);titleText.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this,R.font.almarai_bold));
  TextView stageText=tv("الخطوة "+stage+" من 4",13);stageText.setGravity(Gravity.CENTER);stageText.setTextColor(UiResources.color(this,R.color.on_surface_variant));
  center.addView(titleText);center.addView(stageText);header.addView(center,new FrameLayout.LayoutParams(-1,UiResources.dp(this,64),Gravity.TOP));
  android.widget.ProgressBar progress=new android.widget.ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(4);progress.setProgress(stage);
  progress.setProgressTintList(android.content.res.ColorStateList.valueOf(UiResources.color(this,R.color.primary)));
  progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(UiResources.color(this,R.color.bulk_progress_track)));
  FrameLayout.LayoutParams progressLp=new FrameLayout.LayoutParams(-1,UiResources.dp(this,4),Gravity.BOTTOM);progressLp.setMargins(UiResources.dp(this,64),0,UiResources.dp(this,64),UiResources.dp(this,8));header.addView(progress,progressLp);
  return header;
 }
 void returnToBulkReview(){
  if(bulkBody!=null)bulkDraftBody=bulkBody.getText().toString();saveBulkDraft();bulkUiStep=2;
  if(bulkSmsFlow!=null){bulkSmsFlow.step=2;bulkSmsFlow.render();}
 }
 void beginBulkRecipientSelection(){
  if("bulk-compose".equals(filter)){
   if(bulkCampaignName!=null)bulkDraftName=bulkCampaignName.getText().toString();
   if(bulkNumbers!=null)bulkDraftNumbers=bulkNumbers.getText().toString();
   if(bulkBody!=null)bulkDraftBody=bulkBody.getText().toString();
  }
  saveBulkDraft();pendingBulkNumbers=bulkDraftNumbers;bulkUiStep=1;
  if(bulkSmsFlow==null)bulkSmsFlow=new BulkSmsFlow(this);
  bulkSmsFlow.begin();
 }
 void openBulkCampaignMessageComposer(String campaignName,ArrayList<String[]> recipients){
  StringBuilder numbers=new StringBuilder();
  for(String[] recipient:recipients){
   if(recipient==null||recipient.length<2||recipient[1]==null||recipient[1].trim().isEmpty())continue;
   if(numbers.length()>0)numbers.append('\n');
   numbers.append(recipient[1].trim());
   if(recipient[0]!=null&&!recipient[0].trim().isEmpty())numbers.append(", ").append(recipient[0].trim());
  }
  bulkDraftName=campaignName==null?"":campaignName.trim();
  bulkDraftNumbers=numbers.toString();
  saveBulkDraft();pendingBulkNumbers="";bulkUiStep=3;
  if(bulkSmsFlow!=null){bulkSmsFlow.step=0;if(bulkSmsFlow.flowRoot!=null)bulkSmsFlow.flowRoot.setVisibility(View.GONE);if(bulkSmsFlow.footer!=null&&bulkSmsFlow.footer.getParent()==root)root.removeView(bulkSmsFlow.footer);}
  filter="bulk-compose";selectedBottomTab="conversations";render();
 }
 void bulkTemplatesScreen(){
  addBulkScreenHeader("المسودات والقوالب","bulk");
  list.addView(tv("لا توجد مسودات أو قوالب محفوظة حاليًا.",15));
 }
 void renderBulkCampaignHistory(){
  if(bulkCampaignHistory!=null&&bulkCampaignHistory.getParent()==list)list.removeView(bulkCampaignHistory);
  addBulkScreenHeader("سجل الحملات السابقة","bulk");
  bulkCampaignHistory=new LinearLayout(this);bulkCampaignHistory.setOrientation(LinearLayout.VERTICAL);bulkCampaignHistory.addView(tv("سجل الرسائل الجماعية",19));android.database.Cursor c=db.listBulkCampaigns();int count=0;
  try{while(c.moveToNext()){count++;long id=c.getLong(c.getColumnIndexOrThrow("id"));String name=c.getString(c.getColumnIndexOrThrow("name"));long created=c.getLong(c.getColumnIndexOrThrow("created_at"));int recipients=c.getInt(c.getColumnIndexOrThrow("recipient_count"));int sent=c.getInt(c.getColumnIndexOrThrow("sent_count"));int failed=c.getInt(c.getColumnIndexOrThrow("failed_count"));int pending=c.getInt(c.getColumnIndexOrThrow("pending_count"));
   LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);styleScreenCard(card);card.addView(tv(name,17));card.addView(tv(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault()).format(new Date(created)),11));card.addView(tv("المستلمون: "+recipients+"  ·  أُرسلت: "+sent+"  ·  فشلت: "+failed+"  ·  قيد الانتظار: "+pending,13));card.setTag(id);card.setClickable(true);card.setOnClickListener(v->showBulkCampaignDetails(id,name));bulkCampaignHistory.addView(card);
  }}finally{c.close();}if(count==0)bulkCampaignHistory.addView(tv("لا توجد حملات سابقة.",14));list.addView(bulkCampaignHistory);
 }
 void showBulkCampaignDetails(long campaignId,String campaignName){
  android.database.Cursor c=null;
  LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(UiResources.dp(this,12),UiResources.dp(this,8),UiResources.dp(this,12),UiResources.dp(this,8));
  int sent=0,failed=0,pending=0,total=0;
  try{
   c=db.bulkCampaignRecipients(campaignId);
   while(c.moveToNext()){
    total++;
    String address=c.getString(c.getColumnIndexOrThrow("address"));
    String displayName=c.getString(c.getColumnIndexOrThrow("display_name"));
    String status=c.getString(c.getColumnIndexOrThrow("status"));
    String normalized=status==null?"pending":status.trim().toLowerCase(Locale.ROOT);
    boolean isFailed=normalized.equals("failed")||normalized.equals("فشل")||normalized.equals("لم يتم الإرسال");
    boolean isSent=normalized.equals("sent")||normalized.equals("delivered")||normalized.equals("تم الإرسال")||normalized.equals("تم التسليم")||normalized.equals("لم يتم التسليم");
    if(isFailed)failed++;else if(isSent)sent++;else pending++;
    String label=isFailed?"فشل":isSent?(normalized.equals("delivered")||normalized.equals("تم التسليم")?"تم التسليم":"تم الإرسال"):"قيد الانتظار";
    LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.VERTICAL);row.setPadding(0,UiResources.dp(this,8),0,UiResources.dp(this,8));
    String person=displayName==null||displayName.trim().isEmpty()?address:displayName.trim()+"  ·  "+address;
    row.addView(tv(person,15));row.addView(tv(label,13));
    content.addView(row);
    View divider=new View(this);divider.setBackgroundColor(UiResources.color(this,R.color.divider));content.addView(divider,new LinearLayout.LayoutParams(-1,UiResources.dp(this,1)));
   }
  }finally{if(c!=null)c.close();}
  if(total==0)content.addView(tv("لا يوجد مستلمون محفوظون لهذه الحملة.",14));
  TextView summary=tv("الإجمالي: "+total+"  ·  تم الإرسال/التسليم: "+sent+"  ·  فشل: "+failed+"  ·  قيد الانتظار: "+pending,14);
  content.addView(summary,0);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.addView(content);
  new AlertDialog.Builder(this).setTitle("تفاصيل الحملة: "+campaignName).setView(scroll).setPositiveButton("إغلاق",null).show();
 }
 ArrayList<String[]> loadBulkPickerContacts(){
   ArrayList<String[]> all=new ArrayList<>();
   if(checkSelfPermission("android.permission.READ_CONTACTS")!=PackageManager.PERMISSION_GRANTED){
    android.database.Cursor known=null;
    try{known=db.listThreads("all");while(known.moveToNext()){String number=known.getString(known.getColumnIndexOrThrow("address"));if(number!=null&&!number.trim().isEmpty())all.add(new String[]{"",number.trim()});}}
    catch(Exception e){android.util.Log.w("HashemSMS","Unable to load known conversation numbers for bulk picker",e);}
    finally{if(known!=null)try{known.close();}catch(Exception ignored){}}
    if(all.isEmpty()){Toast.makeText(this,"إذن جهات الاتصال غير ممنوح ولا توجد أرقام محادثات محفوظة. يمكنك إدخال الأرقام يدويًا.",Toast.LENGTH_LONG).show();return null;}
    Toast.makeText(this,"إذن جهات الاتصال غير ممنوح؛ يعرض المنتقي أرقام المحادثات المحفوظة فقط.",Toast.LENGTH_LONG).show();
   }else{
    android.database.Cursor c=null;
    try{c=getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME+" COLLATE NOCASE ASC");if(c!=null)while(c.moveToNext()){String name=c.getString(0),number=c.getString(1);if(number==null)continue;number=number.trim();if(number.isEmpty())continue;all.add(new String[]{name==null?"":name,number});}}
    catch(Exception e){android.util.Log.e("HashemSMS","Unable to read contacts for bulk picker",e);Toast.makeText(this,"تعذّر قراءة جهات الاتصال. تحقق من الإذن.",Toast.LENGTH_LONG).show();return null;}
    finally{if(c!=null)try{c.close();}catch(Exception ignored){}}
   }
   if(all.isEmpty()){Toast.makeText(this,"لا توجد أرقام في جهات الاتصال.",Toast.LENGTH_LONG).show();return null;}
   return all;
  }
 void pickContactsForBulk(){
   ArrayList<String[]> all=loadBulkPickerContacts();if(all==null)return;
   LinkedHashMap<String,String[]> selected=new LinkedHashMap<>();
   LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(4,4,4,4);
   EditText query=new EditText(this);query.setSingleLine(true);query.setHint("ابحث باسم أو جزء من الرقم");panel.addView(query,new LinearLayout.LayoutParams(-1,-2));
   TextView count=tv("المحدد: 0",14);panel.addView(count);
   LinearLayout actions=new LinearLayout(this);actions.setOrientation(LinearLayout.HORIZONTAL);
   Button selectAll=button("تحديد كل النتائج");Button clear=button("إلغاء التحديد");
   actions.addView(selectAll,new LinearLayout.LayoutParams(0,-2,1));actions.addView(clear,new LinearLayout.LayoutParams(0,-2,1));panel.addView(actions);
   LinearLayout rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.addView(rows);int pickerHeight=(int)(getResources().getDisplayMetrics().density*360);panel.addView(scroll,new LinearLayout.LayoutParams(-1,pickerHeight));
   final String[] currentQuery={""};
   Runnable refresh=()->{
    rows.removeAllViews();currentQuery[0]=query.getText().toString().trim().toLowerCase(Locale.ROOT);int shown=0;
    for(String[] person:all){String name=person[0],number=person[1];if(!currentQuery[0].isEmpty()&&!name.toLowerCase(Locale.ROOT).contains(currentQuery[0])&&!number.toLowerCase(Locale.ROOT).contains(currentQuery[0]))continue;
     String key=number.replaceAll("[\\s()\\-]","");CheckBox cb=new CheckBox(this);cb.setText((name.isEmpty()?number:name+"  ·  "+number));cb.setTextSize(14);cb.setPadding(8,5,8,5);cb.setChecked(selected.containsKey(key));cb.setOnCheckedChangeListener((v,checked)->{if(checked)selected.put(key,new String[]{name,key});else selected.remove(key);count.setText(getString(R.string.compose_selected_count,selected.size()));});rows.addView(cb);View line=new View(this);line.setBackgroundColor(UiResources.color(MainActivity.this,R.color.divider));rows.addView(line,new LinearLayout.LayoutParams(-1,1));shown++;
    }
    if(shown==0)rows.addView(tv("لا توجد نتائج مطابقة",15));count.setText(getString(R.string.compose_contacts_count,selected.size(),shown));
   };
   query.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){refresh.run();}public void afterTextChanged(android.text.Editable e){}});
   selectAll.setOnClickListener(v->{String q=currentQuery[0];for(String[] person:all){String name=person[0],number=person[1];if(!q.isEmpty()&&!name.toLowerCase(Locale.ROOT).contains(q)&&!number.toLowerCase(Locale.ROOT).contains(q))continue;String key=number.replaceAll("[\\s()\\-]","");selected.put(key,new String[]{name,key});}refresh.run();});
   clear.setOnClickListener(v->{selected.clear();refresh.run();});
   refresh.run();
   AlertDialog dialog=new AlertDialog.Builder(this).setTitle("اختيار المستلمين").setView(panel).setNegativeButton("إلغاء",null).setPositiveButton("إضافة المحددين",null).create();
   dialog.setOnShowListener(v->{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(btn->{if(selected.isEmpty()){Toast.makeText(this,"حدد مستلمًا واحدًا على الأقل",Toast.LENGTH_SHORT).show();return;}StringBuilder text=new StringBuilder(bulkNumbers==null?"":bulkNumbers.getText().toString().trim());for(String[] person:selected.values()){String number=person[1];if(bulkContainsNumber(text.toString(),number))continue;if(text.length()>0)text.append('\n');text.append(number);if(!person[0].trim().isEmpty())text.append(", ").append(person[0].trim());}if(bulkNumbers!=null)bulkNumbers.setText(text.toString());Toast.makeText(this,"أُضيف "+selected.size()+" جهة محددة إلى القائمة؛ راجع التكرار قبل الإرسال.",Toast.LENGTH_LONG).show();dialog.dismiss();});});
   dialog.show();
  }
  boolean bulkContainsNumber(String current,String number){String target=number.replaceAll("[\\s()\\-]","");for(String line:current.split("\\r?\\n")){String first=line.trim().split(",",2)[0].replaceAll("[\\s()\\-]","");if(first.equals(target))return true;}return false;}

 android.text.TextWatcher draftWatcher(int which){return new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){String v=s.toString();if(which==0)bulkDraftName=v;else if(which==1)bulkDraftNumbers=v;else bulkDraftBody=v;saveBulkDraft();}public void afterTextChanged(android.text.Editable e){}};}
 static final int[] PICK_AVATAR_BG={0xFFCFE0FF,0xFFE3D5FB,0xFFD3F0E4,0xFFFBDDB8,0xFFD0D8EC,0xFFFAD3E2};
 static final int[] PICK_AVATAR_FG={0xFF1F5FD6,0xFF5B2FA6,0xFF1B8A6E,0xFFD9822B,0xFF3E5BA0,0xFFC93B7A};
 String pickKey(String number){if(number==null)return "";return android.telephony.PhoneNumberUtils.normalizeNumber(number.trim());}
 View pickAvatar(int index,int sizeDp){
  LinearLayout box=new LinearLayout(this);box.setGravity(Gravity.CENTER);GradientDrawable bg=new GradientDrawable();bg.setShape(GradientDrawable.OVAL);bg.setColor(PICK_AVATAR_BG[index%PICK_AVATAR_BG.length]);box.setBackground(bg);
  ImageView ic=new ImageView(this);ic.setImageResource(R.drawable.ic_nav_contacts);ic.setColorFilter(PICK_AVATAR_FG[index%PICK_AVATAR_FG.length]);box.addView(ic,new LinearLayout.LayoutParams(UiResources.dp(this,sizeDp*5/9),UiResources.dp(this,sizeDp*5/9)));
  box.setLayoutParams(new LinearLayout.LayoutParams(UiResources.dp(this,sizeDp),UiResources.dp(this,sizeDp)));return box;
 }
 void renderBulkPicker(){
  bulkPickScroll=otherScroll;bulkPickDragActive=false;bulkPickSelectionMode=!bulkPickQuery.trim().isEmpty();
  list.setPadding(UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,8));
  if(bulkPickAll==null){bulkPickAll=loadBulkPickerContacts();if(bulkPickAll==null){bulkPickAll=null;filter="bulk-compose";render();return;}}
  final int primary=UiResources.color(this,R.color.primary),cardBg=UiResources.color(this,R.color.card_surface),stroke=UiResources.color(this,R.color.card_stroke),dim=UiResources.color(this,R.color.on_surface_variant);
  addBulkScreenHeader("اختيار المستلمين","bulk-compose");
  // search
  LinearLayout searchRow=new LinearLayout(this);searchRow.setOrientation(LinearLayout.HORIZONTAL);searchRow.setGravity(Gravity.CENTER_VERTICAL);searchRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);searchRow.setPadding(UiResources.dp(this,14),0,UiResources.dp(this,14),0);searchRow.setBackground(rounded(cardBg,stroke,UiResources.dp(this,26)));
  ImageView sIcon=new ImageView(this);sIcon.setImageResource(R.drawable.ic_search);sIcon.setColorFilter(dim);searchRow.addView(sIcon,new LinearLayout.LayoutParams(UiResources.dp(this,22),UiResources.dp(this,22)));
  EditText q=new EditText(this);q.setHint("ابحث بالاسم أو رقم الهاتف...");q.setSingleLine(true);q.setBackground(null);q.setTextSize(14);q.setTextColor(UiResources.color(this,R.color.on_surface));q.setHintTextColor(dim);q.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);q.setText(bulkPickQuery);searchRow.addView(q,new LinearLayout.LayoutParams(0,UiResources.dp(this,48),1));
  LinearLayout.LayoutParams sLp=new LinearLayout.LayoutParams(-1,UiResources.dp(this,50));sLp.setMargins(UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,8));list.addView(searchRow,sLp);
  // selected strip card
  LinearLayout stripCard=new LinearLayout(this);stripCard.setOrientation(LinearLayout.VERTICAL);stripCard.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);stripCard.setPadding(UiResources.dp(this,14),UiResources.dp(this,12),UiResources.dp(this,14),UiResources.dp(this,10));stripCard.setBackground(rounded(cardBg,stroke,UiResources.dp(this,20)));
  LinearLayout stripHead=new LinearLayout(this);stripHead.setOrientation(LinearLayout.HORIZONTAL);stripHead.setGravity(Gravity.CENTER_VERTICAL);
  TextView stripTitle=tvp("جهات الاتصال المحددة",16);boldFont(stripTitle);stripTitle.setGravity(Gravity.START);stripHead.addView(stripTitle,new LinearLayout.LayoutParams(0,-2,1));
  TextView badge=tvp("",13);badge.setTextColor(0xFFFFFFFF);badge.setGravity(Gravity.CENTER);badge.setPadding(UiResources.dp(this,14),UiResources.dp(this,4),UiResources.dp(this,14),UiResources.dp(this,4));badge.setBackground(rounded(primary,0,UiResources.dp(this,16)));stripHead.addView(badge,new LinearLayout.LayoutParams(-2,-2));
  stripCard.addView(stripHead,new LinearLayout.LayoutParams(-1,-2));
  HorizontalScrollView stripScroll=new HorizontalScrollView(this);stripScroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);stripScroll.setHorizontalScrollBarEnabled(false);LinearLayout strip=new LinearLayout(this);strip.setOrientation(LinearLayout.HORIZONTAL);stripScroll.addView(strip);
  LinearLayout.LayoutParams ssLp=new LinearLayout.LayoutParams(-1,-2);ssLp.topMargin=UiResources.dp(this,8);stripCard.addView(stripScroll,ssLp);
  LinearLayout.LayoutParams scLp=new LinearLayout.LayoutParams(-1,-2);scLp.setMargins(UiResources.dp(this,4),0,UiResources.dp(this,4),UiResources.dp(this,8));list.addView(stripCard,scLp);
  // contacts card
  LinearLayout listCard=new LinearLayout(this);listCard.setOrientation(LinearLayout.VERTICAL);listCard.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);listCard.setBackground(rounded(cardBg,stroke,UiResources.dp(this,20)));
  LinearLayout head=new LinearLayout(this);head.setOrientation(LinearLayout.HORIZONTAL);head.setGravity(Gravity.CENTER_VERTICAL);head.setPadding(UiResources.dp(this,14),UiResources.dp(this,10),UiResources.dp(this,14),UiResources.dp(this,10));
  TextView listTitle=tvp("جهات الاتصال",16);boldFont(listTitle);listTitle.setGravity(Gravity.START);head.addView(listTitle,new LinearLayout.LayoutParams(0,-2,1));
  TextView selAllText=tvp("تحديد الكل",14);selAllText.setTextColor(primary);head.addView(selAllText,new LinearLayout.LayoutParams(-2,-2));
  CheckBox selAll=new CheckBox(this);head.addView(selAll,new LinearLayout.LayoutParams(-2,-2));listCard.addView(head,new LinearLayout.LayoutParams(-1,-2));
  LinearLayout rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);listCard.addView(rows,new LinearLayout.LayoutParams(-1,-2));
  LinearLayout.LayoutParams lcLp=new LinearLayout.LayoutParams(-1,-2);lcLp.setMargins(UiResources.dp(this,4),0,UiResources.dp(this,4),0);list.addView(listCard,lcLp);
  list.addView(new View(this),new LinearLayout.LayoutParams(1,UiResources.dp(this,96)));
  // bottom bar
  if(bulkPickBar!=null&&contentHost!=null)contentHost.removeView(bulkPickBar);
  bulkPickBar=new LinearLayout(this);bulkPickBar.setOrientation(LinearLayout.HORIZONTAL);bulkPickBar.setGravity(Gravity.CENTER_VERTICAL);bulkPickBar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);bulkPickBar.setPadding(UiResources.dp(this,14),UiResources.dp(this,10),UiResources.dp(this,14),UiResources.dp(this,10));bulkPickBar.setBackground(rounded(cardBg,stroke,UiResources.dp(this,22)));bulkPickBar.setElevation(UiResources.dp(this,6));
  LinearLayout barText=new LinearLayout(this);barText.setOrientation(LinearLayout.VERTICAL);TextView barCount=tvp("",16);barCount.setTextColor(primary);boldFont(barCount);barCount.setGravity(Gravity.START);TextView barHint=tvp("يمكنك إضافة المزيد قبل المتابعة",12);barHint.setTextColor(dim);barHint.setGravity(Gravity.START);barText.addView(barCount);barText.addView(barHint);bulkPickBar.addView(barText,new LinearLayout.LayoutParams(0,-2,1));
  TextView next=tvp("التالي",17);next.setTextColor(0xFFFFFFFF);boldFont(next);next.setGravity(Gravity.CENTER);next.setBackground(rounded(primary,0,UiResources.dp(this,26)));next.setClickable(true);next.setFocusable(true);bulkPickBar.addView(next,new LinearLayout.LayoutParams(UiResources.dp(this,140),UiResources.dp(this,48)));
  FrameLayout.LayoutParams barLp=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);barLp.setMargins(UiResources.dp(this,4),0,UiResources.dp(this,4),UiResources.dp(this,6));contentHost.addView(bulkPickBar,barLp);
  final ArrayList<String[]> shown=new ArrayList<>();
  Runnable refreshSelection=()->{
   badge.setText(getString(R.string.compose_selected_count_short,bulkPickSelected.size()));stripCard.setVisibility(bulkPickSelected.isEmpty()?View.GONE:View.VISIBLE);
   strip.removeAllViews();
   for(String[] person:new ArrayList<>(bulkPickSelected.values())){
    int idx=Math.max(0,bulkPickAll.indexOf(findPerson(person[1])));
    LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.VERTICAL);item.setGravity(Gravity.CENTER_HORIZONTAL);item.setPadding(UiResources.dp(this,8),0,UiResources.dp(this,8),0);
    FrameLayout av=new FrameLayout(this);av.addView(pickAvatar(idx,56));TextView x=tvp("✕",10);x.setPadding(0,0,0,0);x.setTextColor(0xFFFFFFFF);x.setGravity(Gravity.CENTER);x.setBackground(rounded(UiResources.color(this,R.color.error),0,UiResources.dp(this,10)));av.addView(x,new FrameLayout.LayoutParams(UiResources.dp(this,20),UiResources.dp(this,20),Gravity.BOTTOM|Gravity.START));
    item.addView(av,new LinearLayout.LayoutParams(UiResources.dp(this,60),UiResources.dp(this,60)));
    String label=person[0].trim().isEmpty()?person[1]:person[0].trim();TextView nm=tvp(label,13);nm.setGravity(Gravity.CENTER);nm.setSingleLine(true);nm.setEllipsize(android.text.TextUtils.TruncateAt.END);nm.setMaxWidth(UiResources.dp(this,84));item.addView(nm);
    final String key=pickKey(person[1]);item.setOnClickListener(v->{bulkPickSelected.remove(key);renderPickRows(rows,shown,selAll);});
    strip.addView(item);
   }
   barCount.setText(getString(R.string.pick_selected_bar,bulkPickSelected.size()));
   boolean all=!shown.isEmpty();for(String[] person:shown)if(!bulkPickSelected.containsKey(pickKey(person[1]))){all=false;break;}
   selAll.setOnCheckedChangeListener(null);selAll.setChecked(all);selAll.setOnCheckedChangeListener(selAllListener(shown,rows,selAll));
  };
  pickRefresh=refreshSelection;
  q.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){bulkPickQuery=s.toString().trim();if(!bulkPickQuery.isEmpty())bulkPickSelectionMode=true;renderPickRows(rows,shown,selAll);}public void afterTextChanged(android.text.Editable e){}});
  selAllText.setOnClickListener(v->selAll.setChecked(!selAll.isChecked()));
  next.setOnClickListener(v->{
   if(bulkPickSelected.isEmpty()){Toast.makeText(this,"حدد مستلمًا واحدًا على الأقل",Toast.LENGTH_SHORT).show();return;}
   StringBuilder text=new StringBuilder(bulkDraftNumbers.trim());int added=0;
   for(String[] person:bulkPickSelected.values()){String number=person[1];if(bulkContainsNumber(text.toString(),number))continue;if(text.length()>0)text.append('\n');text.append(number);if(!person[0].trim().isEmpty())text.append(", ").append(person[0].trim());added++;}
   bulkDraftNumbers=text.toString();Toast.makeText(this,"أُضيف "+added+" جهة محددة إلى القائمة؛ راجع التكرار قبل الإرسال.",Toast.LENGTH_LONG).show();
   bulkPickSelected.clear();bulkPickQuery="";bulkReviewExpanded=false;filter="bulk-review";render();
  });
  renderPickRows(rows,shown,selAll);
 }
 Runnable pickRefresh;
 String[] findPerson(String number){String key=pickKey(number);for(String[] p:bulkPickAll)if(pickKey(p[1]).equals(key))return p;return null;}
 void boldFont(TextView t){try{t.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this,R.font.almarai_bold));}catch(Exception ignored){t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);}}
 android.widget.CompoundButton.OnCheckedChangeListener selAllListener(ArrayList<String[]> shown,LinearLayout rows,CheckBox selAll){return (v,checked)->{bulkPickSelectionMode=true;updateBulkPickCheckboxVisibility(rows);for(String[] person:shown){String key=pickKey(person[1]);if(checked)bulkPickSelected.put(key,new String[]{person[0],key});else bulkPickSelected.remove(key);}renderPickRows(rows,shown,selAll);};}
 void renderPickRows(LinearLayout rows,ArrayList<String[]> shown,CheckBox selAll){
  bulkPickRows=rows;
  rows.removeAllViews();shown.clear();String qq=bulkPickQuery.toLowerCase(Locale.ROOT);
  for(int i=0;i<bulkPickAll.size();i++){
   String[] person=bulkPickAll.get(i);String name=person[0],number=person[1];
   if(!qq.isEmpty()&&!name.toLowerCase(Locale.ROOT).contains(qq)&&!number.toLowerCase(Locale.ROOT).contains(qq))continue;
   shown.add(person);final String key=pickKey(number);
   LinearLayout row=new LinearLayout(this){@Override public boolean performClick(){return super.performClick();}};row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);row.setPadding(UiResources.dp(this,12),UiResources.dp(this,10),UiResources.dp(this,10),UiResources.dp(this,10));row.setTag(person);
   View av=pickAvatar(i,48);row.addView(av);
   LinearLayout labels=new LinearLayout(this);labels.setOrientation(LinearLayout.VERTICAL);labels.setPadding(UiResources.dp(this,12),0,UiResources.dp(this,8),0);
   TextView nm=tvp(name.isEmpty()?number:name,16);boldFont(nm);nm.setGravity(Gravity.START);labels.addView(nm);
   if(!name.isEmpty()){TextView num=tvp(number,14);num.setTextColor(UiResources.color(this,R.color.on_surface_variant));num.setGravity(Gravity.START);num.setTextDirection(View.TEXT_DIRECTION_LTR);labels.addView(num);}
   row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
   CheckBox cb=new CheckBox(this);cb.setChecked(bulkPickSelected.containsKey(key));cb.setVisibility(bulkPickSelectionMode||!bulkPickQuery.trim().isEmpty()?View.VISIBLE:View.INVISIBLE);cb.setOnCheckedChangeListener((v,checked)->setBulkPickChecked(name,key,checked));row.addView(cb);
   row.setOnClickListener(v->cb.setChecked(!cb.isChecked()));
   row.setOnLongClickListener(v->{bulkPickSelectionMode=true;bulkPickDragActive=true;bulkPickDragValue=!bulkPickSelected.containsKey(key);bulkPickLastDragKey="";updateBulkPickCheckboxVisibility(rows);applyBulkPickDragSelection(person,bulkPickDragValue);bulkPickLastDragKey=key;v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);requestBulkPickParentInterception(v,true);return true;});
   row.setOnTouchListener((v,event)->{int action=event.getActionMasked();if(action==android.view.MotionEvent.ACTION_MOVE&&bulkPickDragActive){requestBulkPickParentInterception(v,true);updateBulkPickDragAt(event.getRawY());return true;}if((action==android.view.MotionEvent.ACTION_UP||action==android.view.MotionEvent.ACTION_CANCEL)&&bulkPickDragActive){bulkPickDragActive=false;bulkPickLastDragKey="";requestBulkPickParentInterception(v,false);return true;}if(action==android.view.MotionEvent.ACTION_UP){v.performClick();return true;}return false;});
   rows.addView(row,new LinearLayout.LayoutParams(-1,-2));
   View line=new View(this);line.setBackgroundColor(UiResources.color(this,R.color.divider));LinearLayout.LayoutParams ll=new LinearLayout.LayoutParams(-1,1);ll.setMargins(UiResources.dp(this,12),0,UiResources.dp(this,12),0);rows.addView(line,ll);
  }
  if(shown.isEmpty())rows.addView(tvp("لا توجد نتائج مطابقة",15));
  if(pickRefresh!=null)pickRefresh.run();
 }

 void setBulkPickChecked(String name,String key,boolean checked){
  if(checked)bulkPickSelected.put(key,new String[]{name,key});else bulkPickSelected.remove(key);
  if(pickRefresh!=null)pickRefresh.run();
 }
 void updateBulkPickCheckboxVisibility(LinearLayout rows){
  if(rows==null)return;
  for(int i=0;i<rows.getChildCount();i++){
   View child=rows.getChildAt(i);if(!(child.getTag() instanceof String[]))continue;
   if(child instanceof ViewGroup&&((ViewGroup)child).getChildCount()>2){
    View check=((ViewGroup)child).getChildAt(2);
    if(check instanceof CheckBox)check.setVisibility(bulkPickSelectionMode?View.VISIBLE:View.INVISIBLE);
   }
  }
 }
 void requestBulkPickParentInterception(View child,boolean disallow){
  android.view.ViewParent parent=child.getParent();
  while(parent!=null){parent.requestDisallowInterceptTouchEvent(disallow);if(parent==bulkPickScroll)break;parent=parent.getParent();}
 }
 void applyBulkPickDragSelection(String[] person,boolean checked){
  if(person==null||person.length<2)return;
  String key=pickKey(person[1]);boolean changed=checked?!bulkPickSelected.containsKey(key):bulkPickSelected.containsKey(key);
  if(checked)bulkPickSelected.put(key,new String[]{person[0],key});else bulkPickSelected.remove(key);
  if(bulkPickRows!=null){
   for(int i=0;i<bulkPickRows.getChildCount();i++){
    View row=bulkPickRows.getChildAt(i);Object tag=row.getTag();
    if(!(tag instanceof String[]))continue;
    String[] item=(String[])tag;if(!pickKey(item[1]).equals(key))continue;
    if(row instanceof ViewGroup&&((ViewGroup)row).getChildCount()>2){
     View check=((ViewGroup)row).getChildAt(2);
     if(check instanceof CheckBox){CheckBox box=(CheckBox)check;box.setOnCheckedChangeListener(null);box.setChecked(checked);box.setVisibility(View.VISIBLE);box.setOnCheckedChangeListener((button,isChecked)->setBulkPickChecked(item[0],key,isChecked));}
    }
    break;
   }
  }
  if(changed&&pickRefresh!=null)pickRefresh.run();
 }
 void updateBulkPickDragAt(float rawY){
  if(bulkPickRows==null||bulkPickScroll==null)return;
  int[] scrollLocation=new int[2];bulkPickScroll.getLocationOnScreen(scrollLocation);
  int edge=UiResources.dp(this,44);
  if(rawY<scrollLocation[1]+edge)bulkPickScroll.scrollBy(0,-UiResources.dp(this,20));
  else if(rawY>scrollLocation[1]+bulkPickScroll.getHeight()-edge)bulkPickScroll.scrollBy(0,UiResources.dp(this,20));
  int[] rowsLocation=new int[2];bulkPickRows.getLocationOnScreen(rowsLocation);
  int y=(int)rawY-rowsLocation[1]+bulkPickScroll.getScrollY();
  for(int i=0;i<bulkPickRows.getChildCount();i++){
   View row=bulkPickRows.getChildAt(i);Object tag=row.getTag();
   if(!(tag instanceof String[])||y<row.getTop()||y>row.getBottom())continue;
   String[] person=(String[])tag;String key=pickKey(person[1]);
   if(!key.equals(bulkPickLastDragKey)){applyBulkPickDragSelection(person,bulkPickDragValue);bulkPickLastDragKey=key;}
   break;
  }
 }

 TextView tvp(String text,int sp){TextView t=tv(text,sp);t.setPadding(0,0,0,0);return t;}

 ArrayList<String[]> parseDraftRecipients(){
  ArrayList<String[]> out=new ArrayList<>();HashSet<String> seen=new HashSet<>();
  for(String line:bulkDraftNumbers.split("\\r?\\n")){String[] p=line.trim().split(",",2);String number=pickKey(p[0].trim());if(!number.matches("\\+?[0-9]{5,20}"))continue;if(seen.add(number))out.add(new String[]{p.length>1?p[1].trim():"",number});}
  return out;
 }
 void removeDraftRecipient(String number){
  String key=pickKey(number);StringBuilder kept=new StringBuilder();
  for(String line:bulkDraftNumbers.split("\\r?\\n")){if(line.trim().isEmpty())continue;if(pickKey(line.trim().split(",",2)[0].trim()).equals(key))continue;if(kept.length()>0)kept.append('\n');kept.append(line.trim());}
  bulkDraftNumbers=kept.toString();
 }
 EditText reviewField(String hint,String value,int which){
  EditText f=new EditText(this);f.setHint(hint);f.setSingleLine(true);f.setTextSize(14);f.setTextColor(UiResources.color(this,R.color.on_surface));f.setHintTextColor(UiResources.color(this,R.color.on_surface_variant));f.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);f.setPadding(UiResources.dp(this,16),0,UiResources.dp(this,16),0);f.setBackground(rounded(UiResources.color(this,R.color.card_surface),UiResources.color(this,R.color.card_stroke),UiResources.dp(this,24)));f.setText(value);
  f.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){if(which==0)bulkDraftName=s.toString();else bulkDraftGroup=s.toString();}public void afterTextChanged(android.text.Editable e){}});
  return f;
 }
 void renderBulkReview(){
  list.setPadding(UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,8));
  final int primary=UiResources.color(this,R.color.primary),cardBg=UiResources.color(this,R.color.card_surface),stroke=UiResources.color(this,R.color.card_stroke),dim=UiResources.color(this,R.color.on_surface_variant);
  final ArrayList<String[]> recipients=parseDraftRecipients();
  addBulkScreenHeader("مراجعة المستلمين","bulk-pick");
  TextView step=tvp("الخطوة 2 من 4",13);step.setTextColor(dim);step.setGravity(Gravity.START);LinearLayout.LayoutParams stepLp=new LinearLayout.LayoutParams(-1,-2);stepLp.setMargins(UiResources.dp(this,8),0,UiResources.dp(this,8),UiResources.dp(this,6));list.addView(step,stepLp);
  LinearLayout progress=new LinearLayout(this);progress.setOrientation(LinearLayout.HORIZONTAL);progress.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);progress.setBackground(rounded(UiResources.color(this,R.color.primary_container),0,UiResources.dp(this,4)));View fill=new View(this);fill.setBackground(rounded(primary,0,UiResources.dp(this,4)));progress.addView(fill,new LinearLayout.LayoutParams(0,-1,50));progress.addView(new View(this),new LinearLayout.LayoutParams(0,-1,50));LinearLayout.LayoutParams pgLp=new LinearLayout.LayoutParams(-1,UiResources.dp(this,6));pgLp.setMargins(UiResources.dp(this,8),0,UiResources.dp(this,8),UiResources.dp(this,10));list.addView(progress,pgLp);
  // recipients card
  LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);card.setPadding(UiResources.dp(this,14),UiResources.dp(this,12),UiResources.dp(this,14),UiResources.dp(this,8));card.setBackground(rounded(cardBg,stroke,UiResources.dp(this,20)));
  LinearLayout head=new LinearLayout(this);head.setOrientation(LinearLayout.HORIZONTAL);head.setGravity(Gravity.CENTER_VERTICAL);
  TextView ttl=tvp("جهات الاتصال المحددة",16);boldFont(ttl);ttl.setGravity(Gravity.START);head.addView(ttl,new LinearLayout.LayoutParams(0,-2,1));
  TextView cnt=tvp(String.valueOf(recipients.size()),26);cnt.setTextColor(primary);boldFont(cnt);head.addView(cnt,new LinearLayout.LayoutParams(-2,-2));card.addView(head,new LinearLayout.LayoutParams(-1,-2));
  TextView hint=tvp("يمكنك مراجعة القائمة وحذف أي مستلم قبل المتابعة.",13);hint.setTextColor(dim);hint.setGravity(Gravity.START);LinearLayout.LayoutParams hLp=new LinearLayout.LayoutParams(-1,-2);hLp.topMargin=UiResources.dp(this,4);hLp.bottomMargin=UiResources.dp(this,6);card.addView(hint,hLp);
  int limit=bulkReviewExpanded?recipients.size():Math.min(5,recipients.size());
  for(int i=0;i<limit;i++){
   final String[] person=recipients.get(i);
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);row.setPadding(0,UiResources.dp(this,8),0,UiResources.dp(this,8));
   row.addView(pickAvatar(i,48));
   LinearLayout labels=new LinearLayout(this);labels.setOrientation(LinearLayout.VERTICAL);labels.setPadding(UiResources.dp(this,12),0,UiResources.dp(this,8),0);
   TextView nm=tvp(person[0].isEmpty()?person[1]:person[0],16);boldFont(nm);nm.setGravity(Gravity.START);labels.addView(nm);
   if(!person[0].isEmpty()){TextView num=tvp(person[1],14);num.setTextColor(dim);num.setGravity(Gravity.START);num.setTextDirection(View.TEXT_DIRECTION_LTR);labels.addView(num);}
   row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
   TextView x=tvp("✕",14);x.setTextColor(0xFFFFFFFF);x.setGravity(Gravity.CENTER);x.setBackground(rounded(UiResources.color(this,R.color.error),0,UiResources.dp(this,16)));x.setContentDescription(getString(R.string.bulk_remove_recipient));x.setClickable(true);x.setOnClickListener(v->{removeDraftRecipient(person[1]);render();});row.addView(x,new LinearLayout.LayoutParams(UiResources.dp(this,32),UiResources.dp(this,32)));
   card.addView(row,new LinearLayout.LayoutParams(-1,-2));
   View line=new View(this);line.setBackgroundColor(UiResources.color(this,R.color.divider));card.addView(line,new LinearLayout.LayoutParams(-1,1));
  }
  if(recipients.isEmpty())card.addView(tvp("لا يوجد مستلمون. ارجع واختر جهات اتصال.",14));
  if(!bulkReviewExpanded&&recipients.size()>limit){TextView more=tvp("مرِّر لمراجعة بقية المستلمين",14);more.setTextColor(dim);more.setGravity(Gravity.CENTER);more.setPadding(0,UiResources.dp(this,10),0,UiResources.dp(this,6));more.setClickable(true);more.setOnClickListener(v->{bulkReviewExpanded=true;render();});card.addView(more,new LinearLayout.LayoutParams(-1,-2));}
  LinearLayout.LayoutParams cLp=new LinearLayout.LayoutParams(-1,-2);cLp.setMargins(UiResources.dp(this,4),0,UiResources.dp(this,4),UiResources.dp(this,10));list.addView(card,cLp);
  // names card
  LinearLayout names=new LinearLayout(this);names.setOrientation(LinearLayout.VERTICAL);names.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);names.setPadding(UiResources.dp(this,14),UiResources.dp(this,12),UiResources.dp(this,14),UiResources.dp(this,14));names.setBackground(rounded(cardBg,stroke,UiResources.dp(this,20)));
  LinearLayout groupRow=new LinearLayout(this);groupRow.setOrientation(LinearLayout.HORIZONTAL);groupRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
  LinearLayout groupCol=new LinearLayout(this);groupCol.setOrientation(LinearLayout.VERTICAL);
  TextView gl=tvp("اسم المجموعة (اختياري)",15);boldFont(gl);gl.setGravity(Gravity.START);groupCol.addView(gl,new LinearLayout.LayoutParams(-1,-2));
  EditText groupField=reviewField("مثال: الأصدقاء",bulkDraftGroup,1);LinearLayout.LayoutParams gfLp=new LinearLayout.LayoutParams(-1,UiResources.dp(this,48));gfLp.topMargin=UiResources.dp(this,8);groupCol.addView(groupField,gfLp);
  groupRow.addView(groupCol,new LinearLayout.LayoutParams(0,-2,1));
  LinearLayout save=new LinearLayout(this);save.setOrientation(LinearLayout.VERTICAL);save.setGravity(Gravity.CENTER);save.setPadding(UiResources.dp(this,6),UiResources.dp(this,6),UiResources.dp(this,6),UiResources.dp(this,6));save.setBackground(rounded(UiResources.color(this,R.color.primary_container),0,UiResources.dp(this,16)));save.setClickable(true);save.setFocusable(true);save.setOnClickListener(v->saveReviewAsGroup(recipients));
  ImageView saveIcon=new ImageView(this);saveIcon.setImageResource(R.drawable.ic_bulk_save);save.addView(saveIcon,new LinearLayout.LayoutParams(UiResources.dp(this,24),UiResources.dp(this,24)));
  TextView saveText=tvp("حفظ المستلمين كمجموعة",13);saveText.setTextColor(primary);boldFont(saveText);saveText.setGravity(Gravity.CENTER);save.addView(saveText,new LinearLayout.LayoutParams(-2,-2));
  LinearLayout.LayoutParams svLp=new LinearLayout.LayoutParams(UiResources.dp(this,112),-1);svLp.setMarginEnd(0);svLp.setMarginStart(UiResources.dp(this,10));groupRow.addView(save,svLp);
  names.addView(groupRow,new LinearLayout.LayoutParams(-1,-2));
  LinearLayout campaignHead=new LinearLayout(this);campaignHead.setOrientation(LinearLayout.HORIZONTAL);campaignHead.setGravity(Gravity.CENTER_VERTICAL);campaignHead.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
  ImageView tagIcon=new ImageView(this);tagIcon.setImageResource(R.drawable.ic_bulk_tag);campaignHead.addView(tagIcon,new LinearLayout.LayoutParams(UiResources.dp(this,22),UiResources.dp(this,22)));
  TextView cl=tvp("اسم الحملة (اختياري)",15);boldFont(cl);cl.setGravity(Gravity.START);cl.setPadding(UiResources.dp(this,8),0,0,0);campaignHead.addView(cl,new LinearLayout.LayoutParams(0,-2,1));
  LinearLayout.LayoutParams clLp=new LinearLayout.LayoutParams(-1,-2);clLp.topMargin=UiResources.dp(this,16);names.addView(campaignHead,clLp);
  EditText campaignField=reviewField("مثال: حملة التوعية",bulkDraftName,0);LinearLayout.LayoutParams cfLp=new LinearLayout.LayoutParams(-1,UiResources.dp(this,48));cfLp.topMargin=UiResources.dp(this,8);names.addView(campaignField,cfLp);
  LinearLayout.LayoutParams nLp=new LinearLayout.LayoutParams(-1,-2);nLp.setMargins(UiResources.dp(this,4),0,UiResources.dp(this,4),0);list.addView(names,nLp);
  list.addView(new View(this),new LinearLayout.LayoutParams(1,UiResources.dp(this,96)));
  // sticky bar
  if(bulkPickBar!=null&&contentHost!=null)contentHost.removeView(bulkPickBar);
  bulkPickBar=new LinearLayout(this);bulkPickBar.setOrientation(LinearLayout.HORIZONTAL);bulkPickBar.setGravity(Gravity.CENTER_VERTICAL);bulkPickBar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);bulkPickBar.setPadding(UiResources.dp(this,14),UiResources.dp(this,10),UiResources.dp(this,14),UiResources.dp(this,10));bulkPickBar.setBackground(rounded(cardBg,stroke,UiResources.dp(this,22)));bulkPickBar.setElevation(UiResources.dp(this,6));
  LinearLayout barText=new LinearLayout(this);barText.setOrientation(LinearLayout.VERTICAL);TextView b1=tvp("جاهز للمتابعة",16);boldFont(b1);b1.setGravity(Gravity.START);TextView b2=tvp(getString(R.string.bulk_ready_count,recipients.size()),14);b2.setTextColor(primary);b2.setGravity(Gravity.START);barText.addView(b1);barText.addView(b2);bulkPickBar.addView(barText,new LinearLayout.LayoutParams(0,-2,1));
  TextView next=tvp("التالي",17);next.setTextColor(0xFFFFFFFF);boldFont(next);next.setGravity(Gravity.CENTER);next.setBackground(rounded(primary,0,UiResources.dp(this,26)));next.setClickable(true);next.setFocusable(true);
  next.setOnClickListener(v->{if(recipients.isEmpty()){Toast.makeText(this,"حدد مستلمًا واحدًا على الأقل",Toast.LENGTH_SHORT).show();return;}filter="bulk-compose";render();});
  bulkPickBar.addView(next,new LinearLayout.LayoutParams(UiResources.dp(this,140),UiResources.dp(this,48)));
  FrameLayout.LayoutParams barLp=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);barLp.setMargins(UiResources.dp(this,4),0,UiResources.dp(this,4),UiResources.dp(this,6));contentHost.addView(bulkPickBar,barLp);
 }
 void saveReviewAsGroup(ArrayList<String[]> recipients){
  String groupName=bulkDraftGroup.trim();
  if(groupName.isEmpty()||recipients.isEmpty()){Toast.makeText(this,"أدخل اسم المجموعة ومستلمًا واحدًا على الأقل",Toast.LENGTH_LONG).show();return;}
  long gid=db.createGroup(groupName);if(gid<0){Toast.makeText(this,"تعذر حفظ المجموعة؛ قد يكون الاسم مستخدمًا من قبل",Toast.LENGTH_LONG).show();return;}
  for(String[] person:recipients)db.addGroupMember(gid,person[1],person[0]);
  Toast.makeText(this,getString(R.string.bulk_group_saved,groupName,recipients.size()),Toast.LENGTH_LONG).show();
 }

 static boolean isBulkSuccessStatus(String st){return "تم الإرسال".equals(st)||"تم التسليم".equals(st)||"لم يتم التسليم".equals(st)||"sent".equals(st)||"delivered".equals(st);}
 static boolean isBulkFailedStatus(String st){return "لم يتم الإرسال".equals(st)||"فشل".equals(st)||"failed".equals(st);}
 final Runnable bulkTrackRefresh=()->{if("bulk-track".equals(filter)&&list!=null&&otherScroll!=null){final int y=otherScroll.getScrollY();render();otherScroll.post(()->otherScroll.scrollTo(0,y));}};
 String bulkAgo(long ts){
  long diff=Math.max(0L,System.currentTimeMillis()-ts);long minutes=diff/60000L;
  if(minutes<1)return getString(R.string.bulk_ago_now);
  if(minutes==1)return getString(R.string.bulk_ago_minute_one);if(minutes==2)return getString(R.string.bulk_ago_minute_two);if(minutes<=10)return getString(R.string.bulk_ago_minutes_few,(int)minutes);if(minutes<60)return getString(R.string.bulk_ago_minutes_many,(int)minutes);
  long hours=minutes/60;if(hours<24)return getString(R.string.bulk_ago_hours,(int)hours);
  return getString(R.string.bulk_ago_days,(int)(hours/24));
 }
 View statColumn(int iconRes,int color,String label,int value){
  LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);col.setGravity(Gravity.CENTER_HORIZONTAL);col.setPadding(0,UiResources.dp(this,10),0,UiResources.dp(this,10));
  ImageView ic=new ImageView(this);ic.setImageResource(iconRes);ic.setColorFilter(color);col.addView(ic,new LinearLayout.LayoutParams(UiResources.dp(this,28),UiResources.dp(this,28)));
  TextView l=tvp(label,13);boldFont(l);l.setGravity(Gravity.CENTER);LinearLayout.LayoutParams ll=new LinearLayout.LayoutParams(-2,-2);ll.topMargin=UiResources.dp(this,4);col.addView(l,ll);
  TextView v=tvp(String.valueOf(value),24);v.setTextColor(color);boldFont(v);v.setGravity(Gravity.CENTER);col.addView(v,new LinearLayout.LayoutParams(-2,-2));
  return col;
 }
 void renderBulkTrack(){
  threadHandler.removeCallbacks(bulkTrackRefresh);
  list.setPadding(UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,8));
  final int primary=UiResources.color(this,R.color.primary),cardBg=UiResources.color(this,R.color.card_surface),stroke=UiResources.color(this,R.color.card_stroke),dim=UiResources.color(this,R.color.on_surface_variant),green=UiResources.color(this,R.color.bulk_success),red=UiResources.color(this,R.color.error);
  addBulkScreenHeader("تفاصيل الإرسال","bulk");
  if(bulkPickBar!=null&&contentHost!=null){contentHost.removeView(bulkPickBar);bulkPickBar=null;}
  long id=bulkTrackCampaignId;if(id<=0L)id=SmsSending.firstActiveBulkCampaignId();
  String name=null;int total=0,sent=0,failed=0,pending=0;long created=0L;
  android.database.Cursor c=db.listBulkCampaigns();
  try{long firstId=0L;while(c.moveToNext()){long cid=c.getLong(c.getColumnIndexOrThrow("id"));if(firstId==0L)firstId=cid;if(cid==id||(id<=0L&&cid==firstId)){id=cid;name=c.getString(c.getColumnIndexOrThrow("name"));total=c.getInt(c.getColumnIndexOrThrow("recipient_count"));sent=c.getInt(c.getColumnIndexOrThrow("sent_count"));failed=c.getInt(c.getColumnIndexOrThrow("failed_count"));pending=c.getInt(c.getColumnIndexOrThrow("pending_count"));created=c.getLong(c.getColumnIndexOrThrow("created_at"));if(cid==id)break;}}}finally{c.close();}
  if(name==null){list.addView(tvp("لا توجد حملة لعرض تفاصيلها.",15));return;}
  final long campaignId=id;final String campaignName=name;
  // operations (most recent first)
  final ArrayList<Object[]> ops=new ArrayList<>();int inFlight=0;
  android.database.Cursor oc=db.getReadableDatabase().rawQuery("SELECT r.address,r.display_name,r.status,r.message_id,COALESCE(m.ts,0) FROM bulk_campaign_recipients r LEFT JOIN messages m ON m.id=r.message_id WHERE r.campaign_id=? AND r.message_id IS NOT NULL ORDER BY m.ts DESC,r.id DESC",new String[]{String.valueOf(campaignId)});
  try{while(oc.moveToNext()){String st=oc.getString(2);if(!isBulkSuccessStatus(st)&&!isBulkFailedStatus(st))inFlight++;ops.add(new Object[]{oc.getString(0),oc.getString(1),st,oc.getLong(3),oc.getLong(4)});}}finally{oc.close();}
  final boolean running=SmsSending.isBulkCampaignRunning(campaignId);
  final int done=sent+failed;final int pct=total<=0?0:Math.round(done*100f/total);
  final boolean active=running||inFlight>0;
  String stateLabel=active?"جاري الإرسال":(pending>0?"متوقف":"مكتمل");
  // summary card
  LinearLayout summary=new LinearLayout(this);summary.setOrientation(LinearLayout.HORIZONTAL);summary.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);summary.setGravity(Gravity.CENTER_VERTICAL);summary.setPadding(UiResources.dp(this,14),UiResources.dp(this,14),UiResources.dp(this,14),UiResources.dp(this,14));summary.setBackground(rounded(cardBg,stroke,UiResources.dp(this,20)));
  FrameLayout ringBox=new FrameLayout(this);ProgressRingView ring=new ProgressRingView(this,UiResources.color(this,R.color.primary_container),primary);ring.setFraction(total<=0?0f:done/(float)total);ringBox.addView(ring,new FrameLayout.LayoutParams(-1,-1));
  LinearLayout ringText=new LinearLayout(this);ringText.setOrientation(LinearLayout.VERTICAL);ringText.setGravity(Gravity.CENTER);TextView pctText=tvp(pct+"%",24);boldFont(pctText);pctText.setGravity(Gravity.CENTER);TextView stText=tvp(stateLabel,13);stText.setTextColor(primary);stText.setGravity(Gravity.CENTER);ringText.addView(pctText);ringText.addView(stText);ringBox.addView(ringText,new FrameLayout.LayoutParams(-1,-1));
  summary.addView(ringBox,new LinearLayout.LayoutParams(UiResources.dp(this,120),UiResources.dp(this,120)));
  LinearLayout info=new LinearLayout(this);info.setOrientation(LinearLayout.VERTICAL);info.setPadding(UiResources.dp(this,14),0,0,0);
  TextView counts=tvp(done+" / "+total,26);boldFont(counts);counts.setGravity(Gravity.START);counts.setTextDirection(View.TEXT_DIRECTION_LTR);info.addView(counts);
  TextView ofTotal=tvp(getString(R.string.bulk_sent_of_total,total),13);ofTotal.setTextColor(dim);ofTotal.setGravity(Gravity.START);info.addView(ofTotal);
  LinearLayout bar=new LinearLayout(this);bar.setOrientation(LinearLayout.HORIZONTAL);bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);bar.setBackground(rounded(UiResources.color(this,R.color.primary_container),0,UiResources.dp(this,6)));View fill=new View(this);fill.setBackground(rounded(primary,0,UiResources.dp(this,6)));bar.addView(fill,new LinearLayout.LayoutParams(0,-1,Math.max(pct,0)));bar.addView(new View(this),new LinearLayout.LayoutParams(0,-1,Math.max(100-pct,0)));LinearLayout.LayoutParams bLp=new LinearLayout.LayoutParams(-1,UiResources.dp(this,8));bLp.topMargin=UiResources.dp(this,10);info.addView(bar,bLp);
  if(running&&done>0&&total>done){long remainMs=Math.max(0L,(System.currentTimeMillis()-created))/done*(total-done);long secs=remainMs/1000L;String eta=String.format(Locale.US,"%02d:%02d:%02d",secs/3600,(secs%3600)/60,secs%60);LinearLayout etaRow=new LinearLayout(this);etaRow.setOrientation(LinearLayout.HORIZONTAL);etaRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);etaRow.setGravity(Gravity.CENTER_VERTICAL);ImageView clock=new ImageView(this);clock.setImageResource(R.drawable.ic_bulk_clock);clock.setColorFilter(dim);etaRow.addView(clock,new LinearLayout.LayoutParams(UiResources.dp(this,18),UiResources.dp(this,18)));TextView etaText=tvp(getString(R.string.bulk_eta,eta),13);etaText.setTextColor(dim);etaText.setGravity(Gravity.START);etaText.setPadding(UiResources.dp(this,6),0,0,0);etaRow.addView(etaText);LinearLayout.LayoutParams eLp=new LinearLayout.LayoutParams(-1,-2);eLp.topMargin=UiResources.dp(this,10);info.addView(etaRow,eLp);}
  summary.addView(info,new LinearLayout.LayoutParams(0,-2,1));
  LinearLayout.LayoutParams sumLp=new LinearLayout.LayoutParams(-1,-2);sumLp.setMargins(UiResources.dp(this,4),0,UiResources.dp(this,4),UiResources.dp(this,10));list.addView(summary,sumLp);
  // stats
  LinearLayout stats=new LinearLayout(this);stats.setOrientation(LinearLayout.HORIZONTAL);stats.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);stats.setBackground(rounded(cardBg,stroke,UiResources.dp(this,20)));
  int[] vals={done,sent,failed,Math.max(0,total-done)};String[] labels={"المرسلة","الناجحة","الفاشلة","المتبقية"};int[] cols={primary,green,red,UiResources.color(this,R.color.on_surface)};int[] icons={R.drawable.ic_send,R.drawable.ic_bulk_check,R.drawable.ic_bulk_retry,R.drawable.ic_bulk_clock};
  for(int i=0;i<4;i++){if(i>0){View div=new View(this);div.setBackgroundColor(stroke);LinearLayout.LayoutParams dLp=new LinearLayout.LayoutParams(1,-1);dLp.setMargins(0,UiResources.dp(this,12),0,UiResources.dp(this,12));stats.addView(div,dLp);}stats.addView(statColumn(icons[i],cols[i],labels[i],vals[i]),new LinearLayout.LayoutParams(0,-2,1));}
  LinearLayout.LayoutParams stLp=new LinearLayout.LayoutParams(-1,-2);stLp.setMargins(UiResources.dp(this,4),0,UiResources.dp(this,4),UiResources.dp(this,10));list.addView(stats,stLp);
  // recent operations
  LinearLayout opsCard=new LinearLayout(this);opsCard.setOrientation(LinearLayout.VERTICAL);opsCard.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);opsCard.setPadding(UiResources.dp(this,14),UiResources.dp(this,12),UiResources.dp(this,14),UiResources.dp(this,8));opsCard.setBackground(rounded(cardBg,stroke,UiResources.dp(this,20)));
  LinearLayout opsHead=new LinearLayout(this);opsHead.setOrientation(LinearLayout.HORIZONTAL);opsHead.setGravity(Gravity.CENTER_VERTICAL);ImageView listIcon=new ImageView(this);listIcon.setImageResource(R.drawable.ic_bulk_list);listIcon.setColorFilter(primary);opsHead.addView(listIcon,new LinearLayout.LayoutParams(UiResources.dp(this,22),UiResources.dp(this,22)));TextView opsTitle=tvp("آخر العمليات",16);boldFont(opsTitle);opsTitle.setGravity(Gravity.START);opsTitle.setPadding(UiResources.dp(this,8),0,0,0);opsHead.addView(opsTitle);opsCard.addView(opsHead,new LinearLayout.LayoutParams(-1,-2));
  int shownOps=bulkTrackExpanded?ops.size():Math.min(5,ops.size());
  for(int i=0;i<shownOps;i++){
   final Object[] op=ops.get(i);final String address=(String)op[0];String display=(String)op[1];final String st=(String)op[2];final long messageId=(Long)op[3];final long ts=(Long)op[4];
   if(display==null||display.trim().isEmpty())display=contactName(address);
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);row.setPadding(0,UiResources.dp(this,8),0,UiResources.dp(this,8));
   row.addView(pickAvatar(i,44));
   LinearLayout labelsCol=new LinearLayout(this);labelsCol.setOrientation(LinearLayout.VERTICAL);labelsCol.setPadding(UiResources.dp(this,12),0,UiResources.dp(this,8),0);
   TextView nm=tvp(display.isEmpty()?address:display,16);boldFont(nm);nm.setGravity(Gravity.START);labelsCol.addView(nm);
   if(!display.isEmpty()){TextView num=tvp(address,13);num.setTextColor(dim);num.setGravity(Gravity.START);num.setTextDirection(View.TEXT_DIRECTION_LTR);labelsCol.addView(num);}
   row.addView(labelsCol,new LinearLayout.LayoutParams(0,-2,1));
   boolean isFail=isBulkFailedStatus(st),isOk=isBulkSuccessStatus(st);int stColor=isFail?red:(isOk?green:primary);
   String stText2=isFail?"فشل الإرسال":("تم التسليم".equals(st)||"delivered".equals(st)?"تم التسليم":(isOk?("لم يتم التسليم".equals(st)?"لم يتم التسليم":"تم الإرسال"):"جارٍ الإرسال"));
   LinearLayout stCol=new LinearLayout(this);stCol.setOrientation(LinearLayout.VERTICAL);TextView stView=tvp(stText2,14);stView.setTextColor(stColor);boldFont(stView);stView.setGravity(Gravity.END);stCol.addView(stView);
   if(ts>0){TextView ago=tvp(bulkAgo(ts),12);ago.setTextColor(dim);ago.setGravity(Gravity.END);stCol.addView(ago);}
   row.addView(stCol,new LinearLayout.LayoutParams(-2,-2));
   ImageView stIcon=new ImageView(this);stIcon.setImageResource(isFail?R.drawable.ic_bulk_retry:R.drawable.ic_bulk_check);stIcon.setColorFilter(stColor);LinearLayout.LayoutParams siLp=new LinearLayout.LayoutParams(UiResources.dp(this,26),UiResources.dp(this,26));siLp.setMarginStart(UiResources.dp(this,8));row.addView(stIcon,siLp);
   if(isFail){row.setClickable(true);row.setOnClickListener(v->confirmResendBulkRecipient(campaignId,address,messageId));}
   opsCard.addView(row,new LinearLayout.LayoutParams(-1,-2));
   View line=new View(this);line.setBackgroundColor(UiResources.color(this,R.color.divider));opsCard.addView(line,new LinearLayout.LayoutParams(-1,1));
  }
  if(ops.isEmpty())opsCard.addView(tvp("لا توجد عمليات إرسال بعد.",14));
  if(!bulkTrackExpanded&&ops.size()>shownOps){TextView more=tvp("عرض المزيد من العمليات",14);more.setTextColor(primary);more.setGravity(Gravity.CENTER);more.setPadding(0,UiResources.dp(this,10),0,UiResources.dp(this,6));more.setClickable(true);more.setOnClickListener(v->{bulkTrackExpanded=true;render();});opsCard.addView(more,new LinearLayout.LayoutParams(-1,-2));}
  LinearLayout.LayoutParams opsLp=new LinearLayout.LayoutParams(-1,-2);opsLp.setMargins(UiResources.dp(this,4),0,UiResources.dp(this,4),UiResources.dp(this,10));list.addView(opsCard,opsLp);
  if(running){
   LinearLayout note=new LinearLayout(this);note.setOrientation(LinearLayout.VERTICAL);note.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);note.setPadding(UiResources.dp(this,14),UiResources.dp(this,10),UiResources.dp(this,14),UiResources.dp(this,10));note.setBackground(rounded(UiResources.color(this,R.color.primary_container),0,UiResources.dp(this,18)));
   LinearLayout noteHead=new LinearLayout(this);noteHead.setOrientation(LinearLayout.HORIZONTAL);noteHead.setGravity(Gravity.CENTER_VERTICAL);ImageView ni=new ImageView(this);ni.setImageResource(R.drawable.ic_bulk_info);ni.setColorFilter(primary);noteHead.addView(ni,new LinearLayout.LayoutParams(UiResources.dp(this,22),UiResources.dp(this,22)));TextView nt=tvp("معلومات مهمة",15);boldFont(nt);nt.setGravity(Gravity.START);nt.setPadding(UiResources.dp(this,8),0,0,0);noteHead.addView(nt);note.addView(noteHead);
   TextView nb=tvp("يمكنك إيقاف الإرسال في أي وقت بالضغط على زر الإيقاف أدناه.",13);nb.setTextColor(dim);nb.setGravity(Gravity.START);LinearLayout.LayoutParams nbLp=new LinearLayout.LayoutParams(-1,-2);nbLp.topMargin=UiResources.dp(this,4);note.addView(nb,nbLp);
   LinearLayout.LayoutParams noteLp=new LinearLayout.LayoutParams(-1,-2);noteLp.setMargins(UiResources.dp(this,4),0,UiResources.dp(this,4),0);list.addView(note,noteLp);
  }
  list.addView(new View(this),new LinearLayout.LayoutParams(1,UiResources.dp(this,running?96:24)));
  if(running){
   LinearLayout stop=new LinearLayout(this);stop.setOrientation(LinearLayout.HORIZONTAL);stop.setGravity(Gravity.CENTER);stop.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);stop.setBackground(rounded(red,0,UiResources.dp(this,28)));stop.setClickable(true);stop.setFocusable(true);stop.setElevation(UiResources.dp(this,6));
   TextView stopText=tvp("إيقاف الإرسال",18);stopText.setTextColor(0xFFFFFFFF);boldFont(stopText);stop.addView(stopText);View square=new View(this);square.setBackground(rounded(0xFFFFFFFF,0,UiResources.dp(this,3)));LinearLayout.LayoutParams sqLp=new LinearLayout.LayoutParams(UiResources.dp(this,16),UiResources.dp(this,16));sqLp.setMarginStart(UiResources.dp(this,10));stop.addView(square,sqLp);
   stop.setOnClickListener(v->{SmsSending.cancelBulkCampaign(campaignId);Toast.makeText(this,"تم إيقاف الإرسال؛ لن تُرسل الرسائل المتبقية.",Toast.LENGTH_LONG).show();render();});
   bulkPickBar=stop;FrameLayout.LayoutParams stopLp=new FrameLayout.LayoutParams(-1,UiResources.dp(this,56),Gravity.BOTTOM);stopLp.setMargins(UiResources.dp(this,4),0,UiResources.dp(this,4),UiResources.dp(this,8));contentHost.addView(stop,stopLp);
  }
  if(active)threadHandler.postDelayed(bulkTrackRefresh,1500L);
 }
 void confirmResendBulkRecipient(long campaignId,String address,long messageId){
  new AlertDialog.Builder(this).setTitle("هل تريد إعادة الإرسال؟").setMessage("سيُعاد إرسال الرسالة إلى هذا المستلم فقط.").setNegativeButton("إلغاء",null).setPositiveButton("موافق",(dlg,which)->resendBulkRecipient(campaignId,address,messageId)).show();
 }
 void resendBulkRecipient(long campaignId,String address,long messageId){
  String status=null,body=null;
  android.database.Cursor sc=db.getReadableDatabase().rawQuery("SELECT status FROM bulk_campaign_recipients WHERE campaign_id=? AND message_id=?",new String[]{String.valueOf(campaignId),String.valueOf(messageId)});
  try{if(sc.moveToFirst())status=sc.getString(0);}finally{sc.close();}
  if(!isBulkFailedStatus(status)){Toast.makeText(this,"تغيّرت حالة هذه الرسالة؛ لن تُعاد.",Toast.LENGTH_SHORT).show();render();return;}
  android.database.Cursor bc=db.getReadableDatabase().rawQuery("SELECT body FROM messages WHERE id=?",new String[]{String.valueOf(messageId)});
  try{if(bc.moveToFirst())body=bc.getString(0);}finally{bc.close();}
  if(body==null||body.isEmpty()){Toast.makeText(this,"تعذّر العثور على نص الرسالة الأصلية.",Toast.LENGTH_LONG).show();return;}
  final String text=body;
  chooseSmsSubscription(new SubscriptionChoiceCallback(){public void onSelected(int subId){
   android.database.Cursor again=db.getReadableDatabase().rawQuery("SELECT status FROM bulk_campaign_recipients WHERE campaign_id=? AND message_id=?",new String[]{String.valueOf(campaignId),String.valueOf(messageId)});String now=null;try{if(again.moveToFirst())now=again.getString(0);}finally{again.close();}
   if(!isBulkFailedStatus(now))return;
   db.updateBulkRecipientStatus(messageId,"جارٍ الإرسال");android.content.Context appContext=getApplicationContext();
   SmsSending.BULK_EXECUTOR.execute(()->SmsSending.sendSmsInBackground(appContext,new Db(appContext),address,text,"BULK",5000,6000,subId,false,messageId,campaignId));
   render();
  }public void onCancelled(){}});
 }
 void confirmBulk(){
  String enteredCampaignName=bulkCampaignName==null?"":bulkCampaignName.getText().toString().trim();final String campaignName=enteredCampaignName.isEmpty()?getString(R.string.bulk_default_campaign_name,new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault()).format(new Date())):enteredCampaignName;String raw=bulkNumbers.getText().toString().trim(),body=bulkBody.getText().toString().trim();if(raw.isEmpty()||body.isEmpty()){Toast.makeText(this,"أدخل المستلمين ونص الرسالة أولًا",Toast.LENGTH_SHORT).show();return;}
  ArrayList<String[]> recipients=new ArrayList<>();HashSet<String> seenNumbers=new HashSet<>();int invalid=0;boolean firstLine=true;
  for(String line:raw.split("\\r?\\n")){String[] p=line.trim().split(",",2);String number=p[0].trim();if(firstLine&&(number.toLowerCase(Locale.ROOT).contains("phone")||number.toLowerCase(Locale.ROOT).contains("number")||number.contains("رقم"))){firstLine=false;continue;}firstLine=false;if(number.isEmpty())continue;number=number.replaceAll("[\\s()\\-]","");if(!number.matches("\\+?[0-9]{5,20}")){invalid++;continue;}String name=p.length>1?p[1].trim():"";if(seenNumbers.add(number))recipients.add(new String[]{number,name});}
  if(recipients.isEmpty()){Toast.makeText(this,"لم يتم العثور على أرقام صالحة؛ استخدم رقمًا واحدًا في كل سطر.",Toast.LENGTH_LONG).show();return;}
  final int invalidCount=invalid;bulkUiStep=4;new AlertDialog.Builder(this).setCustomTitle(bulkProgressHeader(4,"تأكيد الإرسال",null)).setMessage("سيتم إرسال "+recipients.size()+" رسالة نصية"+(invalidCount>0?"، وسيتم تجاهل "+invalidCount+" سطر غير صالح":"")+". قد تُحتسب رسوم من شركة الاتصالات. أرسل فقط لمن وافقوا على تلقي الرسائل.")
  .setNegativeButton("رجوع للكتابة",(dialog,which)->{bulkUiStep=3;if(bulkBody!=null)bulkDraftBody=bulkBody.getText().toString();saveBulkDraft();}).setOnCancelListener(dialog->{if(bulkUiStep==4)bulkUiStep=3;}).setPositiveButton("إرسال",(dialog,which)->chooseSmsSubscription(new SubscriptionChoiceCallback(){public void onSelected(int subId){Toast.makeText(MainActivity.this,"بدأت معالجة قائمة الإرسال في الخلفية؛ ستُحدَّث حالة كل مستلم على حدة.",Toast.LENGTH_LONG).show();android.content.Context appContext=getApplicationContext();Db appDb=new Db(appContext);long campaignId=appDb.createBulkCampaign(campaignName,recipients);if(campaignId<=0){bulkUiStep=3;Toast.makeText(MainActivity.this,"تعذّر حفظ سجل الحملة؛ لم يبدأ الإرسال.",Toast.LENGTH_LONG).show();return;}rememberSimForRecipients(recipients,subId);SmsSending.enqueueBulkSend(appContext,appDb,recipients,body,subId,campaignId);bulkUiStep=0;bulkTrackCampaignId=campaignId;bulkTrackExpanded=false;filter="bulk-track";selectedBottomTab="conversations";render();}public void onCancelled(){bulkUiStep=3;}})).show();
 }
 void groupsScreen(){
  if(bulkPickBar!=null&&contentHost!=null){contentHost.removeView(bulkPickBar);bulkPickBar=null;}
  list.setPadding(UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,16));
  final int primary=UiResources.color(this,R.color.primary),cardBg=UiResources.color(this,R.color.card_surface),stroke=UiResources.color(this,R.color.card_stroke),dim=UiResources.color(this,R.color.on_surface_variant);
  addBulkScreenHeader("مجموعاتي","bulk");
  LinearLayout searchRow=new LinearLayout(this);searchRow.setOrientation(LinearLayout.HORIZONTAL);searchRow.setGravity(Gravity.CENTER_VERTICAL);searchRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);searchRow.setPadding(UiResources.dp(this,14),0,UiResources.dp(this,14),0);searchRow.setBackground(rounded(cardBg,stroke,UiResources.dp(this,26)));
  ImageView sIcon=new ImageView(this);sIcon.setImageResource(R.drawable.ic_search);sIcon.setColorFilter(dim);searchRow.addView(sIcon,new LinearLayout.LayoutParams(UiResources.dp(this,22),UiResources.dp(this,22)));
  EditText q=new EditText(this);q.setHint("ابحث عن مجموعة...");q.setSingleLine(true);q.setBackground(null);q.setTextSize(14);q.setTextColor(UiResources.color(this,R.color.on_surface));q.setHintTextColor(dim);q.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);q.setText(bulkGroupQuery);searchRow.addView(q,new LinearLayout.LayoutParams(0,UiResources.dp(this,48),1));
  LinearLayout.LayoutParams sLp=new LinearLayout.LayoutParams(-1,UiResources.dp(this,50));sLp.setMargins(UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,12));list.addView(searchRow,sLp);
  LinearLayout head=new LinearLayout(this);head.setOrientation(LinearLayout.HORIZONTAL);head.setGravity(Gravity.CENTER_VERTICAL);head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
  TextView headTitle=tvp("المجموعات المحفوظة",17);boldFont(headTitle);headTitle.setGravity(Gravity.START);head.addView(headTitle,new LinearLayout.LayoutParams(0,-2,1));
  TextView badge=tvp("",13);badge.setTextColor(primary);badge.setGravity(Gravity.CENTER);badge.setPadding(UiResources.dp(this,14),UiResources.dp(this,5),UiResources.dp(this,14),UiResources.dp(this,5));badge.setBackground(rounded(UiResources.color(this,R.color.primary_container),0,UiResources.dp(this,16)));head.addView(badge,new LinearLayout.LayoutParams(-2,-2));
  LinearLayout.LayoutParams hLp=new LinearLayout.LayoutParams(-1,-2);hLp.setMargins(UiResources.dp(this,8),0,UiResources.dp(this,8),UiResources.dp(this,8));list.addView(head,hLp);
  LinearLayout cards=new LinearLayout(this);cards.setOrientation(LinearLayout.VERTICAL);list.addView(cards,new LinearLayout.LayoutParams(-1,-2));
  Runnable fill=()->{
   cards.removeAllViews();String filterText=bulkGroupQuery.toLowerCase(Locale.ROOT);int n=0;
   android.database.Cursor c=db.listGroups();
   try{while(c.moveToNext()){
    final long gid=c.getLong(c.getColumnIndexOrThrow("id"));final String name=c.getString(c.getColumnIndexOrThrow("name"));
    if(!filterText.isEmpty()&&!name.toLowerCase(Locale.ROOT).contains(filterText))continue;
    android.database.Cursor members=db.groupMembers(gid);int count=members.getCount();members.close();n++;
    LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.HORIZONTAL);card.setGravity(Gravity.CENTER_VERTICAL);card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);card.setPadding(UiResources.dp(this,10),UiResources.dp(this,8),UiResources.dp(this,12),UiResources.dp(this,8));card.setBackground(rounded(cardBg,stroke,UiResources.dp(this,20)));card.setClickable(true);card.setFocusable(true);
    LinearLayout iconBox=new LinearLayout(this);iconBox.setGravity(Gravity.CENTER);iconBox.setBackground(rounded(UiResources.color(this,R.color.primary_container),0,UiResources.dp(this,28)));ImageView gi=new ImageView(this);gi.setImageResource(R.drawable.ic_bulk_groups);iconBox.addView(gi,new LinearLayout.LayoutParams(UiResources.dp(this,28),UiResources.dp(this,28)));card.addView(iconBox,new LinearLayout.LayoutParams(UiResources.dp(this,56),UiResources.dp(this,56)));
    LinearLayout labels=new LinearLayout(this);labels.setOrientation(LinearLayout.VERTICAL);labels.setPadding(UiResources.dp(this,14),0,UiResources.dp(this,8),0);
    TextView nm=tvp(name,17);boldFont(nm);nm.setGravity(Gravity.START);labels.addView(nm);TextView cnt=tvp(getString(R.string.bulk_group_members,count),13);cnt.setTextColor(dim);cnt.setGravity(Gravity.START);labels.addView(cnt);
    card.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
    card.setOnClickListener(v->showGroupActions(gid,name));
    LinearLayout.LayoutParams cLp=new LinearLayout.LayoutParams(-1,-2);cLp.setMargins(UiResources.dp(this,4),UiResources.dp(this,3),UiResources.dp(this,4),UiResources.dp(this,3));cards.addView(card,cLp);
   }}finally{c.close();}
   if(n==0)cards.addView(tvp(filterText.isEmpty()?"لم تنشئ أي مجموعة بعد.":"لا توجد مجموعات مطابقة",15));
   badge.setText(n==1?getString(R.string.bulk_groups_one):(n==2?getString(R.string.bulk_groups_two):getString(R.string.bulk_groups_count,n)));
  };
  q.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){bulkGroupQuery=s.toString().trim();fill.run();}public void afterTextChanged(android.text.Editable e){}});
  fill.run();
  LinearLayout add=new LinearLayout(this);add.setOrientation(LinearLayout.HORIZONTAL);add.setGravity(Gravity.CENTER);add.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);add.setBackground(rounded(primary,0,UiResources.dp(this,28)));add.setClickable(true);add.setFocusable(true);
  TextView addText=tvp("إضافة مجموعة جديدة",17);addText.setTextColor(0xFFFFFFFF);boldFont(addText);add.addView(addText);
  ImageView plus=new ImageView(this);plus.setImageResource(R.drawable.ic_add);plus.setColorFilter(0xFFFFFFFF);LinearLayout.LayoutParams plLp=new LinearLayout.LayoutParams(UiResources.dp(this,24),UiResources.dp(this,24));plLp.setMarginStart(UiResources.dp(this,10));add.addView(plus,plLp);
  add.setOnClickListener(v->createGroupDialog());
  LinearLayout.LayoutParams aLp=new LinearLayout.LayoutParams(-1,UiResources.dp(this,56));aLp.setMargins(UiResources.dp(this,4),UiResources.dp(this,12),UiResources.dp(this,4),0);list.addView(add,aLp);
 }
 void showGroupActions(long gid,String name){
  new AlertDialog.Builder(this).setTitle(name).setItems(new String[]{"استخدام في الرسائل الجماعية","إضافة مستلمين","حذف المجموعة"},(dlg,which)->{
   if(which==0){
    android.database.Cursor m=db.groupMembers(gid);StringBuilder numbers=new StringBuilder();
    while(m.moveToNext()){if(numbers.length()>0)numbers.append('\n');numbers.append(m.getString(m.getColumnIndexOrThrow("address")));String person=m.getString(m.getColumnIndexOrThrow("name"));if(person!=null&&!person.trim().isEmpty())numbers.append(", ").append(person);}
    m.close();bulkDraftNumbers=numbers.toString();bulkDraftGroup=name;pendingBulkNumbers=bulkDraftNumbers;bulkReviewExpanded=false;selectedBottomTab="conversations";beginBulkRecipientSelection();
   }else if(which==1)addGroupMembersDialog(gid);
   else new AlertDialog.Builder(this).setTitle("حذف المجموعة").setMessage("سيتم حذف المجموعة وأعضائها المحفوظين، ولن تُحذف الرسائل السابقة.").setNegativeButton("إلغاء",null).setPositiveButton("حذف",(d2,w2)->{db.deleteGroup(gid);render();}).show();
  }).show();
 }
 void createGroupDialog(){LinearLayout p=new LinearLayout(this);p.setOrientation(LinearLayout.VERTICAL);EditText name=new EditText(this);name.setHint("اسم المجموعة، مثل العائلة أو العمل");EditText members=new EditText(this);members.setHint("رقم الهاتف, الاسم — مستلم في كل سطر");members.setMinLines(5);members.setGravity(Gravity.TOP);p.addView(name);p.addView(members);new AlertDialog.Builder(this).setTitle("إنشاء مجموعة").setView(p).setNegativeButton("إلغاء",null).setPositiveButton("حفظ", (d,w)->{String groupName=name.getText().toString().trim(),raw=members.getText().toString().trim();if(groupName.isEmpty()||raw.isEmpty()){Toast.makeText(this,"أدخل اسم المجموعة ومستلمًا واحدًا على الأقل",Toast.LENGTH_LONG).show();return;}long gid=db.createGroup(groupName);if(gid<0){Toast.makeText(this,"تعذر حفظ المجموعة؛ قد يكون الاسم مستخدمًا من قبل",Toast.LENGTH_LONG).show();return;}int added=0;for(String line:raw.split("\\r?\\n")){String[] part=line.trim().split(",",2);String number=part[0].trim();if(number.isEmpty())continue;db.addGroupMember(gid,number,part.length>1?part[1]:"");added++;}Toast.makeText(this,"تم حفظ المجموعة: "+added+" مستلم",Toast.LENGTH_LONG).show();render();}).show();}
 void addGroupMembersDialog(long gid){LinearLayout p=new LinearLayout(this);p.setOrientation(LinearLayout.VERTICAL);EditText members=new EditText(this);members.setHint("رقم الهاتف, الاسم — مستلم في كل سطر");members.setMinLines(5);members.setGravity(Gravity.TOP);p.addView(members);new AlertDialog.Builder(this).setTitle("إضافة مستلمين للمجموعة").setView(p).setNegativeButton("إلغاء",null).setPositiveButton("حفظ",(dlg,which)->{int added=0,invalid=0;for(String line:members.getText().toString().split("\\r?\\n")){String[] part=line.trim().split(",",2);String number=part[0].trim().replaceAll("[\\s()\\-]","");if(number.isEmpty())continue;if(!number.matches("\\+?[0-9]{5,20}")){invalid++;continue;}db.addGroupMember(gid,number,part.length>1?part[1]:"");added++;}String message="تم حفظ "+added+" مستلم";if(invalid>0)message+="؛ تم تجاهل "+invalid+" رقم غير صالح";Toast.makeText(this,message,Toast.LENGTH_LONG).show();render();}).show();}void importFile(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,44);}
 protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(r==REQUEST_SELECTION_UNLOCK){if(c==RESULT_OK){for(String address:new ArrayList<>(pendingSelectionUnlockAddresses))ConversationLockStore.setLocked(this,address,false);finishSelectionAction();}pendingSelectionUnlockAddresses.clear();return;}if(r==44&&c==RESULT_OK&&d!=null){try{InputStream in=getContentResolver().openInputStream(d.getData());BufferedReader br=new BufferedReader(new InputStreamReader(in));StringBuilder s=new StringBuilder();String line;while((line=br.readLine())!=null)s.append(line).append('\n');br.close();if(bulkSmsFlow!=null&&bulkSmsFlow.step==1){int added=bulkSmsFlow.addImportedLines(s.toString());Toast.makeText(this,added>0?"تمت إضافة "+added+" أرقام دون تكرار":"لم تتم إضافة أرقام صالحة أو أن الأرقام موجودة مسبقًا",Toast.LENGTH_LONG).show();}else if(bulkNumbers!=null){bulkNumbers.setText(s.toString());Toast.makeText(this,"تم تحميل محتوى الملف إلى قائمة المستلمين؛ راجعه قبل الإرسال.",Toast.LENGTH_LONG).show();}}catch(Exception e){Toast.makeText(this,"تعذّر قراءة الملف: "+e.getMessage(),Toast.LENGTH_LONG).show();}}}

 LinearLayout createContactAvatar(String number,String name){int size=(int)(getResources().getDisplayMetrics().density*52);LinearLayout holder=new LinearLayout(this);holder.setGravity(Gravity.CENTER);FrameLayout avatar=new FrameLayout(this);avatar.setBackground(rounded(UiResources.color(MainActivity.this,R.color.avatar_container),0,size/2));avatar.setClipToOutline(true);ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setTag(number);TextView fallback=new TextView(this);fallback.setGravity(Gravity.CENTER);String label=name==null||name.trim().isEmpty()?number:name.trim();fallback.setText(label.isEmpty()?"?":label.substring(0,1));fallback.setTextSize(18);fallback.setTypeface(Typeface.DEFAULT,Typeface.BOLD);fallback.setTextColor(UiResources.color(MainActivity.this,R.color.primary_variant));fallback.setMaxLines(1);fallback.setEllipsize(android.text.TextUtils.TruncateAt.END);avatar.addView(image,new FrameLayout.LayoutParams(-1,-1));avatar.addView(fallback,new FrameLayout.LayoutParams(-1,-1));android.graphics.Bitmap cached=contactBitmapCache.get(number);if(cached!=null){image.setImageBitmap(cached);image.setVisibility(View.VISIBLE);fallback.setVisibility(View.GONE);}else{image.setVisibility(View.GONE);ContactData data;synchronized(contactCache){data=contactCache.get(number);}if(data!=null&&data.photoUri!=null)loadContactPhotoAsync(number,data.photoUri,image,fallback);}holder.addView(avatar,new LinearLayout.LayoutParams(size,size));return holder;}

 String contactName(String number){synchronized(contactCache){ContactData cached=contactCache.get(number);if(cached!=null)return cached.name;}synchronized(contactLookupPending){if(contactLookupPending.add(number)){DATA_EXECUTOR.execute(()->{loadContactData(number);synchronized(contactLookupPending){contactLookupPending.remove(number);}if(!isFinishing()&&!isDestroyed()){contactRefreshHandler.removeCallbacks(contactRefreshRunnable);contactRefreshHandler.postDelayed(contactRefreshRunnable,500);}});}}return "";}

 boolean requestContactsPermissionAtStartupOnce(){if(checkSelfPermission("android.permission.READ_CONTACTS")==PackageManager.PERMISSION_GRANTED)return false;android.content.SharedPreferences prefs=getSharedPreferences("runtime_permissions",MODE_PRIVATE);if(prefs.getBoolean("contacts_auto_request_done",false))return false;if(prefs.getBoolean("contacts_permission_explained",false)){prefs.edit().putBoolean("contacts_auto_request_done",true).apply();return false;}prefs.edit().putBoolean("contacts_auto_request_done",true).putBoolean("contacts_permission_explained",true).apply();new AlertDialog.Builder(this).setTitle("السماح بجهات الاتصال").setMessage("يُستخدم هذا الإذن لعرض أسماء جهات الاتصال وصورها في القوائم ومنتقي الإرسال. عند رفضه ستظل الأرقام ظاهرة، ويمكنك منح الإذن لاحقًا من تبويب جهات الاتصال.").setNegativeButton("ليس الآن",(d,w)->requestNotificationPermissionIfNeeded()).setPositiveButton("متابعة",(d,w)->requestContactsPermission()).show();return true;}
 void requestPermissionsIfNeeded(){ArrayList<String> needed=new ArrayList<>();String[] base={"android.permission.SEND_SMS","android.permission.RECEIVE_SMS","android.permission.READ_SMS"};for(String p:base)if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)needed.add(p);if(!needed.isEmpty()){basePermissionRequestPending=true;requestPermissions(needed.toArray(new String[0]),5);return;}if(!requestContactsPermissionAtStartupOnce())requestNotificationPermissionIfNeeded();}
 void requestNotificationPermissionIfNeeded(){if(basePermissionRequestPending||Build.VERSION.SDK_INT<33||!getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(this)))return;String permission="android.permission.POST_NOTIFICATIONS";if(checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED){getSharedPreferences("runtime_permissions",MODE_PRIVATE).edit().putBoolean("post_notifications_requested",true).apply();return;}android.content.SharedPreferences prefs=getSharedPreferences("runtime_permissions",MODE_PRIVATE);if(prefs.getBoolean("post_notifications_requested",false))return;prefs.edit().putBoolean("post_notifications_requested",true).apply();requestPermissions(new String[]{permission},70);}
 void requestDefault(){if(Build.VERSION.SDK_INT>=29){RoleManager rm=(RoleManager)getSystemService(ROLE_SERVICE);if(rm!=null&&rm.isRoleAvailable(RoleManager.ROLE_SMS)&&!rm.isRoleHeld(RoleManager.ROLE_SMS))startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_SMS),99);}else{Intent i=new Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT);i.putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME,getPackageName());startActivity(i);}}
 static class CursorWrapper{android.database.Cursor c;CursorWrapper(android.database.Cursor x){c=x;}boolean moveToNext(){return c.moveToNext();}String getString(String col){return c.getString(c.getColumnIndexOrThrow(col));}void close(){c.close();}}

}
