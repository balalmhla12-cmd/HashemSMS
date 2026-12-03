package com.hashem.sms;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.telephony.SmsManager;
import android.util.Log;
import java.util.ArrayList;

/** Implements the *711 approve-before-send flow. The sender's handset sends the final SMS. */
final class Approval711Service {
    private static final String TAG="HashemSMS711";
    private Approval711Service(){}
    static boolean handleIncoming(Context c,String from,String text){
        Approval711Protocol.Packet p=Approval711Protocol.parse(text);
        if(p==null||from==null||from.trim().isEmpty())return false;
        try{
            Approval711Store store=new Approval711Store(c);
            if(Approval711Protocol.REQUEST.equals(p.type)){
                if(store.find(Approval711Store.IN,p.id,from)==null){
                    Approval711Store.Entry e=new Approval711Store.Entry();e.role=Approval711Store.IN;e.id=p.id;e.token=p.token;e.peer=from;e.body=p.payload;e.state=Approval711Store.PENDING;e.created=System.currentTimeMillis();store.put(e);
                    notifyApproval(c,e);
                }
            }else{
                Approval711Store.Entry e=store.find(Approval711Store.OUT,p.id,from);
                if(e!=null&&Approval711Store.PENDING.equals(e.state)&&e.token.equals(p.token)){
                    if("A".equals(p.payload)){
                        e.state=Approval711Store.APPROVED;store.put(e);
                        int sub=c.getSharedPreferences("hashem_ui",Context.MODE_PRIVATE).getInt(SimPreferenceKey.forAddress(e.peer),-1);
                        boolean started=SmsSending.sendSmsInBackground(c,new Db(c),e.peer,e.body,"APPROVAL_711",17000,18000,sub,true);
                        e.state=started?Approval711Store.SENT:Approval711Store.FAILED;store.put(e);
                        notifySender(c,e,started? "تمت الموافقة وبدأ هاتفك إرسال الرسالة":"وافق المستلم لكن تعذّر بدء الإرسال");
                    }else{e.state=Approval711Store.REJECTED;store.put(e);notifySender(c,e,"رفض المستلم الرسالة؛ لم يتم إرسالها");}
                    c.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED).setPackage(c.getPackageName()));
                }
            }
        }catch(Exception ex){Log.e(TAG,"*711 protocol failed",ex);}
        return true;
    }
    static boolean request(Context c,String peer,String body){
        if(!SponsorGrant.validRecipient(peer)||body==null||body.trim().isEmpty()||body.length()>900)return false;
        Approval711Store store=new Approval711Store(c);Approval711Store.Entry e=new Approval711Store.Entry();
        e.role=Approval711Store.OUT;e.id=SponsorProtocol.newToken(8);e.token=SponsorProtocol.newToken(12);e.peer=peer.trim();e.body=body.trim();e.state=Approval711Store.PENDING;e.created=System.currentTimeMillis();store.put(e);
        if(!send(c,e.peer,Approval711Protocol.request(e.id,e.token,e.body))){e.state=Approval711Store.FAILED;store.put(e);return false;}
        return true;
    }
    static boolean decide(Context c,String id,boolean approved){
        SponsorStore unused=null;
        Approval711Store store=new Approval711Store(c);Approval711Store.Entry e=store.find(Approval711Store.IN,id,null);
        if(e==null||!Approval711Store.PENDING.equals(e.state)||System.currentTimeMillis()-e.created>86400000L)return false;
        e.state=approved?Approval711Store.APPROVED:Approval711Store.REJECTED;store.put(e);
        if(!send(c,e.peer,Approval711Protocol.result(e.id,e.token,approved))){e.state=Approval711Store.PENDING;store.put(e);return false;}
        c.sendBroadcast(new Intent(SmsReceiver.ACTION_SMS_UPDATED).setPackage(c.getPackageName()));return true;
    }
    private static boolean send(Context c,String to,String body){
        try{SmsManager sm=SmsManager.getDefault();ArrayList<String> parts=sm.divideMessage(body);sm.sendMultipartTextMessage(to,null,parts,null,null);return true;}
        catch(Exception e){Log.e(TAG,"Unable to send *711 control SMS",e);return false;}
    }
    private static void notifySender(Context c,Approval711Store.Entry e,String message){
        try{
            NotificationHelper.createChannel(c);
            Intent open=new Intent(c,ConversationActivity.class).putExtra(NotificationHelper.EXTRA_ADDRESS,e.peer);
            int id=9200+Math.floorMod(e.id.hashCode(),100000);
            PendingIntent pi=PendingIntent.getActivity(c,id,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b=new Notification.Builder(c,NotificationHelper.CHANNEL_ID);
            b.setSmallIcon(R.drawable.ic_stat_sms).setContentTitle("نتيجة طلب *711").setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message+"\\n"+e.body)).setContentIntent(pi).setAutoCancel(true);
            android.app.NotificationManager nm=c.getSystemService(android.app.NotificationManager.class);
            if(nm!=null)nm.notify(id,b.build());
        }catch(Exception ex){Log.e(TAG,"Unable to notify sender about *711 result",ex);}
    }
    private static void notifyApproval(Context c,Approval711Store.Entry e){
        try{
            NotificationHelper.createChannel(c);
            Intent open=new Intent(c,Approval711Activity.class).putExtra("request_id",e.id);
            PendingIntent pi=PendingIntent.getActivity(c,8100+Math.abs(e.id.hashCode()%100000),open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b=new Notification.Builder(c,NotificationHelper.CHANNEL_ID);
            b.setSmallIcon(R.drawable.ic_stat_sms).setContentTitle("طلب موافقة على رسالة")
                    .setContentText(e.peer+" يريد إرسال رسالة إليك").setContentIntent(pi).setAutoCancel(true);
            android.app.NotificationManager nm=c.getSystemService(android.app.NotificationManager.class);
            if(nm!=null)nm.notify(8100+Math.abs(e.id.hashCode()%100000),b.build());
        }catch(Exception ex){Log.e(TAG,"Unable to show *711 notification",ex);}
    }
}
