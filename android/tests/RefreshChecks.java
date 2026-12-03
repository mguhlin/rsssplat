package org.splatworks.rsssplat;
import android.app.*;import android.app.job.*;import android.content.*;import android.database.*;import android.database.sqlite.*;import android.net.*;import android.os.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;
/** Real store/scheduler with bounded synthetic downloads; no publisher traffic. */
public class RefreshChecks extends ReadingChecks {
 static final byte[] FEED=("{\"version\":\"https://jsonfeed.org/version/1.1\",\"title\":\"Synthetic\",\"items\":[{\"id\":\"refresh-entry\",\"title\":\"Refresh example\",\"url\":\"https://example.org/item\",\"content_text\":\"Saved offline\"}]}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
 public void onStart(){Bundle result=new Bundle();try{
  startReader();SQLiteDatabase db=(SQLiteDatabase)field("db");Context c=activity;
  db.execSQL("DELETE FROM article_content");db.execSQL("DELETE FROM articles");db.execSQL("DELETE FROM feeds");db.execSQL("DELETE FROM feed_refresh");
  for(int n=1;n<=8;n++)db.execSQL("INSERT INTO feeds(id,url,title) VALUES(?,?,'Refresh fixture')",new Object[]{12000+n,"https://example.invalid/"+n});
  AtomicInteger inflight=new AtomicInteger(),maximum=new AtomicInteger();CountDownLatch four=new CountDownLatch(4);List<Integer> progress=new ArrayList<>();
  FeedRefresh.Fetch fixture=(url,etag,modified,observer)->{int live=inflight.incrementAndGet();maximum.accumulateAndGet(live,Math::max);four.countDown();if(!four.await(4,TimeUnit.SECONDS))throw new Exception("Requests ran serially");Thread.sleep(60);inflight.decrementAndGet();return new SecureHttp.FeedResponse(FEED,"\"fixture\"","test-modified",false);};
  FeedRefresh.Result first=FeedRefresh.refresh(c,0,new FeedRefresh.Run(),(done,total)->{if(total!=8)throw new AssertionError("Wrong total");progress.add(done);},fixture);
  check(maximum.get()==4&&first.completed==8&&first.failed==0,"four simultaneous feed fetches, bounded at four");
  check(progress.equals(Arrays.asList(0,1,2,3,4,5,6,7,8)),"progress is ordered and includes every feed");
  try(Cursor count=db.rawQuery("SELECT count(*) FROM articles",null)){count.moveToFirst();check(count.getInt(0)==8,"parallel downloads commit all entries");}
  db.execSQL("UPDATE articles SET read=1,star=1 WHERE feed_id=12001");
  AtomicInteger validators=new AtomicInteger();
  FeedRefresh.Result unchanged=FeedRefresh.refresh(c,0,new FeedRefresh.Run(),(n,total)->{},(url,etag,modified,observer)->{if(etag.equals("\"fixture\"")&&modified.equals("test-modified"))validators.incrementAndGet();return new SecureHttp.FeedResponse(null,etag,modified,true);});
  check(validators.get()==8&&unchanged.unchanged==8&&unchanged.failed==0,"stored ETag and modification validators skip unchanged feeds");
  try(Cursor flags=db.rawQuery("SELECT read,star,body FROM articles WHERE feed_id=12001",null)){flags.moveToFirst();check(flags.getInt(0)==1&&flags.getInt(1)==1&&flags.getString(2).contains("Saved offline"),"unchanged refresh preserves saved content and reading flags");}
  FeedRefresh.Result failure=FeedRefresh.refresh(c,12001,new FeedRefresh.Run(),(n,total)->{},(url,etag,modified,observer)->{throw new java.io.IOException("Synthetic timeout");});check(failure.failed==1&&failure.completed==1,"one failed feed completes with a failure count");
  CountDownLatch started=new CountDownLatch(1),release=new CountDownLatch(1);FeedRefresh.Run run=new FeedRefresh.Run();AtomicReference<Throwable> outcome=new AtomicReference<>();
  Thread pending=new Thread(()->{try{FeedRefresh.refresh(c,12001,run,(n,total)->{},(url,etag,modified,observer)->{started.countDown();release.await();return new SecureHttp.FeedResponse(FEED,"late","",false);});}catch(Throwable e){outcome.set(e);}});pending.start();check(started.await(4,TimeUnit.SECONDS),"cancellation fixture started");
  boolean duplicate=false;try{FeedRefresh.refresh(c,0,new FeedRefresh.Run(),(n,total)->{},fixture);}catch(java.io.IOException expected){duplicate=true;}check(duplicate,"overlapping refresh cannot cancel or duplicate the running refresh");
  run.cancel();db.execSQL("DELETE FROM articles WHERE feed_id=12001");release.countDown();pending.join(4000);check(!pending.isAlive()&&outcome.get()!=null,"cancellation returns and prevents late success");
  try(Cursor count=db.rawQuery("SELECT count(*) FROM articles WHERE feed_id=12001",null)){count.moveToFirst();check(count.getInt(0)==0,"cancelled request cannot restore erased entries");}
  FeedRefresh.Result deleted=FeedRefresh.refresh(c,12002,new FeedRefresh.Run(),(n,total)->{},(url,etag,modified,observer)->{db.execSQL("DELETE FROM articles WHERE feed_id=12002");db.execSQL("DELETE FROM feeds WHERE id=12002");return new SecureHttp.FeedResponse(FEED,"late","",false);});
  try(Cursor count=db.rawQuery("SELECT count(*) FROM articles WHERE feed_id=12002",null)){count.moveToFirst();check(count.getInt(0)==0,"deleting subscription during download cannot recreate its entries");}
  CountDownLatch disconnected=new CountDownLatch(1);long before=SystemClock.elapsedRealtime();
  FeedRefresh.Result deadline=FeedRefresh.refresh(c,12003,new FeedRefresh.Run(),(n,total)->{},(url,etag,modified,observer)->{
   observer.set(new java.net.HttpURLConnection(new java.net.URL(url)){public void disconnect(){disconnected.countDown();}public boolean usingProxy(){return false;}public void connect(){}});
   if(!disconnected.await(30,TimeUnit.SECONDS))throw new AssertionError("Network deadline never disconnected");
   return new SecureHttp.FeedResponse(FEED,"expired","",false);
  });
  check(deadline.failed==1&&SystemClock.elapsedRealtime()-before<28000,"20-second total network deadline disconnects a stalled feed");
  try(Cursor header=db.rawQuery("SELECT etag FROM feed_refresh WHERE feed_id=12003",null)){header.moveToFirst();check(!header.getString(0).equals("expired"),"timed-out request cannot advance its cache validators");}
  SharedPreferences prefs=FeedRefreshJob.preferences(c);prefs.edit().clear().commit();FeedRefreshJob.schedule(c);JobScheduler scheduler=c.getSystemService(JobScheduler.class);check(scheduler.getPendingJob(FeedRefreshJob.JOB_ID)==null,"automatic refresh starts disabled");
  android.content.pm.ServiceInfo service=c.getPackageManager().getServiceInfo(new ComponentName(c,FeedRefreshJob.class),0);check(service.exported&&"android.permission.BIND_JOB_SERVICE".equals(service.permission),"only system job binding can invoke the exported refresh service");
  prefs.edit().putBoolean("enabled",true).commit();FeedRefreshJob.schedule(c);JobInfo job=scheduler.getPendingJob(FeedRefreshJob.JOB_ID);
  check(job!=null&&job.isPersisted()&&job.getIntervalMillis()==3600000,"hourly job persists across process exit and reboot");
  check(job.getRequiredNetwork().hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&job.getRequiredNetwork().hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),"Wi-Fi-only job requires actual Wi-Fi and unmetered capability");
  FeedRefreshJob.schedule(c);check(scheduler.getAllPendingJobs().size()==1,"opening reader retains one scheduled job");
  prefs.edit().putInt("minutes",120).putBoolean("wifiOnly",false).commit();FeedRefreshJob.schedule(c);job=scheduler.getPendingJob(FeedRefreshJob.JOB_ID);check(job.getIntervalMillis()==7200000&&!job.getRequiredNetwork().hasTransport(NetworkCapabilities.TRANSPORT_WIFI),"interval and network changes replace the existing schedule");
  FeedRefreshJob.disable(c);check(scheduler.getPendingJob(FeedRefreshJob.JOB_ID)==null&&!prefs.getBoolean("enabled",true),"disabling automatic refresh removes pending system work");
  prefs.edit().putBoolean("enabled",true).putInt("minutes",60).putBoolean("wifiOnly",true).commit();FeedRefreshJob.schedule(c);
  ui(()->activity.eraseLocalData());check(scheduler.getPendingJob(FeedRefreshJob.JOB_ID)==null&&!prefs.getBoolean("enabled",true),"erasing local data disables scheduled refresh");
  try(Cursor rows=db.rawQuery("SELECT count(*) FROM feed_refresh",null)){rows.moveToFirst();check(rows.getInt(0)==0,"erase removes cached feed URLs and validators so reimport fetches full content");}
  ui(()->activity.finish());result.putString("result","PASS: "+cases+" refresh concurrency/cache/cancellation/scheduler checks");finish(0,result);
 }catch(Throwable e){result.putString("result","FAIL after "+cases+": "+e);finish(1,result);}}
}
