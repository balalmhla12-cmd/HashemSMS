package com.hashem.sms;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.DiffUtil;
import androidx.core.content.ContextCompat;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.provider.ContactsContract;
import android.net.Uri;
import android.telephony.SmsManager;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;import androidx.appcompat.widget.PopupMenu;
import android.widget.*;
import java.util.*;
import com.google.mlkit.nl.languageid.*;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.common.model.DownloadConditions;

public class ConversationActivity extends androidx.appcompat.app.AppCompatActivity {
    static final class AccessibleTextView extends androidx.appcompat.widget.AppCompatTextView { AccessibleTextView(android.content.Context context){super(context);} @Override public boolean performClick(){return super.performClick();} }
    Db db; String address; LinearLayout root; RecyclerView messages; ConversationAdapter messageAdapter; EditText search, composer; TextView selectionTitle; ActionMode actionMode; final ArrayList<Long> selected = new ArrayList<>();
    private static final ExecutorService MESSAGE_EXECUTOR = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean readMarkInFlight = false;
    private long latestFailedMessageId = -1L;
    private FrameLayout messagesFrame;
    private View conversationTopBar;
    private AccessibleTextView conversationJumpButton;
    private int pendingNewIncomingCount=0;
    private boolean jumpToOldestRequested=false;
    private boolean continuousJumpActive=false;
    private boolean conversationScrollInProgress=false;
    private final Runnable showConversationJumpButton=()->{
        if(conversationScrollInProgress&&!continuousJumpActive&&conversationJumpButton!=null&&messages!=null
                &&(messages.canScrollVertically(-1)||messages.canScrollVertically(1)))
            conversationJumpButton.setVisibility(View.VISIBLE);
    };
    private int conversationJumpDirection=1;
    private final Runnable hideConversationJumpButton=()->{if(conversationJumpButton!=null&&!continuousJumpActive&&pendingNewIncomingCount==0)conversationJumpButton.setVisibility(View.GONE);};
    private int continuousJumpDirection=1;
    private final Runnable continuousJumpTask=new Runnable(){@Override public void run(){if(!continuousJumpActive||messages==null)return;if((continuousJumpDirection>0&&!messages.canScrollVertically(1))||(continuousJumpDirection<0&&!messages.canScrollVertically(-1))){stopContinuousJump();return;}messages.scrollBy(0,continuousJumpDirection*UiResources.dp(ConversationActivity.this,12));mainHandler.postDelayed(this,16L);}};
    private final AtomicInteger loadGeneration = new AtomicInteger();
    private static final int MESSAGE_PAGE_SIZE = 200;
    private int loadedMessageLimit = MESSAGE_PAGE_SIZE;
    private boolean hasMoreOlderMessages = true;
    private boolean loadingOlderPage = false;
    private LinearLayoutManager messageLayoutManager;
    private boolean firstMessageLoad = true;
    private boolean smsReceiverRegistered;
    private final Runnable smsUpdateDebounce = () -> loadMessages(false);
    private final Runnable searchDebounce = () -> loadMessages(false);
    private final BroadcastReceiver smsUpdatedReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            mainHandler.removeCallbacks(smsUpdateDebounce);
            mainHandler.postDelayed(smsUpdateDebounce, 250L);
        }
    };
    int purple;
    private String conversationDisplayName = "";
    private TextView contactAvatar;
    private ImageView contactPhoto;
    private android.graphics.Bitmap contactPhotoBitmap;
    private androidx.activity.result.ActivityResultLauncher<androidx.activity.result.PickVisualMediaRequest> imagePicker;
    private androidx.activity.result.ActivityResultLauncher<Uri> cameraCapture;
    private androidx.activity.result.ActivityResultLauncher<String[]> documentPicker;
    private androidx.activity.result.ActivityResultLauncher<Intent> contactPicker;
    private Uri pendingCameraUri;
    private String pendingAttachmentMime = "image/jpeg";
    private float messageTextScale = 1f;
    private android.view.ScaleGestureDetector messageScaleDetector;
    private LinearLayout attachmentPreview;
    private Button simSelectorButton;
    private ImageView attachmentPreviewImage;
    private TextView attachmentPreviewLabel;
    private java.io.File pendingImageFile;
    private Uri pendingImageUri;
    private int attachmentPreparationGeneration=0;
    private boolean attachmentPreparing=false;
    private final Map<Long,String> translatedMessageCache = new HashMap<>();
    private final Set<Long> translatedMessageVisible = new HashSet<>();
    private boolean translationInProgress;
    private Translator activeTranslator;

    SubscriptionChoiceCallback pendingSubscriptionAction;
    private boolean pendingForceSimPicker = false;

    TextView tv(String s,int size){ TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(UiResources.color(ConversationActivity.this,R.color.conversation_text)); t.setPadding(UiResources.dp(this,18),UiResources.dp(this,12),UiResources.dp(this,18),UiResources.dp(this,12)); return t; }
    GradientDrawable rounded(int color,int stroke,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius*getResources().getDisplayMetrics().density);if(stroke!=0)d.setStroke(1,color==0?stroke:stroke);return d;}
    GradientDrawable messageGradient(boolean outgoing){GradientDrawable d=new GradientDrawable();d.setColor(UiResources.color(this,outgoing?R.color.bubble_out:R.color.bubble_in));d.setCornerRadius(UiResources.dp(this,20));return d;}
    private void applyConversationBackground(LinearLayout target) {
        target.setBackgroundColor(ColorSettings.conversationBackground(this));
        String path = ColorSettings.backgroundImagePath(this);
        if (path == null || path.trim().isEmpty()) return;
        try {
            android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(path, bounds);
            int targetWidth = Math.max(1, getResources().getDisplayMetrics().widthPixels);
            int targetHeight = Math.max(1, getResources().getDisplayMetrics().heightPixels);
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= targetWidth
                    && bounds.outHeight / (sample * 2) >= targetHeight) {
                sample *= 2;
            }
            android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565;
            android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeFile(path, options);
            if (bitmap != null) {
                android.graphics.drawable.BitmapDrawable background =
                        new android.graphics.drawable.BitmapDrawable(getResources(), bitmap);
                background.setGravity(Gravity.FILL);
                target.setBackground(background);
            }
        } catch (RuntimeException ignored) {
            target.setBackgroundColor(ColorSettings.conversationBackground(this));
        }
    }
    Button actionButton(String label,boolean primary){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(14);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setTextColor(primary?UiResources.color(ConversationActivity.this,R.color.on_primary):UiResources.color(ConversationActivity.this,R.color.primary_variant));b.setPadding(UiResources.dp(this,12),UiResources.dp(this,4),UiResources.dp(this,12),UiResources.dp(this,4));b.setMinHeight(UiResources.dp(this,44));b.setBackground(rounded(primary?purple:UiResources.color(ConversationActivity.this,R.color.primary_container),primary?0:UiResources.color(ConversationActivity.this,R.color.outline),28));b.setStateListAnimator(null);return b;}
    ImageButton iconActionButton(int iconRes,String description,boolean primary){ImageButton b=new ImageButton(this);b.setImageResource(iconRes);b.setContentDescription(description);b.setScaleType(ImageView.ScaleType.CENTER);b.setColorFilter(primary?UiResources.color(ConversationActivity.this,R.color.on_primary):UiResources.color(ConversationActivity.this,R.color.primary_variant));b.setPadding(0,0,0,0);b.setBackground(rounded(primary?purple:UiResources.color(ConversationActivity.this,R.color.primary_container),primary?0:UiResources.color(ConversationActivity.this,R.color.outline),28));b.setStateListAnimator(null);return b;}

    @Override public void onCreate(Bundle b){
        super.onCreate(b);UiResources.configureSystemBars(this);purple=UiResources.color(ConversationActivity.this,R.color.primary);
        imagePicker=registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),this::onImagePicked);
        cameraCapture=registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.TakePicture(),success->{if(success&&pendingCameraUri!=null)onImagePicked(pendingCameraUri);else if(pendingCameraUri!=null){try{getContentResolver().delete(pendingCameraUri,null,null);}catch(Exception ignored){}pendingCameraUri=null;}});
        documentPicker=registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),this::onImagePicked);
        contactPicker=registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),result->{if(result.getResultCode()==Activity.RESULT_OK&&result.getData()!=null)onContactPicked(result.getData().getData());});
        db=new Db(getApplicationContext());
        address=getIntent().getStringExtra("address");
        if(address==null)address="";
        if (ConversationLockStore.isLocked(this,address)) {
            if (!getIntent().getBooleanExtra(ConversationUnlockActivity.EXTRA_AUTHORIZED,false)) {
                Intent gate = new Intent(this,ConversationUnlockActivity.class);
                gate.putExtra(ConversationUnlockActivity.EXTRA_ADDRESS,address);
                startActivity(gate);
                finish();
                return;
            }
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        build();
        resolveConversationTitle();
        loadMessages(true);
    }

    @Override protected void onResume(){
        super.onResume();
        if(db!=null&&messages!=null){
            registerSmsUpdatedReceiver();
            resolveConversationTitle();
            refreshSimSelectorLabel();
            loadMessages(false);
            if(!readMarkInFlight&&db.hasUnreadIncomingMessages(address)){
                markConversationReadAsync();
            }
        }
    }

    @Override protected void onPause(){
        mainHandler.removeCallbacks(smsUpdateDebounce);
        if(smsReceiverRegistered){
            try{unregisterReceiver(smsUpdatedReceiver);}catch(IllegalArgumentException ignored){}
            smsReceiverRegistered=false;
        }
        super.onPause();
    }

    @Override protected void onDestroy(){
        loadGeneration.incrementAndGet();
        mainHandler.removeCallbacks(smsUpdateDebounce);
        mainHandler.removeCallbacks(searchDebounce);
        mainHandler.removeCallbacks(hideConversationJumpButton);
        mainHandler.removeCallbacks(showConversationJumpButton);
        stopContinuousJump();
        if(activeTranslator!=null){activeTranslator.close();activeTranslator=null;}
        super.onDestroy();
    }

    private void registerSmsUpdatedReceiver(){
        if(smsReceiverRegistered)return;
        IntentFilter filter=new IntentFilter(SmsReceiver.ACTION_SMS_UPDATED);
        ContextCompat.registerReceiver(this,smsUpdatedReceiver,filter,ContextCompat.RECEIVER_NOT_EXPORTED);
        smsReceiverRegistered=true;
    }

    private void markConversationReadAsync(){
        if(readMarkInFlight||db==null||!db.hasUnreadIncomingMessages(address))return;
        readMarkInFlight=true;
        final String currentAddress=address;
        MESSAGE_EXECUTOR.execute(()->{
            NotificationHelper.markConversationRead(getApplicationContext(),currentAddress);
            mainHandler.post(()->readMarkInFlight=false);
        });
    }

    private String conversationTitle(){return conversationDisplayName==null||conversationDisplayName.trim().isEmpty()?address:conversationDisplayName;}
    private String initialFor(String value){if(value==null||value.trim().isEmpty())return "?";String trimmed=value.trim();return trimmed.substring(0,1).toUpperCase(Locale.ROOT);}
    private void updateContactAvatar(){if(contactAvatar==null)return;boolean selecting=actionMode!=null&&!selected.isEmpty();if(selecting){contactAvatar.setText(String.valueOf(selected.size()));contactAvatar.setVisibility(View.VISIBLE);if(contactPhoto!=null)contactPhoto.setVisibility(View.GONE);return;}contactAvatar.setText(initialFor(conversationTitle()));if(contactPhoto!=null&&contactPhotoBitmap!=null){contactPhoto.setImageBitmap(contactPhotoBitmap);contactPhoto.setVisibility(View.VISIBLE);contactAvatar.setVisibility(View.GONE);}else{if(contactPhoto!=null)contactPhoto.setVisibility(View.GONE);contactAvatar.setVisibility(View.VISIBLE);}}
    private void resolveConversationTitle(){
        if(selectionTitle==null||actionMode!=null)return;
        selectionTitle.setText(conversationTitle());
        if(address==null||address.trim().isEmpty()||checkSelfPermission("android.permission.READ_CONTACTS")!=PackageManager.PERMISSION_GRANTED)return;
        final String currentAddress=address;
        MESSAGE_EXECUTOR.execute(()->{
            String found="";
            Uri photoUri=null;
            android.graphics.Bitmap photoBitmap=null;
            Cursor cursor=null;
            try{
                Uri lookup=Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI,Uri.encode(currentAddress));
                cursor=getContentResolver().query(lookup,new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME,ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI},null,null,null);
                if(cursor!=null&&cursor.moveToFirst()){String value=cursor.getString(0);if(value!=null)found=value.trim();String rawPhoto=cursor.getString(1);if(rawPhoto!=null&&!rawPhoto.trim().isEmpty())photoUri=Uri.parse(rawPhoto);}
            }catch(Exception e){android.util.Log.w("HashemSMS","Unable to resolve conversation contact name",e);}
            finally{if(cursor!=null)try{cursor.close();}catch(Exception e){android.util.Log.w("HashemSMS","Unable to close contact lookup cursor",e);}}
            if(photoUri!=null){try(java.io.InputStream input=getContentResolver().openInputStream(photoUri)){if(input!=null)photoBitmap=android.graphics.BitmapFactory.decodeStream(input);}catch(Exception e){android.util.Log.w("HashemSMS","Unable to load conversation contact photo",e);}}
            final String displayName=found;
            final android.graphics.Bitmap avatarBitmap=photoBitmap;
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed()||!Objects.equals(address,currentAddress))return;
                conversationDisplayName=displayName;
                contactPhotoBitmap=avatarBitmap;
                if(actionMode==null&&selectionTitle!=null)selectionTitle.setText(conversationTitle());
                updateContactAvatar();
            });
        });
    }

    void build(){
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);root.setPadding(0,0,0,0);applyConversationBackground(root);
        LinearLayout top=new LinearLayout(this);conversationTopBar=top;top.setGravity(Gravity.CENTER_VERTICAL);top.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);top.setPadding(UiResources.dp(this,8),UiResources.dp(this,3),UiResources.dp(this,8),UiResources.dp(this,3));top.setMinimumHeight(UiResources.dp(this,56));top.setBackgroundColor(UiResources.color(this,R.color.primary));
        ImageButton more=iconActionButton(R.drawable.ic_more_vert,"الخيارات",true);more.setOnClickListener(v->conversationMenu(v));top.addView(more,new LinearLayout.LayoutParams(UiResources.dp(this,44),UiResources.dp(this,48)));
        LinearLayout identity=new LinearLayout(this);identity.setOrientation(LinearLayout.VERTICAL);identity.setGravity(Gravity.CENTER);identity.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        selectionTitle=tv(address,20);selectionTitle.setTypeface(Typeface.DEFAULT,Typeface.BOLD);selectionTitle.setGravity(Gravity.CENTER);selectionTitle.setSingleLine(true);selectionTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);selectionTitle.setTextColor(UiResources.color(this,R.color.on_primary));selectionTitle.setPadding(UiResources.dp(this,4),0,UiResources.dp(this,4),0);selectionTitle.setOnClickListener(v->ConversationContactActions.show(this,address,conversationTitle()));
        TextView subtitle=tv("SMS · رسائل نصية",13);subtitle.setGravity(Gravity.CENTER);subtitle.setTextColor(UiResources.color(this,R.color.on_primary));subtitle.setPadding(0,0,0,0);
        identity.addView(selectionTitle);identity.addView(subtitle);top.addView(identity,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton call=iconActionButton(android.R.drawable.ic_menu_call,"اتصال",true);call.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",address,null)));}catch(Exception e){Toast.makeText(this,"تعذّر فتح الاتصال",Toast.LENGTH_SHORT).show();}});top.addView(call,new LinearLayout.LayoutParams(UiResources.dp(this,48),UiResources.dp(this,48)));
        ImageButton back=iconActionButton(R.drawable.ic_arrow_back_right,"رجوع",true);back.setOnClickListener(v->finish());top.addView(back,new LinearLayout.LayoutParams(UiResources.dp(this,48),UiResources.dp(this,48)));root.addView(top);
        search=new EditText(this); search.setHint("بحث في هذه المحادثة"); search.setSingleLine(); search.setTextSize(14);search.setPadding(UiResources.dp(this,16),UiResources.dp(this,4),UiResources.dp(this,16),UiResources.dp(this,4));search.setMinHeight(UiResources.dp(this,48));search.setTextColor(UiResources.color(this,R.color.on_surface));search.setHintTextColor(UiResources.color(this,R.color.on_surface_variant));search.setBackground(rounded(UiResources.color(ConversationActivity.this,R.color.surface_variant),UiResources.color(ConversationActivity.this,R.color.search_border),26));search.setVisibility(View.GONE);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int d){} public void onTextChanged(CharSequence s,int a,int b,int c){mainHandler.removeCallbacks(searchDebounce);mainHandler.postDelayed(searchDebounce,275L);} public void afterTextChanged(Editable e){}}); root.addView(search);
        messages=new ScaleAwareRecyclerView(this);
        messages.setClipToPadding(false);
        messages.setPadding(0,4,0,4);
        messageLayoutManager=new LinearLayoutManager(this);
        messages.setLayoutManager(messageLayoutManager);
        messages.addOnScrollListener(new RecyclerView.OnScrollListener(){
            @Override public void onScrolled(RecyclerView recyclerView,int dx,int dy){
                if(dy>=0||search==null)return;
                int first=messageLayoutManager.findFirstVisibleItemPosition();
                if(first>=0&&first<=2)loadOlderMessages();
            }
        });
        messageAdapter=new ConversationAdapter();
        messages.setAdapter(messageAdapter);
        installMessageRightSwipeDetails();
        messageTextScale=getSharedPreferences("hashem_ui",MODE_PRIVATE).getFloat("message_text_scale",1f);
        messageScaleDetector=new android.view.ScaleGestureDetector(this,new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener(){
            @Override public boolean onScale(android.view.ScaleGestureDetector detector){
                float next=Math.max(0.8f,Math.min(1.8f,messageTextScale*detector.getScaleFactor()));
                if(Math.abs(next-messageTextScale)>0.015f){messageTextScale=next;messageAdapter.notifyItemRangeChanged(0,messageAdapter.getItemCount());}
                return true;
            }
            @Override public void onScaleEnd(android.view.ScaleGestureDetector detector){
                getSharedPreferences("hashem_ui",MODE_PRIVATE).edit().putFloat("message_text_scale",messageTextScale).apply();
            }
        });
        
        messagesFrame=new FrameLayout(this);
        messagesFrame.addView(messages,new FrameLayout.LayoutParams(-1,-1));
        conversationJumpButton=new AccessibleTextView(this);
        conversationJumpButton.setGravity(Gravity.CENTER);
        conversationJumpButton.setSingleLine(true);
        conversationJumpButton.setTextSize(13);
        conversationJumpButton.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        conversationJumpButton.setTextColor(UiResources.color(this,R.color.on_surface));
        conversationJumpButton.setPadding(UiResources.dp(this,10),0,UiResources.dp(this,10),0);
        conversationJumpButton.setMinWidth(UiResources.dp(this,40));
        conversationJumpButton.setBackground(rounded(UiResources.color(this,R.color.card_surface),UiResources.color(this,R.color.card_stroke),40));
        android.graphics.drawable.Drawable jumpIcon=ContextCompat.getDrawable(this,R.drawable.ic_conversation_jump);
        if(jumpIcon!=null){jumpIcon=jumpIcon.mutate();jumpIcon.setTint(UiResources.color(this,R.color.primary_variant));conversationJumpButton.setCompoundDrawablesWithIntrinsicBounds(jumpIcon,null,null,null);}
        conversationJumpButton.setCompoundDrawablePadding(UiResources.dp(this,7));
        conversationJumpButton.setContentDescription("الانتقال إلى آخر الرسائل أو أولها");
        conversationJumpButton.setOnClickListener(v->jumpToConversationEdge());
        FrameLayout.LayoutParams jumpLp=new FrameLayout.LayoutParams(-2,UiResources.dp(this,40),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        jumpLp.setMargins(0,0,0,UiResources.dp(this,10));
        messagesFrame.addView(conversationJumpButton,jumpLp);
        android.view.GestureDetector jumpGestures=new android.view.GestureDetector(this,new android.view.GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(android.view.MotionEvent e){return true;}
            @Override public boolean onSingleTapConfirmed(android.view.MotionEvent e){return true;}
            @Override public boolean onDoubleTap(android.view.MotionEvent e){jumpToConversationBoundary();return true;}
            @Override public void onLongPress(android.view.MotionEvent e){startContinuousJump();}
        });
        conversationJumpButton.setOnTouchListener((view,event)->{
            int action=event.getActionMasked();
            if(action==android.view.MotionEvent.ACTION_DOWN)mainHandler.removeCallbacks(hideConversationJumpButton);
            jumpGestures.onTouchEvent(event);
            if(action==android.view.MotionEvent.ACTION_UP){
                if(event.getEventTime()-event.getDownTime()<android.view.ViewConfiguration.getLongPressTimeout())view.performClick();
                stopContinuousJump();
                mainHandler.removeCallbacks(hideConversationJumpButton);
                mainHandler.postDelayed(hideConversationJumpButton,1200L);
            }else if(action==android.view.MotionEvent.ACTION_CANCEL){
                stopContinuousJump();
                mainHandler.removeCallbacks(hideConversationJumpButton);
                mainHandler.postDelayed(hideConversationJumpButton,1200L);
            }
            return true;
        });
        conversationJumpButton.setVisibility(View.GONE);
        root.addView(messagesFrame,new LinearLayout.LayoutParams(-1,0,1));
        messages.addOnScrollListener(new RecyclerView.OnScrollListener(){
            @Override public void onScrollStateChanged(RecyclerView recyclerView,int newState){
                conversationScrollInProgress=newState!=RecyclerView.SCROLL_STATE_IDLE;
                if(conversationScrollInProgress){
                    if(!continuousJumpActive){mainHandler.removeCallbacks(showConversationJumpButton);mainHandler.postDelayed(showConversationJumpButton,220L);}
                }else{
                    mainHandler.removeCallbacks(showConversationJumpButton);
                    mainHandler.removeCallbacks(hideConversationJumpButton);
                    if(!continuousJumpActive&&conversationJumpButton!=null){
                        if(pendingNewIncomingCount>0){updateNewMessagePill();conversationJumpButton.setVisibility(View.VISIBLE);}
                        else conversationJumpButton.setVisibility(View.GONE);
                    }
                }
            }
            @Override public void onScrolled(RecyclerView recyclerView,int dx,int dy){
                if(dy>0)conversationJumpDirection=1;else if(dy<0)conversationJumpDirection=-1;
                if(pendingNewIncomingCount>0&&!recyclerView.canScrollVertically(1))clearPendingNewMessages();
                updateConversationJumpButton();
            }
        });
        LinearLayout composerRow=new LinearLayout(this);composerRow.setGravity(Gravity.CENTER_VERTICAL);composerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);composerRow.setPadding(UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,4));
        LinearLayout composerField=new LinearLayout(this);composerField.setGravity(Gravity.CENTER_VERTICAL);composerField.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);composerField.setMinimumHeight(UiResources.dp(this,66));composerField.setPadding(UiResources.dp(this,5),UiResources.dp(this,4),UiResources.dp(this,5),UiResources.dp(this,4));composerField.setBackground(rounded(UiResources.color(ConversationActivity.this,R.color.surface_variant),UiResources.color(ConversationActivity.this,R.color.search_border),22));LinearLayout.LayoutParams composerFieldLp=new LinearLayout.LayoutParams(0,UiResources.dp(this,66),1);composerFieldLp.setMargins(0,0,UiResources.dp(this,5),0);composerRow.addView(composerField,composerFieldLp);
        composer=new EditText(this);composer.setHint("رسالة نصية");composer.setTextSize(16);composer.setMinLines(1);composer.setMaxLines(4);composer.setMinimumHeight(UiResources.dp(this,44));composer.setMaxHeight(UiResources.dp(this,82));composer.setVerticalScrollBarEnabled(true);composer.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);composer.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);composer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);composer.setTextDirection(View.TEXT_DIRECTION_RTL);composer.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);composer.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);composer.setPadding(UiResources.dp(this,8),UiResources.dp(this,5),UiResources.dp(this,8),UiResources.dp(this,5));composer.setTextColor(UiResources.color(this,R.color.on_surface));composer.setHintTextColor(UiResources.color(this,R.color.on_surface_variant));composer.setBackgroundColor(android.graphics.Color.TRANSPARENT);composerField.addView(composer,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton emoji=iconActionButton(R.drawable.ic_emoji,"إدراج رمز تعبيري",false);emoji.setOnClickListener(v->showEmojiPicker());LinearLayout.LayoutParams emojiLp=new LinearLayout.LayoutParams(UiResources.dp(this,29),UiResources.dp(this,30));emojiLp.setMargins(UiResources.dp(this,1),0,UiResources.dp(this,1),0);composerField.addView(emoji,emojiLp);
        LinearLayout leftTools=new LinearLayout(this);leftTools.setOrientation(LinearLayout.VERTICAL);leftTools.setGravity(Gravity.CENTER);leftTools.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        ImageButton attachment=iconActionButton(R.drawable.ic_add,"المرفقات",true);attachment.setScaleType(ImageView.ScaleType.CENTER_INSIDE);attachment.setPadding(UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,4),UiResources.dp(this,4));leftTools.addView(attachment,new LinearLayout.LayoutParams(UiResources.dp(this,27),UiResources.dp(this,27)));
        ImageButton quickReplies=new ImageButton(this);quickReplies.setImageResource(R.drawable.ic_quick_reply);quickReplies.setContentDescription("الردود السريعة");quickReplies.setScaleType(ImageView.ScaleType.CENTER_INSIDE);quickReplies.setColorFilter(UiResources.color(this,R.color.on_primary));quickReplies.setBackground(rounded(UiResources.color(this,R.color.primary),0,16));quickReplies.setOnClickListener(v->showQuickReplies());LinearLayout.LayoutParams quickRepliesLp=new LinearLayout.LayoutParams(UiResources.dp(this,27),UiResources.dp(this,27));quickRepliesLp.topMargin=UiResources.dp(this,2);leftTools.addView(quickReplies,quickRepliesLp);
        composerField.addView(leftTools,new LinearLayout.LayoutParams(UiResources.dp(this,30),-2));
        LinearLayout simButtons=new LinearLayout(this);simButtons.setOrientation(LinearLayout.VERTICAL);simButtons.setGravity(Gravity.CENTER);simButtons.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);simButtons.setPadding(UiResources.dp(this,3),UiResources.dp(this,3),UiResources.dp(this,3),UiResources.dp(this,3));simButtons.setBackground(rounded(UiResources.color(this,R.color.card_surface),UiResources.color(this,R.color.search_border),20));LinearLayout.LayoutParams simButtonsLp=new LinearLayout.LayoutParams(UiResources.dp(this,66),UiResources.dp(this,66));composerRow.addView(simButtons,simButtonsLp);refreshSimSendButtons(simButtons);
        composer.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int count,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){attachment.setImageResource(s.length()==0?R.drawable.ic_add:android.R.drawable.ic_menu_close_clear_cancel);attachment.setContentDescription(s.length()==0?"المرفقات":"مسح النص");attachment.setPadding(UiResources.dp(ConversationActivity.this,s.length()==0?7:9),UiResources.dp(ConversationActivity.this,8),UiResources.dp(ConversationActivity.this,s.length()==0?7:9),UiResources.dp(ConversationActivity.this,8));}public void afterTextChanged(Editable e){}});
        attachment.setOnClickListener(v->{if(composer.length()>0){composer.setText("");return;}showAttachmentMenu(v);});
        attachmentPreview=new LinearLayout(this);attachmentPreview.setGravity(Gravity.CENTER_VERTICAL);attachmentPreview.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);attachmentPreview.setPadding(UiResources.dp(this,8),UiResources.dp(this,6),UiResources.dp(this,8),UiResources.dp(this,6));attachmentPreview.setVisibility(View.GONE);attachmentPreview.setBackground(rounded(UiResources.color(this,R.color.card_surface),UiResources.color(this,R.color.card_stroke),16));attachmentPreviewImage=new ImageView(this);attachmentPreviewImage.setScaleType(ImageView.ScaleType.CENTER_CROP);attachmentPreview.addView(attachmentPreviewImage,new LinearLayout.LayoutParams(UiResources.dp(this,64),UiResources.dp(this,64)));attachmentPreviewLabel=tv("صورة مرفقة",13);attachmentPreview.addView(attachmentPreviewLabel,new LinearLayout.LayoutParams(0,-2,1));Button removeAttachment=actionButton("إزالة",false);removeAttachment.setOnClickListener(v->clearPendingImage());attachmentPreview.addView(removeAttachment);LinearLayout.LayoutParams previewLp=new LinearLayout.LayoutParams(-1,-2);previewLp.bottomMargin=UiResources.dp(this,6);root.addView(attachmentPreview,previewLp);
        LinearLayout.LayoutParams rowLp=new LinearLayout.LayoutParams(-1,-2);rowLp.topMargin=UiResources.dp(this,4);root.addView(composerRow,rowLp);setContentView(root);
    }


    @android.annotation.SuppressLint("MissingPermission")
    private void refreshSimSendButtons(LinearLayout container){
        container.removeAllViews();
        int buttonBackground=UiResources.color(this,R.color.primary_container);
        int buttonStroke=UiResources.color(this,R.color.search_border);
        simSelectorButton=actionButton("سبافون",false);
        simSelectorButton.setTextSize(11);simSelectorButton.setTypeface(Typeface.DEFAULT,Typeface.BOLD);simSelectorButton.setGravity(Gravity.CENTER);
        simSelectorButton.setMinHeight(0);simSelectorButton.setMinimumHeight(0);simSelectorButton.setPadding(UiResources.dp(this,2),0,UiResources.dp(this,2),0);
        simSelectorButton.setSingleLine(true);simSelectorButton.setBackground(rounded(buttonBackground,buttonStroke,16));
        simSelectorButton.setOnClickListener(v->switchToNextSim());
        simSelectorButton.setOnLongClickListener(v->{openSimPicker();return true;});
        container.addView(simSelectorButton,new LinearLayout.LayoutParams(-1,0,1));
        ImageButton send=iconActionButton(R.drawable.ic_send,"إرسال الرسالة",false);
        send.setColorFilter(UiResources.color(this,R.color.primary_variant));send.setPadding(UiResources.dp(this,3),UiResources.dp(this,3),UiResources.dp(this,3),UiResources.dp(this,3));
        send.setBackground(rounded(buttonBackground,buttonStroke,16));send.setOnClickListener(v->send());
        LinearLayout.LayoutParams sendLp=new LinearLayout.LayoutParams(-1,0,1);sendLp.topMargin=UiResources.dp(this,2);
        container.addView(send,sendLp);
        refreshSimSelectorLabel();
    }

    private void openSimPicker(){
        android.content.SharedPreferences prefs=getSharedPreferences(SimPreferenceStore.PREFERENCES_NAME,MODE_PRIVATE);
        String key=SimPreferenceKey.forAddress(address);
        SimPreferenceStore store=new SimPreferenceStore(prefs);
        chooseSmsSubscription(store.remember(key,new SubscriptionChoiceCallback(){
            @Override public void onSelected(int subscriptionId){refreshSimSelectorLabel();}
            @Override public void onCancelled(){}
        }),true);
    }

    @android.annotation.SuppressLint("MissingPermission")
    void switchConversationSimFromSheet(){switchToNextSim();}
    String currentConversationSimLabel(){return simSelectorButton==null?"الشريحة الافتراضية":simSelectorButton.getText().toString();}

    private void switchToNextSim(){
        if(checkSelfPermission("android.permission.READ_PHONE_STATE")!=PackageManager.PERMISSION_GRANTED){openSimPicker();return;}
        try{
            java.util.List<android.telephony.SubscriptionInfo> active=android.telephony.SubscriptionManager.from(this).getActiveSubscriptionInfoList();
            if(active==null||active.isEmpty()){Toast.makeText(this,"لا توجد شريحة نشطة",Toast.LENGTH_SHORT).show();return;}
            if(active.size()==1){saveConversationSim(active.get(0).getSubscriptionId());return;}
            android.content.SharedPreferences prefs=getSharedPreferences(SimPreferenceStore.PREFERENCES_NAME,MODE_PRIVATE);
            int current=SimPreferenceKey.readSubscriptionId(prefs,address,-2);
            if(current==-2){
                DefaultSimPreferenceStore.Result deviceDefault=DefaultSimPreferenceStore.resolve(this,prefs);
                if(deviceDefault.state==DefaultSimPreferenceStore.State.AVAILABLE)current=deviceDefault.subscriptionId;
            }
            int currentIndex=-1;
            for(int i=0;i<active.size();i++)if(active.get(i).getSubscriptionId()==current){currentIndex=i;break;}
            saveConversationSim(active.get((currentIndex+1)%active.size()).getSubscriptionId());
        }catch(RuntimeException e){
            android.util.Log.w("HashemSMS","Unable to switch active SIM",e);
            Toast.makeText(this,"تعذّر تغيير شريحة الإرسال",Toast.LENGTH_SHORT).show();
        }
    }

    private void saveConversationSim(int subscriptionId){
        getSharedPreferences(SimPreferenceStore.PREFERENCES_NAME,MODE_PRIVATE).edit()
                .putInt(SimPreferenceKey.forAddress(address),subscriptionId).apply();
        refreshSimSelectorLabel();
    }

    @android.annotation.SuppressLint("MissingPermission")
    private void refreshSimSelectorLabel(){
        if(simSelectorButton==null)return;
        simSelectorButton.setText("سبافون");
        if(checkSelfPermission("android.permission.READ_PHONE_STATE")!=PackageManager.PERMISSION_GRANTED){
            simSelectorButton.setContentDescription(getString(R.string.conversation_sim_label));return;
        }
        android.content.SharedPreferences prefs=getSharedPreferences(SimPreferenceStore.PREFERENCES_NAME,MODE_PRIVATE);
        int saved=SimPreferenceKey.readSubscriptionId(prefs,address,-2);
        if(saved==-2){
            DefaultSimPreferenceStore.Result deviceDefault=DefaultSimPreferenceStore.resolve(this,prefs);
            if(deviceDefault.state==DefaultSimPreferenceStore.State.SYSTEM_DEFAULT){simSelectorButton.setContentDescription(getString(R.string.conversation_sim_default));return;}
            if(deviceDefault.state!=DefaultSimPreferenceStore.State.AVAILABLE){simSelectorButton.setContentDescription(getString(R.string.conversation_sim_label));return;}
            saved=deviceDefault.subscriptionId;
        }
        if(saved==-1){simSelectorButton.setContentDescription(getString(R.string.conversation_sim_default));return;}
        if(saved<0){simSelectorButton.setContentDescription(getString(R.string.conversation_sim_unknown));return;}
        try{
            java.util.List<android.telephony.SubscriptionInfo> active=android.telephony.SubscriptionManager.from(this).getActiveSubscriptionInfoList();
            if(active!=null)for(android.telephony.SubscriptionInfo info:active)if(info.getSubscriptionId()==saved){
                CharSequence display=info.getDisplayName();
                simSelectorButton.setContentDescription(localizedSimLabel(display==null?"":display.toString(),info.getSimSlotIndex()));
                return;
            }
            simSelectorButton.setContentDescription(getString(R.string.conversation_sim_unknown));
        }catch(RuntimeException e){simSelectorButton.setContentDescription(getString(R.string.conversation_sim_label));}
    }

    private String localizedSimLabel(String raw,int slot){
        String value=raw==null?"":raw.trim();
        String normalized=value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");
        if(normalized.contains("sabafon")||normalized.contains("سبأفون"))return "سبأفون";
        if(normalized.contains("yemenmobile")||normalized.contains("يمنموبايل"))return "يمن موبايل";
        if(normalized.equals("you")||normalized.contains("youtel"))return "يو";
        if(value.isEmpty()||normalized.matches("sim[0-9]*"))return "الشريحة "+(slot+1);
        if(value.codePoints().anyMatch(cp->cp>=0x0600&&cp<=0x06FF))return value;
        return "الشريحة "+(slot+1);
    }

    private void updateConversationJumpButton(){
        if(conversationJumpButton==null||messages==null)return;
        boolean canUp=messages.canScrollVertically(-1),canDown=messages.canScrollVertically(1);
        if(!canUp&&!canDown){
            pendingNewIncomingCount=0;
            updateNewMessagePill();
            mainHandler.removeCallbacks(showConversationJumpButton);
            mainHandler.removeCallbacks(hideConversationJumpButton);
            conversationJumpButton.setVisibility(View.GONE);
            return;
        }
        updateNewMessagePill();
        if(pendingNewIncomingCount>0){
            conversationJumpButton.setRotation(0f);
            conversationJumpButton.setVisibility(View.VISIBLE);
            mainHandler.removeCallbacks(hideConversationJumpButton);
            return;
        }
        conversationJumpButton.setRotation(conversationJumpDirection>0?0f:180f);
        conversationJumpButton.setContentDescription(conversationJumpDirection>0?"الانتقال إلى آخر الرسائل":"الانتقال إلى أول رسالة");
        if(conversationScrollInProgress&&!continuousJumpActive){
            mainHandler.removeCallbacks(showConversationJumpButton);
            mainHandler.postDelayed(showConversationJumpButton,220L);
        }
    }

    private void updateNewMessagePill(){
        if(conversationJumpButton==null)return;
        if(pendingNewIncomingCount>0){
            String label=pendingNewIncomingCount==1?"رسالة جديدة واحدة (1)"
                    :pendingNewIncomingCount==2?"رسالتان جديدتان (2)"
                    :"رسائل جديدة ("+pendingNewIncomingCount+")";
            conversationJumpButton.setText(label);
            conversationJumpButton.setContentDescription("الانتقال إلى "+pendingNewIncomingCount+" من الرسائل الجديدة");
        }else{
            conversationJumpButton.setText("");
            conversationJumpButton.setContentDescription(conversationJumpDirection>0?"الانتقال إلى آخر الرسائل":"الانتقال إلى أول رسالة");
        }
    }

    private void clearPendingNewMessages(){
        if(pendingNewIncomingCount==0)return;
        pendingNewIncomingCount=0;
        updateNewMessagePill();
        updateConversationJumpButton();
    }

    private void jumpToConversationEdge(){
        if(messages==null||messageAdapter==null)return;
        if(pendingNewIncomingCount>0){
            int last=messageAdapter.getItemCount()-1;
            if(last>=0)messages.smoothScrollToPosition(last);
            return;
        }
        if(conversationJumpDirection>0){
            int last=messageAdapter.getItemCount()-1;
            if(last>=0)messages.smoothScrollToPosition(last);
        }else{
            if(search!=null&&!search.getText().toString().trim().isEmpty()){
                messages.smoothScrollToPosition(0);
                return;
            }
            if(hasMoreOlderMessages){
                jumpToOldestRequested=true;
                if(!loadingOlderPage)loadOlderMessages();
            }else messages.smoothScrollToPosition(0);
        }
    }

    private void jumpToConversationBoundary(){
        if(messages==null||messageAdapter==null)return;
        if(pendingNewIncomingCount>0){
            int last=messageAdapter.getItemCount()-1;
            if(last>=0)messages.smoothScrollToPosition(last);
            return;
        }
        if(conversationJumpDirection>0){
            int last=messageAdapter.getItemCount()-1;
            if(last>=0)messages.smoothScrollToPosition(last);
            return;
        }
        if(search!=null&&!search.getText().toString().trim().isEmpty()){
            messages.smoothScrollToPosition(0);
            return;
        }
        jumpToOldestRequested=true;
        if(!loadingOlderPage&&hasMoreOlderMessages)loadOlderMessages();
        else if(!hasMoreOlderMessages)messages.smoothScrollToPosition(0);
    }

    private void scrollOneConversationPage(){
        if(messages==null)return;
        int direction=messages.canScrollVertically(1)?1:-1;
        messages.smoothScrollBy(0,direction*Math.max(UiResources.dp(this,160),messages.getHeight()));
    }

    private void startContinuousJump(){
        if(messages==null)return;
        continuousJumpDirection=pendingNewIncomingCount>0?1:conversationJumpDirection;
        continuousJumpActive=true;
        mainHandler.removeCallbacks(hideConversationJumpButton);
        if(conversationJumpButton!=null)conversationJumpButton.setVisibility(View.VISIBLE);
        mainHandler.removeCallbacks(continuousJumpTask);
        mainHandler.post(continuousJumpTask);
    }

    private void stopContinuousJump(){
        continuousJumpActive=false;
        mainHandler.removeCallbacks(continuousJumpTask);
    }

    private void loadOlderMessages(){
        if(loadingOlderPage||!hasMoreOlderMessages||search==null)return;
        loadingOlderPage=true;
        loadedMessageLimit+=MESSAGE_PAGE_SIZE;
        loadMessages(false);
    }

    private void loadMessages(boolean initialLoad){
        if(messages==null||db==null)return;
        if(initialLoad){
            loadedMessageLimit=MESSAGE_PAGE_SIZE;
            hasMoreOlderMessages=true;
            loadingOlderPage=false;
        }
        final int generation=loadGeneration.incrementAndGet();
        final String currentAddress=address;
        final String query=search==null?"":search.getText().toString().trim().toLowerCase(Locale.ROOT);
        final boolean searching=!query.isEmpty();
        final int requestedLimit=Math.max(MESSAGE_PAGE_SIZE,loadedMessageLimit);
        final boolean prependOlder=loadingOlderPage;
        final HashSet<Long> displayedMessageIds=new HashSet<>();
        if(!initialLoad&&!prependOlder&&messageAdapter!=null){
            for(ConversationMessage item:messageAdapter.getCurrentList())
                if(item!=null&&item.id>0)displayedMessageIds.add(item.id);
        }
        final ArrayList<ConversationMessage> existingRows=prependOlder
                ?new ArrayList<>(messageAdapter.getCurrentList()):new ArrayList<>();
        long beforeTimestamp=Long.MAX_VALUE;
        long beforeId=Long.MAX_VALUE;
        if(prependOlder){
            for(ConversationMessage item:existingRows){
                if(!item.isEmpty()&&!item.isDateDivider()){
                    beforeTimestamp=item.timestamp;
                    beforeId=item.id;
                    break;
                }
            }
        }
        final long olderThanTimestamp=beforeTimestamp;
        final long olderThanId=beforeId;
        final int previousFirstPosition=messageLayoutManager==null?0:
                Math.max(0,messageLayoutManager.findFirstVisibleItemPosition());
        View previousFirstView=messageLayoutManager==null?null:
                messageLayoutManager.findViewByPosition(previousFirstPosition);
        final int previousFirstTop=previousFirstView==null?0:previousFirstView.getTop();
        final boolean wasAtBottom=initialLoad||(!prependOlder&&!messages.canScrollVertically(1));
        MESSAGE_EXECUTOR.execute(()->{
            ArrayList<ConversationMessage> messageRows=new ArrayList<>();
            HashSet<Long> existingMessageIds=new HashSet<>();
            Cursor c=null;
            Cursor ids=null;
            boolean moreOlder=false;
            int pageCount=0;
            try{
                if(searching&&prependOlder)c=db.threadSearchBefore(currentAddress,query,olderThanTimestamp,olderThanId,MESSAGE_PAGE_SIZE);
                else if(searching)c=db.threadSearchPage(currentAddress,query,requestedLimit);
                else if(prependOlder)c=db.threadBefore(currentAddress,olderThanTimestamp,olderThanId,MESSAGE_PAGE_SIZE);
                else c=db.threadPage(currentAddress,requestedLimit);
                int idCol=c.getColumnIndexOrThrow("id");
                int bodyCol=c.getColumnIndexOrThrow("body");
                int typeCol=c.getColumnIndexOrThrow("type");
                int statusCol=c.getColumnIndexOrThrow("status");
                int starCol=c.getColumnIndexOrThrow("star");
                int tsCol=c.getColumnIndexOrThrow("ts");
                while(c.moveToNext()){
                    pageCount++;
                    String body=c.getString(bodyCol);
                    if(body==null)body="";
                    long timestamp=c.getLong(tsCol);
                    long messageId=c.getLong(idCol);
                    String attachmentPath=null;
                    Cursor attachmentCursor=null;
                    try{
                        attachmentCursor=db.mmsAttachments(messageId);
                        if(attachmentCursor.moveToFirst())attachmentPath=attachmentCursor.getString(2);
                    }finally{if(attachmentCursor!=null)attachmentCursor.close();}
                    messageRows.add(new ConversationMessage(messageId,body,c.getString(typeCol),
                            c.getString(statusCol),c.getInt(starCol),null,timestamp,false,attachmentPath));
                }
                moreOlder=pageCount>=(prependOlder?MESSAGE_PAGE_SIZE:requestedLimit);
                if(prependOlder)Collections.reverse(messageRows);
                ids=db.threadMessageIds(currentAddress);
                while(ids.moveToNext())existingMessageIds.add(ids.getLong(0));
            }catch(Exception e){
                android.util.Log.e("HashemSMS","Unable to load conversation messages",e);
                if(prependOlder)mainHandler.post(()->{
                    if(generation==loadGeneration.get()){
                        loadedMessageLimit=Math.max(MESSAGE_PAGE_SIZE,loadedMessageLimit-MESSAGE_PAGE_SIZE);
                        loadingOlderPage=false;
                    }
                });
                return;
            }finally{
                if(c!=null)c.close();
                if(ids!=null)ids.close();
            }
            final long latestFailedId=db.latestFailedMessageId(currentAddress);
            int newlyArrivedIncoming=0;
            if(!initialLoad&&!prependOlder&&!searching&&!wasAtBottom){
                for(ConversationMessage item:messageRows)
                    if(item!=null&&item.id>0&&"in".equalsIgnoreCase(item.type)
                            &&!displayedMessageIds.contains(item.id))newlyArrivedIncoming++;
            }
            final int newIncomingCount=newlyArrivedIncoming;
            ArrayList<ConversationMessage> pageRows=new ArrayList<>();
            for(ConversationMessage message:messageRows){
                long day=dayStart(message.timestamp);
                if(pageRows.isEmpty()||dayStart(pageRows.get(pageRows.size()-1).timestamp)!=day){
                    pageRows.add(ConversationMessage.date(day,message.timestamp));
                }
                pageRows.add(message);
            }
            ArrayList<ConversationMessage> rows;
            if(prependOlder){
                rows=pageRows;
                if(!pageRows.isEmpty()&&!existingRows.isEmpty()){
                    ConversationMessage oldestExisting=null;
                    for(ConversationMessage item:existingRows){
                        if(!item.isEmpty()&&!item.isDateDivider()){oldestExisting=item;break;}
                    }
                    ConversationMessage newestOlder=null;
                    for(int i=pageRows.size()-1;i>=0;i--){
                        ConversationMessage item=pageRows.get(i);
                        if(!item.isEmpty()&&!item.isDateDivider()){newestOlder=item;break;}
                    }
                    int skip=0;
                    if(oldestExisting!=null&&newestOlder!=null
                            &&dayStart(oldestExisting.timestamp)==dayStart(newestOlder.timestamp)
                            &&!existingRows.isEmpty()&&existingRows.get(0).isDateDivider())skip=1;
                    rows.addAll(existingRows.subList(skip,existingRows.size()));
                }else rows.addAll(existingRows);
            }else rows=pageRows;
            if(rows.isEmpty())rows.add(ConversationMessage.empty(searching?"لا توجد نتائج مطابقة":"لا توجد رسائل"));
            final ArrayList<ConversationMessage> result=rows;
            final HashSet<Long> loadedMessageIds=existingMessageIds;
            final boolean canLoadOlder=moreOlder;
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed()||generation!=loadGeneration.get()||messageAdapter==null)return;
                hasMoreOlderMessages=canLoadOlder;
                latestFailedMessageId=latestFailedId;
                final boolean first=firstMessageLoad;
                firstMessageLoad=false;
                messageAdapter.submitList(result,()->{
                    if(messages==null||generation!=loadGeneration.get())return;
                    if(getIntent().getBooleanExtra("retry_latest_failed_from_list",false)){
                        getIntent().removeExtra("retry_latest_failed_from_list");
                        ConversationMessage retryTarget=null;
                        for(ConversationMessage candidate:result){
                            if(candidate!=null&&candidate.id==latestFailedMessageId){retryTarget=candidate;break;}
                        }
                        if(retryTarget!=null)confirmRetryLatestFailed(retryTarget);
                    }
                    pruneSelection(selected,loadedMessageIds);
                    if(selected.isEmpty()&&actionMode!=null){
                        loadingOlderPage=false;
                        actionMode.finish();
                        return;
                    }
                    if(prependOlder){
                        int inserted=Math.max(0,messageAdapter.getItemCount()-existingRows.size());
                        int target=Math.min(messageAdapter.getItemCount()-1,previousFirstPosition+inserted);
                        if(target>=0)messageLayoutManager.scrollToPositionWithOffset(target,previousFirstTop);
                    }else if(wasAtBottom){
                        int last=messageAdapter.getItemCount()-1;
                        if(last>=0){
                            if(first)messages.scrollToPosition(last);
                            else messages.post(()->{
                                if(generation==loadGeneration.get()&&messages!=null)
                                    messages.smoothScrollToPosition(messageAdapter.getItemCount()-1);
                            });
                        }
                    }
                    loadingOlderPage=false;
                    if(newIncomingCount>0)pendingNewIncomingCount+=newIncomingCount;
                    updateConversationJumpButton();
                    if(jumpToOldestRequested){
                        if(hasMoreOlderMessages)mainHandler.post(this::loadOlderMessages);
                        else{jumpToOldestRequested=false;messages.post(()->messages.smoothScrollToPosition(0));}
                    }
                });
            });
        });
    }

    private final class ScaleAwareRecyclerView extends RecyclerView {
        ScaleAwareRecyclerView(Context context){super(context);}
        @Override public boolean dispatchTouchEvent(MotionEvent event){
            if(messageScaleDetector!=null)messageScaleDetector.onTouchEvent(event);
            return super.dispatchTouchEvent(event);
        }
    }

    static final class ConversationMessage {
        final long id;
        final String body,type,status,emptyText;
        final int star; final long timestamp; final boolean dateDivider;final String attachmentPath;
        ConversationMessage(long id,String body,String type,String status,int star,String emptyText){this(id,body,type,status,star,emptyText,System.currentTimeMillis(),false);}
        ConversationMessage(long id,String body,String type,String status,int star,String emptyText,long timestamp,boolean dateDivider){this(id,body,type,status,star,emptyText,timestamp,dateDivider,null);}
        ConversationMessage(long id,String body,String type,String status,int star,String emptyText,long timestamp,boolean dateDivider,String attachmentPath){this.id=id;this.body=body;this.type=type;this.status=status;this.star=star;this.emptyText=emptyText;this.timestamp=timestamp;this.dateDivider=dateDivider;this.attachmentPath=attachmentPath;}
        static final long EMPTY_ID=Long.MIN_VALUE;
        static ConversationMessage empty(String text){return new ConversationMessage(EMPTY_ID,"","","",0,text);}
        static ConversationMessage date(long day,long ts){return new ConversationMessage(-Math.max(1L,day),"","","",0,null,ts,true);}
        boolean isEmpty(){return emptyText!=null;}
        boolean isDateDivider(){return dateDivider;}
    }

    static final class MessageDiffCallback extends DiffUtil.ItemCallback<ConversationMessage>{
            @Override public boolean areItemsTheSame(ConversationMessage a,ConversationMessage b){return a.id==b.id;}
            @Override public boolean areContentsTheSame(ConversationMessage a,ConversationMessage b){
                return a.id==b.id&&Objects.equals(a.body,b.body)&&Objects.equals(a.type,b.type)&&Objects.equals(a.status,b.status)&&a.star==b.star&&Objects.equals(a.emptyText,b.emptyText)&&a.timestamp==b.timestamp&&a.dateDivider==b.dateDivider&&Objects.equals(a.attachmentPath,b.attachmentPath);
            }
        }

    private final class ConversationAdapter extends ListAdapter<ConversationMessage,RecyclerView.ViewHolder>{
        private static final int TYPE_MESSAGE=1,TYPE_EMPTY=2,TYPE_DATE=3;
        private long activeActionMessageId=Long.MIN_VALUE;
        ConversationAdapter(){super(new MessageDiffCallback());}
        void refreshSelection(long id){int position=findPosition(id);if(position>=0)notifyItemChanged(position);}
        void refreshTranslation(long id){int position=findPosition(id);if(position>=0)notifyItemChanged(position);}
        void showActions(long id){
            long previous=activeActionMessageId;
            activeActionMessageId=previous==id?Long.MIN_VALUE:id;
            int oldPosition=findPosition(previous),newPosition=findPosition(activeActionMessageId);
            if(oldPosition>=0)notifyItemChanged(oldPosition);
            if(newPosition>=0&&newPosition!=oldPosition)notifyItemChanged(newPosition);
        }
        private int findPosition(long id){
            if(id==Long.MIN_VALUE)return -1;
            for(int i=0;i<getCurrentList().size();i++)if(getItem(i).id==id)return i;
            return -1;
        }
        @Override public int getItemViewType(int position){ConversationMessage m=getItem(position);return m.isEmpty()?TYPE_EMPTY:m.isDateDivider()?TYPE_DATE:TYPE_MESSAGE;}
        @Override public RecyclerView.ViewHolder onCreateViewHolder(android.view.ViewGroup parent,int viewType){
            if(viewType==TYPE_EMPTY){TextView empty=tv("ابدأ المحادثة",16);empty.setGravity(Gravity.CENTER);empty.setCompoundDrawablesWithIntrinsicBounds(0,android.R.drawable.ic_dialog_email,0,0);empty.setCompoundDrawablePadding(UiResources.dp(ConversationActivity.this,12));return new EmptyHolder(empty);}
            if(viewType==TYPE_DATE){TextView date=tv("",12);date.setGravity(Gravity.CENTER);date.setTextColor(UiResources.color(ConversationActivity.this,R.color.on_surface_variant));date.setPadding(0,UiResources.dp(ConversationActivity.this,10),0,UiResources.dp(ConversationActivity.this,8));return new DateHolder(date);}
            LinearLayout line=new LinearLayout(ConversationActivity.this);line.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));line.setOrientation(LinearLayout.HORIZONTAL);line.setGravity(Gravity.CENTER_VERTICAL);line.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);line.setClipChildren(false);line.setClipToPadding(false);line.setPadding(UiResources.dp(ConversationActivity.this,8),UiResources.dp(ConversationActivity.this,3),UiResources.dp(ConversationActivity.this,8),UiResources.dp(ConversationActivity.this,3));
            LinearLayout column=new LinearLayout(ConversationActivity.this);column.setOrientation(LinearLayout.VERTICAL);column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            LinearLayout bubble=new LinearLayout(ConversationActivity.this);bubble.setOrientation(LinearLayout.VERTICAL);bubble.setPadding(16,8,16,8);
            ImageView media=new ImageView(ConversationActivity.this);media.setAdjustViewBounds(true);media.setMaxWidth(UiResources.dp(ConversationActivity.this,240));media.setMaxHeight(UiResources.dp(ConversationActivity.this,240));media.setScaleType(ImageView.ScaleType.CENTER_CROP);media.setVisibility(View.GONE);bubble.addView(media,new LinearLayout.LayoutParams(UiResources.dp(ConversationActivity.this,220),UiResources.dp(ConversationActivity.this,180)));
            TextView body=tv("",17);body.setPadding(UiResources.dp(ConversationActivity.this,18),UiResources.dp(ConversationActivity.this,2),UiResources.dp(ConversationActivity.this,18),0);body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);body.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);body.setMaxWidth((int)(getResources().getDisplayMetrics().widthPixels-80*getResources().getDisplayMetrics().density));
            TextView meta=tv("",11);meta.setPadding(UiResources.dp(ConversationActivity.this,18),0,UiResources.dp(ConversationActivity.this,18),UiResources.dp(ConversationActivity.this,2));meta.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);bubble.addView(body);bubble.addView(meta);
            LinearLayout.LayoutParams bubbleLp=new LinearLayout.LayoutParams(-2,-2);bubbleLp.setMargins(8,4,8,2);column.addView(bubble,bubbleLp);
            LinearLayout actions=new LinearLayout(ConversationActivity.this);actions.setOrientation(LinearLayout.HORIZONTAL);actions.setGravity(Gravity.CENTER_VERTICAL);actions.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);actions.setVisibility(View.GONE);
            ImageButton copy=messageActionIcon(R.drawable.ic_content_copy,"نسخ"),forward=messageActionIcon(R.drawable.ic_forward,"إعادة توجيه"),reply=messageActionIcon(android.R.drawable.ic_menu_edit,"تعديل"),star=messageActionIcon(R.drawable.ic_translate,"ترجمة"),retry=messageActionIcon(R.drawable.ic_retry_message,"إعادة الإرسال"),more=messageActionIcon(R.drawable.ic_more_vert,"خيارات");
            int actionSize=UiResources.dp(ConversationActivity.this,messageActionSizeDp());
            for(ImageButton button:new ImageButton[]{copy,forward,reply,star,retry,more}){LinearLayout.LayoutParams actionLp=new LinearLayout.LayoutParams(actionSize,actionSize);actionLp.setMargins(UiResources.dp(ConversationActivity.this,1),0,UiResources.dp(ConversationActivity.this,1),0);actions.addView(button,actionLp);}
            column.addView(actions,new LinearLayout.LayoutParams(-2,actionSize));
            TextView selector=tv("",18);selector.setGravity(Gravity.CENTER);selector.setTypeface(Typeface.DEFAULT,Typeface.BOLD);selector.setTextColor(UiResources.color(ConversationActivity.this,R.color.on_primary));selector.setVisibility(View.GONE);line.addView(selector,new LinearLayout.LayoutParams(UiResources.dp(ConversationActivity.this,28),UiResources.dp(ConversationActivity.this,28)));View selectorSpacer=new View(ConversationActivity.this);line.addView(selectorSpacer,new LinearLayout.LayoutParams(0,1,1f));line.addView(column,new LinearLayout.LayoutParams(-2,-2));
            return new MessageHolder(line,column,bubble,media,body,meta,actions,copy,forward,reply,star,retry,more,selector,selectorSpacer);
        }
        @android.annotation.SuppressLint("RtlHardcoded")
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder,int position){
            ConversationMessage item=getItem(position);
            if(holder instanceof EmptyHolder){((EmptyHolder)holder).text.setText(item.emptyText);return;}
            if(holder instanceof DateHolder){((DateHolder)holder).text.setText(dateLabel(item.timestamp));return;}
            MessageHolder h=(MessageHolder)holder;boolean outgoing="out".equals(item.type);
            h.line.setGravity(Gravity.CENTER_VERTICAL);h.column.setGravity(outgoing?Gravity.RIGHT:Gravity.LEFT);h.selectorSpacer.setVisibility(outgoing?View.VISIBLE:View.GONE);
            String visibleBody=translatedMessageVisible.contains(item.id)?translatedMessageCache.get(item.id):item.body;
            if(visibleBody==null)visibleBody=item.body;
            h.body.setText(visibleBody);h.body.setTextSize(17f*messageTextScale);h.meta.setTextSize(11f*messageTextScale);h.body.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);boolean bodyRtl=android.text.TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(visibleBody,0,visibleBody.length());h.body.setGravity(bodyRtl?Gravity.RIGHT:Gravity.LEFT);h.meta.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);h.meta.setTextIsSelectable(false);if(item.attachmentPath!=null){android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();options.inSampleSize=4;android.graphics.Bitmap thumbnail=android.graphics.BitmapFactory.decodeFile(item.attachmentPath,options);if(thumbnail!=null){h.media.setImageBitmap(thumbnail);h.media.setVisibility(View.VISIBLE);}else h.media.setVisibility(View.GONE);}else h.media.setVisibility(View.GONE);
            h.body.setTextColor(UiResources.color(ConversationActivity.this,outgoing?R.color.on_bubble_out:R.color.on_bubble_in));
            String state=outgoing?displayStatus(item.status):"";String time=new java.text.SimpleDateFormat("hh:mm a",new Locale("ar")).format(new Date(item.timestamp));h.meta.setText(outgoing?(state.isEmpty()?time:state+" · "+time):time);CharSequence metaText=h.meta.getText();boolean metaRtl=android.text.TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(metaText,0,metaText.length());h.meta.setGravity(metaRtl?Gravity.RIGHT:Gravity.LEFT);
            h.meta.setTextColor(UiResources.color(ConversationActivity.this,outgoing&&"!".equals(state)?R.color.error:outgoing?R.color.on_bubble_out:R.color.on_bubble_in));
            h.meta.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,item.star==1?R.drawable.ic_star:0,0);h.meta.setCompoundDrawablePadding(UiResources.dp(ConversationActivity.this,4));
            GradientDrawable bubbleBackground=messageGradient(outgoing);
            boolean isSelected=selected.contains(item.id);
            if(isSelected)bubbleBackground.setStroke(UiResources.dp(ConversationActivity.this,2),UiResources.color(ConversationActivity.this,R.color.primary_variant));
            h.bubble.setBackground(bubbleBackground);
            h.actions.setVisibility(item.id==activeActionMessageId&&actionMode==null?View.VISIBLE:View.GONE);h.actions.setContentDescription("إجراءات الرسالة");int actionSize=UiResources.dp(ConversationActivity.this,messageActionSizeDp());LinearLayout.LayoutParams actionsLp=(LinearLayout.LayoutParams)h.actions.getLayoutParams();actionsLp.width=ViewGroup.LayoutParams.WRAP_CONTENT;actionsLp.height=actionSize;h.actions.setLayoutParams(actionsLp);for(int actionIndex=0;actionIndex<h.actions.getChildCount();actionIndex++){View action=h.actions.getChildAt(actionIndex);LinearLayout.LayoutParams actionLp=(LinearLayout.LayoutParams)action.getLayoutParams();actionLp.width=actionSize;actionLp.height=actionSize;int actionMargin=UiResources.dp(ConversationActivity.this,Math.max(1,Math.round(actionSize/UiResources.dp(ConversationActivity.this,28))));actionLp.setMargins(actionMargin,0,actionMargin,0);action.setLayoutParams(actionLp);action.setScaleX(1f);action.setScaleY(1f);} 
            h.retry.setVisibility(outgoing&&item.id==latestFailedMessageId&&isFailed(item.status)?View.VISIBLE:View.GONE);h.retry.setContentDescription("إعادة إرسال آخر رسالة فاشلة");h.retry.setOnClickListener(v->confirmRetryLatestFailed(item));
            h.selector.setGravity(Gravity.CENTER);h.selector.setVisibility(actionMode!=null?View.VISIBLE:View.GONE);h.selector.setText(isSelected?"✓":"");h.selector.setTextColor(UiResources.color(ConversationActivity.this,isSelected?R.color.on_primary:R.color.primary_variant));GradientDrawable selectorBackground=new GradientDrawable();selectorBackground.setShape(GradientDrawable.OVAL);selectorBackground.setColor(UiResources.color(ConversationActivity.this,isSelected?R.color.primary:R.color.surface_variant));selectorBackground.setStroke(UiResources.dp(ConversationActivity.this,1),UiResources.color(ConversationActivity.this,isSelected?R.color.primary:R.color.outline));h.selector.setBackground(selectorBackground);h.selector.setContentDescription(isSelected?"رسالة محددة":"تحديد الرسالة");
            h.selector.setOnClickListener(v->{if(actionMode!=null)toggleSelection(item.id);});
            View.OnLongClickListener longPress=v->{toggleSelection(item.id);return true;};
            View.OnClickListener tap=v->{if(actionMode!=null)toggleSelection(item.id);else showActions(item.id);};
            h.bubble.setOnLongClickListener(longPress);h.body.setOnLongClickListener(longPress);h.meta.setOnLongClickListener(longPress);h.selector.setOnLongClickListener(longPress);
            h.bubble.setOnClickListener(tap);h.body.setOnClickListener(tap);h.meta.setOnClickListener(tap);
            h.copy.setOnClickListener(v->copyMessage(item));h.forward.setOnClickListener(v->forwardMessage(item));
            h.reply.setVisibility(outgoing?View.VISIBLE:View.GONE);h.reply.setContentDescription("تعديل");h.reply.setOnClickListener(v->{if(outgoing){if(isFailed(item.status)||"scheduled".equalsIgnoreCase(item.status))editMessage(item);else{composer.setText(item.body);composer.setSelection(composer.length());composer.requestFocus();}}});
            h.star.setContentDescription(translatedMessageVisible.contains(item.id)?"عرض الأصل":"عرض الترجمة");
            h.star.setOnClickListener(v->translateMessage(item));
            h.more.setOnClickListener(v->showMessageMenu(v,item));
        }
    }

    private static final class MessageHolder extends RecyclerView.ViewHolder{
        final LinearLayout line,column,bubble,actions;final ImageView media;final TextView body,meta,selector;final ImageButton copy,forward,reply,star,retry,more;final View selectorSpacer;
        MessageHolder(LinearLayout line,LinearLayout column,LinearLayout bubble,ImageView media,TextView body,TextView meta,LinearLayout actions,ImageButton copy,ImageButton forward,ImageButton reply,ImageButton star,ImageButton retry,ImageButton more,TextView selector,View selectorSpacer){
            super(line);this.line=line;this.column=column;this.bubble=bubble;this.media=media;this.body=body;this.meta=meta;this.actions=actions;this.copy=copy;this.forward=forward;this.reply=reply;this.star=star;this.retry=retry;this.more=more;this.selector=selector;this.selectorSpacer=selectorSpacer;
        }
    }
    private static final class EmptyHolder extends RecyclerView.ViewHolder{
        final TextView text;
        EmptyHolder(TextView text){super(text);this.text=text;}
    }
    private static final class DateHolder extends RecyclerView.ViewHolder{final TextView text;DateHolder(TextView text){super(text);this.text=text;}}

    private int messageActionSizeDp(){float density=getResources().getDisplayMetrics().density;float screenWidthDp=getResources().getDisplayMetrics().widthPixels/density;float scaledSize=28f*messageTextScale;float availableSize=(screenWidthDp-24f)/6.5f;return Math.max(20,Math.round(Math.min(scaledSize,availableSize)));}

    ImageButton messageActionIcon(int iconRes,String description){
        ImageButton button=new ImageButton(this);button.setImageResource(iconRes);button.setContentDescription(description);button.setScaleType(ImageView.ScaleType.CENTER);
        button.setColorFilter(UiResources.color(this,R.color.primary_variant));button.setBackground(rounded(UiResources.color(this,R.color.primary_container),0,22));button.setPadding(0,0,0,0);button.setStateListAnimator(null);return button;
    }
    private void showAttachmentMenu(View anchor){
        String[] labels={"معرض الصور","الكاميرا","صور GIF","الملصقات","الملفات","جهات الاتصال","تحديد وقت للإرسال","الموقع الجغرافي لمرة واحدة"};
        int[] icons={R.drawable.ic_attachment,android.R.drawable.ic_menu_camera,R.drawable.ic_emoji,android.R.drawable.ic_menu_gallery,android.R.drawable.ic_menu_save,R.drawable.ic_nav_contacts,R.drawable.ic_schedule,R.drawable.ic_location};
        android.widget.GridLayout grid=new android.widget.GridLayout(this);grid.setColumnCount(3);grid.setRowCount(3);grid.setPadding(UiResources.dp(this,8),UiResources.dp(this,8),UiResources.dp(this,8),UiResources.dp(this,8));grid.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("إضافة مرفق").setView(grid).setNegativeButton("إغلاق",null).create();
        for(int i=0;i<labels.length;i++){final String label=labels[i];LinearLayout cell=new LinearLayout(this);cell.setOrientation(LinearLayout.VERTICAL);cell.setGravity(Gravity.CENTER);cell.setPadding(UiResources.dp(this,4),UiResources.dp(this,10),UiResources.dp(this,4),UiResources.dp(this,10));ImageView icon=new ImageView(this);icon.setImageResource(icons[i]);icon.setColorFilter(UiResources.color(this,R.color.primary_variant));cell.addView(icon,new LinearLayout.LayoutParams(UiResources.dp(this,28),UiResources.dp(this,28)));TextView text=tv(label,11);text.setGravity(Gravity.CENTER);text.setMaxLines(2);cell.addView(text,new LinearLayout.LayoutParams(-1,-2));cell.setBackground(rounded(UiResources.color(this,R.color.surface_variant),UiResources.color(this,R.color.card_stroke),14));cell.setOnClickListener(v->{dialog.dismiss();switch(label){
            case "معرض الصور": imagePicker.launch(new androidx.activity.result.PickVisualMediaRequest.Builder().setMediaType(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build()); break;
            case "الكاميرا": launchCameraCapture(); break;
            case "صور GIF": documentPicker.launch(new String[]{"image/gif"}); break;
            case "الملصقات": showStickerPicker(); break;
            case "الملفات": documentPicker.launch(new String[]{"application/pdf","text/plain","text/vcard","application/octet-stream","*/*"}); break;
            case "جهات الاتصال": launchContactPicker(); break;
            case "تحديد وقت للإرسال": showScheduleDialog(); break;
            case "الموقع الجغرافي لمرة واحدة": requestOneTimeLocation(); break;
            default: Toast.makeText(this,"الخيار غير متاح",Toast.LENGTH_SHORT).show();
        }});android.widget.GridLayout.LayoutParams lp=new android.widget.GridLayout.LayoutParams();lp.width=0;lp.height=UiResources.dp(this,86);lp.columnSpec=android.widget.GridLayout.spec(i%3,1f);lp.rowSpec=android.widget.GridLayout.spec(i/3);lp.setMargins(UiResources.dp(this,3),UiResources.dp(this,3),UiResources.dp(this,3),UiResources.dp(this,3));grid.addView(cell,lp);}
        dialog.show();
    }

    private String[] loadQuickReplies(){
        android.content.SharedPreferences prefs=getSharedPreferences("hashem_quick_replies",MODE_PRIVATE);
        String raw=prefs.getString("items",null);
        if(raw==null)return new String[]{"كيف حالك","السلام عليكم"};
        try{org.json.JSONArray array=new org.json.JSONArray(raw);String[] values=new String[array.length()];for(int i=0;i<array.length();i++)values[i]=array.optString(i);return values;}catch(Exception e){return new String[]{"كيف حالك","السلام عليكم"};}
    }
    private void saveQuickReplies(String[] values){org.json.JSONArray array=new org.json.JSONArray();for(String value:values)array.put(value);getSharedPreferences("hashem_quick_replies",MODE_PRIVATE).edit().putString("items",array.toString()).apply();}
    private void showQuickReplies(){
        ArrayList<String> values=new ArrayList<>(Arrays.asList(loadQuickReplies()));
        ArrayList<String> choices=new ArrayList<>(values);choices.add("إضافة رد جديد");
        new AlertDialog.Builder(this).setTitle("الردود السريعة").setItems(choices.toArray(new String[0]),(dialog,which)->{
            if(which<values.size()){composer.setText(values.get(which));composer.setSelection(composer.length());}
            else editQuickReply(-1,null);
        }).setNeutralButton("إدارة الردود",(dialog,which)->manageQuickReplies()).show();
    }
    private void manageQuickReplies(){
        ArrayList<String> values=new ArrayList<>(Arrays.asList(loadQuickReplies()));
        ArrayList<String> choices=new ArrayList<>(values);choices.add("إضافة رد جديد");
        new AlertDialog.Builder(this).setTitle("إدارة الردود السريعة").setItems(choices.toArray(new String[0]),(dialog,which)->{if(which==values.size())editQuickReply(-1,null);else new AlertDialog.Builder(this).setItems(new String[]{"إدراج","تعديل","حذف"},(d,action)->{if(action==0){composer.setText(values.get(which));composer.setSelection(composer.length());}else if(action==1)editQuickReply(which,values.get(which));else{values.remove(which);saveQuickReplies(values.toArray(new String[0]));manageQuickReplies();}}).show();}).setNegativeButton("إغلاق",null).show();
    }
    private void editQuickReply(int index,String existing){
        EditText input=new EditText(this);input.setText(existing==null?"":existing);input.setHint("اكتب الرد السريع");input.setSingleLine(false);
        new AlertDialog.Builder(this).setTitle(index<0?"إضافة رد سريع":"تعديل الرد السريع").setView(input).setNegativeButton("إلغاء",null).setPositiveButton("حفظ",(dialog,which)->{String value=input.getText().toString().trim();if(value.isEmpty())return;ArrayList<String> values=new ArrayList<>(Arrays.asList(loadQuickReplies()));if(index<0)values.add(value);else if(index<values.size())values.set(index,value);saveQuickReplies(values.toArray(new String[0]));}).show();
    }

    void showEmojiPicker(){
        String[] emojis={"😀","😂","🥰","😍","👍","❤️","🙏","🎉","😢","🔥"};
        new AlertDialog.Builder(this).setTitle("اختر رمزًا تعبيريًا").setItems(emojis,(dialog,which)->{
            int start=Math.max(0,composer.getSelectionStart()),end=Math.max(0,composer.getSelectionEnd());
            composer.getText().replace(Math.min(start,end),Math.max(start,end),emojis[which]);composer.setSelection(Math.min(start,end)+emojis[which].length());
        }).show();
    }
    void copyMessage(ConversationMessage item){
        ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("SMS",item.body));
        Toast.makeText(this,"تم نسخ الرسالة",Toast.LENGTH_SHORT).show();
    }
    private static final int REQUEST_FORWARD_RECIPIENTS=812;
    private String pendingForwardBody="";
    void forwardMessage(ConversationMessage item){
        if(item==null||item.body==null||item.body.trim().isEmpty())return;
        pendingForwardBody=item.body;
        Intent picker=new Intent(this,ForwardShareActivity.class);
        picker.putExtra("forward_body",item.body);
        startActivityForResult(picker,REQUEST_FORWARD_RECIPIENTS);
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode!=REQUEST_FORWARD_RECIPIENTS||resultCode!=Activity.RESULT_OK||data==null)return;
        ArrayList<String> recipients=data.getStringArrayListExtra("forward_recipients");
        if(recipients==null||recipients.isEmpty())return;
        String body=pendingForwardBody;
        pendingForwardBody="";
        for(String recipient:recipients)sendForwarded(recipient,body);
        Toast.makeText(this,"تم تجهيز إعادة التوجيه إلى "+recipients.size()+" مستلم",Toast.LENGTH_SHORT).show();
    }
    private void translateMessage(ConversationMessage item){
        if(item==null||item.body==null||item.body.trim().isEmpty())return;
        if(translatedMessageCache.containsKey(item.id)){
            if(!translatedMessageVisible.add(item.id))translatedMessageVisible.remove(item.id);
            if(messageAdapter!=null)messageAdapter.refreshTranslation(item.id);
            return;
        }
        if(translationInProgress){Toast.makeText(this,R.string.translation_busy,Toast.LENGTH_SHORT).show();return;}
        if(item.body.matches("(?s).*[؀-ۿ].*")){
            Toast.makeText(this,R.string.translation_already_arabic,Toast.LENGTH_SHORT).show();return;
        }
        translationInProgress=true;
        LanguageIdentifier identifier=LanguageIdentification.getClient(
                new LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.65f).build());
        identifier.identifyPossibleLanguages(item.body)
                .addOnSuccessListener(languages->{
                    identifier.close();
                    if(isFinishing()||isDestroyed()){translationInProgress=false;return;}
                    String source=null;float confidence=0f;
                    for(IdentifiedLanguage language:languages){
                        if(language.getConfidence()>confidence){source=language.getLanguageTag();confidence=language.getConfidence();}
                    }
                    if(!"en".equals(source)||confidence<0.65f){
                        translationInProgress=false;
                        Toast.makeText(this,R.string.translation_english_only,Toast.LENGTH_LONG).show();
                        return;
                    }
                    requestTranslationConsent(item);
                })
                .addOnFailureListener(error->{
                    identifier.close();translationInProgress=false;
                    if(!isFinishing()&&!isDestroyed())Toast.makeText(this,R.string.translation_unavailable,Toast.LENGTH_LONG).show();
                });
    }

    private void requestTranslationConsent(ConversationMessage item){
        android.content.SharedPreferences prefs=getSharedPreferences(TranslationConfig.PREFERENCES_NAME,MODE_PRIVATE);
        if(prefs.getBoolean("model_download_consented",false)){
            startTranslation(item,prefs.getBoolean("wifi_only",true));
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.translation_download_title)
                .setMessage(R.string.translation_download_message)
                .setNegativeButton(android.R.string.cancel,(d,w)->translationInProgress=false)
                .setNeutralButton(R.string.translation_wifi_only,(d,w)->{
                    prefs.edit().putBoolean("model_download_consented",true).putBoolean("wifi_only",true).apply();
                    startTranslation(item,true);
                })
                .setPositiveButton(R.string.translation_wifi_or_mobile,(d,w)->{
                    prefs.edit().putBoolean("model_download_consented",true).putBoolean("wifi_only",false).apply();
                    startTranslation(item,false);
                }).setOnCancelListener(d->translationInProgress=false).show();
    }

    private void startTranslation(ConversationMessage item,boolean wifiOnly){
        android.content.SharedPreferences prefs=getSharedPreferences(TranslationConfig.PREFERENCES_NAME,MODE_PRIVATE);
        TranslatorOptions options=TranslationConfig.translatorOptions(prefs);
        final Translator translator=Translation.getClient(options);
        activeTranslator=translator;
        DownloadConditions.Builder conditions=new DownloadConditions.Builder();
        if(wifiOnly)conditions.requireWifi();
        Toast.makeText(this,R.string.translation_preparing,Toast.LENGTH_SHORT).show();
        translator.downloadModelIfNeeded(conditions.build())
                .addOnSuccessListener(unused->{
                    if(isFinishing()||isDestroyed()){translator.close();return;}
                    translator.translate(item.body).addOnSuccessListener(result->{
                        translator.close();
                        if(activeTranslator==translator)activeTranslator=null;
                        translationInProgress=false;
                        if(isFinishing()||isDestroyed())return;
                        translatedMessageCache.put(item.id,result);
                        translatedMessageVisible.add(item.id);
                        if(messageAdapter!=null)messageAdapter.refreshTranslation(item.id);
                    }).addOnFailureListener(error->{
                        translator.close();
                        if(activeTranslator==translator)activeTranslator=null;
                        translationInProgress=false;
                        if(!isFinishing()&&!isDestroyed())Toast.makeText(this,R.string.translation_failed,Toast.LENGTH_LONG).show();
                    });
                })
                .addOnFailureListener(error->{
                    translator.close();
                    if(activeTranslator==translator)activeTranslator=null;
                    translationInProgress=false;
                    if(!isFinishing()&&!isDestroyed())Toast.makeText(this,wifiOnly?R.string.translation_wifi_required:R.string.translation_failed,Toast.LENGTH_LONG).show();
                });
    }


    private void editMessage(ConversationMessage item){
        if(item==null||!"out".equals(item.type))return;
        if(isFailed(item.status)){showFailedMessageEditor(item);return;}
        if(!"scheduled".equalsIgnoreCase(item.status))return;
        MESSAGE_EXECUTOR.execute(()->{
            Db workerDb=new Db(getApplicationContext());
            Db.ScheduleRecord schedule=workerDb.schedule(item.id);
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed())return;
                if(schedule==null){Toast.makeText(this,"لم تعد الرسالة مجدولة؛ حدّث المحادثة.",Toast.LENGTH_SHORT).show();loadMessages(false);return;}
                showScheduledMessageEditor(item,schedule);
            });
        });
    }

    private EditText messageEditField(String body){
        EditText input=new EditText(this);input.setText(body==null?"":body);input.setMinLines(2);input.setMaxLines(8);
        input.setGravity(Gravity.TOP|Gravity.START);input.setPadding(UiResources.dp(this,12),UiResources.dp(this,8),UiResources.dp(this,12),UiResources.dp(this,8));
        return input;
    }

    private void showFailedMessageEditor(ConversationMessage item){
        EditText input=messageEditField(item.body);
        new AlertDialog.Builder(this).setTitle("تعديل الرسالة الفاشلة").setView(input)
                .setNegativeButton("إلغاء",null).setPositiveButton("حفظ",(dialog,which)->{
                    String body=input.getText().toString().trim();
                    if(body.isEmpty()){Toast.makeText(this,"لا يمكن حفظ رسالة فارغة",Toast.LENGTH_SHORT).show();return;}
                    MESSAGE_EXECUTOR.execute(()->{
                        boolean saved=new Db(getApplicationContext()).updateFailedMessageBody(item.id,body);
                        mainHandler.post(()->{
                            if(saved){Toast.makeText(this,"تم تحديث الرسالة الفاشلة",Toast.LENGTH_SHORT).show();loadMessages(false);}
                            else Toast.makeText(this,"تعذّر تعديل الرسالة؛ ربما تغيرت حالتها.",Toast.LENGTH_LONG).show();
                        });
                    });
                }).show();
    }

    private void showScheduledMessageEditor(ConversationMessage item,Db.ScheduleRecord original){
        EditText input=messageEditField(item.body);
        new AlertDialog.Builder(this).setTitle("تعديل الرسالة المجدولة").setMessage("عدّل النص ثم اختر الموعد الجديد.")
                .setView(input).setNegativeButton("إلغاء",null).setPositiveButton("اختيار الموعد",(dialog,which)->{
                    String body=input.getText().toString().trim();
                    if(body.isEmpty()){Toast.makeText(this,"لا يمكن حفظ رسالة فارغة",Toast.LENGTH_SHORT).show();return;}
                    Calendar initial=Calendar.getInstance();initial.setTimeInMillis(original.at);
                    new DatePickerDialog(this,(datePicker,year,month,day)->{
                        Calendar chosen=Calendar.getInstance();chosen.setTimeInMillis(original.at);
                        chosen.set(Calendar.YEAR,year);chosen.set(Calendar.MONTH,month);chosen.set(Calendar.DAY_OF_MONTH,day);
                        new TimePickerDialog(this,(timePicker,hour,minute)->{
                            chosen.set(Calendar.HOUR_OF_DAY,hour);chosen.set(Calendar.MINUTE,minute);
                            chosen.set(Calendar.SECOND,0);chosen.set(Calendar.MILLISECOND,0);
                            long newAt=chosen.getTimeInMillis();
                            if(newAt<=System.currentTimeMillis()){Toast.makeText(this,"اختر وقتاً في المستقبل",Toast.LENGTH_SHORT).show();return;}
                            saveScheduledMessageEdit(item.id,original,body,newAt);
                        },initial.get(Calendar.HOUR_OF_DAY),initial.get(Calendar.MINUTE),true).show();
                    },initial.get(Calendar.YEAR),initial.get(Calendar.MONTH),initial.get(Calendar.DAY_OF_MONTH)).show();
                }).show();
    }

    private void saveScheduledMessageEdit(long id,Db.ScheduleRecord original,String body,long newAt){
        MESSAGE_EXECUTOR.execute(()->{
            Context app=getApplicationContext();Db workerDb=new Db(app);
            AlarmScheduler.cancel(app,id,original.address,original.body);
            boolean saved=workerDb.updateScheduledMessage(id,body,newAt);
            if(saved)AlarmScheduler.scheduleBestEffort(app,id,original.address,body,newAt);
            else{
                Db.ScheduleRecord current=workerDb.schedule(id);
                if(current!=null)AlarmScheduler.scheduleBestEffort(app,id,current.address,current.body,current.at);
            }
            mainHandler.post(()->{
                if(saved){Toast.makeText(this,"تم تحديث الرسالة وموعد إرسالها",Toast.LENGTH_SHORT).show();loadMessages(false);}
                else Toast.makeText(this,"تعذّر تعديل الرسالة؛ ربما بدأ إرسالها بالفعل.",Toast.LENGTH_LONG).show();
            });
        });
    }

    private void installMessageRightSwipeDetails(){
        final float[] down={0f,0f};
        final ConversationMessage[] target={null};
        final boolean[] horizontalSwipe={false};
        final int touchSlop=android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        messages.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener(){
            @Override public boolean onInterceptTouchEvent(RecyclerView recycler,android.view.MotionEvent event){
                if(event.getActionMasked()==android.view.MotionEvent.ACTION_DOWN){
                    down[0]=event.getX();down[1]=event.getY();horizontalSwipe[0]=false;target[0]=null;
                    View child=recycler.findChildViewUnder(event.getX(),event.getY());
                    if(child!=null){RecyclerView.ViewHolder holder=recycler.getChildViewHolder(child);int position=holder.getBindingAdapterPosition();
                        if(holder instanceof MessageHolder&&position>=0&&position<messageAdapter.getCurrentList().size())target[0]=messageAdapter.getCurrentList().get(position);
                    }
                    return false;
                }
                if(event.getActionMasked()==android.view.MotionEvent.ACTION_MOVE&&target[0]!=null&&actionMode==null){
                    float dx=event.getX()-down[0],dy=event.getY()-down[1];
                    horizontalSwipe[0]=dx>Math.max(touchSlop,UiResources.dp(ConversationActivity.this,64))&&dx>Math.abs(dy)*1.25f;
                    return horizontalSwipe[0];
                }
                return false;
            }
            @Override public void onTouchEvent(RecyclerView recycler,android.view.MotionEvent event){
                if(event.getActionMasked()==android.view.MotionEvent.ACTION_UP){
                    if(horizontalSwipe[0]&&target[0]!=null)showMessageDetails(target[0]);
                    target[0]=null;horizontalSwipe[0]=false;
                }else if(event.getActionMasked()==android.view.MotionEvent.ACTION_CANCEL){target[0]=null;horizontalSwipe[0]=false;}
            }
        });
    }

    void showMessageDetails(ConversationMessage item){
        String direction="out".equals(item.type)?"صادرة":"واردة",status=displayStatus(item.status);
        if(status.isEmpty())status="غير معروفة";
        new AlertDialog.Builder(this).setTitle("تفاصيل الرسالة").setMessage(direction+"\n"+status+"\n\n"+item.body).setPositiveButton("إغلاق",null).show();
    }

    void showMessageMenu(View anchor,ConversationMessage item){
        PopupMenu menu=new PopupMenu(this,anchor);menu.setForceShowIcon(true);
        String starAction=item.star==1?"حذف النجمة":"تمييز بنجمة";
        menu.getMenu().add(starAction).setIcon(item.star==1?R.drawable.ic_star:R.drawable.ic_star);if("out".equals(item.type)&&(isFailed(item.status)||"scheduled".equalsIgnoreCase(item.status)))menu.getMenu().add("تعديل").setIcon(android.R.drawable.ic_menu_edit);menu.getMenu().add("حذف").setIcon(R.drawable.ic_delete);menu.getMenu().add("تفاصيل الرسالة").setIcon(R.drawable.ic_more_vert);
        menu.setOnMenuItemClickListener(choice->{
            if(starAction.contentEquals(choice.getTitle())){MESSAGE_EXECUTOR.execute(()->{db.setMessagesStarred(new ArrayList<>(Collections.singletonList(item.id)),item.star!=1);mainHandler.post(()->loadMessages(false));});return true;}if("تعديل".contentEquals(choice.getTitle())){editMessage(item);return true;}if("تفاصيل الرسالة".contentEquals(choice.getTitle())){
                String direction="out".equals(item.type)?"صادرة":"واردة",status=displayStatus(item.status);if(status.isEmpty())status="غير معروفة";
                new AlertDialog.Builder(this).setTitle("تفاصيل الرسالة").setMessage(direction+"\n"+status+"\n\n"+item.body).setPositiveButton("إغلاق",null).show();
            }else new AlertDialog.Builder(this).setTitle("حذف الرسالة؟").setMessage("هل تريد حذف هذه الرسالة؟").setNegativeButton("إلغاء",null).setPositiveButton("حذف",(dialog,which)->{
                MESSAGE_EXECUTOR.execute(()->{db.deleteMessages(new ArrayList<>(Collections.singletonList(item.id)));mainHandler.post(()->loadMessages(false));});
            }).show();
            return true;
        });menu.show();
    }

    static void pruneSelection(ArrayList<Long> selection,Collection<Long> existingMessageIds){
        HashSet<Long> existingIds=new HashSet<>(existingMessageIds);
        selection.removeIf(id->!existingIds.contains(id)||id<0);
    }
    private long dayStart(long timestamp){Calendar cal=Calendar.getInstance();cal.setTimeInMillis(timestamp);cal.set(Calendar.HOUR_OF_DAY,0);cal.set(Calendar.MINUTE,0);cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);return cal.getTimeInMillis();}
    private String dateLabel(long timestamp){long today=dayStart(System.currentTimeMillis()),day=dayStart(timestamp);if(day==today)return "اليوم";if(day==today-86400000L)return "أمس";return new java.text.SimpleDateFormat("d MMMM yyyy",new Locale("ar")).format(new Date(timestamp));}
    private String displayStatus(String status){return MessageStatusIndicator.forStatus(status);}
    private boolean isFailed(String status){String s=status==null?"":status.toLowerCase(Locale.ROOT);return s.contains("fail")||s.contains("فشل")||s.contains("لم يتم");}

    void toggleSelection(long id){
        if(id==ConversationMessage.EMPTY_ID)return;
        if(actionMode==null){selected.clear();actionMode=startActionMode(new SelectionCallback());}
        if(selected.contains(id))selected.remove(id);else selected.add(id);
        if(selected.isEmpty()){if(actionMode!=null)actionMode.finish();return;}
        if(actionMode!=null)actionMode.setTitle(getString(R.string.compose_selected_count,selected.size()));if(conversationTopBar!=null)conversationTopBar.setVisibility(View.GONE);selectionTitle.setText(getString(R.string.compose_selected_count,selected.size()));updateContactAvatar();
        if(messageAdapter!=null)messageAdapter.notifyItemRangeChanged(0,messageAdapter.getItemCount());
        if(actionMode!=null)actionMode.invalidate();
    }

    private void selectAllMessages(boolean startMode,ActionMode mode){
        final String currentAddress=address;
        MESSAGE_EXECUTOR.execute(()->{
            ArrayList<Long> ids=new ArrayList<>();
            Cursor c=null;
            try{c=db.thread(currentAddress);while(c.moveToNext())ids.add(c.getLong(c.getColumnIndexOrThrow("id")));}
            catch(Exception e){android.util.Log.e("HashemSMS","Unable to select conversation messages",e);return;}
            finally{if(c!=null)c.close();}
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed())return;
                selected.clear();selected.addAll(ids);
                if(startMode&&actionMode==null)actionMode=startActionMode(new SelectionCallback());
                if(conversationTopBar!=null&&actionMode!=null)conversationTopBar.setVisibility(View.GONE);
                if(selectionTitle!=null)selectionTitle.setText(getString(R.string.compose_selected_count,selected.size()));
                if(mode!=null)mode.setTitle(selected.size()+" محددة");else if(actionMode!=null)actionMode.setTitle(selected.size()+" محددة");
                updateContactAvatar();
                if(messageAdapter!=null)messageAdapter.notifyItemRangeChanged(0,messageAdapter.getItemCount());
                ActionMode target=mode!=null?mode:actionMode;
                if(target!=null)target.invalidate();
            });
        });
    }

    private boolean isFirstSelectedMessageStarred(){
        if(selected.isEmpty()||messageAdapter==null)return false;
        long firstId=selected.get(0);
        for(ConversationMessage message:messageAdapter.getCurrentList())
            if(message!=null&&message.id==firstId)return message.star==1;
        return false;
    }

    private void updateSelectionStarAction(Menu menu){
        MenuItem star=menu.findItem(3);
        if(star==null)return;
        boolean removeStar=isFirstSelectedMessageStarred();
        star.setTitle(removeStar?"حذف النجمة":"تمييز بنجمة");
        star.setIcon(R.drawable.ic_star);
    }

    class SelectionCallback implements ActionMode.Callback{
        public boolean onCreateActionMode(ActionMode mode,Menu menu){
            if(conversationTopBar!=null)conversationTopBar.setVisibility(View.GONE);
            mode.setTitle("0 محددة");
            MenuItem cancel=menu.add(0,6,0,"إلغاء");cancel.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
            MenuItem all=menu.add(0,5,1,"تحديد الكل");all.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
            MenuItem copy=menu.add(0,1,2,"نسخ");copy.setIcon(R.drawable.ic_content_copy);copy.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
            MenuItem forward=menu.add(0,2,3,"إعادة توجيه");forward.setIcon(R.drawable.ic_forward);forward.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
            MenuItem star=menu.add(0,3,4,"تمييز بنجمة");star.setIcon(R.drawable.ic_star);star.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
            MenuItem delete=menu.add(0,4,5,"حذف");delete.setIcon(R.drawable.ic_delete);delete.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
            MenuItem share=menu.add(0,7,6,"إرسال عبر");share.setIcon(android.R.drawable.ic_menu_share);share.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
            updateSelectionStarAction(menu);
            return true;
        }
        public boolean onPrepareActionMode(ActionMode mode,Menu menu){updateSelectionStarAction(menu);return true;}
        public boolean onActionItemClicked(ActionMode mode,MenuItem item){
            int id=item.getItemId();
            if(id==6){mode.finish();return true;}
            if(id==5){selectAllMessages(false,mode);mode.setTitle(selected.size()+" محددة");mode.invalidate();return true;}
            if(id==1){copySelected();mode.finish();return true;}
            if(id==2){forwardSelected();mode.finish();return true;}
            if(id==3){
                ArrayList<Long> ids=new ArrayList<>(selected);
                boolean starredTarget=!isFirstSelectedMessageStarred();
                MESSAGE_EXECUTOR.execute(()->{db.setMessagesStarred(ids,starredTarget);mainHandler.post(()->{
                    mode.finish();
                    Toast.makeText(ConversationActivity.this,starredTarget?"تم تمييز الرسائل المحددة بنجمة":"تم حذف النجمة من الرسائل المحددة",Toast.LENGTH_SHORT).show();
                });});
                return true;
            }
            if(id==4){ArrayList<Long> ids=new ArrayList<>(selected);new AlertDialog.Builder(ConversationActivity.this).setTitle("حذف الرسائل؟").setMessage("هل تريد حذف "+ids.size()+" رسالة محددة؟").setNegativeButton("إلغاء",null).setPositiveButton("حذف",(dialog,which)->MESSAGE_EXECUTOR.execute(()->{db.deleteMessages(ids);mainHandler.post(()->loadMessages(false));})).show();mode.finish();return true;}
            if(id==7){shareSelected();mode.finish();return true;}
            return false;
        }
        public void onDestroyActionMode(ActionMode mode){ArrayList<Long> old=new ArrayList<>(selected);selected.clear();actionMode=null;if(conversationTopBar!=null)conversationTopBar.setVisibility(View.VISIBLE);selectionTitle.setText(conversationTitle());updateContactAvatar();if(messageAdapter!=null)for(Long id:old)messageAdapter.refreshSelection(id);loadMessages(false);}
    }

    void copySelected(){ArrayList<Long> ids=new ArrayList<>(selected);MESSAGE_EXECUTOR.execute(()->{StringBuilder copied=new StringBuilder();Cursor c=null;try{c=db.messagesByIds(ids);while(c.moveToNext())copied.append(c.getString(c.getColumnIndexOrThrow("body"))).append("\n");}finally{if(c!=null)c.close();}String text=copied.toString();runOnUiThread(()->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("SMS",text));Toast.makeText(this,"تم نسخ الرسائل",Toast.LENGTH_SHORT).show();});});}
    void forwardSelected(){ArrayList<Long> ids=new ArrayList<>(selected);MESSAGE_EXECUTOR.execute(()->{StringBuilder body=new StringBuilder();Cursor c=null;try{c=db.messagesByIds(ids);while(c.moveToNext())body.append(c.getString(c.getColumnIndexOrThrow("body"))).append("\n");}finally{if(c!=null)c.close();}final String forwardedBody=body.toString().trim();runOnUiThread(()->{final EditText to=new EditText(this);to.setHint("رقم المستلم");new AlertDialog.Builder(this).setTitle("إعادة توجيه").setMessage(forwardedBody).setView(to).setPositiveButton("إرسال",(d,w)->sendForwarded(to.getText().toString().trim(),forwardedBody)).setNegativeButton("إلغاء",null).show();});});}

    void shareSelected(){
        ArrayList<Long> ids=new ArrayList<>(selected);
        MESSAGE_EXECUTOR.execute(()->{
            StringBuilder body=new StringBuilder();
            Cursor cursor=null;
            try{
                cursor=db.messagesByIds(ids);
                while(cursor.moveToNext())body.append(cursor.getString(cursor.getColumnIndexOrThrow("body"))).append("\n");
            }finally{if(cursor!=null)cursor.close();}
            String sharedBody=body.toString().trim();
            mainHandler.post(()->{
                if(sharedBody.isEmpty()){
                    Toast.makeText(ConversationActivity.this,"لا يوجد نص لمشاركته",Toast.LENGTH_SHORT).show();
                    return;
                }
                Intent shareIntent=new Intent(Intent.ACTION_SEND);
                shareIntent.setType("text/plain");
                shareIntent.putExtra(Intent.EXTRA_TEXT,sharedBody);
                startActivity(Intent.createChooser(shareIntent,"إرسال عبر"));
            });
        });
    }

    void sendForwarded(String recipient,String body){if(recipient.isEmpty()||body.trim().isEmpty()){Toast.makeText(this,"أدخل رقم المستلم",Toast.LENGTH_SHORT).show();return;}dispatchSms(recipient,body,"FORWARD",7000,8000);}
    void send(){String body=composer.getText().toString().trim();if(attachmentPreparing||(pendingImageUri!=null&&pendingImageFile==null)){Toast.makeText(this,"انتظر حتى يكتمل تجهيز المرفق.",Toast.LENGTH_SHORT).show();return;}if(pendingImageFile!=null){sendPendingMms(body);return;}if(body.isEmpty())return;if(body.startsWith("*711")&&(body.length()==4||Character.isWhitespace(body.charAt(4))||body.charAt(4)==58)){String approvedBody=body.substring(4).trim();if(approvedBody.startsWith(":"))approvedBody=approvedBody.substring(1).trim();if(approvedBody.isEmpty()){Toast.makeText(this,"اكتب نص الرسالة بعد الرمز *711",Toast.LENGTH_LONG).show();return;}if(SponsorService.requestOnAccount(getApplicationContext(),address,body,0L)){composer.setText("");}else{Toast.makeText(this,"تعذّر إرسال طلب *711. تحقق من رصيد الشريحة ومن رقم المحادثة.",Toast.LENGTH_LONG).show();}return;}dispatchSms(address,body,"CONVERSATION",3000,4000,()->composer.setText(""));}
    private void onImagePicked(Uri uri){
        if(uri==null)return;
        String detected=getContentResolver().getType(uri);
        if(detected==null&&pendingCameraUri!=null&&pendingCameraUri.equals(uri))detected="image/jpeg";
        String mime=normalizeAttachmentMime(detected);
        if("image/gif".equals(mime)){
            new AlertDialog.Builder(this).setTitle("إرسال صورة GIF الأصلية؟")
                    .setMessage("سيُرسل ملف GIF بصيغته الأصلية دون تحويل. قد لا تدعم بعض الأجهزة أو شركات الاتصالات عرضه كصورة متحركة.")
                    .setNegativeButton("إلغاء",null)
                    .setPositiveButton("متابعة",(dialog,which)->preparePickedAttachment(uri,mime)).show();
            return;
        }
        preparePickedAttachment(uri,mime);
    }
    private void preparePickedAttachment(Uri uri,String detectedMime){
        if(uri==null)return;
        final int generation=++attachmentPreparationGeneration;
        attachmentPreparing=true;
        if(pendingImageFile!=null&&pendingImageFile.exists())pendingImageFile.delete();
        pendingImageFile=null;
        pendingImageUri=uri;
        attachmentPreview.setVisibility(View.VISIBLE);
        attachmentPreviewLabel.setText("جارٍ تجهيز المرفق…");
        attachmentPreviewImage.setImageURI(uri);
        final String selectedMime=normalizeAttachmentMime(detectedMime);
        final String mime=selectedMime.startsWith("image/")&&!selectedMime.equals("image/gif")?"image/jpeg":selectedMime;
        pendingAttachmentMime=mime;
        MESSAGE_EXECUTOR.execute(()->{
            java.io.File prepared=null;
            String error=null;
            try{
                java.io.File dir=new java.io.File(getFilesDir(),"mms");
                if(!dir.exists()&&!dir.mkdirs())throw new java.io.IOException("تعذّر إنشاء مجلد مرفقات MMS");
                if(mime.startsWith("image/")&&!mime.equals("image/gif")){
                    MmsImageFit.Result result=MmsImageCompressor.compress(getApplicationContext(),uri,MmsImageFit.budgetFor(0L));
                    prepared=new java.io.File(dir,"image-"+java.util.UUID.randomUUID()+".jpg");
                    try(java.io.FileOutputStream out=new java.io.FileOutputStream(prepared)){out.write(result.data);out.getFD().sync();}
                }else{
                    prepared=new java.io.File(dir,"attachment-"+java.util.UUID.randomUUID()+attachmentExtension(mime));
                    long total=0;
                    byte[] buffer=new byte[8192];
                    try(java.io.InputStream in=getContentResolver().openInputStream(uri);java.io.FileOutputStream out=new java.io.FileOutputStream(prepared)){
                        if(in==null)throw new java.io.IOException("تعذّر فتح الملف");
                        int read;
                        while((read=in.read(buffer))!=-1){
                            total+=read;
                            if(total>MmsImageFit.budgetFor(0L))throw new java.io.IOException("حجم الملف يتجاوز الحد الآمن لرسالة MMS");
                            out.write(buffer,0,read);
                        }
                        out.getFD().sync();
                    }
                }
                if(prepared.length()<=0)throw new java.io.IOException("الملف فارغ");
            }catch(Exception e){
                if(prepared!=null&&prepared.exists())prepared.delete();
                prepared=null;
                error=e.getMessage()==null?"تعذّر تجهيز المرفق":e.getMessage();
                android.util.Log.e("HashemSMS","Unable to prepare MMS attachment",e);
            }
            final java.io.File ready=prepared;
            final String failure=error;
            runOnUiThread(()->{
                if(generation!=attachmentPreparationGeneration||isFinishing()||isDestroyed()){
                    if(ready!=null&&ready.exists()&&!ready.delete())android.util.Log.w("HashemSMS","Unable to remove stale prepared attachment");
                    return;
                }
                attachmentPreparing=false;
                if(ready==null){
                    pendingImageUri=null;
                    clearPendingImage();
                    Toast.makeText(this,"تعذّر تجهيز المرفق: "+failure,Toast.LENGTH_LONG).show();
                    return;
                }
                pendingImageFile=ready;
                pendingAttachmentMime=mime;
                attachmentPreviewLabel.setText(getString(R.string.attachment_ready_size,android.text.format.Formatter.formatShortFileSize(this,ready.length())));
                if(mime.startsWith("image/"))attachmentPreviewImage.setImageURI(Uri.fromFile(ready));
                else attachmentPreviewImage.setImageResource(android.R.drawable.ic_menu_save);
                pendingCameraUri=null;
            });
        });
    }
    private String normalizeAttachmentMime(String mime){return MmsPduComposer.normalizeContentType(mime);}
    private String attachmentExtension(String mime){switch(mime){case "image/gif":return ".gif";case "image/webp":return ".webp";case "application/pdf":return ".pdf";case "text/plain":return ".txt";case "text/vcard":return ".vcf";case "application/zip":return ".zip";case "application/msword":return ".doc";case "application/vnd.openxmlformats-officedocument.wordprocessingml.document":return ".docx";case "application/vnd.ms-excel":return ".xls";case "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet":return ".xlsx";case "application/vnd.ms-powerpoint":return ".ppt";case "application/vnd.openxmlformats-officedocument.presentationml.presentation":return ".pptx";case "application/rtf":return ".rtf";case "application/json":return ".json";case "text/csv":return ".csv";case "audio/mpeg":return ".mp3";case "audio/mp4":return ".m4a";case "video/mp4":return ".mp4";default:return ".bin";}}
    private void launchCameraCapture(){try{java.io.File dir=new java.io.File(getCacheDir(),"mms");if(!dir.exists()&&!dir.mkdirs())throw new java.io.IOException("تعذّر إنشاء مجلد الكاميرا");java.io.File file=new java.io.File(dir,"camera-"+java.util.UUID.randomUUID()+".jpg");pendingCameraUri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".fileprovider",file);cameraCapture.launch(pendingCameraUri);}catch(Exception e){Toast.makeText(this,"تعذّر فتح الكاميرا: "+e.getMessage(),Toast.LENGTH_LONG).show();}}
    private void launchContactPicker(){Intent intent=new Intent(Intent.ACTION_PICK,ContactsContract.CommonDataKinds.Phone.CONTENT_URI);contactPicker.launch(intent);}
    private void onContactPicked(Uri uri){if(uri==null)return;Cursor c=null;try{c=getContentResolver().query(uri,new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,null);if(c==null||!c.moveToFirst())throw new java.io.IOException("تعذّر قراءة جهة الاتصال");String name=c.getString(0),number=c.getString(1);java.io.File dir=new java.io.File(getFilesDir(),"mms");if(!dir.exists()&&!dir.mkdirs())throw new java.io.IOException("تعذّر إنشاء ملف جهة الاتصال");java.io.File file=new java.io.File(dir,"contact-"+java.util.UUID.randomUUID()+".vcf");String vcard="BEGIN:VCARD\nVERSION:3.0\nFN:"+escapeVcard(name)+"\nTEL;TYPE=CELL:"+escapeVcard(number)+"\nEND:VCARD\n";try(java.io.FileOutputStream out=new java.io.FileOutputStream(file)){out.write(vcard.getBytes(java.nio.charset.StandardCharsets.UTF_8));out.getFD().sync();}clearPendingImage();pendingImageFile=file;pendingAttachmentMime="text/vcard";attachmentPreview.setVisibility(View.VISIBLE);attachmentPreviewLabel.setText(getString(R.string.attachment_ready_contact,name));attachmentPreviewImage.setImageResource(android.R.drawable.ic_menu_myplaces);}catch(Exception e){Toast.makeText(this,"تعذّر إرفاق جهة الاتصال: "+e.getMessage(),Toast.LENGTH_LONG).show();}finally{if(c!=null)c.close();}}
    private String escapeVcard(String value){if(value==null)return "";return value.replace("\\","\\\\").replace("\n"," ").replace("\r"," ").replace(";","\\;").replace(",","\\,");}
    private void showStickerPicker(){
        String[] stickers={"😀","🥰","😂","😍","👍","❤️","🙏","🎉","🌹","✨","👏","🤝"};
        new AlertDialog.Builder(this).setTitle("الملصقات التعبيرية").setItems(stickers,(dialog,which)->{
            String sticker=stickers[which];
            int start=Math.max(0,composer.getSelectionStart()),end=Math.max(0,composer.getSelectionEnd());
            composer.getText().replace(Math.min(start,end),Math.max(start,end),sticker);
            composer.setSelection(Math.min(start,end)+sticker.length());
            composer.requestFocus();
        }).show();
    }
    private void showScheduleDialog(){if(attachmentPreparing||pendingImageUri!=null||pendingImageFile!=null){Toast.makeText(this,"جدولة المرفقات غير متاحة حاليًا؛ انتظر تجهيز المرفق ثم أرسله الآن أو أزله أولًا.",Toast.LENGTH_LONG).show();return;}String body=composer.getText().toString().trim();if(body.isEmpty()){Toast.makeText(this,"اكتب الرسالة أولاً لجدولتها",Toast.LENGTH_SHORT).show();return;}java.util.Calendar calendar=java.util.Calendar.getInstance();calendar.add(java.util.Calendar.MINUTE,5);new DatePickerDialog(this,(view,year,month,day)->{java.util.Calendar chosen=java.util.Calendar.getInstance();chosen.set(year,month,day);new TimePickerDialog(this,(time,hour,minute)->{chosen.set(java.util.Calendar.HOUR_OF_DAY,hour);chosen.set(java.util.Calendar.MINUTE,minute);chosen.set(java.util.Calendar.SECOND,0);chosen.set(java.util.Calendar.MILLISECOND,0);long at=chosen.getTimeInMillis();if(at<=System.currentTimeMillis()){Toast.makeText(this,"اختر وقتاً في المستقبل",Toast.LENGTH_SHORT).show();return;}choosePreferredOrPrompt(new SubscriptionChoiceCallback(){public void onSelected(int subscriptionId){long id=db.addMessage(address,body,"out","scheduled");if(id<=0){Toast.makeText(ConversationActivity.this,"تعذّر حفظ الرسالة المجدولة",Toast.LENGTH_LONG).show();return;}db.saveSchedule(id,address,body,at);boolean exact=AlarmScheduler.scheduleBestEffort(ConversationActivity.this,id,address,body,at);composer.setText("");Toast.makeText(ConversationActivity.this,exact?"تمت جدولة الرسالة":"تمت الجدولة بموعد تقريبي؛ إذن المنبّه الدقيق غير متاح",Toast.LENGTH_LONG).show();}public void onCancelled(){}});},calendar.get(java.util.Calendar.HOUR_OF_DAY),calendar.get(java.util.Calendar.MINUTE),true).show();},calendar.get(java.util.Calendar.YEAR),calendar.get(java.util.Calendar.MONTH),calendar.get(java.util.Calendar.DAY_OF_MONTH)).show();}
    private void requestOneTimeLocation(){if(ContextCompat.checkSelfPermission(this,android.Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED&&ContextCompat.checkSelfPermission(this,android.Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,android.Manifest.permission.ACCESS_COARSE_LOCATION},9101);return;}obtainOneTimeLocation();}
    @SuppressWarnings("deprecation")
    private void obtainOneTimeLocation(){
        try{
            android.location.LocationManager manager=(android.location.LocationManager)getSystemService(LOCATION_SERVICE);
            if(manager==null)throw new java.io.IOException("خدمة الموقع غير متاحة");
            String provider=manager.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)
                    ?android.location.LocationManager.NETWORK_PROVIDER
                    :manager.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)
                    ?android.location.LocationManager.GPS_PROVIDER:null;
            if(provider==null){Toast.makeText(this,"فعّل خدمة الموقع ثم حاول مجددًا.",Toast.LENGTH_LONG).show();return;}
            if(Build.VERSION.SDK_INT>=30){
                manager.getCurrentLocation(provider,new android.os.CancellationSignal(),getMainExecutor(),this::shareLocation);
                return;
            }
            java.util.concurrent.atomic.AtomicBoolean completed=new java.util.concurrent.atomic.AtomicBoolean(false);
            android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
            android.location.LocationListener[] listenerHolder=new android.location.LocationListener[1];
            Runnable timeout=()->{
                if(completed.compareAndSet(false,true)){
                    if(listenerHolder[0]!=null)manager.removeUpdates(listenerHolder[0]);
                    shareLocation(null);
                }
            };
            listenerHolder[0]=new android.location.LocationListener(){
                @Override public void onLocationChanged(android.location.Location location){
                    if(completed.compareAndSet(false,true)){
                        handler.removeCallbacks(timeout);
                        manager.removeUpdates(this);
                        shareLocation(location);
                    }
                }
                @Override public void onProviderDisabled(String name){}
                @Override public void onProviderEnabled(String name){}
                @Override public void onStatusChanged(String name,int status,android.os.Bundle extras){}
            };
            handler.postDelayed(timeout,20000L);
            manager.requestSingleUpdate(provider,listenerHolder[0],android.os.Looper.getMainLooper());
        }catch(SecurityException e){
            Toast.makeText(this,"إذن الموقع غير متاح",Toast.LENGTH_LONG).show();
        }catch(Exception e){
            Toast.makeText(this,"تعذّر تحديد الموقع: "+e.getMessage(),Toast.LENGTH_LONG).show();
        }
    }
    private void shareLocation(android.location.Location location){if(location==null){Toast.makeText(this,"تعذّر تحديد موقعك؛ تحقق من تشغيل خدمات الموقع",Toast.LENGTH_LONG).show();return;}String link="https://maps.google.com/?q="+location.getLatitude()+","+location.getLongitude();composer.setText(getString(R.string.current_location_message,link));composer.setSelection(composer.length());Toast.makeText(this,"أُضيف رابط موقعك الحالي إلى الرسالة؛ اضغط إرسال لمشاركته",Toast.LENGTH_LONG).show();}
    private void clearPendingImage(){attachmentPreparationGeneration++;attachmentPreparing=false;if(pendingImageFile!=null&&!pendingImageFile.delete())android.util.Log.w("HashemSMS","Could not remove unsent MMS image");pendingImageFile=null;pendingImageUri=null;pendingAttachmentMime="image/jpeg";if(attachmentPreview!=null)attachmentPreview.setVisibility(View.GONE);if(attachmentPreviewImage!=null)attachmentPreviewImage.setImageDrawable(null);}
    private void sendPendingMms(String caption){if(attachmentPreparing){Toast.makeText(this,"انتظر حتى يكتمل تجهيز المرفق.",Toast.LENGTH_SHORT).show();return;}if(pendingImageFile==null||!pendingImageFile.isFile()){Toast.makeText(this,"المرفق غير متاح؛ أعد اختياره.",Toast.LENGTH_LONG).show();return;}final java.io.File file=pendingImageFile;final String mime=pendingAttachmentMime;final String recipient=address;choosePreferredOrPrompt(new SubscriptionChoiceCallback(){public void onSelected(int subId){pendingImageFile=null;pendingImageUri=null;attachmentPreview.setVisibility(View.GONE);composer.setText("");SmsSending.SEND_EXECUTOR.execute(()->MmsSending.sendAttachment(getApplicationContext(),new Db(getApplicationContext()),recipient,caption,file,mime,subId));}public void onCancelled(){}});}
    private void confirmRetryLatestFailed(ConversationMessage item){
        if(item==null||item.id<=0||item.id!=latestFailedMessageId||!"out".equals(item.type)||!isFailed(item.status))return;
        new AlertDialog.Builder(this)
                .setMessage("هل تريد إعادة الإرسال؟")
                .setNegativeButton("لا",null)
                .setPositiveButton("نعم",(dialog,which)->MESSAGE_EXECUTOR.execute(()->{
                    Db workerDb=new Db(getApplicationContext());
                    long currentLatest=workerDb.latestFailedMessageId(address);
                    runOnUiThread(()->{
                        if(isFinishing()||isDestroyed())return;
                        if(currentLatest!=item.id){
                            Toast.makeText(this,"تغيّرت الرسالة الفاشلة الأخيرة؛ حدّث المحادثة وحاول مجدداً.",Toast.LENGTH_LONG).show();
                            loadMessages(false);
                            return;
                        }
                        if(item.attachmentPath!=null)retryMms(item);
                        else dispatchSms(address,item.body,"CONVERSATION",3000,4000,item.id);
                    });
                })).show();
    }

    private void retryMms(ConversationMessage item){Cursor cursor=null;try{cursor=db.mmsAttachments(item.id);if(!cursor.moveToFirst())throw new java.io.IOException("المرفق غير موجود");String path=cursor.getString(cursor.getColumnIndexOrThrow("local_path"));String mime=cursor.getString(cursor.getColumnIndexOrThrow("content_type"));java.io.File image=new java.io.File(path);if(!image.isFile())throw new java.io.IOException("ملف المرفق غير موجود");String caption="";int split=item.body.indexOf('\n');if(split>=0)caption=item.body.substring(split+1);final String retryCaption=caption;final String retryMime=mime;choosePreferredOrPrompt(new SubscriptionChoiceCallback(){public void onSelected(int subId){SmsSending.SEND_EXECUTOR.execute(()->MmsSending.retryAttachment(getApplicationContext(),new Db(getApplicationContext()),item.id,address,image,retryMime,subId,retryCaption));}public void onCancelled(){}});}catch(Exception e){Toast.makeText(this,"تعذّرت إعادة المحاولة: "+e.getMessage(),Toast.LENGTH_LONG).show();}finally{if(cursor!=null)cursor.close();}}
    void dispatchSms(String recipient,String body,String tag,int sentBase,int deliveredBase){dispatchSms(recipient,body,tag,sentBase,deliveredBase,0L,()->{});}
    void dispatchSms(String recipient,String body,String tag,int sentBase,int deliveredBase,Runnable onSelected){dispatchSms(recipient,body,tag,sentBase,deliveredBase,0L,onSelected);}
    void dispatchSms(String recipient,String body,String tag,int sentBase,int deliveredBase,long existingMessageId){dispatchSms(recipient,body,tag,sentBase,deliveredBase,existingMessageId,()->{});}
    void dispatchSms(String recipient,String body,String tag,int sentBase,int deliveredBase,long existingMessageId,Runnable onSelected){
        final android.content.Context appContext=getApplicationContext();final Db appDb=new Db(appContext);choosePreferredOrPrompt(recipient,new SubscriptionChoiceCallback(){public void onSelected(int subId){onSelected.run();SmsSending.SEND_EXECUTOR.execute(()->SmsSending.sendSmsInBackground(appContext,appDb,recipient,body,tag,sentBase,deliveredBase,subId,true,existingMessageId));}public void onCancelled(){}});
    }
    private void choosePreferredOrPrompt(SubscriptionChoiceCallback callback){choosePreferredOrPrompt(address,callback);}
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

void chooseSmsSubscription(SubscriptionChoiceCallback callback){chooseSmsSubscription(callback,false);}
    private void chooseSmsSubscription(SubscriptionChoiceCallback callback,boolean forcePicker){
        if(checkSelfPermission("android.permission.READ_PHONE_STATE")!=PackageManager.PERMISSION_GRANTED){pendingSubscriptionAction=callback;pendingForceSimPicker=forcePicker;requestPermissions(new String[]{"android.permission.READ_PHONE_STATE"},62);return;}
        android.telephony.TelephonyManager tm;try{tm=(android.telephony.TelephonyManager)getSystemService(TELEPHONY_SERVICE);if(!forcePicker&&(tm==null||tm.getPhoneCount()<=1)){callback.onSelected(-1);return;}}catch(SecurityException e){android.util.Log.w("HashemSMS","Unable to inspect SIM count",e);callback.onCancelled();return;}
        showSmsSubscriptionChoices(callback,forcePicker);
    }
    @android.annotation.SuppressLint("MissingPermission") void showSmsSubscriptionChoices(SubscriptionChoiceCallback callback){showSmsSubscriptionChoices(callback,false);}
    @android.annotation.SuppressLint("MissingPermission") private void showSmsSubscriptionChoices(SubscriptionChoiceCallback callback,boolean forcePicker){
        final java.util.concurrent.atomic.AtomicBoolean resolved=new java.util.concurrent.atomic.AtomicBoolean(false);
        SubscriptionChoiceCallback once=new SubscriptionChoiceCallback(){public void onSelected(int id){if(resolved.compareAndSet(false,true))callback.onSelected(id);}public void onCancelled(){if(resolved.compareAndSet(false,true))callback.onCancelled();}};
        try{java.util.List<android.telephony.SubscriptionInfo> infos=android.telephony.SubscriptionManager.from(this).getActiveSubscriptionInfoList();
            if(infos==null||infos.isEmpty()){android.util.Log.w("HashemSMS","No active SIM list; cancelling send rather than silently using default");Toast.makeText(this,"لا توجد شريحة SIM نشطة؛ أُلغي الإرسال.",Toast.LENGTH_SHORT).show();once.onCancelled();return;}
            if(infos.size()==1&&!forcePicker){once.onSelected(infos.get(0).getSubscriptionId());return;}String[] labels=new String[infos.size()];
            for(int i=0;i<infos.size();i++){android.telephony.SubscriptionInfo info=infos.get(i);String name;try{CharSequence display=info.getDisplayName();name=display==null||display.toString().trim().isEmpty()?"SIM "+(info.getSimSlotIndex()+1):display.toString();}catch(RuntimeException e){name="SIM "+(info.getSimSlotIndex()+1);}
                String number="";try{String value=info.getNumber();if(value!=null)number=value.trim();}catch(RuntimeException e){android.util.Log.w("HashemSMS","Could not read SIM phone number for slot "+(info.getSimSlotIndex()+1),e);}labels[i]=localizedSimLabel(name,info.getSimSlotIndex())+(number.isEmpty()?"":" · "+number);}
            new AlertDialog.Builder(this).setTitle("اختر شريحة الإرسال").setAdapter(new android.widget.ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,labels){
                @Override public android.view.View getView(int position,android.view.View convertView,android.view.ViewGroup parent){
                    android.widget.TextView item=(android.widget.TextView)super.getView(position,convertView,parent);
                    if(position>=0&&position<infos.size()){
                        android.text.SpannableString styled=new android.text.SpannableString("●  "+labels[position]);
                        int slot=infos.get(position).getSimSlotIndex();
                        styled.setSpan(new android.text.style.ForegroundColorSpan(ColorSettings.simColor(ConversationActivity.this,slot)),
                                0,1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        item.setText(styled);
                    }
                    item.setTextSize(16);
                    item.setPadding(UiResources.dp(ConversationActivity.this,18),UiResources.dp(ConversationActivity.this,12),
                            UiResources.dp(ConversationActivity.this,18),UiResources.dp(ConversationActivity.this,12));
                    return item;
                }
            },(dialog,which)->{if(which>=0&&which<infos.size())once.onSelected(infos.get(which).getSubscriptionId());else once.onCancelled();}).setNegativeButton("إرسال بالشريحة الافتراضية",(dialog,which)->once.onSelected(-1)).setOnCancelListener(dialog->once.onCancelled()).show();
        }catch(SecurityException e){android.util.Log.w("HashemSMS","SIM list permission denied; cancelling send",e);Toast.makeText(this,"تعذّرت قراءة الشرائح؛ أُلغي الإرسال.",Toast.LENGTH_SHORT).show();once.onCancelled();}catch(RuntimeException e){android.util.Log.w("HashemSMS","SIM list could not be fetched; cancelling send",e);Toast.makeText(this,"تعذّر جلب قائمة الشرائح؛ أُلغي الإرسال.",Toast.LENGTH_SHORT).show();once.onCancelled();}
    }
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grantResults){
        super.onRequestPermissionsResult(requestCode,permissions,grantResults);
        if(requestCode==9101){
            boolean granted=false;if(grantResults!=null)for(int result:grantResults)if(result==PackageManager.PERMISSION_GRANTED)granted=true;
            if(granted)obtainOneTimeLocation();else Toast.makeText(this,"لم يتم منح إذن الموقع",Toast.LENGTH_SHORT).show();
            return;
        }
        if(requestCode!=62)return;SubscriptionChoiceCallback callback=pendingSubscriptionAction;pendingSubscriptionAction=null;boolean forcePicker=pendingForceSimPicker;pendingForceSimPicker=false;if(callback==null)return;
        if(grantResults!=null&&grantResults.length>0&&grantResults[0]==PackageManager.PERMISSION_GRANTED)showSmsSubscriptionChoices(callback,forcePicker);else if(forcePicker){Toast.makeText(this,"لم يُمنح إذن قراءة حالة الهاتف؛ لم يتم تغيير شريحة الإرسال.",Toast.LENGTH_SHORT).show();callback.onCancelled();}else{Toast.makeText(this,"لم يُمنح إذن قراءة حالة الهاتف؛ سيتم الإرسال بالشريحة الافتراضية.",Toast.LENGTH_SHORT).show();callback.onSelected(-1);}
    }
    void conversationMenu(View anchor){PopupMenu p=new PopupMenu(this,anchor);p.setForceShowIcon(true);p.getMenu().add("بحث في المحادثة").setIcon(R.drawable.ic_search);p.getMenu().add("تحديد الكل");boolean locked=ConversationLockStore.isLocked(this,address);p.getMenu().add(locked?"إلغاء قفل المحادثة":"قفل المحادثة").setIcon(R.drawable.ic_lock);p.getMenu().add("حذف المحادثة").setIcon(R.drawable.ic_delete);p.setOnMenuItemClickListener(i->{String x=i.getTitle().toString();if(x.startsWith("بحث")){search.setVisibility(search.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);if(search.getVisibility()==View.VISIBLE)search.requestFocus();else loadMessages(false);}else if(x.equals("تحديد الكل")){selectAllMessages(true,null);}else if(x.equals("قفل المحادثة")){if(!ConversationLockStore.setLocked(this,address,true)){Toast.makeText(this,"يجب إعداد قفل شاشة آمن للهاتف أولاً.",Toast.LENGTH_LONG).show();}else{Toast.makeText(this,"تم قفل المحادثة",Toast.LENGTH_SHORT).show();Intent home=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);startActivity(home);finish();}}else if(x.equals("إلغاء قفل المحادثة")){ConversationLockStore.setLocked(this,address,false);Toast.makeText(this,"تم إلغاء قفل المحادثة",Toast.LENGTH_SHORT).show();}else{new AlertDialog.Builder(this).setTitle("حذف المحادثة؟").setMessage("حذف جميع رسائل هذه المحادثة؟").setPositiveButton("حذف",(d,w)->{MESSAGE_EXECUTOR.execute(()->db.deleteThread(address));loadMessages(false);}).setNegativeButton("إلغاء",null).show();}return true;});p.show();}

}
