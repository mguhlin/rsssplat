package org.splatworks.rsssplat;
import android.os.*;import android.net.*;import org.json.*;import java.util.*;import java.io.*;

/** Cross-runtime algebra, deliberate unread intent, native storage and v1 recovery. */
public class SyncCausalChecks extends SubscriptionChecks {
 public void onStart(){Bundle result=new Bundle();try{
  getUiAutomation();startReader();
  JSONObject fixtures;try(InputStream in=getContext().getAssets().open("go-sync-cases.json")){fixtures=new JSONObject(new String(MainActivity.read(in,2*1024*1024),"UTF-8"));}
  JSONArray cases=fixtures.getJSONArray("cases");TreeMap<String,JSONObject> golden=null;
  for(int n=0;n<cases.length();n++){
   JSONObject fixture=cases.getJSONObject(n);JSONArray inputs=fixture.getJSONArray("inputs");TreeMap<String,JSONObject> actual=new TreeMap<>();
   for(int k=0;k<inputs.length();k++){TreeMap<String,JSONObject> incoming=SyncState.decode(inputs.getJSONObject(k).toString().getBytes("UTF-8"));for(Map.Entry<String,JSONObject> item:incoming.entrySet()){JSONObject prior=actual.get(item.getKey());actual.put(item.getKey(),prior==null?item.getValue():SyncState.merge(prior,item.getValue()));}}
   TreeMap<String,JSONObject> expected=SyncState.decode(fixture.getJSONObject("expected").toString().getBytes("UTF-8"));boolean same=actual.size()==expected.size();for(String key:expected.keySet())same=same&&actual.containsKey(key)&&SyncState.equivalent(actual.get(key),expected.get(key));check(same,fixture.getString("name")+": Android matches Go causal merge");
   TreeMap<String,JSONObject> round=SyncState.decode(SyncState.encode(actual));check(SyncState.equivalent(round.firstEntry().getValue(),actual.firstEntry().getValue()),"v2 encode/decode preserves active versions");if(n==0)golden=actual;
  }
  JSONObject legacy=new JSONObject("{\"format\":\"rsssplat-sync/v1\",\"records\":[]}");check(SyncState.decode(legacy.toString().getBytes("UTF-8")).isEmpty(),"legacy document imports as v2 baseline");
  JSONObject broken=new JSONObject(cases.getJSONObject(0).getJSONArray("inputs").getJSONObject(0).toString());broken.getJSONArray("records").getJSONObject(0).remove("read_versions");boolean refused=false;try{SyncState.decode(broken.toString().getBytes("UTF-8"));}catch(Exception expected){refused=true;}check(refused,"v2 refuses missing causal read metadata");
  db.execSQL("INSERT OR REPLACE INTO feeds(id,url,title) VALUES(99100,'https://example.org/causal-native','Causal native')");db.execSQL("INSERT OR REPLACE INTO articles(id,feed_id,guid,title,body,url,published,read,star) VALUES(99100,99100,'intent','Keep this','Saved body','https://example.org/intent',1000000000,0,1)");
  SyncController sync=(SyncController)field(activity,"sync");
  ui(()->call(activity,"setRead",new Class<?>[]{long.class,boolean.class},99100L,false));
  String key=SyncState.key("https://example.org/causal-native","intent","https://example.org/intent");JSONObject unread=(JSONObject)call(sync,"existing",new Class<?>[]{String.class,String.class},"read",key);
  check(unread!=null&&!unread.getJSONObject("value").getBoolean("value")&&unread.getJSONArray("read_versions").length()==1,"explicit unread creates intent even for an already-unread story");
  JSONObject offline=new JSONObject(unread.toString()).put("actor","offline-laptop").put("clock",new JSONObject().put("offline-laptop",1)).put("stamp",9000000000000000L);offline.getJSONObject("value").put("value",true);offline=SyncState.freshReadVersion(offline);
  JSONObject combined=SyncState.merge(unread,offline);check(!combined.getJSONObject("value").getBoolean("value"),"clock-ahead offline read cannot erase unread reminder");
  TreeMap<String,JSONObject> combinedMap=new TreeMap<>();combinedMap.put(SyncState.index(combined),combined);call(sync,"put",new Class<?>[]{JSONObject.class},combined);call(sync,"applyRecords",new Class<?>[]{Map.class},combinedMap);
  check(scalar("SELECT read FROM articles WHERE id=99100")==0,"merged unread applies to native article database");
  ui(()->{set("selectedFeed",99100L);set("selectedFolder",null);activity.openArticle(99100L);});
  JSONObject later=(JSONObject)call(sync,"existing",new Class<?>[]{String.class,String.class},"read",key);
  check(later.getJSONObject("value").getBoolean("value")&&later.getJSONArray("read_versions").length()==1,"reading after receiving unread replaces the conflict");check(SyncState.merge(later,unread).getJSONObject("value").getBoolean("value"),"stale unread replay cannot undo the subsequent read");
  ui(()->activity.openArticle(99100L));JSONObject reopened=(JSONObject)call(sync,"existing",new Class<?>[]{String.class,String.class},"read",key);check(SyncState.equivalent(later,reopened),"reopening already-read story does not create a read edit");check(scalar("SELECT count(*) FROM articles WHERE id=99100 AND star=1 AND body='Saved body'")==1,"causal sync preserves saved body and star");
  // Read-only filters stop matching after UPDATE: include changed IDs from undo.
  ui(()->{set("selectedFeed",99100L);set("selectedFolder",null);set("readFilter","read");Object target=call(activity,"scope",new Class<?>[]{});call(activity,"markRange",new Class<?>[]{target.getClass(),boolean.class},target,false);});
  JSONObject bulkUnread=(JSONObject)call(sync,"existing",new Class<?>[]{String.class,String.class},"read",key);
  check(scalar("SELECT read FROM articles WHERE id=99100")==0&&!bulkUnread.getJSONObject("value").getBoolean("value"),"bulk unread from Read-only view journals changed article after filter stops matching");
  check(!SyncState.merge(bulkUnread,later).getJSONObject("value").getBoolean("value"),"filtered bulk unread supersedes the observed read in sync");
  File file=new File(getTargetContext().getCacheDir(),"legacy-causal.json");byte[] before=legacy.toString().getBytes("UTF-8");try(FileOutputStream out=new FileOutputStream(file)){out.write(before);}
  long epoch=((java.util.concurrent.atomic.AtomicLong)field(sync,"epoch")).get();call(sync,"mergeFile",new Class<?>[]{Uri.class,boolean.class,long.class},Uri.fromFile(file),false,epoch);
  try(InputStream in=new FileInputStream(file)){check(new JSONObject(new String(MainActivity.read(in,SyncState.LIMIT),"UTF-8")).getString("format").equals(SyncState.FORMAT),"native provider file upgrades to v2");}
  File directory=new File(getTargetContext().getFilesDir(),"sync-backups");boolean backup=false;File[] files=directory.listFiles();if(files!=null)for(File f:files)try(InputStream in=new FileInputStream(f)){if(Arrays.equals(before,MainActivity.read(in,SyncState.LIMIT)))backup=true;}
  check(backup,"v1 provider bytes preserved in private recovery backup");
  result.putString("fixture",android.util.Base64.encodeToString(SyncState.encode(golden),android.util.Base64.NO_WRAP));
  ui(()->activity.finish());result.putString("result","PASS: "+cases.length()+" Go interoperability cases; "+this.cases+" causal sync checks");finish(0,result);
 }catch(Throwable error){result.putString("result","FAIL after "+cases+": "+error);finish(1,result);}}
}
