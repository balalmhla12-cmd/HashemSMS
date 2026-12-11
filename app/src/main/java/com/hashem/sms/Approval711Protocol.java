package com.hashem.sms;

import android.util.Base64;
import java.nio.charset.StandardCharsets;

/** Wire format for *711 approval. The original message is carried as URL-safe Base64. */
final class Approval711Protocol {
    static final String REQUEST="HSMS711Q", RESULT="HSMS711R";
    static final class Packet { final String type,id,token,payload; Packet(String t,String i,String k,String p){type=t;id=i;token=k;payload=p;} }
    private Approval711Protocol(){}
    static String request(String id,String token,String body){
        String encoded=Base64.encodeToString(body.getBytes(StandardCharsets.UTF_8),Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);
        return REQUEST+":"+id+":"+token+":"+encoded;
    }
    static String result(String id,String token,boolean approved){return RESULT+":"+id+":"+token+":"+(approved?"A":"R");}
    static Packet parse(String text){
        if(text==null)return null;
        String[] p=text.trim().split(":",4);
        // The complete wire packet has exactly four fields: type, request id, token, payload.
        if(p.length!=4||(!REQUEST.equals(p[0])&&!RESULT.equals(p[0])))return null;
        if(!p[1].matches("[A-Z0-9]{6,12}")||!p[2].matches("[A-Z0-9]{8,16}"))return null;
        if(RESULT.equals(p[0])){
            if(!("A".equals(p[3])||"R".equals(p[3])))return null;
            return new Packet(p[0],p[1],p[2],p[3]);
        }
        try{
            byte[] raw=Base64.decode(p[3],Base64.URL_SAFE|Base64.NO_WRAP);
            String body=new String(raw,StandardCharsets.UTF_8);
            if(body.trim().isEmpty()||body.length()>1200)return null;
            return new Packet(p[0],p[1],p[2],body);
        }catch(IllegalArgumentException e){return null;}
    }
}
