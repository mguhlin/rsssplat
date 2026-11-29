package org.splatworks.rsssplat;
import android.app.*;import android.os.*;import android.content.*;import android.widget.*;import android.view.*;import android.database.sqlite.*;import java.nio.charset.StandardCharsets;import java.util.*;

/** Synthetic installed-runtime checks, packaged separately from the downloadable app. */
public class ReaderChecks extends Instrumentation {
 private int cases=0;
 private void check(boolean value,String message){if(!value)throw new AssertionError(message);cases++;Bundle progress=new Bundle();progress.putString("case",cases+": "+message);sendStatus(0,progress);}
 @Override public void onCreate(Bundle b){super.onCreate(b);start();}
 @Override public void onStart(){Bundle result=new Bundle();try{
  check(MainActivity.parse("<rss><channel><item><title>Sample</title><link>https://example.org/a</link><description>&lt;b&gt;Text&lt;/b&gt;</description></item></channel></rss>".getBytes(StandardCharsets.UTF_8)).get(0).body.equals("Text"),"RSS plain text");
  check(MainActivity.parse("<feed xmlns=\"http://www.w3.org/2005/Atom\"><entry><id>a</id><title>Atom</title><link href=\"https://example.org/a\"/><content>Body</content></entry></feed>".getBytes(StandardCharsets.UTF_8)).get(0).url.equals("https://example.org/a"),"Atom link");
  check(MainActivity.parse("{\"items\":[{\"id\":\"a\",\"title\":\"JSON\",\"content_text\":\"Saved\"}]}".getBytes(StandardCharsets.UTF_8)).size()==1,"JSON Feed");
  boolean denied=false;try{MainActivity.xml("<!DOCTYPE a [<!ENTITY x SYSTEM 'file:///data/private'>]><rss>&x;</rss>".getBytes(StandardCharsets.UTF_8));}catch(Exception e){denied=true;}check(denied,"XML entities denied");
  denied=false;try{MainActivity.validUrl("http://example.org/feed");}catch(Exception e){denied=true;}check(denied,"cleartext URL denied");
  denied=false;try{MainActivity.validUrl("https://secret@example.org/feed");}catch(Exception e){denied=true;}check(denied,"credentials in URL denied");
  denied=false;try{MainActivity.read(new java.io.ByteArrayInputStream(new byte[65]),64);}catch(Exception e){denied=true;}check(denied,"bounded stream");
  getTargetContext().getSharedPreferences("MainActivity",0).edit().putBoolean("hideReadArticles",false).commit();
  MainActivity activity=(MainActivity)startActivitySync(new Intent().setClassName(getTargetContext(),"org.splatworks.rsssplat.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
  final boolean[] present={false};runOnMainSync(()->present[0]=find(activity.getWindow().getDecorView(),"Refresh feeds")!=null);check(present[0],"installed launch controls");
  SQLiteDatabase db=getTargetContext().openOrCreateDatabase("reader.db",0,null);db.execSQL("INSERT OR IGNORE INTO feeds(id,url,title) VALUES(700,'https://example.org/feed','Synthetic feed')");db.execSQL("INSERT OR IGNORE INTO articles(id,feed_id,guid,title,body,url) VALUES(700,700,'fixture','Synthetic article','Saved offline text','https://example.org/a')");db.close();
  runOnMainSync(()->{View b=find(activity.getWindow().getDecorView(),"All Items");while(b!=null&&!b.hasOnClickListeners())b=(View)b.getParent();b.performClick();});waitForIdleSync();runOnMainSync(()->present[0]=find(activity.getWindow().getDecorView(),"Synthetic article")!=null);check(present[0],"persisted article listed");
  runOnMainSync(()->find(activity.getWindow().getDecorView(),"Synthetic article").performClick());waitForIdleSync();runOnMainSync(()->present[0]=find(activity.getWindow().getDecorView(),"Saved offline text")!=null);check(present[0],"offline text reading");
  runOnMainSync(()->find(activity.getWindow().getDecorView(),"Star").performClick());waitForIdleSync();runOnMainSync(()->present[0]=find(activity.getWindow().getDecorView(),"Unstar")!=null);check(present[0],"star toggle");
  runOnMainSync(()->activity.finish());waitForIdleSync();
  Activity reopened=startActivitySync(new Intent().setClassName(getTargetContext(),"org.splatworks.rsssplat.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();runOnMainSync(()->present[0]=find(reopened.getWindow().getDecorView(),"★ Synthetic article")!=null);check(present[0],"star state after reopen");
  runOnMainSync(()->reopened.finish());waitForIdleSync();
  // Synthetic upgrade fixtures: preserve a custom pack and a deliberate pack removal.
  java.io.File packs=new java.io.File(getTargetContext().getFilesDir(),"languages");new java.io.File(packs,"vi.json").delete();java.io.File custom=new java.io.File(packs,"es.json");org.json.JSONObject json;try(java.io.InputStream in=new java.io.FileInputStream(custom)){json=new org.json.JSONObject(new String(MainActivity.read(in,512*1024),StandardCharsets.UTF_8));}json.getJSONObject("strings").put("__custom__","Keep me");try(java.io.FileOutputStream out=new java.io.FileOutputStream(custom)){out.write(json.toString().getBytes(StandardCharsets.UTF_8));}
  result.putString("result","PASS: "+cases+" installed/parser checks");finish(0,result);
 }catch(Throwable e){result.putString("result","FAIL after "+cases+": "+e);finish(1,result);}}
 private View find(View view,String text){if(view.getContentDescription()!=null&&view.getContentDescription().toString().equals(text))return view;if(view instanceof TextView&&(((TextView)view).getText().toString().equals(text)||((TextView)view).getText().toString().startsWith(text+"\n")))return view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View v=find(group.getChildAt(i),text);if(v!=null)return v;}}return null;}
}
