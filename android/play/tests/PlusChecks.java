package org.splatworks.rsssplat;

import android.app.*;import android.os.*;import android.content.*;import android.content.pm.*;import android.database.*;import android.database.sqlite.*;import android.view.*;import android.widget.*;import java.io.*;import java.lang.reflect.*;import java.util.*;

/** Installed paid-edition identity, storage and Play-routing checks, synthetic data only. */
public class PlusChecks extends SubscriptionChecks {
 public void onStart(){Bundle result=new Bundle();try{
  getUiAutomation();startReader();
  check(activity.getPackageName().equals("org.splatworks.rsssplat.plus"),"Plus uses its own application ID");
  check(activity.getApplicationInfo().loadLabel(activity.getPackageManager()).toString().equals("RSSsplat Plus"),"launcher identity is RSSsplat Plus");
  check(Distribution.PLAY_STORE&&Distribution.APP_NAME.equals("RSSsplat Plus"),"Play build constants match native branding");
  check(activity.getApplicationInfo().targetSdkVersion==36,"paid edition targets API 36");
  String privateRoot=new File(activity.getApplicationInfo().dataDir).getCanonicalPath()+File.separator;
  for(File path:new File[]{activity.getDatabasePath("reader.db"),activity.getFilesDir(),activity.getCacheDir()})check(path.getCanonicalPath().startsWith(privateRoot),"storage remains inside Plus app-private directory: "+path.getName());
  File probe=new File(activity.getFilesDir(),"storage-probe.txt");try(FileOutputStream out=new FileOutputStream(probe)){out.write("private writable".getBytes("UTF-8"));out.getFD().sync();}try(InputStream input=new FileInputStream(probe)){check(new String(MainActivity.read(input,100),"UTF-8").equals("private writable"),"private app storage is writable after bundle installation");}check(probe.delete(),"private probe can be removed");
  activity.getSharedPreferences("MainActivity",0).edit().putString("edition-probe","stable").commit();check(activity.getPreferences(0).getString("edition-probe","").equals("stable"),"reader preferences keep a stable name under the separate paid app ID");activity.getPreferences(0).edit().remove("edition-probe").commit();
  check(scalar("SELECT count(*) FROM feeds")==0,"Plus starts with its own empty subscriptions, without inheriting free-app data");
  Intent store=UpdateController.storeIntent(activity.getPackageName(),true),browser=UpdateController.storeIntent(activity.getPackageName(),false);
  check(store.getPackage().equals("com.android.vending")&&store.getDataString().equals("market://details?id=org.splatworks.rsssplat.plus"),"update route targets this paid app in Google Play");
  check(browser.getDataString().equals("https://play.google.com/store/apps/details?id=org.splatworks.rsssplat.plus"),"missing Play app falls back to this paid app's HTTPS listing");
  String[] permissions=activity.getPackageManager().getPackageInfo(activity.getPackageName(),PackageManager.GET_PERMISSIONS).requestedPermissions;HashSet<String> declared=new HashSet<>(Arrays.asList(permissions));
  check(declared.equals(new HashSet<>(Arrays.asList("android.permission.INTERNET","android.permission.ACCESS_NETWORK_STATE","android.permission.RECEIVE_BOOT_COMPLETED"))),"paid upfront app adds no storage, billing or installer permission");
  try(InputStream license=activity.getAssets().open("LICENSE.txt")){check(new String(MainActivity.read(license,16384),"UTF-8").startsWith("MIT License"),"installed paid app contains its license notice");}
  check(!activity.getSharedPreferences("cloud-sync",0).getBoolean("enabled",false),"optional cloud-file sync remains off initially");
  check(Distribution.PRIVACY_POLICY.equals("https://mguhlin.github.io/rsssplat/plus/privacy-policy.html"),"paid edition uses its own public privacy policy");
  android.content.IntentFilter filter=new android.content.IntentFilter(Intent.ACTION_VIEW);filter.addDataScheme("market");filter.addDataScheme("https");android.app.Instrumentation.ActivityMonitor monitor=addMonitor(filter,new android.app.Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null),true);
  ui(()->call(activity,"settings",new Class<?>[]{}));check(clickDialog("Open in Google Play",false),"settings exposes Play-managed updates");check(monitor.getHits()==1,"native update control delegates to the store intent without fetching app packages");removeMonitor(monitor);
  // External store navigation is intercepted by the instrumentation, never opened in QA.
  ui(()->activity.finish());result.putString("result","PASS: "+cases+" Plus identity/storage/Play checks");finish(0,result);
 }catch(Throwable error){result.putString("result","FAIL after "+cases+": "+error);finish(1,result);}}
}
