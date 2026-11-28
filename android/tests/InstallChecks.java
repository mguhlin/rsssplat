package org.splatworks.rsssplat;
import android.app.*;import android.os.*;import android.content.*;import java.lang.reflect.*;
/** Opens only the synthetic higher-version APK in Android's consent UI; cancel in the QA harness. */
public class InstallChecks extends Instrumentation {
 public void onCreate(Bundle b){super.onCreate(b);start();}
 public void onStart(){Bundle out=new Bundle();try{MainActivity a=(MainActivity)startActivitySync(new Intent().setClassName(getTargetContext(),"org.splatworks.rsssplat.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();Field f=MainActivity.class.getDeclaredField("updater");f.setAccessible(true);UpdateController updater=(UpdateController)f.get(a);runOnMainSync(()->updater.install());Thread.sleep(1000);out.putString("result","Opened synthetic signed update consent flow; UI harness must verify and cancel");finish(0,out);}catch(Throwable e){out.putString("result","FAIL "+e);finish(1,out);}}
}
