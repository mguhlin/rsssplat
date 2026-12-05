package org.splatworks.rsssplat;
import android.app.*;import android.os.*;import android.content.*;import android.database.sqlite.*;import android.view.*;import android.widget.*;import java.lang.reflect.*;import java.nio.charset.StandardCharsets;import java.util.*;
/** Read filters and media discovery exercised in the installed native adapter. */
public class ReadingChecks extends Instrumentation {
 MainActivity activity;int cases;
 void check(boolean ok,String message){if(!ok)throw new AssertionError(message);cases++;Bundle b=new Bundle();b.putString("case",cases+": "+message);sendStatus(0,b);}
 Object field(String name)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
 void set(String name,Object value)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);f.set(activity,value);}
 void call(String name){try{Method m=MainActivity.class.getDeclaredMethod(name);m.setAccessible(true);m.invoke(activity);}catch(Exception e){throw new RuntimeException(e);}}
 View find(View v,String tag){if(tag.equals(v.getTag()))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int n=0;n<g.getChildCount();n++){View r=find(g.getChildAt(n),tag);if(r!=null)return r;}}return null;}
 View view(String tag){return find(activity.getWindow().getDecorView(),tag);}
 void ui(Runnable r){runOnMainSync(r);waitForIdleSync();}
 long scalar(SQLiteDatabase db,String sql){try(android.database.Cursor c=db.rawQuery(sql,null)){c.moveToFirst();return c.getLong(0);}}
 void select(long feed,String query,boolean stars){ui(()->{try{set("selectedFeed",feed);set("articleId",0L);set("search",query);set("starred",stars);call("show");}catch(Exception e){throw new RuntimeException(e);}});}
 void click(String action){ui(()->view("action:"+action).performClick());}
 void bulk(boolean read){ui(()->{try{Method scope=MainActivity.class.getDeclaredMethod("scope");scope.setAccessible(true);Object target=scope.invoke(activity);Method mark=MainActivity.class.getDeclaredMethod("markRange",target.getClass(),boolean.class);mark.setAccessible(true);mark.invoke(activity,target,read);call("show");}catch(Exception e){throw new RuntimeException(e);}});}
 void filter(int index){ui(()->((Spinner)view("reader:read-filter")).setSelection(index));}
 void startReader(){activity=(MainActivity)startActivitySync(new Intent().setClassName(getTargetContext(),"org.splatworks.rsssplat.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();}
 public void onCreate(Bundle b){super.onCreate(b);start();}
 public void onStart(){Bundle result=new Bundle();try{
  getTargetContext().getSharedPreferences("MainActivity",0).edit().remove("hideReadArticles").commit();startReader();
  check(field("readFilter").equals("unread"),"hide read defaults on for an existing installation");
  SQLiteDatabase db=(SQLiteDatabase)field("db");db.execSQL("INSERT OR REPLACE INTO feeds(id,url,title) VALUES(9900,'https://example.org/reading','Reading examples')");
  db.execSQL("INSERT OR REPLACE INTO articles(id,feed_id,guid,title,body,url,published,read,star) VALUES(99001,9900,'a','Unread episode','Podcast text','https://example.org/a',200,0,1),(99002,9900,'b','Read episode','Video text','https://example.org/b',100,1,1)");
  ui(()->{try{set("selectedFeed",9900L);set("articleId",0L);set("search","");set("starred",false);call("show");}catch(Exception e){throw new RuntimeException(e);}});
  check(view("entry:99001")!=null&&view("entry:99002")==null,"unread listing excludes read entries");check(((TextView)view("reader:entry-count")).getText().toString().startsWith("1 "),"unread count matches visible scope");
  ui(()->view("entry:99001").performClick());check(view("reader:body")!=null&&scalar(db,"SELECT read FROM articles WHERE id=99001")==1,"opening marks read immediately while keeping article visible");
  check((Long)field("READ_GRACE_MS")==180000L,"navigation grace is exactly three minutes");
  db.execSQL("INSERT OR REPLACE INTO articles(id,feed_id,guid,title,body,url,published,read,star) VALUES(99003,9900,'c','Next episode','Next text','https://example.org/c',50,0,1)");
  db.execSQL("UPDATE read_grace SET hide_after=1 WHERE article_id=99001");
  click("Next");check((Long)field("articleId")==99003L,"Next advances even after a long read");
  long remaining=scalar(db,"SELECT hide_after FROM read_grace WHERE article_id=99001")-System.currentTimeMillis();check(remaining>175000&&remaining<=180000,"leaving starts a full three-minute grace even after a long read");
  click("Previous");check((Long)field("articleId")==99001L,"Previous returns to the accidentally skipped entry");
  click("Next");ui(()->call("navigateBack"));check(view("entry:99001")!=null&&view("entry:99003")!=null&&view("entry:99002")==null,"recently opened read entries remain listed; older read entries stay hidden");
  check(scalar(db,"SELECT count(*) FROM articles WHERE feed_id=9900 AND read=0")==0,"grace entries do not inflate unread flags or subscription counts");
  select(9900L,"Unread episode",false);check(view("entry:99001")!=null&&view("entry:99003")==null,"search still scopes grace entries");select(9900L,"",true);db.execSQL("UPDATE articles SET star=0 WHERE id=99001");ui(()->call("show"));check(view("entry:99001")==null&&view("entry:99003")!=null,"star filter still scopes grace entries");db.execSQL("UPDATE articles SET star=1 WHERE id=99001");select(9900L,"",false);
  ui(()->activity.finish());startReader();select(9900L,"",false);check(view("entry:99001")!=null,"grace survives closing and reopening the reader");
  SQLiteDatabase reopened=(SQLiteDatabase)field("db");
  reopened.execSQL("UPDATE read_grace SET hide_after=? WHERE article_id=99001",new Object[]{System.currentTimeMillis()+1000});ui(()->call("show"));Thread.sleep(1400);waitForIdleSync();check(view("entry:99001")==null&&view("entry:99003")!=null,"timer hides expired entry without another navigation");
  check(((TextView)view("reader:entry-count")).getText().toString().startsWith("1 "),"displayed count follows grace expiry");
  ui(()->view("entry:99003").performClick());click("Mark unread");ui(()->call("navigateBack"));check(view("entry:99003")!=null&&scalar(reopened,"SELECT read FROM articles WHERE id=99003")==0,"explicit Mark unread cancels hiding and preserves the entry");
  filter(1);check(view("entry:99001")!=null&&view("entry:99002")!=null&&view("entry:99003")==null,"Read view retains expired entries and excludes explicit unread");filter(0);ui(()->view("entry:99003").performClick());click("Mark unread");click("Mark read");ui(()->call("navigateBack"));check(view("entry:99003")==null,"explicit Mark read dismisses immediately");
  filter(1);check(view("entry:99001")!=null&&view("entry:99002")!=null,"Read view finds read entries without Settings");filter(2);check(view("entry:99001")!=null&&view("entry:99002")!=null,"All view includes both states");
  filter(1);ui(()->view("entry:99001").performClick());ui(()->call("navigateBack"));filter(0);bulk(false);check(view("entry:99001")!=null&&scalar(reopened,"SELECT read FROM articles WHERE id=99001")==0&&scalar(reopened,"SELECT count(*) FROM read_grace WHERE article_id=99001")==0,"bulk Mark unread includes grace entries and cancels hiding");
  bulk(true);check(view("entry:99001")==null,"bulk Mark read dismisses unread entries immediately");
  filter(1);ui(()->view("entry:99001").performClick());ui(()->call("navigateBack"));filter(0);bulk(true);check(view("entry:99001")==null&&scalar(reopened,"SELECT read FROM articles WHERE id=99001")==1,"bulk Mark read dismisses grace entries that were already read");
  ui(()->{getTargetContext().getSharedPreferences("MainActivity",0).edit().putBoolean("hideReadArticles",false).commit();activity.finish();});startReader();check(field("readFilter").equals("all"),"hide-read off survives app restart");ui(()->{getTargetContext().getSharedPreferences("MainActivity",0).edit().remove("hideReadArticles").commit();activity.finish();});
  String html="<audio src='/download?id=1'></audio><video><source src='/movie.webm' type='video/webm'></video><iframe src='https://www.youtube.com/embed/abcdefghijk' title='Video'></iframe><iframe src='javascript:alert(1)'></iframe><a href='/a.mp3?token=x'>Podcast</a>";
  List<ArticleContent.Media> media=ArticleContent.media(html,"https://example.org/post");check(media.size()==4,"extensionless audio, video source, iframe and podcast link discovered; unsafe iframe rejected");
  check(!media.get(0).external&&media.get(0).url.equals("https://example.org/download?id=1"),"extensionless native audio retains query parameters");check(media.get(1).video&&!media.get(1).external,"WebM source routes to native video");check(media.get(2).external&&media.get(2).url.equals("https://www.youtube.com/watch?v=abcdefghijk"),"YouTube iframe has a usable watch URL");
  check(ArticleContent.media("<audio></audio><iframe src=''></iframe>","https://example.org/post").isEmpty(),"missing media sources never use the article page as a file");
  check(ArticleContent.watchURL("https://player.vimeo.com/video/12345").equals("https://vimeo.com/12345"),"Vimeo embed converts to watch page");
  String rss="<rss><channel><item><title>Podcast</title><description><![CDATA[<iframe src='https://www.youtube.com/embed/abcdefghijk'></iframe>]]></description><enclosure url='https://example.org/download?id=1' type='audio/mpeg'/></item></channel></rss>";
  check(ArticleContent.media(MainActivity.parse(rss.getBytes(StandardCharsets.UTF_8)).get(0).html,"https://example.org/").size()==2,"feed parsing retains iframe and extensionless enclosure");
  result.putString("result","PASS: "+cases+" read-filter/media checks");finish(0,result);
 }catch(Throwable e){result.putString("result","FAIL after "+cases+": "+e);finish(1,result);}}
}
