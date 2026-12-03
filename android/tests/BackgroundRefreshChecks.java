package org.splatworks.rsssplat;
import android.app.*;import android.app.job.*;import android.content.*;import android.database.*;import android.database.sqlite.*;import android.os.*;
/** Isolated-emulator job integration against this project's own public Atom feed. */
public class BackgroundRefreshChecks extends Instrumentation {
 String stage;
 public void onCreate(Bundle args){super.onCreate(args);stage=args.getString("stage","verify");start();}
 public void onStart(){Bundle out=new Bundle();try{
  Context c=getTargetContext();SQLiteDatabase db=ReaderStore.open(c);
  if(stage.equals("seed")){
   db.execSQL("DELETE FROM articles");db.execSQL("DELETE FROM feeds");db.execSQL("DELETE FROM feed_refresh");
   db.execSQL("INSERT INTO feeds(id,url,title) VALUES(13001,'https://github.com/mguhlin/rsssplat/commits/main.atom','RSSSplat source changes')");
   FeedRefreshJob.preferences(c).edit().putBoolean("enabled",true).putBoolean("wifiOnly",true).putInt("minutes",60).commit();FeedRefreshJob.schedule(c);
   if(!FeedRefreshJob.allowed(c,null))throw new AssertionError("Emulator needs validated, unmetered Wi-Fi");
   out.putString("result","PASS: scheduled hourly Wi-Fi job without launching the reader");
  }else{
   JobInfo job=c.getSystemService(JobScheduler.class).getPendingJob(FeedRefreshJob.JOB_ID);
   if(job==null||!job.isPersisted()||job.getIntervalMillis()!=3600000)throw new AssertionError("Hourly persisted job missing");
   if(!stage.equals("reboot")){
    try(Cursor entries=db.rawQuery("SELECT count(*) FROM articles WHERE feed_id=13001",null)){entries.moveToFirst();if(entries.getInt(0)==0)throw new AssertionError("Closed-reader job saved no entries");out.putInt("saved_entries",entries.getInt(0));}
    try(Cursor headers=db.rawQuery("SELECT etag,modified FROM feed_refresh WHERE feed_id=13001",null)){if(!headers.moveToFirst())throw new AssertionError("Missing feed cache validators");SecureHttp.FeedResponse response=SecureHttp.fetchFeed("https://github.com/mguhlin/rsssplat/commits/main.atom",headers.getString(0),headers.getString(1),connection->{});if(!response.notModified)throw new AssertionError("Expected real HTTPS 304");}
    FeedRefreshJob.disable(c);out.putString("result","PASS: system job refreshed with reader closed; real conditional HTTPS request returned 304");
   }else {
    for(int n=0;n<30&&!FeedRefreshJob.allowed(c,null);n++)Thread.sleep(1000);
    if(!FeedRefreshJob.allowed(c,null))throw new AssertionError("Wi-Fi did not reconnect after reboot");
    out.putString("result","PASS: hourly Wi-Fi job survived emulator reboot without opening the reader");
   }
  }
  db.close();finish(0,out);
 }catch(Throwable error){out.putString("result","FAIL: "+error);finish(1,out);}}
}
