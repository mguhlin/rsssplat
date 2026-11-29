package org.splatworks.rsssplat;
import android.app.*;import android.os.*;import android.content.*;import android.database.sqlite.*;import android.view.*;import android.widget.*;import java.lang.reflect.*;import java.nio.charset.StandardCharsets;import java.util.*;
/** Publisher timestamps rendered in installed subscription/search/reading views. Synthetic fixtures only. */
public class DateChecks extends Instrumentation {
 MainActivity activity;int cases;
 void check(boolean ok,String message){if(!ok)throw new AssertionError(message);cases++;Bundle b=new Bundle();b.putString("case",cases+": "+message);sendStatus(0,b);}
 Object field(String name)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
 void set(String name,Object value)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);f.set(activity,value);}
 void show(){try{Method m=MainActivity.class.getDeclaredMethod("show");m.setAccessible(true);m.invoke(activity);}catch(Exception e){throw new RuntimeException(e);}}
 View find(View v,String tag){if(tag.equals(v.getTag()))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int n=0;n<g.getChildCount();n++){View r=find(g.getChildAt(n),tag);if(r!=null)return r;}}return null;}
 View entry(long id){return find(activity.getWindow().getDecorView(),"entry:"+id);}
 void ui(Runnable r){runOnMainSync(r);waitForIdleSync();}
 static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
 public void onCreate(Bundle b){super.onCreate(b);start();}
 public void onStart(){Bundle result=new Bundle();TimeZone original=TimeZone.getDefault();try{
  TimeZone.setDefault(TimeZone.getTimeZone("UTC"));long time=java.time.Instant.parse("2026-11-28T15:30:00Z").getEpochSecond();
  check(MainActivity.parse(bytes("<rss><channel><item><guid>a</guid><title>RSS</title><pubDate>Sat, 28 Nov 2026 09:30:00 -0600</pubDate></item></channel></rss>")).get(0).published==time,"RSS date honors publisher timezone offset");
  check(MainActivity.parse(bytes("<feed xmlns='http://www.w3.org/2005/Atom'><entry><id>a</id><title>Atom</title><published></published><updated>2026-11-28T15:30:00Z</updated></entry></feed>")).get(0).published==time,"Atom empty publication date falls back to updated");
  check(MainActivity.parse(bytes("{\"items\":[{\"id\":\"a\",\"title\":\"JSON\",\"date_published\":\"invalid\",\"date_modified\":\"2026-11-28T15:30:00Z\"}]}")).get(0).published==time,"JSON malformed publication date falls back to modified");
  check(MainActivity.parse(bytes("<rdf:RDF xmlns:rdf='http://www.w3.org/1999/02/22-rdf-syntax-ns#' xmlns:dc='http://purl.org/dc/elements/1.1/'><item><title>RDF</title><dc:date>2026-11-28T15:30:00Z</dc:date></item></rdf:RDF>")).get(0).published==time,"RDF namespaced date is retained");
  check(MainActivity.parse(bytes("<rss><channel><item><title>No date</title></item></channel></rss>")).get(0).published==0,"undated feed stays unknown rather than using import time");
  activity=(MainActivity)startActivitySync(new Intent().setClassName(getTargetContext(),"org.splatworks.rsssplat.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();set("readFilter","all");SQLiteDatabase db=(SQLiteDatabase)field("db");
  db.execSQL("INSERT OR REPLACE INTO feeds(id,url,title) VALUES(9700,'https://example.org/dates','Date examples')");
  db.execSQL("INSERT OR REPLACE INTO articles(id,feed_id,guid,title,body,url,published,star) VALUES(9701,9700,'dated','Date fixture: a dated article','An article with a publisher date.','https://example.org/dates/1',?,1)",new Object[]{time});
  db.execSQL("INSERT OR REPLACE INTO articles(id,feed_id,guid,title,body,url,published) VALUES(9702,9700,'undated','Date fixture: an undated article','No publisher date.','https://example.org/dates/2',0)");
  ui(()->{try{set("articleId",0L);set("selectedFeed",9700L);set("starred",false);set("search","");set("listPage",0);set("locale","en_US");show();}catch(Exception e){throw new RuntimeException(e);}});
  String date=activity.articleDate(time);check(date.contains("2026")&&date.contains("15:30")||date.contains("2026")&&date.contains("3:30"),"formatted timestamp includes year and local time");
  check(((TextView)entry(9701)).getText().toString().contains("\n"+date),"subscription entry displays timestamp under title");
  check(((TextView)entry(9702)).getText().toString().contains("Date unavailable"),"undated entry displays explicit fallback");
  check(entry(9701).getContentDescription().toString().contains(date),"date included in article accessibility name");
  ui(()->{try{set("selectedFeed",0L);set("searchOpen",true);set("search","Date fixture");show();}catch(Exception e){throw new RuntimeException(e);}});
  check(entry(9701)!=null&&((TextView)entry(9701)).getText().toString().contains(date),"all-feeds search result shows publisher date");
  check(entry(9702)!=null&&((TextView)entry(9702)).getText().toString().contains("Date unavailable"),"search does not invent dates for undated results");
  ui(()->{try{set("selectedFeed",9700L);show();}catch(Exception e){throw new RuntimeException(e);}});check(entry(9701)!=null&&((TextView)entry(9701)).getText().toString().contains(date),"subscription-scoped search also shows dates");
  ui(()->{try{set("selectedFeed",0L);set("starred",true);show();}catch(Exception e){throw new RuntimeException(e);}});check(entry(9701)!=null&&entry(9702)==null,"starred search preserves filter with visible date");
  ui(()->activity.openArticle(9701));check(((TextView)find(activity.getWindow().getDecorView(),"reader:date")).getText().toString().equals(date),"reading view displays same timestamp under heading");
  TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago"));String local=activity.articleDate(time);check(!local.equals(date)&&(local.contains("9:30")),"date display follows device time zone");
  ui(()->{try{set("locale","es");}catch(Exception e){throw new RuntimeException(e);}});check(!activity.articleDate(time).equals(local),"date format follows selected interface locale");
  check(activity.articleDate(Long.MAX_VALUE).equals("Date unavailable"),"out-of-range timestamp never overflows into a fake date");
  ui(()->activity.finish());result.putString("result","PASS: "+cases+" publisher-date and installed rendering checks");finish(0,result);
 }catch(Throwable e){result.putString("result","FAIL after "+cases+": "+e);finish(1,result);}finally{TimeZone.setDefault(original);}}
}
