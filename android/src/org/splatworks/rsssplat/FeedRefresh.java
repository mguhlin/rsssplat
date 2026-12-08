package org.splatworks.rsssplat;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Bounded parallel downloads; commits stay serial and preserve local read/star state. */
final class FeedRefresh {
 static final Object COMMIT=new Object();
 private static final AtomicReference<Run> active=new AtomicReference<>();
 static final int WORKERS=4, TIMEOUT_SECONDS=20;
 interface Progress { void update(int completed,int total); }
 interface Fetch { SecureHttp.FeedResponse get(String url,String etag,String modified,SecureHttp.ConnectionObserver observer)throws Exception; }
 static final Fetch HTTP=SecureHttp::fetchFeed;
 static final class Run {
  volatile boolean cancelled;
  private final Set<HttpURLConnection> connections=Collections.newSetFromMap(new ConcurrentHashMap<HttpURLConnection,Boolean>());
  void check()throws IOException{if(cancelled||Thread.currentThread().isInterrupted())throw new IOException("Refresh cancelled");}
  void connection(HttpURLConnection c){if(c!=null){connections.add(c);if(cancelled)c.disconnect();}}
  void cancel(){synchronized(COMMIT){cancelled=true;}for(HttpURLConnection c:connections)c.disconnect();}
 }
 static final class Result { int completed,failed,unchanged; }
 private static final class Feed {long id;String url,etag,modified;}
 private static final class Download {Feed feed;List<MainActivity.Entry> entries;SecureHttp.FeedResponse response;Exception error;}
 static void cancelActive(){Run run=active.get();if(run!=null)run.cancel();}
 static boolean running(){return active.get()!=null;}
 static void ensureSchema(SQLiteDatabase db){db.execSQL("CREATE TABLE IF NOT EXISTS feed_refresh(feed_id INTEGER PRIMARY KEY,url TEXT NOT NULL,etag TEXT NOT NULL DEFAULT '',modified TEXT NOT NULL DEFAULT '')");}
 static Result refresh(Context context,long target,Run run,Progress progress)throws Exception{return refresh(context,target,run,progress,HTTP);}
 static Result refresh(Context context,long target,Run run,Progress progress,Fetch fetch)throws Exception {return refresh(context,target,null,run,progress,fetch);}
 static Result refresh(Context context,long target,String folder,Run run,Progress progress,Fetch fetch)throws Exception {
  if(!active.compareAndSet(null,run))throw new IOException("A feed refresh is already running.");
  ExecutorService pool=Executors.newFixedThreadPool(WORKERS);
  ScheduledExecutorService deadlines=Executors.newSingleThreadScheduledExecutor();
  SQLiteDatabase db=null;
  try{
   run.check();db=ReaderStore.open(context);List<Feed> feeds=new ArrayList<>();
   try(Cursor c=db.rawQuery("SELECT f.id,f.url,COALESCE(r.etag,''),COALESCE(r.modified,'') FROM feeds f LEFT JOIN feed_refresh r ON r.feed_id=f.id AND r.url=f.url"+(target>0?" WHERE f.id=?":folder!=null?" WHERE f.folder=? COLLATE NOCASE":"")+" ORDER BY f.id",target>0?new String[]{""+target}:folder!=null?new String[]{folder}:null)){
    while(c.moveToNext()){Feed f=new Feed();f.id=c.getLong(0);f.url=c.getString(1);f.etag=c.getString(2);f.modified=c.getString(3);feeds.add(f);}
   }
   Result result=new Result();progress.update(0,feeds.size());
   CompletionService<Download> queue=new ExecutorCompletionService<>(pool);
   int next=0,pending=0;
   while(next<feeds.size()||pending>0){
    run.check();
    while(pending<WORKERS&&next<feeds.size()){
     final Feed f=feeds.get(next++);pending++;
     queue.submit(()->{
      Download d=new Download();d.feed=f;AtomicBoolean expired=new AtomicBoolean();AtomicReference<HttpURLConnection> connection=new AtomicReference<>();
      ScheduledFuture<?> timer=deadlines.schedule(()->{expired.set(true);HttpURLConnection c=connection.get();if(c!=null)c.disconnect();},TIMEOUT_SECONDS,TimeUnit.SECONDS);
      try{
       run.check();d.response=fetch.get(f.url,f.etag,f.modified,c->{
        HttpURLConnection old=connection.getAndSet(c);if(old!=null)run.connections.remove(old);
        if(c!=null&&(expired.get()||run.cancelled)){c.disconnect();throw new CancellationException("Feed cancelled or timed out");}run.connection(c);
       });
       run.check();if(expired.get())throw new IOException("Feed timed out");
       if(!d.response.notModified)d.entries=MainActivity.parse(d.response.body);
       if(expired.get())throw new IOException("Feed timed out");
      }catch(Exception e){d.error=e;}finally{timer.cancel(false);HttpURLConnection c=connection.get();if(c!=null){run.connections.remove(c);c.disconnect();}}
      return d;
     });
    }
    Future<Download> done=queue.poll(250,TimeUnit.MILLISECONDS);if(done==null)continue;
    Download d=done.get();pending--;run.check();
    if(d.error!=null)result.failed++;
    else synchronized(COMMIT){
     run.check();
     // Deletion or URL replacement while a request was in flight cannot recreate it.
     boolean present;try(Cursor c=db.rawQuery("SELECT id FROM feeds WHERE id=? AND url=?",new String[]{""+d.feed.id,d.feed.url})){present=c.moveToFirst();}
     if(present){
      db.beginTransaction();try{
       if(d.response.notModified)result.unchanged++;
       else {
        android.content.SharedPreferences sync=context.getSharedPreferences("cloud-sync",0);
        boolean synced=sync.getBoolean("enabled",false)&&!sync.getString("uri","").isEmpty();
        ReaderStore.saveEntries(db,d.feed.id,d.entries,synced);
       }
       db.execSQL("INSERT OR REPLACE INTO feed_refresh(feed_id,url,etag,modified) VALUES(?,?,?,?)",new Object[]{d.feed.id,d.feed.url,d.response.etag,d.response.modified});
       db.setTransactionSuccessful();
      }finally{db.endTransaction();}
     }
    }
    progress.update(++result.completed,feeds.size());
   }
   return result;
  }finally{
   run.cancel();pool.shutdownNow();deadlines.shutdownNow();
   if(db!=null)db.close();active.compareAndSet(run,null);
  }
 }
}
