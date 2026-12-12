package org.splatworks.rsssplat;

import org.json.*;
import java.nio.charset.StandardCharsets;
import java.net.URL;
import java.io.IOException;
import java.util.*;

/** rsssplat-sync/v2: causal unread-wins register; other fields retain logical last-writer merging. */
final class SyncState {
 static final String FORMAT="rsssplat-sync/v2",LEGACY_FORMAT="rsssplat-sync/v1";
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
  if(record.has("read_versions")&&!record.isNull("read_versions")){
   if(!kind.equals("read"))throw new IOException("Read versions on another field");
   JSONArray versions=record.getJSONArray("read_versions");if(versions.length()<1||versions.length()>32)throw new IOException("Invalid read version count");
   HashSet<String> seen=new HashSet<>();boolean read=true;
   for(int n=0;n<versions.length();n++){
    JSONObject v=versions.getJSONObject(n);String device=v.getString("actor");Object raw=v.get("counter");long counter=v.getLong("counter");
    if(!(v.get("actor") instanceof String)||!device.matches("[A-Za-z0-9-]{1,64}")||!(raw instanceof Number)||raw instanceof Double||raw instanceof Float||((Number)raw).doubleValue()!=counter||counter<1||counter!=clock.optLong(device,0)||!(v.get("value") instanceof Boolean)||!seen.add(device))throw new IOException("Invalid causal read version");
    read=read&&v.getBoolean("value");
   }
   if(read!=value.getBoolean("value"))throw new IOException("Read value differs from causal versions");
  }
 }
 static TreeMap<String,JSONObject> decode(byte[] bytes)throws Exception{
  if(bytes.length==0||bytes.length>LIMIT)throw new IOException("Sync file is empty or exceeds 16 MiB");String raw=new String(bytes,StandardCharsets.UTF_8);int depth=0;boolean quote=false,escape=false;
  for(int n=0;n<raw.length();n++){char c=raw.charAt(n);if(quote){if(escape)escape=false;else if(c=='\\')escape=true;else if(c=='"')quote=false;continue;}if(c=='"')quote=true;else if(c=='{'||c=='['){if(++depth>12)throw new IOException("Sync JSON is too deeply nested");}else if(c=='}'||c==']')depth--;}
  JSONTokener parser=new JSONTokener(raw);Object parsed=parser.nextValue();if(!(parsed instanceof JSONObject)||parser.nextClean()!=0)throw new IOException("Invalid sync JSON");JSONObject doc=(JSONObject)parsed;String format=doc.getString("format");if(!format.equals(FORMAT)&&!format.equals(LEGACY_FORMAT))throw new IOException("Unsupported sync format; update every device");JSONArray records=doc.getJSONArray("records");if(records.length()>MAX_RECORDS)throw new IOException("Too many sync records");TreeMap<String,JSONObject> result=new TreeMap<>();for(int n=0;n<records.length();n++){JSONObject record=records.getJSONObject(n);if(record.optString("kind").equals("read")&&((format.equals(FORMAT)&&(record.isNull("read_versions")||!record.has("read_versions")))||(format.equals(LEGACY_FORMAT)&&record.has("read_versions")&&!record.isNull("read_versions"))))throw new IOException("Read metadata does not match sync format; update every device");record=normalize(record);String id=index(record);result.put(id,result.containsKey(id)?merge(result.get(id),record):record);}return result;
 }
 static byte[] encode(Map<String,JSONObject> records)throws Exception{if(records.size()>MAX_RECORDS)throw new IOException("Too many sync records");JSONArray array=new JSONArray();for(JSONObject record:new TreeMap<>(records).values())array.put(normalize(record));byte[] bytes=new JSONObject().put("format",FORMAT).put("records",array).toString().getBytes(StandardCharsets.UTF_8);if(bytes.length>LIMIT)throw new IOException("Sync file exceeds 16 MiB");return bytes;}
 private static int rank(JSONObject a,JSONObject b)throws Exception{int n=Long.compare(a.getLong("stamp"),b.getLong("stamp"));if(n!=0)return n;n=a.getString("actor").compareTo(b.getString("actor"));if(n!=0)return n;JSONObject av=new JSONObject(a.getJSONObject("value").toString()),bv=new JSONObject(b.getJSONObject("value").toString());if(a.getString("kind").equals("read")){av.remove("value");bv.remove("value");}byte[] x=fingerprint(av).getBytes(StandardCharsets.UTF_8),y=fingerprint(bv).getBytes(StandardCharsets.UTF_8);for(int i=0;i<Math.min(x.length,y.length);i++){n=Integer.compare(x[i]&255,y[i]&255);if(n!=0)return n;}return Integer.compare(x.length,y.length);}
 static JSONObject freshReadVersion(JSONObject record)throws Exception{
  String actor=record.getString("actor");return new JSONObject(record.toString()).put("read_versions",new JSONArray().put(new JSONObject().put("actor",actor).put("counter",record.getJSONObject("clock").getLong(actor)).put("value",record.getJSONObject("value").getBoolean("value"))));
 }
 static JSONObject normalize(JSONObject record)throws Exception{
  validate(record);
  if(record.getString("kind").equals("read")&&(!record.has("read_versions")||record.isNull("read_versions")))return freshReadVersion(record);
  JSONObject copy=new JSONObject(record.toString());
  if(record.getString("kind").equals("read")){TreeMap<String,JSONObject> sorted=new TreeMap<>();JSONArray versions=record.getJSONArray("read_versions");for(int n=0;n<versions.length();n++){JSONObject v=versions.getJSONObject(n);sorted.put(v.getString("actor"),v);}copy.put("read_versions",new JSONArray(sorted.values()));}
  return copy;
 }
 static boolean equivalent(JSONObject a,JSONObject b)throws Exception{
  a=normalize(a);b=normalize(b);
  if(!index(a).equals(index(b))||a.getLong("stamp")!=b.getLong("stamp")||!a.getString("actor").equals(b.getString("actor"))||!fingerprint(a.getJSONObject("value")).equals(fingerprint(b.getJSONObject("value"))))return false;
  JSONObject ac=a.getJSONObject("clock"),bc=b.getJSONObject("clock");if(ac.length()!=bc.length())return false;Iterator<String> keys=ac.keys();while(keys.hasNext()){String k=keys.next();if(ac.getLong(k)!=bc.optLong(k,0))return false;}
  if(a.getString("kind").equals("read")){JSONArray av=a.getJSONArray("read_versions"),bv=b.getJSONArray("read_versions");if(av.length()!=bv.length())return false;for(int n=0;n<av.length();n++){JSONObject x=av.getJSONObject(n),y=bv.getJSONObject(n);if(!x.getString("actor").equals(y.getString("actor"))||x.getLong("counter")!=y.getLong("counter")||x.getBoolean("value")!=y.getBoolean("value"))return false;}}
  return true;
 }
 private static void retain(JSONObject local,JSONObject remote,TreeMap<String,JSONObject> active)throws Exception{
  JSONArray versions=local.getJSONArray("read_versions"),other=remote.getJSONArray("read_versions");
  for(int n=0;n<versions.length();n++){
   JSONObject v=versions.getJSONObject(n);boolean present=false;
   for(int k=0;k<other.length();k++){JSONObject w=other.getJSONObject(k);if(v.getString("actor").equals(w.getString("actor"))&&v.getLong("counter")==w.getLong("counter")){if(v.getBoolean("value")!=w.getBoolean("value"))throw new IOException("Conflicting values for one read edit");present=true;}}
   if(present||v.getLong("counter")>remote.getJSONObject("clock").optLong(v.getString("actor"),0))active.put(v.getString("actor"),v);
  }
 }
 static JSONObject merge(JSONObject a,JSONObject b)throws Exception{
  a=normalize(a);b=normalize(b);if(!index(a).equals(index(b)))throw new IOException("Different sync identities");
  JSONObject ac=a.getJSONObject("clock"),bc=b.getJSONObject("clock"),clock=new JSONObject();
  Iterator<String> keys=ac.keys();while(keys.hasNext()){String key=keys.next();clock.put(key,ac.getLong(key));}
  keys=bc.keys();while(keys.hasNext()){String key=keys.next();clock.put(key,Math.max(bc.getLong(key),clock.optLong(key,0)));}
  if(clock.length()>32)throw new IOException("Too many device clocks");
  JSONObject chosen=new JSONObject((rank(b,a)>0?b:a).toString()).put("clock",clock);
  if(a.getString("kind").equals("read")){
   TreeMap<String,JSONObject> active=new TreeMap<>();retain(a,b,active);retain(b,a,active);if(active.isEmpty())throw new IOException("Inconsistent causal read history");
   boolean read=true;JSONArray versions=new JSONArray();for(JSONObject v:active.values()){versions.put(v);read=read&&v.getBoolean("value");}
   chosen.put("read_versions",versions);chosen.getJSONObject("value").put("value",read);
  }
  validate(chosen);return chosen;
 }
}
