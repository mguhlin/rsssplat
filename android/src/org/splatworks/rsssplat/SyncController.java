package org.splatworks.rsssplat;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;

/** Optional SAF shared-file sync. Local records remain authoritative when a provider is unavailable. */
final class SyncController {
 static final String PLACEHOLDER="This entry is in your shared reading list. Refresh its feed to download the text.";
 private final MainActivity activity;private final SQLiteDatabase db;private final Handler handler=new Handler(Looper.getMainLooper());private final SharedPreferences prefs;
 private volatile boolean stopped,due;private volatile String status="Off";private static final class Pending { final long article;final float fraction;Pending(long article,float fraction){this.article=article;this.fraction=fraction;} }
 private final java.util.concurrent.atomic.AtomicReference<Pending> position=new java.util.concurrent.atomic.AtomicReference<>();
 private final java.util.concurrent.atomic.AtomicLong epoch=new java.util.concurrent.atomic.AtomicLong();
 private volatile Closeable providerStream;
 private final Runnable savePosition=()->persistPosition();
 private final Runnable syncTask=()->run(false);
 private final Runnable poll=new Runnable(){public void run(){if(stopped)return;if(enabled()&&activity.foreground()){due=true;schedule();}handler.postDelayed(this,120000);}};
 SyncController(MainActivity activity,SQLiteDatabase db){this.activity=activity;this.db=db;prefs=activity.getSharedPreferences("cloud-sync",0);db.execSQL("CREATE TABLE IF NOT EXISTS sync_records(kind TEXT NOT NULL,record_key TEXT NOT NULL,record TEXT NOT NULL,PRIMARY KEY(kind,record_key))");db.execSQL("CREATE TABLE IF NOT EXISTS sync_ignored(feed_url TEXT PRIMARY KEY)");db.execSQL("CREATE TABLE IF NOT EXISTS sync_meta(name TEXT PRIMARY KEY,value TEXT NOT NULL)");if(meta("device").isEmpty())setMeta("device",UUID.randomUUID().toString());bootstrap();handler.postDelayed(poll,120000);}
 private String meta(String key){try(Cursor c=db.rawQuery("SELECT value FROM sync_meta WHERE name=?",new String[]{key})){return c.moveToFirst()?c.getString(0):"";}}
 private void setMeta(String key,String value){db.execSQL("INSERT OR REPLACE INTO sync_meta(name,value) VALUES(?,?)",new Object[]{key,value});}
 boolean isEnabled(){return enabled();}
 private boolean enabled(){return prefs.getBoolean("enabled",false)&&!prefs.getString("uri","").isEmpty();}
 private JSONObject existing(String kind,String key)throws Exception{try(Cursor c=db.rawQuery("SELECT record FROM sync_records WHERE kind=? AND record_key=?",new String[]{kind,key})){return c.moveToFirst()?new JSONObject(c.getString(0)):null;}}
 private void put(JSONObject record)throws Exception{db.execSQL("INSERT OR REPLACE INTO sync_records(kind,record_key,record) VALUES(?,?,?)",new Object[]{record.getString("kind"),record.getString("key"),record.toString()});}
 private void record(String kind,String key,JSONObject value){record(kind,key,value,false);}
 private void record(String kind,String key,JSONObject value,boolean unreadIntent){
  boolean own=!db.inTransaction();if(own)db.beginTransaction();try{
   if(ignored(value.getString("feed"))){if(own)db.setTransactionSuccessful();return;}
   JSONObject old=existing(kind,key);if(old!=null){JSONObject prior=old.getJSONObject("value");boolean same=(kind.equals("read")||kind.equals("star"))?prior.getBoolean("value")==value.getBoolean("value"):SyncState.fingerprint(prior).equals(SyncState.fingerprint(value));if(same&&!unreadIntent){if(own)db.setTransactionSuccessful();return;}}
   if(!unreadIntent&&old==null&&(kind.equals("read")||kind.equals("star"))&&!value.getBoolean("value")){if(own)db.setTransactionSuccessful();return;}
   String actor=meta("device");JSONObject clock=old==null?new JSONObject():new JSONObject(old.getJSONObject("clock").toString());long sequence=Long.parseLong(meta("sequence").isEmpty()?"0":meta("sequence"));sequence=Math.max(sequence,clock.optLong(actor,0))+1;clock.put(actor,sequence);
   JSONObject next=new JSONObject().put("kind",kind).put("key",key).put("value",value).put("clock",clock).put("stamp",Math.max(System.currentTimeMillis(),old==null?0:old.getLong("stamp")+1)).put("actor",actor);if(kind.equals("read"))next=SyncState.freshReadVersion(next);SyncState.validate(next);put(next);setMeta("sequence",""+sequence);due=true;if(own)db.setTransactionSuccessful();
  }catch(Exception e){status="Sync metadata could not be saved; local reading data remains available.";}finally{if(own)db.endTransaction();}schedule();
 }
 // Unsubscribe is device-local. Keep remote records intact for other devices.
 private boolean ignored(String url){try(Cursor c=db.rawQuery("SELECT 1 FROM sync_ignored WHERE feed_url=?",new String[]{url})){return c.moveToFirst();}}
 private Set<String> ignoredFeeds(){Set<String> urls=new HashSet<>();try(Cursor c=db.rawQuery("SELECT feed_url FROM sync_ignored",null)){while(c.moveToNext())urls.add(c.getString(0));}return urls;}
 void allowFeed(String url){db.delete("sync_ignored","feed_url=?",new String[]{url});}
 void feedRemoved(String url)throws Exception{
  db.execSQL("INSERT OR IGNORE INTO sync_ignored(feed_url) VALUES(?)",new Object[]{url});
  Pending pending=position.get();if(pending!=null){JSONObject v=value(pending.article);if(v!=null&&url.equals(v.optString("feed")))position.compareAndSet(pending,null);}
  ArrayList<String[]> remove=new ArrayList<>();try(Cursor c=db.rawQuery("SELECT kind,record_key,record FROM sync_records",null)){while(c.moveToNext()){JSONObject r=new JSONObject(c.getString(2));if(url.equals(r.getJSONObject("value").optString("feed")))remove.add(new String[]{c.getString(0),c.getString(1)});}}
  for(String[] key:remove)db.delete("sync_records","kind=? AND record_key=?",key);
 }
 private JSONObject value(long id)throws Exception{try(Cursor c=db.rawQuery("SELECT f.url,a.guid,a.url,a.title,a.published FROM articles a JOIN feeds f ON f.id=a.feed_id WHERE a.id=?",new String[]{""+id})){if(!c.moveToFirst())return null;return new JSONObject().put("feed",c.getString(0)).put("guid",c.getString(1).trim()).put("url",c.getString(2)).put("title",c.getString(3)).put("published",c.getLong(4));}}
 void articleChanged(long id){articleChanged(id,false);}
 void articleChanged(long id,boolean unreadIntent){try{JSONObject value=value(id);if(value==null)return;String key=SyncState.key(value.getString("feed"),value.getString("guid"),value.getString("url"));try(Cursor c=db.rawQuery("SELECT read,star FROM articles WHERE id=?",new String[]{""+id})){if(c.moveToFirst()){record("read",key,new JSONObject(value.toString()).put("value",c.getInt(0)==1),unreadIntent&&c.getInt(0)==0);record("star",key,new JSONObject(value.toString()).put("value",c.getInt(1)==1));}}}catch(Exception e){status="Local changes are waiting to sync.";}}
 void unreadIDs(String sql,String[] args){try(Cursor c=db.rawQuery(sql,args)){while(c.moveToNext())articleChanged(c.getLong(0),true);}}
 void changedIDs(String sql){try(Cursor c=db.rawQuery(sql,null)){while(c.moveToNext())articleChanged(c.getLong(0));}}
 void subscriptionsChanged(){collectFeeds();due=true;schedule();}
 private void collectFeeds(){try(Cursor c=db.rawQuery("SELECT url,title,folder FROM feeds",null)){while(c.moveToNext())try{record("feed",c.getString(0),new JSONObject().put("feed",c.getString(0)).put("title",c.getString(1)).put("folder",c.getString(2)));}catch(Exception e){status="A subscription could not be included in sync.";}}}
 private void collectEntries(){try(Cursor c=db.rawQuery("SELECT id FROM articles",null)){while(c.moveToNext())try{JSONObject v=value(c.getLong(0));if(v!=null)record("entry",SyncState.key(v.getString("feed"),v.getString("guid"),v.getString("url")),v);}catch(Exception e){status="An entry could not be included in sync.";}}}
 private void bootstrap(){if(!meta("bootstrap").equals("1")){db.beginTransaction();try{collectFeeds();changedIDs("SELECT id FROM articles WHERE read=1 OR star=1");setMeta("bootstrap","1");db.setTransactionSuccessful();}finally{db.endTransaction();}}}
 void opened(long id,float fraction){if(stopped)return;Pending previous=position.get();if(previous!=null&&previous.article!=id)persistPosition();position.set(new Pending(id,Math.max(0,Math.min(1,fraction))));handler.removeCallbacks(savePosition);handler.postDelayed(savePosition,1000);}
 void flushPosition(){persistPosition();}
 private void persistPosition(){Pending pending=position.getAndSet(null);if(pending==null||stopped)return;try{JSONObject value=value(pending.article);if(value==null)return;value.put("position",Math.round(pending.fraction*10000));record("position",SyncState.key(value.getString("feed"),value.getString("guid"),value.getString("url")),value);record("session","last",value);}catch(Exception e){status="Reading position is saved locally until sync is available.";}}
 float positionFor(long id){try{JSONObject value=value(id);if(value==null)return 0;JSONObject record=existing("position",SyncState.key(value.getString("feed"),value.getString("guid"),value.getString("url")));return record==null?0:record.getJSONObject("value").optInt("position",0)/10000f;}catch(Exception e){return 0;}}
 void restorePosition(ScrollView scroll,LinearLayout content,long id){try{JSONObject value=value(id);if(value==null)return;JSONObject record=existing("position",SyncState.key(value.getString("feed"),value.getString("guid"),value.getString("url")));if(record==null)return;float fraction=record.getJSONObject("value").optInt("position",0)/10000f;scroll.setTag(Boolean.TRUE);handler.postDelayed(()->scroll.setTag(Boolean.FALSE),5500);final boolean[] touched={false};long until=android.os.SystemClock.uptimeMillis()+5000;scroll.setOnTouchListener((v,e)->{if(e.getActionMasked()==android.view.MotionEvent.ACTION_DOWN){touched[0]=true;scroll.setTag(Boolean.FALSE);}return false;});content.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener(){public void onGlobalLayout(){if(touched[0]||android.os.SystemClock.uptimeMillis()>until){content.getViewTreeObserver().removeOnGlobalLayoutListener(this);return;}scroll.post(()->{if(!touched[0])scroll.scrollTo(0,Math.round(fraction*Math.max(0,content.getHeight()-scroll.getHeight())));});}});}catch(Exception ignored){}}
 private TreeMap<String,JSONObject> snapshot()throws Exception{TreeMap<String,JSONObject> records=new TreeMap<>();try(Cursor c=db.rawQuery("SELECT record FROM sync_records",null)){while(c.moveToNext()){JSONObject record=new JSONObject(c.getString(0));SyncState.validate(record);records.put(SyncState.index(record),record);}}return records;}
 private byte[] read(Uri uri)throws Exception{try(InputStream in=activity.getContentResolver().openInputStream(uri)){providerStream=in;return MainActivity.read(in,SyncState.LIMIT);}finally{providerStream=null;}}
 private void write(Uri uri,byte[] data)throws Exception{OutputStream stream;try{stream=activity.getContentResolver().openOutputStream(uri,"rwt");}catch(FileNotFoundException e){stream=activity.getContentResolver().openOutputStream(uri,"wt");}try(OutputStream out=stream){providerStream=out;if(out==null)throw new IOException("Provider refused sync output");out.write(data);out.flush();}finally{providerStream=null;}}
 private void backupLegacy(byte[] data)throws Exception{
  File directory=new File(activity.getFilesDir(),"sync-backups");if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Sync upgrade backup failed; shared file was not changed");
  String digest=AssetCache.key(new String(data,java.nio.charset.StandardCharsets.UTF_8));File file=new File(directory,"sync-v1-"+digest+".json");
  if(!file.createNewFile()){try(InputStream input=new FileInputStream(file)){if(!Arrays.equals(data,MainActivity.read(input,SyncState.LIMIT)))throw new IOException("Existing sync upgrade backup differs");}return;}
  try(FileOutputStream output=new FileOutputStream(file)){output.write(data);output.getFD().sync();}catch(Exception error){file.delete();throw error;}
 }
 private void mergeFile(Uri uri,boolean initialize,long generation)throws Exception{
  collectFeeds();collectEntries();persistPosition();byte[] remote=read(uri);TreeMap<String,JSONObject> incoming=initialize&&remote.length==0?new TreeMap<>():SyncState.decode(remote);
  if(remote.length>0&&new JSONObject(new String(remote,java.nio.charset.StandardCharsets.UTF_8)).optString("format").equals(SyncState.LEGACY_FORMAT))backupLegacy(remote);
  if(stopped||epoch.get()!=generation)throw new IOException("Sync disconnected");
  TreeMap<String,JSONObject> merged;String sequence;
  db.beginTransaction();try{
   merged=snapshot();for(Map.Entry<String,JSONObject> item:incoming.entrySet()){JSONObject prior=merged.get(item.getKey());merged.put(item.getKey(),prior==null?item.getValue():SyncState.merge(prior,item.getValue()));}SyncState.encode(merged);
   Set<String> ignored=ignoredFeeds();for(JSONObject record:merged.values())if(!ignored.contains(record.getJSONObject("value").getString("feed")))put(record);applyRecords(merged);sequence=meta("sequence");db.setTransactionSuccessful();
  }finally{db.endTransaction();}
  byte[] output=SyncState.encode(merged);if(!java.util.Arrays.equals(remote,read(uri)))throw new IOException("Sync file changed concurrently; retry when the provider finishes.");if(stopped||epoch.get()!=generation)throw new IOException("Sync disconnected");write(uri,output);
  // A provider may write asynchronously. Invalid/partial output never clears the local journal.
  TreeMap<String,JSONObject> check=SyncState.decode(read(uri));for(Map.Entry<String,JSONObject> item:merged.entrySet()){JSONObject found=check.get(item.getKey());if(found==null)throw new IOException("Provider has not saved all sync changes; retry when it finishes.");JSONObject neededClock=item.getValue().getJSONObject("clock"),foundClock=found.getJSONObject("clock");Iterator<String> causal=neededClock.keys();while(causal.hasNext()){String actor=causal.next();if(foundClock.optLong(actor,0)<neededClock.getLong(actor))throw new IOException("Provider has not saved all device changes; retry shortly.");}JSONObject resolved=SyncState.merge(found,item.getValue());if(!SyncState.equivalent(resolved,found))throw new IOException("Sync file changed concurrently; local changes are kept for retry.");}
  due=!sequence.equals(meta("sequence"));status="Synced";
 }
 private void applyRecords(Map<String,JSONObject> records)throws Exception{
  Set<String> ignored=ignoredFeeds();
  for(JSONObject record:records.values())if(record.getString("kind").equals("feed")){
   JSONObject value=record.getJSONObject("value");String url=value.getString("feed");if(ignored.contains(url))continue;try{MainActivity.validUrl(url);}catch(Exception e){continue;}
   ContentValues feed=new ContentValues();feed.put("url",url);feed.put("title",value.optString("title",new java.net.URL(url).getHost()));feed.put("folder",value.optString("folder",""));db.insertWithOnConflict("feeds",null,feed,SQLiteDatabase.CONFLICT_IGNORE);db.update("feeds",feed,"url=?",new String[]{url});
  }
  for(JSONObject record:records.values())if(record.getString("kind").equals("entry")){
   JSONObject v=record.getJSONObject("value");if(ignored.contains(v.getString("feed")))continue;long feedId=0;try(Cursor c=db.rawQuery("SELECT id FROM feeds WHERE url=?",new String[]{v.getString("feed")})){if(c.moveToFirst())feedId=c.getLong(0);}if(feedId==0)continue;
   String url=v.optString("url",""),guid=v.optString("guid",url);String match=guid.isEmpty()?url:guid;long existing=0;try(Cursor c=db.rawQuery("SELECT id FROM articles WHERE feed_id=? AND "+(guid.isEmpty()?"url=?":"TRIM(guid,CHAR(9)||CHAR(10)||CHAR(13)||' ')=?")+" LIMIT 1",new String[]{""+feedId,match})){if(c.moveToFirst())existing=c.getLong(0);}
   if(existing==0)db.execSQL("INSERT OR IGNORE INTO articles(feed_id,guid,title,url,body,published) VALUES(?,?,?,?,?,?)",new Object[]{feedId,guid,v.optString("title",url),url,PLACEHOLDER,v.optLong("published",0)});else db.execSQL("UPDATE articles SET published=?,title=?,url=? WHERE id=?",new Object[]{v.optLong("published",0),v.optString("title",url),url,existing});
  }
  applySavedStates();
 }
 void applySavedStates(){try(Cursor c=db.rawQuery("SELECT record FROM sync_records WHERE kind IN ('read','star')",null)){while(c.moveToNext())try{JSONObject record=new JSONObject(c.getString(0)),value=record.getJSONObject("value");String column=record.getString("kind");String url=value.optString("url",""),guid=value.optString("guid","");db.execSQL("UPDATE articles SET "+column+"=? WHERE feed_id IN (SELECT id FROM feeds WHERE url=?) AND "+(guid.isEmpty()?"url=?":"TRIM(guid,CHAR(9)||CHAR(10)||CHAR(13)||' ')=?"),new Object[]{value.getBoolean("value")?1:0,value.getString("feed"),guid.isEmpty()?url:guid});}catch(Exception e){status="Some reading state could not be applied.";}}}
 void onOpen(){if(enabled()){due=true;schedule();}}
 void schedule(){if(stopped||!enabled()||!due)return;handler.removeCallbacks(syncTask);handler.postDelayed(syncTask,2000);}
 private void run(boolean manual){if(stopped||!enabled()||(!manual&&!due))return;if(activity.isWorking()){handler.removeCallbacks(syncTask);handler.postDelayed(syncTask,3000);return;}long generation=epoch.get();activity.runJob(()->{try{mergeFile(Uri.parse(prefs.getString("uri","")),false,generation);}catch(Exception e){status="Sync unavailable; local changes are kept.";due=false;if(manual)throw e;}},null,manual?activity.t("Sync complete"):null);}
 void addSettings(LinearLayout view){
  view.addView(activity.label(activity.t("Shared file sync (optional)")+" · "+activity.t(enabled()?status:"Off"),16));
  view.addView(activity.label(activity.t("Choose the same writable cloud file on each device. Sync adds subscriptions and shares read state, stars and reading position. Databases and media stay local."),14));
  view.addView(activity.label(activity.t("Update every device to v0.3.15 or newer before syncing (Plus: 1.0.2). Offline read/unread conflicts keep the story unread. Reading after receiving that state clears the reminder. Old apps cannot use the upgraded file."),14));
  view.addView(activity.button("Choose sync file",()->choose(false)));view.addView(activity.button("Create sync file",()->choose(true)));
  if(enabled()){view.addView(activity.button("Sync now",()->run(true)));view.addView(activity.button("Disconnect sync",()->{invalidate();releaseGrant();prefs.edit().putBoolean("enabled",false).remove("uri").apply();due=false;handler.removeCallbacks(syncTask);activity.notice(activity.t("Sync disconnected. Local data is kept."));}));}
 }
 private void choose(boolean create){Intent intent=new Intent(create?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("application/json");intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);if(create)intent.putExtra(Intent.EXTRA_TITLE,"RSSSplat-sync.json");activity.startActivityForResult(intent,create?46:45);}
 void selected(Uri uri,int flags,boolean initialize){if(uri==null||!"content".equals(uri.getScheme())){activity.notice("Choose a writable document-provider sync file.");return;}int granted=flags&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);if(granted!=(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION)){activity.notice("The sync file needs read and write access.");return;}try{activity.getContentResolver().takePersistableUriPermission(uri,granted);}catch(Exception e){activity.notice("The provider did not allow persistent access.");return;}long generation=epoch.incrementAndGet();activity.runJob(()->{mergeFile(uri,initialize,generation);},()->{if(stopped||epoch.get()!=generation)return;prefs.edit().putString("uri",uri.toString()).putBoolean("enabled",true).apply();activity.notice(activity.t("Optional sync connected"));},null);}
 void addContinueButton(LinearLayout view){if(!enabled())return;try{JSONObject record=existing("session","last");if(record==null)return;JSONObject value=record.getJSONObject("value");view.addView(activity.button("Continue reading",()->{long id=0;try{id=findArticle(value);}catch(Exception ignored){}if(id==0){activity.notice(activity.t("Refresh feeds to download this entry on this device."));return;}activity.openSyncedArticle(id);}));}catch(Exception ignored){}}
 private long findArticle(JSONObject value)throws Exception{String url=value.optString("url",""),guid=value.optString("guid","");try(Cursor c=db.rawQuery("SELECT a.id FROM articles a JOIN feeds f ON f.id=a.feed_id WHERE f.url=? AND "+(guid.isEmpty()?"a.url=?":"TRIM(a.guid,CHAR(9)||CHAR(10)||CHAR(13)||' ')=?")+" LIMIT 1",new String[]{value.getString("feed"),guid.isEmpty()?url:guid})){return c.moveToFirst()?c.getLong(0):0;}}
 private void releaseGrant(){String value=prefs.getString("uri","");if(!value.isEmpty())try{activity.getContentResolver().releasePersistableUriPermission(Uri.parse(value),Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}catch(Exception ignored){}}
 private void invalidate(){epoch.incrementAndGet();try{if(providerStream!=null)providerStream.close();}catch(IOException ignored){}}
 void clear()throws IOException{invalidate();releaseGrant();position.set(null);due=false;handler.removeCallbacks(savePosition);handler.removeCallbacks(syncTask);if(!prefs.edit().clear().commit())throw new IOException("Sync was disconnected, but its settings could not be saved. Retry before closing the app.");db.delete("sync_records",null,null);db.delete("sync_meta",null,null);db.delete("sync_ignored",null,null);setMeta("device",UUID.randomUUID().toString());setMeta("bootstrap","1");handler.removeCallbacks(syncTask);}
 void close(){persistPosition();invalidate();stopped=true;handler.removeCallbacksAndMessages(null);}
}
