package org.splatworks.rsssplat;

import org.json.*;
import java.nio.charset.StandardCharsets;
import java.net.URL;
import java.io.IOException;
import java.util.*;

/** rsssplat-sync/v1: causal clocks and a convergent logical last-writer register. */
final class SyncState {
 static final String FORMAT="rsssplat-sync/v1";
 static final int LIMIT=16*1024*1024,MAX_RECORDS=100000;
 static final long MAX_COUNTER=9007199254740991L;
 static String key(String feed,String guid,String url)throws Exception{return AssetCache.key(feed+"\n"+(guid.trim().isEmpty()?"url:"+url:"guid:"+guid.trim()));}
 static String index(JSONObject record)throws Exception{return record.getString("kind")+"\n"+record.getString("key");}
 static String fingerprint(JSONObject value)throws Exception{return value.getString("feed")+'\0'+value.optString("guid","")+'\0'+value.optString("url","")+'\0'+value.optString("title","")+'\0'+value.optString("folder","")+'\0'+(value.has("value")?""+value.getBoolean("value"):"")+'\0'+value.optInt("position",0)+'\0'+value.optLong("published",0);}
 static void validate(JSONObject record)throws Exception{
  String kind=record.getString("kind"),id=record.getString("key"),actor=record.getString("actor");long stamp=record.getLong("stamp");JSONObject value=record.getJSONObject("value"),clock=record.getJSONObject("clock");
  if(!(record.get("kind") instanceof String)||!(record.get("key") instanceof String)||!(record.get("actor") instanceof String)||!(record.get("stamp") instanceof Number)||record.get("stamp") instanceof Double||record.get("stamp") instanceof Float||((Number)record.get("stamp")).doubleValue()!=stamp)throw new IOException("Invalid record types");
  if(!actor.matches("[A-Za-z0-9-]{1,64}")||stamp<0||stamp>MAX_COUNTER||clock.length()<1||clock.length()>32||clock.optLong(actor,0)<1)throw new IOException("Invalid sync clock");
  Iterator<String> actors=clock.keys();while(actors.hasNext()){String a=actors.next();Object raw=clock.get(a);long n=clock.getLong(a);if(!a.matches("[A-Za-z0-9-]{1,64}")||!(raw instanceof Number)||raw instanceof Double||raw instanceof Float||((Number)raw).doubleValue()!=n||n<1||n>MAX_COUNTER)throw new IOException("Invalid sync counter");}
  String feed=value.getString("feed");URL address=new URL(feed);if(!(address.getProtocol().equals("https")||address.getProtocol().equals("http"))||address.getHost().isEmpty()||address.getUserInfo()!=null||feed.length()>4096)throw new IOException("Invalid sync subscription");
  if(id.length()>8192||id.indexOf('\0')>=0)throw new IOException("Invalid sync identity");for(String field:new String[]{"feed","guid","url","title","folder"}){String text=value.optString(field,"");if(!(value.opt(field)==null||value.opt(field) instanceof String)||text.length()>8192||text.indexOf('\0')>=0)throw new IOException("Invalid sync text");}
  if(value.has("url")&&!value.optString("url","").isEmpty()&&ArticleContent.shareURL(value.getString("url")).isEmpty())throw new IOException("Invalid article URL");
  if(value.has("position")&&(!(value.get("position") instanceof Number)||value.get("position") instanceof Double||value.get("position") instanceof Float||((Number)value.get("position")).doubleValue()!=value.getInt("position")))throw new IOException("Invalid position type");
  if(value.has("published")&&(!(value.get("published") instanceof Number)||value.get("published") instanceof Double||value.get("published") instanceof Float||((Number)value.get("published")).doubleValue()!=value.getLong("published")||value.getLong("published")<0||value.getLong("published")>MAX_COUNTER))throw new IOException("Invalid publication time");
  int position=value.optInt("position",0);if(position<0||position>10000||value.optString("url","").length()>4096)throw new IOException("Invalid reading position");
  if(kind.equals("feed")){if(!id.equals(feed))throw new IOException("Invalid feed identity");}
  else if(kind.equals("session")){if(!id.equals("last"))throw new IOException("Invalid session identity");}
  else if(Arrays.asList("read","star","position","entry").contains(kind)){if(!id.equals(key(feed,value.optString("guid",""),value.optString("url",""))))throw new IOException("Invalid article identity");if(!kind.equals("position")&&!kind.equals("entry")&&!(value.get("value") instanceof Boolean))throw new IOException("Invalid reading state");}
  else throw new IOException("Unsupported sync record");
 }
 static TreeMap<String,JSONObject> decode(byte[] bytes)throws Exception{
  if(bytes.length==0||bytes.length>LIMIT)throw new IOException("Sync file is empty or exceeds 16 MiB");String raw=new String(bytes,StandardCharsets.UTF_8);int depth=0;boolean quote=false,escape=false;
  for(int n=0;n<raw.length();n++){char c=raw.charAt(n);if(quote){if(escape)escape=false;else if(c=='\\')escape=true;else if(c=='"')quote=false;continue;}if(c=='"')quote=true;else if(c=='{'||c=='['){if(++depth>12)throw new IOException("Sync JSON is too deeply nested");}else if(c=='}'||c==']')depth--;}
  JSONTokener parser=new JSONTokener(raw);Object parsed=parser.nextValue();if(!(parsed instanceof JSONObject)||parser.nextClean()!=0)throw new IOException("Invalid sync JSON");JSONObject doc=(JSONObject)parsed;if(!doc.getString("format").equals(FORMAT))throw new IOException("Unsupported sync format");JSONArray records=doc.getJSONArray("records");if(records.length()>MAX_RECORDS)throw new IOException("Too many sync records");TreeMap<String,JSONObject> result=new TreeMap<>();for(int n=0;n<records.length();n++){JSONObject record=records.getJSONObject(n);validate(record);String id=index(record);result.put(id,result.containsKey(id)?merge(result.get(id),record):record);}return result;
 }
 static byte[] encode(Map<String,JSONObject> records)throws Exception{if(records.size()>MAX_RECORDS)throw new IOException("Too many sync records");JSONArray array=new JSONArray();for(JSONObject record:new TreeMap<>(records).values()){validate(record);array.put(record);}byte[] bytes=new JSONObject().put("format",FORMAT).put("records",array).toString().getBytes(StandardCharsets.UTF_8);if(bytes.length>LIMIT)throw new IOException("Sync file exceeds 16 MiB");return bytes;}
 private static int rank(JSONObject a,JSONObject b)throws Exception{int n=Long.compare(a.getLong("stamp"),b.getLong("stamp"));if(n!=0)return n;n=a.getString("actor").compareTo(b.getString("actor"));if(n!=0)return n;byte[] x=fingerprint(a.getJSONObject("value")).getBytes(StandardCharsets.UTF_8),y=fingerprint(b.getJSONObject("value")).getBytes(StandardCharsets.UTF_8);for(int i=0;i<Math.min(x.length,y.length);i++){n=Integer.compare(x[i]&255,y[i]&255);if(n!=0)return n;}return Integer.compare(x.length,y.length);}
 static JSONObject merge(JSONObject a,JSONObject b)throws Exception{
  validate(a);validate(b);if(!index(a).equals(index(b)))throw new IOException("Different sync identities");JSONObject ac=a.getJSONObject("clock"),bc=b.getJSONObject("clock"),clock=new JSONObject();boolean more=false,less=false;Iterator<String> keys=ac.keys();while(keys.hasNext()){String key=keys.next();long av=ac.getLong(key),bv=bc.optLong(key,0);if(av>bv)more=true;if(av<bv)less=true;clock.put(key,av);}keys=bc.keys();while(keys.hasNext()){String key=keys.next();long value=bc.getLong(key);if(value>ac.optLong(key,0))less=true;clock.put(key,Math.max(value,clock.optLong(key,0)));}if(clock.length()>32)throw new IOException("Too many device clocks");
  JSONObject chosen=rank(b,a)>0?b:a;
  return new JSONObject(chosen.toString()).put("clock",clock);
 }
}
