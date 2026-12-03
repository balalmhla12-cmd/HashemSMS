package com.hashem.sms;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;

/** Durable, isolated storage for *711 message approval requests. */
final class Approval711Store {
    static final String IN="in", OUT="out", PENDING="pending", APPROVED="approved", REJECTED="rejected", SENT="sent", FAILED="failed";
    static final class Entry {
        String role,id,token,peer,body,state;
        long created;
    }
    private final SharedPreferences prefs;
    Approval711Store(Context c){prefs=c.getApplicationContext().getSharedPreferences("hashem_711",Context.MODE_PRIVATE);}
    synchronized ArrayList<Entry> all(){
        ArrayList<Entry> out=new ArrayList<>();
        try{
            JSONArray a=new JSONArray(prefs.getString("items","[]"));
            for(int i=0;i<a.length();i++){
                JSONObject o=a.getJSONObject(i); Entry e=new Entry();
                e.role=o.optString("role");e.id=o.optString("id");e.token=o.optString("token");
                e.peer=o.optString("peer");e.body=o.optString("body");e.state=o.optString("state");e.created=o.optLong("created");
                out.add(e);
            }
        }catch(JSONException ignored){}
        return out;
    }
    synchronized Entry find(String role,String id,String peer){
        for(Entry e:all())if(role.equals(e.role)&&id.equals(e.id)&&(peer==null||SponsorGrant.samePhone(peer,e.peer)))return e;
        return null;
    }
    synchronized void put(Entry entry){
        ArrayList<Entry> a=all();boolean replaced=false;
        for(int i=0;i<a.size();i++)if(a.get(i).role.equals(entry.role)&&a.get(i).id.equals(entry.id)){a.set(i,entry);replaced=true;break;}
        if(!replaced)a.add(entry);
        while(a.size()>100)a.remove(0);
        JSONArray out=new JSONArray();
        try{for(Entry e:a){JSONObject o=new JSONObject();o.put("role",e.role).put("id",e.id).put("token",e.token).put("peer",e.peer).put("body",e.body).put("state",e.state).put("created",e.created);out.put(o);}}catch(JSONException ignored){}
        prefs.edit().putString("items",out.toString()).apply();
    }
}
