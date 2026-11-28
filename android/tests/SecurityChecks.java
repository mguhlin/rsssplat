package org.splatworks.rsssplat;
import android.app.*;import android.os.*;import android.content.*;import android.database.sqlite.*;import android.view.*;import android.view.accessibility.*;import android.widget.*;import java.io.*;import java.lang.reflect.*;import java.util.*;
/** Synthetic permission/erase failure checks, separate from release APK. */
public class SecurityChecks extends Instrumentation {
 int cases;MainActivity activity;
 void check(boolean ok,String text){if(!ok)throw new AssertionError(text);cases++;Bundle out=new Bundle();out.putString("case",cases+": "+text);sendStatus(0,out);}
 Object field(String name)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
 View find(View view,String text){if(view instanceof TextView&&((TextView)view).getText().toString().equals(text))return view;if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int n=0;n<g.getChildCount();n++){View f=find(g.getChildAt(n),text);if(f!=null)return f;}}return null;}
 public void onCreate(Bundle b){super.onCreate(b);start();}
 AccessibilityNodeInfo root()throws Exception{for(int i=0;i<30;i++){AccessibilityNodeInfo r=getUiAutomation().getRootInActiveWindow();if(r!=null)return r;Thread.sleep(100);}throw new IOException("No active accessibility window");}
 List<AccessibilityNodeInfo> locate(AccessibilityNodeInfo node,String text){return node.findAccessibilityNodeInfosByText(text);}
 boolean scroll(AccessibilityNodeInfo node){if(node.isScrollable())return node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo child=node.getChild(i);if(child!=null&&scroll(child))return true;}return false;}
 public void onStart(){Bundle out=new Bundle();File dir=null;try{
  getTargetContext().getSharedPreferences("cloud-sync",0).edit().clear().commit();getUiAutomation();activity=(MainActivity)startActivitySync(new Intent().setClassName(getTargetContext(),"org.splatworks.rsssplat.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();SQLiteDatabase db=(SQLiteDatabase)field("db");
  // A synthetic unavailable provider: no real cloud account or user records.
  getTargetContext().getSharedPreferences("cloud-sync",0).edit().putBoolean("enabled",true).putString("uri","content://org.splatworks.synthetic/unavailable").commit();
  AssetCache cache=(AssetCache)field("imageCache");dir=cache.directory;File payload=new File(dir,"synthetic.cache");try(FileOutputStream f=new FileOutputStream(payload)){f.write(1);}check(dir.setWritable(false,false),"injected cache cleanup denial");
  runOnMainSync(()->{try{Method settings=MainActivity.class.getDeclaredMethod("settings");settings.setAccessible(true);settings.invoke(activity);}catch(Exception e){throw new RuntimeException(e);}});waitForIdleSync();
  // Accessibility actions reach the actual confirmation buttons without a test-only production endpoint.
  Thread.sleep(500);AccessibilityNodeInfo root=root();List<AccessibilityNodeInfo> erase=root.findAccessibilityNodeInfosByText("Erase All Local Data");for(int i=0;erase.isEmpty()&&i<10;i++){scroll(root);Thread.sleep(150);root=root();erase=root.findAccessibilityNodeInfosByText("Erase All Local Data");}check(!erase.isEmpty(),"erase action exposed to accessibility tree");erase.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK);Thread.sleep(300);
  root=root();List<AccessibilityNodeInfo> deletes=root.findAccessibilityNodeInfosByText("Delete");check(!deletes.isEmpty(),"erase confirmation available");for(AccessibilityNodeInfo n:deletes)if(n.getText()!=null&&n.getText().toString().equalsIgnoreCase("Delete")){n.performAction(AccessibilityNodeInfo.ACTION_CLICK);break;}Thread.sleep(500);waitForIdleSync();
  check(db.rawQuery("SELECT 1 FROM feeds",null).getCount()==0,"actual erase confirmation deleted local feeds");
  check(!getTargetContext().getSharedPreferences("cloud-sync",0).getBoolean("enabled",false),"cache failure cannot leave sync connected after erase");
  check(db.rawQuery("SELECT 1 FROM feeds",null).getCount()==0,"local feeds remain erased");
  out.putString("result","PASS: "+cases+" privacy recovery checks");finish(0,out);
 }catch(Throwable e){out.putString("result","FAIL after "+cases+": "+e);finish(1,out);}finally{if(dir!=null)dir.setWritable(true,true);}}
}
