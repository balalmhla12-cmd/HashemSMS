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
        if(text==null)return null;String s=text.trim();int first=s.indexOf(':');if(first<1)return null;
        String type=s.substring(0,first);if(!REQUEST.equals(type)&&!RESULT.equals(type))return null;
        String[] p=s.substring(first+1).split(":",4);if(p.length!=4||!p[0].matches("[A-Z0-9]{6,12}")||!p[1].matches("[A-Z0-9]{8,16}"))return null;
        if(RESULT.equals(type)&&!("A".equals(p[3])||"R".equals(p[3])))return null;
        if(REQUEST.equals(type)){
            try{byte[] raw=Base64.decode(p[3],Base64.URL_SAFE|Base64.NO_WRAP);String body=new String(raw,StandardCharsets.UTF_8);if(body.trim().isEmpty()||body.length()>1200)return null;return new Packet(type,p[0],p[1],body);}catch(IllegalArgumentException e){return null;}
        }
        return new Packet(type,p[0],p[1],p[3]);
    }
}
