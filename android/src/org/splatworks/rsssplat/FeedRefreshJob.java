package org.splatworks.rsssplat;

import android.app.job.*;
import android.content.*;
import android.net.*;
import android.os.*;
import android.widget.*;
import java.util.concurrent.*;

/** OS-managed periodic work, including after process exit and reboot. */
public class FeedRefreshJob extends JobService {
 static final int JOB_ID=7308;
 static SharedPreferences preferences(Context c){return c.getSharedPreferences("feed-refresh",0);}
 static int interval(Context c){int n=preferences(c).getInt("minutes",60);return n==15||n==30||n==60||n==120||n==240?n:60;}
 static void disable(Context c){preferences(c).edit().putBoolean("enabled",false).apply();schedule(c);}
 static void schedule(Context c){
  JobScheduler scheduler=c.getSystemService(JobScheduler.class);
  if(!preferences(c).getBoolean("enabled",false)){scheduler.cancel(JOB_ID);return;}
  int minutes=interval(c);boolean wifi=preferences(c).getBoolean("wifiOnly",true);
  JobInfo existing=scheduler.getPendingJob(JOB_ID);
  // Reopening the reader must not postpone an existing hourly schedule.
  if(existing!=null&&existing.getIntervalMillis()==TimeUnit.MINUTES.toMillis(minutes)&&existing.getExtras().getBoolean("wifiOnly")==wifi)return;
  PersistableBundle extras=new PersistableBundle();extras.putBoolean("wifiOnly",wifi);
  JobInfo.Builder job=new JobInfo.Builder(JOB_ID,new ComponentName(c,FeedRefreshJob.class))
   .setPeriodic(TimeUnit.MINUTES.toMillis(minutes),TimeUnit.MINUTES.toMillis(Math.min(15,minutes)))
   .setPersisted(true).setExtras(extras);
  if(wifi&&Build.VERSION.SDK_INT>=28)job.setRequiredNetwork(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED).build());
  else job.setRequiredNetworkType(wifi?JobInfo.NETWORK_TYPE_UNMETERED:JobInfo.NETWORK_TYPE_ANY);
  if(scheduler.schedule(job.build())!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException("Android could not schedule automatic refresh. Try again in Settings.");
 }
 static boolean allowed(Context c,Network network){
  ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
  NetworkCapabilities caps=cm.getNetworkCapabilities(network==null?cm.getActiveNetwork():network);
  return caps!=null&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)&&(!preferences(c).getBoolean("wifiOnly",true)||(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)));
 }
 static void addSettings(MainActivity a,LinearLayout view){
  SharedPreferences prefs=preferences(a);
  view.addView(a.label(a.t("Automatic feed refresh"),18));
  CheckBox enabled=new CheckBox(a);enabled.setText(a.t("Refresh feeds in the background"));enabled.setTextColor(a.inkColor());enabled.setChecked(prefs.getBoolean("enabled",false));
  enabled.setOnCheckedChangeListener((b,on)->{prefs.edit().putBoolean("enabled",on).apply();try{schedule(a);}catch(Exception e){prefs.edit().putBoolean("enabled",false).apply();enabled.setChecked(false);a.notice(e.getMessage());}});view.addView(enabled);
  TextView intervalLabel=a.label(a.t("Interval")+": "+interval(a)+" "+a.t("minutes"),14);view.addView(intervalLabel);
  view.addView(a.button("Refresh interval",()->new android.app.AlertDialog.Builder(a).setTitle(a.t("Refresh interval")).setSingleChoiceItems(new String[]{"15 "+a.t("minutes"),"30 "+a.t("minutes"),"1 "+a.t("hour"),"2 "+a.t("hours"),"4 "+a.t("hours")},java.util.Arrays.asList(15,30,60,120,240).indexOf(interval(a)),(d,n)->{prefs.edit().putInt("minutes",new int[]{15,30,60,120,240}[n]).apply();schedule(a);intervalLabel.setText(a.t("Interval")+": "+interval(a)+" "+a.t("minutes"));d.dismiss();}).show()));
  CheckBox wifi=new CheckBox(a);wifi.setText(a.t("Wi-Fi only (unmetered)"));wifi.setTextColor(a.inkColor());wifi.setChecked(prefs.getBoolean("wifiOnly",true));wifi.setOnCheckedChangeListener((b,on)->{prefs.edit().putBoolean("wifiOnly",on).apply();schedule(a);});view.addView(wifi);
  TextView explanation=a.label(a.t("Automatic refresh runs with the app closed. Android may delay it to save battery or wait for Wi-Fi. Manual refresh uses your current connection."),14);view.addView(explanation);
 }
 private ExecutorService worker;
 private FeedRefresh.Run current;
 @Override public boolean onStartJob(JobParameters params){
  final Network network=Build.VERSION.SDK_INT>=28?params.getNetwork():getSystemService(ConnectivityManager.class).getActiveNetwork();
  if(!preferences(this).getBoolean("enabled",false)||!allowed(this,network)||FeedRefresh.running())return false;
  final FeedRefresh.Run run=new FeedRefresh.Run();current=run;
  worker=Executors.newSingleThreadExecutor();worker.execute(()->{
   try{FeedRefresh.refresh(this,0,run,(n,total)->{if(!allowed(this,network))run.cancel();},(url,etag,modified,observer)->{if(!allowed(this,network))throw new java.io.IOException("Waiting for network");return SecureHttp.fetchFeed(url,etag,modified,observer,network);});}catch(Exception ignored){}
   finally{new Handler(Looper.getMainLooper()).post(()->{if(current==run){current=null;jobFinished(params,false);} });}
  });worker.shutdown();return true;
 }
 @Override public boolean onStopJob(JobParameters params){FeedRefresh.Run run=current;current=null;if(run!=null)run.cancel();if(worker!=null)worker.shutdownNow();return preferences(this).getBoolean("enabled",false);}
 @Override public void onDestroy(){if(current!=null)current.cancel();if(worker!=null)worker.shutdownNow();super.onDestroy();}
}
