package org.splatworks.rsssplat;

import android.app.*;
import android.os.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.graphics.Color;
import android.net.Uri;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import org.w3c.dom.*;
import javax.xml.parsers.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Native Android reader. No WebView, JavaScript bridge, account or analytics SDK. */
public class MainActivity extends Activity {
 private static final String privacyPolicyURL="https://mguhlin.github.io/rsssplat/privacy-policy.html";
 private SQLiteDatabase db;
 private LinearLayout root,body;
 private TextView status;
 private ExecutorService worker=Executors.newSingleThreadExecutor();
 private volatile HttpURLConnection activeConnection;
 private volatile boolean stopped=false;
 private boolean busy=false,starred=false,resumed=false;
 private long selectedFeed=0,articleId=0;
 private String search="",locale="en_US";
 private JSONObject strings=new JSONObject();
 private File packs;
 private long pageGeneration;
 private int listPage;
 private AssetCache imageCache;
 private final ThreadPoolExecutor imageWorker=new ThreadPoolExecutor(2,2,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<Runnable>(32));
 private MediaController player;
 private UpdateController updater;
 private SyncController sync;
 private static final int IMPORT=41,EXPORT=42,LANGUAGE=43,MEDIA=44,SYNC_FILE=45,SYNC_CREATE=46,MAX_BYTES=4*1024*1024;
 private final int purple=Color.rgb(124,58,237),ink=Color.rgb(15,23,42);

 @Override public void onCreate(Bundle state){
  super.onCreate(state);
  packs=new File(getFilesDir(),"languages");packs.mkdirs();
  seedLanguages();
  db=openOrCreateDatabase("reader.db",MODE_PRIVATE,null);
  db.enableWriteAheadLogging();db.execSQL("PRAGMA synchronous=FULL");
  db.execSQL("CREATE TABLE IF NOT EXISTS feeds(id INTEGER PRIMARY KEY,url TEXT UNIQUE NOT NULL,title TEXT NOT NULL,folder TEXT NOT NULL DEFAULT '')");
  db.execSQL("CREATE TABLE IF NOT EXISTS articles(id INTEGER PRIMARY KEY,feed_id INTEGER NOT NULL,guid TEXT NOT NULL,title TEXT NOT NULL,body TEXT NOT NULL,url TEXT NOT NULL,read INTEGER NOT NULL DEFAULT 0,star INTEGER NOT NULL DEFAULT 0,UNIQUE(feed_id,guid))");
  db.execSQL("CREATE TABLE IF NOT EXISTS article_content(article_id INTEGER PRIMARY KEY,html TEXT NOT NULL)");
  db.execSQL("CREATE TABLE IF NOT EXISTS read_undo(article_id INTEGER PRIMARY KEY,previous_read INTEGER NOT NULL,next_read INTEGER NOT NULL)");
  boolean hasPublished=false;try(Cursor columns=db.rawQuery("PRAGMA table_info(articles)",null)){while(columns.moveToNext())if(columns.getString(1).equals("published"))hasPublished=true;}if(!hasPublished)db.execSQL("ALTER TABLE articles ADD COLUMN published INTEGER NOT NULL DEFAULT 0");
  imageCache=new AssetCache(new File(getFilesDir(),"article-images"),64L*1024*1024);
  player=new MediaController(this);updater=new UpdateController(this);sync=new SyncController(this,db);
  locale=getPreferences(0).getString("locale","en_US");loadLanguage();
  if(state!=null){selectedFeed=state.getLong("feed");articleId=state.getLong("article");starred=state.getBoolean("starred");search=state.getString("search","");}
  if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,()->navigateBack());
  show();player.restore(state);sync.onOpen();
 }
 private void navigateBack(){if(articleId!=0){articleId=0;show();}else finish();}
 @Override public void onBackPressed(){navigateBack();}
 @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putLong("feed",selectedFeed);b.putLong("article",articleId);b.putBoolean("starred",starred);b.putString("search",search);if(player!=null)player.save(b);}
 @Override protected void onResume(){super.onResume();resumed=true;if(sync!=null)sync.onOpen();}
 @Override protected void onPause(){resumed=false;if(player!=null)player.pause();super.onPause();}
 @Override public void onDestroy(){stopped=true;if(player!=null)player.close();if(updater!=null)updater.close();if(sync!=null)sync.close();if(imageCache!=null)imageCache.close();imageWorker.shutdownNow();if(activeConnection!=null)activeConnection.disconnect();worker.shutdownNow();if(db!=null)db.close();super.onDestroy();}
 private void seedLanguages(){
  boolean initial=!getPreferences(0).getBoolean("packsSeeded",false);try{
   JSONObject history;try(InputStream input=getAssets().open("language-history.json")){history=new JSONObject(new String(read(input,64*1024),StandardCharsets.UTF_8));}
   for(String name:getAssets().list("languages")){if(!name.matches("[a-z]{2}\\.json"))continue;File target=new File(packs,name);boolean managed=initial;
    if(!initial&&target.isFile()){JSONArray hashes=history.optJSONArray(name.substring(0,2));if(hashes!=null){String hash=UpdateController.sha256(target);for(int n=0;n<hashes.length();n++)if(hash.equals(hashes.getString(n)))managed=true;}}
    if(!managed)continue;File temp=new File(packs,name+".tmp");try(InputStream in=getAssets().open("languages/"+name);FileOutputStream out=new FileOutputStream(temp)){copy(in,out,512*1024);out.getFD().sync();}if(!temp.renameTo(target))throw new IOException("Could not update language pack");
   }if(initial)getPreferences(0).edit().putBoolean("packsSeeded",true).apply();
  }catch(Exception e){notice("Some language packs could not be loaded.");}
 }
 private void loadLanguage(){strings=new JSONObject();if(!locale.matches("[a-z]{2}"))return;try(InputStream in=new FileInputStream(new File(packs,locale+".json"))){JSONObject p=new JSONObject(new String(read(in,512*1024),StandardCharsets.UTF_8));if(p.getString("code").equals(locale))strings=p.getJSONObject("strings");}catch(Exception ignored){locale="en_US";}}
 String t(String s){return strings.optString(s,s);}
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 TextView label(String value,int size){TextView v=new TextView(this);v.setText(value);v.setTextColor(ink);v.setTextSize(size);v.setPadding(dp(8),dp(8),dp(8),dp(8));return v;}
 Button button(String text,Runnable action){Button b=new Button(this);b.setText(t(text));b.setAllCaps(false);b.setMinHeight(dp(48));b.setTextColor(purple);android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(Color.WHITE);bg.setCornerRadius(dp(8));bg.setStroke(dp(1),0xffddd6fe);b.setBackground(bg);b.setElevation(0);b.setOnFocusChangeListener((v,focused)->{bg.setStroke(dp(focused?2:1),focused?purple:0xffddd6fe);bg.setColor(focused?0xfff5f3ff:Color.WHITE);});b.setOnClickListener(v->{try{action.run();}catch(RuntimeException e){notice("This action could not be completed. Your saved data is still available.");}});return b;}
 private LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.HORIZONTAL);return r;}
 private void addRow(LinearLayout parent,Button...buttons){LinearLayout r=row();for(Button b:buttons){LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(0,-2,1);layout.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(b,layout);}parent.addView(r);}
 private void installView() {
  SwipeFrame frame = new SwipeFrame(this, direction -> { if (articleId != 0) navigateArticle(direction); else navigateSubscription(direction); });
  frame.setLayoutDirection(root.getLayoutDirection()); frame.addView(root); setContentView(frame);
 }
 boolean foreground(){return resumed && alive();}
 boolean alive() { return !stopped && !isFinishing() && !isDestroyed(); }
 private void show() {
  if(sync!=null)sync.flushPosition();pageGeneration++; imageCache.cancel(); imageWorker.getQueue().clear();
  root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Color.WHITE);root.setLayoutDirection((locale.equals("ar")||locale.equals("ur"))?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
  root.setOnApplyWindowInsetsListener((v,insets)->{int top,bottom;if(Build.VERSION.SDK_INT>=30){android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());top=i.top;bottom=i.bottom;}else{top=insets.getSystemWindowInsetTop();bottom=insets.getSystemWindowInsetBottom();}v.setPadding(0,top,0,bottom);return insets;});
  LinearLayout band=row();int[] colors={0xff7c3aed,0xffa855f7,0xfff97316,0xffef4444,0xff22c55e,0xfffacc15};for(int color:colors){View v=new View(this);v.setBackgroundColor(color);band.addView(v,new LinearLayout.LayoutParams(0,dp(5),1));}root.addView(band);
  TextView title=label("RSSSplat",24);title.setTextColor(purple);title.setTypeface(null,1);root.addView(title);
  if(articleId!=0){articleScreen();installView();return;}
  addRow(root,button("Add a new Feed",()->addFeedDialog()),button("Refresh feeds",()->refresh()),button("Settings",()->settings()));
  addRow(root,button("All Items",()->{selectedFeed=0;starred=false;listPage=0;show();}),button("Starred Items",()->{selectedFeed=0;starred=true;listPage=0;show();}),button("Subscriptions",()->feedList()));
  TextView current=label(scopeName(),18);current.setTypeface(null,1);root.addView(current);
  addRow(root,button("Previous feed",()->navigateSubscription(-1)),button("Next feed",()->navigateSubscription(1)));
  EditText query=new EditText(this);query.setSingleLine(true);query.setFilters(new InputFilter[]{new InputFilter.LengthFilter(250)});query.setText(search);query.setHint(t("Search articles"));query.setContentDescription(t("Search articles"));root.addView(query);
  query.setOnTouchListener((v,e)->{v.getParent().requestDisallowInterceptTouchEvent(true);return false;});
  status=label(busy?t("Working…"):"",14);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);root.addView(status);
  try(Cursor count=db.rawQuery("SELECT count(*) FROM read_undo",null)){if(count.moveToFirst()&&count.getInt(0)>0)root.addView(button("Undo read changes",()->undoReadChanges()));}
  if(sync!=null)sync.addContinueButton(root);
  ScrollView scroll=new ScrollView(this);body=new LinearLayout(this);body.setOrientation(1);scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));installView();renderArticles();
  query.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){search=s.toString();listPage=0;renderArticles();}public void afterTextChanged(Editable e){}});
 }
 private static final class Scope {
  final String where; final String[] args;
  Scope(String where,String[] args){this.where=where;this.args=args;}
  Scope and(String clause,String... extra){ArrayList<String> values=new ArrayList<>(Arrays.asList(args));values.addAll(Arrays.asList(extra));return new Scope(where+" AND "+clause,values.toArray(new String[0]));}
 }
 private Scope scope(){String where="(title LIKE ? OR body LIKE ?)";ArrayList<String> args=new ArrayList<>();args.add("%"+search+"%");args.add("%"+search+"%");if(selectedFeed!=0){where+=" AND feed_id=?";args.add(""+selectedFeed);}if(starred)where+=" AND star=1";return new Scope(where,args.toArray(new String[0]));}
 private String scopeName(){if(selectedFeed==0)return t(starred?"Starred Items":"All Items");try(Cursor c=db.rawQuery("SELECT title,folder FROM feeds WHERE id=?",new String[]{""+selectedFeed})){if(c.moveToFirst())return(c.getString(1).isEmpty()?"":c.getString(1)+" / ")+c.getString(0);}return t("Subscriptions");}
 private long published(long id){try(Cursor c=db.rawQuery("SELECT published FROM articles WHERE id=?",new String[]{""+id})){return c.moveToFirst()?c.getLong(0):0;}}
 private long count(Scope scope){try(Cursor c=db.rawQuery("SELECT count(*) FROM articles WHERE "+scope.where,scope.args)){return c.moveToFirst()?c.getLong(0):0;}}
 private void renderArticles(){
  if(body==null)return;body.removeAllViews();Scope scope=scope();long total=count(scope);if(listPage*100>=total)listPage=Math.max(0,(int)(total-1)/100);
  try(Cursor c=db.query("articles",new String[]{"id","title","read","star"},scope.where,scope.args,null,null,"published DESC,id DESC","100 OFFSET "+listPage*100)){
   while(c.moveToNext()){
    final long id=c.getLong(0);String name=(c.getInt(3)==1?"★ ":"")+c.getString(1);Button b=button(name,()->openArticle(id));b.setText(name);b.setTextColor(ink);b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);b.setTypeface(null,c.getInt(2)==0?1:0);b.setContentDescription(name+". "+t(c.getInt(2)==0?"Unread":"Read"));b.setOnLongClickListener(v->{articleActions(id);return true;});body.addView(b,new LinearLayout.LayoutParams(-1,-2));
   }
  }
  if(total==0)body.addView(label(t("No matching entries. Add a feed or refresh your subscriptions."),18));
  if(total>100){body.addView(label(t("Entries:")+" "+(listPage*100+1)+"–"+Math.min((listPage+1)*100,total)+" / "+total,14));Button previous=button("Previous page",()->{listPage--;renderArticles();((ScrollView)body.getParent()).fullScroll(View.FOCUS_UP);});previous.setEnabled(listPage>0);Button next=button("Next page",()->{listPage++;renderArticles();((ScrollView)body.getParent()).fullScroll(View.FOCUS_UP);});next.setEnabled((listPage+1)*100<total);addRow(body,previous,next);}
 }
 private void setRead(long id,boolean value){db.beginTransaction();try{db.execSQL("UPDATE articles SET read=? WHERE id=?",new Object[]{value?1:0,id});db.execSQL("DELETE FROM read_undo WHERE article_id=?",new Object[]{id});if(sync!=null)sync.articleChanged(id);db.setTransactionSuccessful();}finally{db.endTransaction();}}
 void openArticle(long id){boolean placeholder=false;try(Cursor c=db.rawQuery("SELECT body FROM articles WHERE id=?",new String[]{""+id})){placeholder=c.moveToFirst()&&c.getString(0).equals(SyncController.PLACEHOLDER);}articleId=id;if(placeholder){show();runJob(()->refreshEntry(id),()->{if(articleId==id&&!isPlaceholder(id)){setRead(id,true);if(sync!=null)sync.opened(id,sync.positionFor(id));}},null);}else{setRead(id,true);show();if(sync!=null)sync.opened(id,sync.positionFor(id));}}
 private boolean isPlaceholder(long id){try(Cursor c=db.rawQuery("SELECT body FROM articles WHERE id=?",new String[]{""+id})){return c.moveToFirst()&&c.getString(0).equals(SyncController.PLACEHOLDER);}}
 void refreshEntry(long id)throws Exception{try(Cursor c=db.rawQuery("SELECT f.id,f.url FROM articles a JOIN feeds f ON f.id=a.feed_id WHERE a.id=?",new String[]{""+id})){if(c.moveToFirst())saveEntries(c.getLong(0),parse(fetch(c.getString(1))));}}

 void navigateArticle(int direction){long published=published(articleId);Scope next=scope().and(direction>0?"(published,id)<(?,?)":"(published,id)>(?,?)",""+published,""+articleId);try(Cursor c=db.query("articles",new String[]{"id"},next.where,next.args,null,null,direction>0?"published DESC,id DESC":"published ASC,id ASC","1")){if(c.moveToFirst())openArticle(c.getLong(0));else notice(t(direction>0?"No next article":"No previous article"));}}
 void navigateSubscription(int direction){ArrayList<Long> ids=new ArrayList<>();ids.add(0L);try(Cursor c=db.rawQuery("SELECT id FROM feeds ORDER BY folder COLLATE NOCASE,title COLLATE NOCASE,id",null)){while(c.moveToNext())ids.add(c.getLong(0));}int index=ids.indexOf(selectedFeed),next=index+direction;if(next<0||next>=ids.size()){notice(t(direction>0?"No next subscription":"No previous subscription"));return;}selectedFeed=ids.get(next);articleId=0;starred=false;listPage=0;show();}
 private void articleActions(long id){String[] keys={"Mark read","Mark unread","Mark this and above read","Mark this and below read","Mark this and above unread","Mark this and below unread","Share"};String[] labels=new String[keys.length];for(int n=0;n<keys.length;n++)labels[n]=t(keys[n]);String title="";try(Cursor c=db.rawQuery("SELECT title FROM articles WHERE id=?",new String[]{""+id})){if(c.moveToFirst())title=c.getString(0);}
  new AlertDialog.Builder(this).setTitle(title).setItems(labels,(dialog,n)->{if(n<2){setRead(id,n==0);show();}else if(n==6)shareArticle(id);else confirmRange(id,n==2||n==4,n==2||n==3);}).setNegativeButton(t("Cancel"),null).show();
 }
 private void confirmRange(long anchor,boolean above,boolean read){Scope target=scope().and(above?"(published,id)>=(?,?)":"(published,id)<=(?,?)",""+published(anchor),""+anchor);long total=count(target);if(total==0){notice(t("No matching entries"));return;}String action=above?(read?"Mark this and above read":"Mark this and above unread"):(read?"Mark this and below read":"Mark this and below unread");new AlertDialog.Builder(this).setTitle(t(action)).setMessage(t("Entries affected:")+" "+total+"\n"+scopeName()+"\n"+t("Includes this entry and matching entries on other pages.")).setPositiveButton(t("Confirm"),(d,w)->job(()->markRange(target,read),t("Reading state saved"))).setNegativeButton(t("Cancel"),null).show();}
 private void markRange(Scope target,boolean read){db.beginTransaction();try{db.delete("read_undo",null,null);ArrayList<Object> args=new ArrayList<>();args.add(read?1:0);args.addAll(Arrays.asList(target.args));args.add(read?1:0);db.execSQL("INSERT INTO read_undo(article_id,previous_read,next_read) SELECT id,read,? FROM articles WHERE "+target.where+" AND read<>?",args.toArray());db.execSQL("UPDATE articles SET read=? WHERE id IN (SELECT article_id FROM read_undo)",new Object[]{read?1:0});if(sync!=null)sync.changedIDs("SELECT article_id FROM read_undo");db.setTransactionSuccessful();}finally{db.endTransaction();}}
 private void undoReadChanges(){job(()->{db.beginTransaction();try{db.execSQL("UPDATE articles SET read=(SELECT previous_read FROM read_undo WHERE article_id=articles.id) WHERE id IN (SELECT article_id FROM read_undo) AND read=(SELECT next_read FROM read_undo WHERE article_id=articles.id)");if(sync!=null)sync.changedIDs("SELECT article_id FROM read_undo");db.delete("read_undo",null,null);db.setTransactionSuccessful();}finally{db.endTransaction();}},t("Reading state restored"));}
 static Intent shareIntent(String title,String url){if(title.length()>1000)title=title.substring(0,1000);String safe=ArticleContent.shareURL(url);if(safe.isEmpty())throw new IllegalArgumentException("This entry has no shareable web link.");return new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,safe).putExtra(Intent.EXTRA_SUBJECT,title).putExtra(Intent.EXTRA_TITLE,title);}
 private void shareArticle(long id){try(Cursor c=db.rawQuery("SELECT title,url FROM articles WHERE id=?",new String[]{""+id})){if(c.moveToFirst())try{startActivity(Intent.createChooser(shareIntent(c.getString(0),c.getString(1)),t("Share")));}catch(Exception e){notice(e.getMessage());}}}
 private void articleScreen(){
  try(Cursor c=db.rawQuery("SELECT a.title,a.body,a.url,a.star,a.read,coalesce(h.html,''),f.url FROM articles a JOIN feeds f ON f.id=a.feed_id LEFT JOIN article_content h ON h.article_id=a.id WHERE a.id=?",new String[]{""+articleId})){
   if(!c.moveToFirst()){articleId=0;show();return;}String title=c.getString(0),text=c.getString(1),url=c.getString(2),html=c.getString(5),base=url.isEmpty()?c.getString(6):url;boolean star=c.getInt(3)==1,read=c.getInt(4)==1;
   addRow(root,button("Back to list",()->{articleId=0;show();}),button("Share",()->shareArticle(articleId)),button(read?"Mark unread":"Mark read",()->{setRead(articleId,!read);show();}));
   addRow(root,button("Previous",()->navigateArticle(-1)),button(star?"Unstar":"Star",()->{db.beginTransaction();try{db.execSQL("UPDATE articles SET star=? WHERE id=?",new Object[]{star?0:1,articleId});if(sync!=null)sync.articleChanged(articleId);db.setTransactionSuccessful();}finally{db.endTransaction();}show();}),button("Next",()->navigateArticle(1)));
   ScrollView scroll=new ScrollView(this);LinearLayout content=new LinearLayout(this);content.setOrientation(1);TextView heading=label(title,24);heading.setTextIsSelectable(true);content.addView(heading);content.addView(button("Open original",()->external(url)));
   for(ArticleContent.Block block:ArticleContent.blocks(html,text,base)){
    if(block.source.isEmpty()){
     SpannableStringBuilder styled=new SpannableStringBuilder(block.text);for(android.text.style.URLSpan link:styled.getSpans(0,styled.length(),android.text.style.URLSpan.class)){int start=styled.getSpanStart(link),end=styled.getSpanEnd(link);String safe=ArticleContent.assetURL(link.getURL(),base,false);styled.removeSpan(link);if(!safe.isEmpty())styled.setSpan(new android.text.style.ClickableSpan(){public void onClick(View v){external(safe);}},start,end,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}
     TextView article=label("",18);article.setText(styled);article.setTextIsSelectable(true);article.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());article.setLineSpacing(dp(4),1.1f);content.addView(article);
    }else addImage(content,block);
   }
   if(html.isEmpty()&&text.indexOf('\ufffc')>=0)content.addView(label(t("Refresh feeds once to recover images in older saved entries."),15));
   for(ArticleContent.Media media:ArticleContent.media(html,base))content.addView(button(t("Play in app")+": "+media.title,()->player.open(media.url,media.title,media.video)));
   scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));final long open=articleId;scroll.setOnScrollChangeListener((v,x,y,oldX,oldY)->{if(sync!=null&&articleId==open&&!Boolean.TRUE.equals(scroll.getTag())){float fraction=(float)y/Math.max(1,content.getHeight()-scroll.getHeight());sync.opened(open,fraction);}});if(sync!=null)sync.restorePosition(scroll,content,articleId);
  }
 }
 private void addImage(LinearLayout content,ArticleContent.Block block){
  LinearLayout imageBox=new LinearLayout(this);imageBox.setOrientation(1);TextView message=label(t("Loading image…"),14);imageBox.addView(message);content.addView(imageBox);ImageView view=new ImageView(this);view.setAdjustViewBounds(true);view.setScaleType(ImageView.ScaleType.FIT_CENTER);view.setContentDescription(block.alt.isEmpty()?t("Article image"):block.alt);view.setMaxHeight(dp(1200));final long generation=pageGeneration;java.util.concurrent.atomic.AtomicBoolean requested=new java.util.concurrent.atomic.AtomicBoolean();
  Runnable load=()->{message.setText(t("Loading image…"));try{imageWorker.execute(()->{try{File file=imageCache.obtain(block.source,3*1024*1024,(requested.get()||getPreferences(0).getBoolean("loadImages",true)),(a,b)->{});android.graphics.Bitmap bitmap=ArticleContent.bitmap(file);runOnUiThread(()->{if(!alive()||generation!=pageGeneration){bitmap.recycle();return;}imageBox.removeAllViews();view.setImageBitmap(bitmap);imageBox.addView(view,new LinearLayout.LayoutParams(-1,-2));if(!block.alt.isEmpty())imageBox.addView(label(block.alt,14));});}catch(Exception e){runOnUiThread(()->{if(!alive()||generation!=pageGeneration)return;message.setText(t("Image unavailable. Tap to retry.")+(block.alt.isEmpty()?"":" "+block.alt));});}});}catch(RejectedExecutionException e){message.setText(t("Image unavailable. Tap to retry."));}};
  message.setMinHeight(dp(48));message.setFocusable(true);message.setOnClickListener(v->{requested.set(true);load.run();});message.setContentDescription(t("Image unavailable. Tap to retry."));load.run();
 }
 private void feedList(){ArrayList<Long> ids=new ArrayList<>();ArrayList<String> names=new ArrayList<>();try(Cursor c=db.rawQuery("SELECT f.id,f.title,f.folder,(SELECT count(*) FROM articles a WHERE a.feed_id=f.id AND a.read=0) FROM feeds f ORDER BY folder COLLATE NOCASE,title COLLATE NOCASE,id",null)){while(c.moveToNext()){ids.add(c.getLong(0));names.add((c.getString(2).isEmpty()?"":c.getString(2)+" / ")+c.getString(1)+" · "+c.getInt(3)+" "+t("Unread"));}}
  new AlertDialog.Builder(this).setTitle(t("Subscriptions")).setItems(names.toArray(new String[0]),(d,n)->{selectedFeed=ids.get(n);starred=false;listPage=0;show();}).setNegativeButton(t("Close"),null).show();}
 private void addFeedDialog(){EditText url=new EditText(this);url.setHint("https://…/feed.xml");url.setInputType(17);url.setSingleLine(true);new AlertDialog.Builder(this).setTitle(t("Add a new Feed")).setView(url).setPositiveButton(t("Save"),(d,w)->job(()->{String u=validUrl(url.getText().toString().trim()).toString();List<Entry> entries=parse(fetch(u));db.execSQL("INSERT OR IGNORE INTO feeds(url,title) VALUES(?,?)",new Object[]{u,new URL(u).getHost()});long id;try(Cursor c=db.rawQuery("SELECT id FROM feeds WHERE url=?",new String[]{u})){c.moveToFirst();id=c.getLong(0);}saveEntries(id,entries);},"Feed saved")).setNegativeButton(t("Cancel"),null).show();}
 private void refresh(){job(()->{ArrayList<String[]> feeds=new ArrayList<>();try(Cursor c=db.rawQuery("SELECT id,url FROM feeds",null)){while(c.moveToNext())feeds.add(new String[]{c.getString(0),c.getString(1)});}int failures=0;for(String[] f:feeds){if(Thread.currentThread().isInterrupted())throw new IOException("Cancelled");try{saveEntries(Long.parseLong(f[0]),parse(fetch(f[1])));}catch(Exception e){failures++;}}if(failures>0)throw new IOException(failures+" feed(s) failed; saved articles remain available.");},"Refresh complete");}
 void job(Work action,String done){runJob(action,null,done);}
 void runJob(Work action,Runnable success,String done){if(busy){notice(t("An operation is already running."));return;}busy=true;if(status!=null)status.setText(t("Working…"));worker.execute(()->{String error=null;try{action.run();}catch(Exception e){error=e.getMessage()==null?"Operation failed":e.getMessage();}final String failure=error;runOnUiThread(()->{if(!alive())return;busy=false;if(failure!=null){show();notice(failure);}else{if(success!=null)success.run();show();if(done!=null&&!done.isEmpty())notice(done);}if(sync!=null)sync.schedule();});});}
 interface Work{void run()throws Exception;}
 void notice(String text){if(!stopped)Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
 boolean isWorking(){return busy;}
 void openSyncedArticle(long id){try(Cursor c=db.rawQuery("SELECT feed_id FROM articles WHERE id=?",new String[]{""+id})){if(c.moveToFirst())selectedFeed=c.getLong(0);}starred=false;search="";openArticle(id);}
 private void settings(){
  LinearLayout view=new LinearLayout(this);view.setOrientation(1);addRow(view,button("Import OPML",()->pick(IMPORT,"text/*")),button("Export OPML",()->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("text/x-opml");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_TITLE,"rsssplat-subscriptions.opml");startActivityForResult(i,EXPORT);}));
  view.addView(button("Get Miguel’s Reads",()->getMiguelReads()));
  view.addView(button("Check for updates",()->updater.check()));
  view.addView(button("Open media file",()->pick(MEDIA,"audio/*")));
  view.addView(button("Clear media cache",()->{try{player.clear();notice(t("Media cache cleared"));}catch(Exception e){notice("Could not clear all cached media.");}}));
  view.addView(button("Clear image cache",()->{try{imageCache.clear();notice(t("Image cache cleared"));}catch(Exception e){notice("Could not clear all cached images.");}}));
  CheckBox images=new CheckBox(this);images.setText(t("Load remote article images"));images.setChecked(getPreferences(0).getBoolean("loadImages",true));images.setOnCheckedChangeListener((b,checked)->getPreferences(0).edit().putBoolean("loadImages",checked).apply());view.addView(images);
  sync.addSettings(view);
  try{view.addView(label(t("Version")+" "+getPackageManager().getPackageInfo(getPackageName(),0).versionName,14));}catch(Exception ignored){}
  ArrayList<String> codes=new ArrayList<>(),names=new ArrayList<>();codes.add("en_US");names.add("English");File[] files=packs.listFiles();if(files!=null)for(File f:files){if(!f.getName().matches("[a-z]{2}\\.json"))continue;try(InputStream in=new FileInputStream(f)){JSONObject p=new JSONObject(new String(read(in,512*1024),StandardCharsets.UTF_8));codes.add(p.getString("code"));names.add(p.getString("name"));}catch(Exception ignored){}}
  view.addView(button("Interface language",()->new AlertDialog.Builder(this).setTitle(t("Interface language")).setItems(names.toArray(new String[0]),(d,n)->{locale=codes.get(n);getPreferences(0).edit().putString("locale",locale).apply();loadLanguage();show();}).show()));
  view.addView(button("Load Locale File",()->pick(LANGUAGE,"application/json")));
  view.addView(button("Remove language pack",()->{if(codes.size()==1)return;new AlertDialog.Builder(this).setTitle(t("Remove language pack")).setItems(names.subList(1,names.size()).toArray(new String[0]),(d,n)->{if(!new File(packs,codes.get(n+1)+".json").delete()){notice("Could not remove pack");return;}if(locale.equals(codes.get(n+1))){locale="en_US";getPreferences(0).edit().putString("locale",locale).apply();loadLanguage();show();}notice("Pack removed");}).show();}));
  view.addView(button("Privacy",()->new AlertDialog.Builder(this).setTitle(t("Privacy")).setMessage("RSSSplat stores subscriptions, article text, read/star state, images and media privately on this device. Feed, image and media hosts receive requests when content is loaded. Saved content works offline. Check for updates reads GitHub release metadata and can open its public download page; it never downloads or installs APKs; Get Miguel’s Reads downloads the featured OPML. Sharing sends the selected link to the app you choose. Optional shared-file sync is off by default. When connected, subscriptions, article headers, reading state and positions go to your chosen document provider; article bodies and media stay local. No analytics, ads or RSSSplat account. Android backup and transfer are excluded by app rules; device behavior can vary. Erasing local data disconnects sync but cannot erase exported, shared or provider copies or guarantee forensic erasure. Android uses native Java; desktop uses Go/Wails. Desktop rules and math rendering remain desktop features.").setPositiveButton(t("Close"),null).setNeutralButton("Online policy",(d,w)->external(privacyPolicyURL)).show()));
  view.addView(button("Erase All Local Data",()->new AlertDialog.Builder(this).setTitle(t("Erase All Local Data")).setMessage("Delete subscriptions, saved articles and reading state? Export OPML first if needed.").setPositiveButton(t("Delete"),(d,w)->eraseLocalData()).setNegativeButton(t("Cancel"),null).show()));
  ScrollView settingsScroll=new ScrollView(this);settingsScroll.addView(view);view.setLayoutDirection(root.getLayoutDirection());new AlertDialog.Builder(this).setTitle(t("Settings")).setView(settingsScroll).setPositiveButton(t("Close"),null).show();
 }
 void eraseLocalData(){
  if(busy){notice("Wait for the active operation to finish.");return;}
  // Revoke sync and pending work before deleting any records. Cache I/O must not skip revocation.
  pageGeneration++;imageCache.cancel();imageWorker.getQueue().clear();
  try{sync.clear();}catch(Exception error){notice("Could not finish disconnecting sync. Local records were kept; retry erasing.");return;}
  try{updater.clear();}catch(Exception error){notice("Update cleanup needs retry; verified update access was revoked.");}
  db.beginTransaction();try{db.delete("article_content",null,null);db.delete("read_undo",null,null);db.delete("articles",null,null);db.delete("feeds",null,null);db.setTransactionSuccessful();}catch(Exception error){notice("Could not erase the database. Sync is disconnected; retry erasing.");return;}finally{db.endTransaction();}
  boolean cacheFailure=false;try{imageCache.clear();}catch(Exception error){cacheFailure=true;}
  try{player.clear();}catch(Exception error){cacheFailure=true;}
  articleId=0;selectedFeed=0;listPage=0;search="";starred=false;show();
  if(cacheFailure)notice("Subscriptions and reading state were erased and sync disconnected. Some cached files remain; retry cache cleanup.");else notice(t("Local data erased"));
 }
 private void pick(int request,String type){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(type);if(request==IMPORT){i.setType("*/*");i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"text/xml","text/x-opml","application/xml","application/octet-stream"});}if(request==MEDIA){i.setType("*/*");i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"audio/*","video/*","application/ogg"});}startActivityForResult(i,request);}
 @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;Uri uri=data.getData();if(!"content".equals(uri.getScheme())){notice("Choose a document provider file.");return;}if(request==SYNC_FILE||request==SYNC_CREATE){sync.selected(uri,data.getFlags(),request==SYNC_CREATE);return;}if(request==MEDIA){player.openDocument(uri);return;}if(!"content".equals(uri.getScheme())){notice("Choose a document provider file.");return;}job(()->{
  if(request==IMPORT){try(InputStream in=getContentResolver().openInputStream(uri)){String message=importSubscriptions(read(in,MAX_BYTES));runOnUiThread(()->notice(message));}}
  else if(request==EXPORT){StringBuilder b=new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><opml version=\"2.0\"><head><title>RSSSplat</title></head><body>");try(Cursor c=db.rawQuery("SELECT url,title,folder FROM feeds",null)){while(c.moveToNext()){String folder=c.getString(2);if(!folder.isEmpty())b.append("<outline text=\"").append(escape(folder)).append("\">");b.append("<outline type=\"rss\" text=\"").append(escape(c.getString(1))).append("\" xmlUrl=\"").append(escape(c.getString(0))).append("\"/>");if(!folder.isEmpty())b.append("</outline>");}}b.append("</body></opml>");try(OutputStream out=getContentResolver().openOutputStream(uri,"w")){if(out==null)throw new IOException("Provider refused output");out.write(b.toString().getBytes(StandardCharsets.UTF_8));out.flush();}catch(Exception e){throw new IOException("Export failed; provider document may be incomplete. Try a new file.",e);}}
  else if(request==LANGUAGE){JSONObject pack;try(InputStream in=getContentResolver().openInputStream(uri)){String raw=new String(read(in,512*1024),StandardCharsets.UTF_8);jsonDepth(raw);pack=new JSONObject(raw);}String code=pack.getString("code"),dir=pack.getString("direction");if(!code.matches("[a-z]{2}")||code.equals("en")||(!dir.equals("ltr")&&!dir.equals("rtl"))||pack.getString("name").length()>80)throw new IOException("Invalid language pack");JSONObject dict=pack.getJSONObject("strings");Iterator<String> keys=dict.keys();while(keys.hasNext()){String k=keys.next();if(!(dict.get(k) instanceof String))throw new IOException("Pack values must be text");}File target=new File(packs,code+".json"),temp=new File(packs,code+".tmp");try(FileOutputStream out=new FileOutputStream(temp)){out.write(pack.toString().getBytes(StandardCharsets.UTF_8));out.getFD().sync();}if(!temp.renameTo(target))throw new IOException("Could not install pack");}
 },"Done");}
 private static String escape(String s){return s.replace("&","&amp;").replace("\"","&quot;").replace("<","&lt;").replace(">","&gt;");}
 private void external(String url){try{String safe=ArticleContent.shareURL(url);if(safe.isEmpty())throw new IOException("Invalid link");startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(safe)));}catch(Exception e){notice("Cannot open this web link.");}}
 static URL validUrl(String input)throws Exception{if(input.length()>4096)throw new IOException("URL too long");URL u=new URL(input);if(!u.getProtocol().equals("https")||u.getHost().isEmpty()||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))throw new IOException("Use an HTTPS feed URL on port 443.");return u;}
 private byte[] fetch(String input)throws Exception{return SecureHttp.fetch(input,MAX_BYTES,"application/rss+xml, application/atom+xml, application/feed+json, application/xml",connection->activeConnection=connection);}
 static byte[] read(InputStream in,int limit)throws IOException{if(in==null)throw new IOException("Provider refused input");ByteArrayOutputStream out=new ByteArrayOutputStream();copy(in,out,limit);return out.toByteArray();}
 static void copy(InputStream in,OutputStream out,int limit)throws IOException{byte[] buffer=new byte[8192];int count,total=0;while((count=in.read(buffer))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("Cancelled");total+=count;if(total>limit)throw new IOException("Input exceeds size limit");out.write(buffer,0,count);}}
 static Document xml(byte[] bytes)throws Exception{String data=new String(bytes,StandardCharsets.UTF_8);if(data.indexOf('\0')>=0||data.toUpperCase(Locale.ROOT).contains("<!DOCTYPE")||data.toUpperCase(Locale.ROOT).contains("<!ENTITY"))throw new IOException("XML declarations with entities are not supported");if(bytes.length>MAX_BYTES)throw new IOException("XML exceeds 4 MiB");javax.xml.parsers.SAXParserFactory sf=javax.xml.parsers.SAXParserFactory.newInstance();sf.setNamespaceAware(true);org.xml.sax.XMLReader reader=sf.newSAXParser().getXMLReader();reader.setEntityResolver((p,s)->{throw new org.xml.sax.SAXException("External entities disabled");});reader.setContentHandler(new org.xml.sax.helpers.DefaultHandler(){int depth=0,count=0;public void startElement(String u,String l,String q,org.xml.sax.Attributes a)throws org.xml.sax.SAXException{if(++depth>64||++count>20000||a.getLength()>100)throw new org.xml.sax.SAXException("XML structure exceeds limits");}public void endElement(String u,String l,String q){depth--;}});reader.parse(new org.xml.sax.InputSource(new ByteArrayInputStream(bytes)));DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setExpandEntityReferences(false);DocumentBuilder b=f.newDocumentBuilder();b.setEntityResolver((p,s)->{throw new org.xml.sax.SAXException("External entities disabled");});return b.parse(new ByteArrayInputStream(bytes));}
 static class Entry{String guid,title,body,url,html;long published;Entry(String g,String t,String b,String u){this(g,t,b,u,"");}Entry(String g,String t,String b,String u,String h){guid=g;title=t;body=b;url=u;html=h;}}
 static String child(Element e,String...names){for(String n:names){NodeList all=e.getElementsByTagNameNS("*",n);if(all.getLength()>0)return all.item(0).getTextContent();all=e.getElementsByTagName(n);if(all.getLength()>0)return all.item(0).getTextContent();}return "";}
 static long parseDate(String value){try{return Math.max(0,java.time.Instant.parse(value.trim()).getEpochSecond());}catch(Exception ignored){}for(String pattern:new String[]{"EEE, d MMM yyyy HH:mm:ss Z","d MMM yyyy HH:mm:ss Z","yyyy-MM-dd'T'HH:mm:ssXXX"})try{return Math.max(0,new java.text.SimpleDateFormat(pattern,Locale.US).parse(value.trim()).getTime()/1000);}catch(Exception ignored){}return 0;}
 static String plain(String text){return ArticleContent.plain(text);}
 private static String content(Element element){
  for(String name:new String[]{"encoded","content","description","summary"}){
   NodeList values=element.getElementsByTagNameNS("*",name);if(values.getLength()==0)values=element.getElementsByTagName(name);
   for(int n=0;n<values.getLength();n++){
    Element value=(Element)values.item(n);if(value.hasAttribute("url")||value.hasAttribute("src"))continue;
    boolean markup=false;for(Node node=value.getFirstChild();node!=null;node=node.getNextSibling())if(node instanceof Element)markup=true;
    if(markup){StringBuilder html=new StringBuilder();for(Node node=value.getFirstChild();node!=null;node=node.getNextSibling())appendMarkup(node,html);return html.toString();}
    String text=value.getTextContent();if(!text.trim().isEmpty())return text;
   }
  }return "";
 }
 private static void appendMarkup(Node node,StringBuilder html){
  if(html.length()>ArticleContent.MAX_HTML)return;
  if(node.getNodeType()==Node.TEXT_NODE||node.getNodeType()==Node.CDATA_SECTION_NODE){html.append(escape(node.getNodeValue()));return;}
  if(!(node instanceof Element))return;Element element=(Element)node;String name=element.getLocalName()==null?element.getTagName():element.getLocalName();
  if(!name.matches("(?i)p|div|span|br|b|strong|i|em|u|ul|ol|li|blockquote|h[1-6]|a|img|audio|video|source"))return;
  html.append('<').append(name);for(String attribute:new String[]{"src","href","alt","type","title","data-src","srcset"})if(element.hasAttribute(attribute))html.append(' ').append(attribute).append("=\"").append(escape(element.getAttribute(attribute))).append('"');html.append('>');
  for(Node child=element.getFirstChild();child!=null;child=child.getNextSibling())appendMarkup(child,html);html.append("</").append(name).append('>');
 }
 private static String attachment(String html,String url,String type,String title){
  if(url.isEmpty()||html.contains(url))return html;
  if(type.startsWith("image/"))return html+"<p><img src=\""+escape(url)+"\" alt=\""+escape(title)+"\"></p>";
  if(type.startsWith("audio/")||type.startsWith("video/")||type.equals("application/ogg")||url.matches("(?i).+\\.(mp4|m4a|ogg|mp3)(?:\\?.*)?"))return html+"<p><a href=\""+escape(url)+"\" data-media-type=\""+escape(type)+"\" title=\""+escape(title)+"\">"+escape(title)+"</a></p>";
  return html;
 }
 static void jsonDepth(String raw)throws IOException{int depth=0;boolean quote=false,escape=false;for(int n=0;n<raw.length();n++){char c=raw.charAt(n);if(quote){if(escape)escape=false;else if(c=='\\')escape=true;else if(c=='"')quote=false;continue;}if(c=='"')quote=true;else if(c=='{'||c=='['){if(++depth>32)throw new IOException("JSON structure exceeds limits");}else if(c=='}'||c==']')depth--;}}
 static List<Entry> parse(byte[] bytes)throws Exception{
  if(bytes.length>MAX_BYTES)throw new IOException("Feed exceeds 4 MiB");List<Entry> result=new ArrayList<>();String raw=new String(bytes,StandardCharsets.UTF_8).trim();
  if(raw.startsWith("{")){
   jsonDepth(raw);JSONObject doc=new JSONObject(raw);JSONArray items=doc.getJSONArray("items");
   for(int i=0;i<Math.min(items.length(),1000);i++){
    JSONObject item=items.getJSONObject(i);String url=item.optString("url",""),id=item.optString("id",url),html=item.optString("content_html","");
    if(html.isEmpty())html="<p>"+escape(item.optString("content_text",item.optString("summary","")))+"</p>";
    for(String key:new String[]{"image","banner_image"})html=attachment(html,item.optString(key,""),"image/*",item.optString("title",""));
    JSONArray attached=item.optJSONArray("attachments");if(attached!=null)for(int n=0;n<Math.min(attached.length(),12);n++){JSONObject a=attached.getJSONObject(n);html=attachment(html,a.optString("url",""),a.optString("mime_type",""),a.optString("title",item.optString("title","Media")));}
    html=ArticleContent.clean(html);Entry parsed=new Entry(id,item.optString("title",url),plain(html),url,html);parsed.published=parseDate(item.optString("date_published",item.optString("date_modified","")));result.add(parsed);
   }return result;
  }
  Document doc=xml(bytes);NodeList items=doc.getElementsByTagNameNS("*","item");if(items.getLength()==0)items=doc.getElementsByTagNameNS("*","entry");if(items.getLength()==0)items=doc.getElementsByTagName("item");if(items.getLength()==0)items=doc.getElementsByTagName("entry");
  for(int i=0;i<Math.min(items.getLength(),1000);i++){
   Element item=(Element)items.item(i);String title=plain(child(item,"title")),url=child(item,"link"),html=content(item);NodeList links=item.getElementsByTagNameNS("*","link");
   for(int n=0;n<links.getLength();n++){Element link=(Element)links.item(n);if(link.hasAttribute("href")&&(!link.hasAttribute("rel")||link.getAttribute("rel").equals("alternate"))){url=link.getAttribute("href");break;}}
   for(String name:new String[]{"enclosure","content","thumbnail","link"}){
    NodeList enclosed=item.getElementsByTagNameNS("*",name);if(enclosed.getLength()==0)enclosed=item.getElementsByTagName(name);
    for(int n=0;n<Math.min(enclosed.getLength(),12);n++){Element element=(Element)enclosed.item(n);String src=element.getAttribute("url");if(name.equals("link")&&element.getAttribute("rel").equals("enclosure"))src=element.getAttribute("href");String type=element.getAttribute("type");if(name.equals("thumbnail")||element.getAttribute("medium").equals("image"))type="image/*";html=attachment(html,src,type,title);}
   }
   String guid=child(item,"guid","id").trim();if(guid.isEmpty()){guid=url.trim();if(guid.isEmpty())guid=AssetCache.key(child(item,"title")+"|"+child(item,"pubDate","published","date","updated")+"|"+child(item,"description","summary")).substring(0,32);}html=ArticleContent.clean(html);Entry parsed=new Entry(guid,title,plain(html),url,html);parsed.published=parseDate(child(item,"pubDate","published","date","updated"));result.add(parsed);
  }
  if(result.isEmpty())throw new IOException("No RSS, Atom, RDF or JSON Feed entries found.");return result;
 }
 private void saveEntries(long id,List<Entry> items){
  String base="";try(Cursor c=db.rawQuery("SELECT url FROM feeds WHERE id=?",new String[]{""+id})){if(c.moveToFirst())base=c.getString(0);}
  db.beginTransaction();try{
   for(Entry e:items){if(e.guid.isEmpty())continue;try{if(!e.url.isEmpty())e.url=new URL(new URL(base),e.url).toString();}catch(Exception ignored){}
    db.execSQL("UPDATE articles SET guid=? WHERE feed_id=? AND guid<>? AND TRIM(guid,CHAR(9)||CHAR(10)||CHAR(13)||' ')=? AND NOT EXISTS(SELECT 1 FROM articles other WHERE other.feed_id=? AND other.guid=?)",new Object[]{e.guid,id,e.guid,e.guid,id,e.guid});
    db.execSQL("INSERT OR IGNORE INTO articles(feed_id,guid,title,body,url) VALUES(?,?,?,?,?)",new Object[]{id,e.guid,e.title,e.body,e.url});
    db.execSQL("UPDATE articles SET title=?,body=?,url=?,published=CASE WHEN ?>0 THEN ? ELSE published END WHERE feed_id=? AND guid=?",new Object[]{e.title,e.body,e.url,e.published,e.published,id,e.guid});
    db.execSQL("INSERT OR REPLACE INTO article_content(article_id,html) SELECT id,? FROM articles WHERE feed_id=? AND guid=?",new Object[]{e.html,id,e.guid});
   }
   if(sync==null||!sync.isEnabled())db.execSQL("DELETE FROM articles WHERE feed_id=? AND star=0 AND id NOT IN (SELECT id FROM articles WHERE feed_id=? ORDER BY id DESC LIMIT 500)",new Object[]{id,id});
   if(sync!=null&&sync.isEnabled())db.execSQL("DELETE FROM article_content WHERE article_id IN (SELECT id FROM articles WHERE feed_id=? AND star=0 AND id NOT IN (SELECT id FROM articles WHERE feed_id=? ORDER BY published DESC,id DESC LIMIT 500))",new Object[]{id,id});
   db.execSQL("DELETE FROM article_content WHERE article_id NOT IN (SELECT id FROM articles)");db.execSQL("DELETE FROM read_undo WHERE article_id NOT IN (SELECT id FROM articles)");
   if(sync!=null)sync.applySavedStates();db.setTransactionSuccessful();
  }finally{db.endTransaction();}
 }
 private String importSubscriptions(byte[] bytes)throws Exception{
  Document document=xml(bytes);if(!document.getDocumentElement().getTagName().equals("opml"))throw new IOException("Choose an OPML subscription file");NodeList nodes=document.getElementsByTagName("outline");if(nodes.getLength()>5000)throw new IOException("Too many subscriptions");int added=0,skipped=0;
  db.beginTransaction();try{
   for(int n=0;n<nodes.getLength();n++){Element e=(Element)nodes.item(n);String u=e.getAttribute("xmlUrl");if(u.isEmpty())continue;try{u=validUrl(u).toString();}catch(Exception ignored){skipped++;continue;}String title=e.getAttribute("title");if(title.isEmpty())title=e.getAttribute("text");String folder="";if(e.getParentNode() instanceof Element){Element parent=(Element)e.getParentNode();if(parent.getTagName().equals("outline"))folder=parent.getAttribute("text");}
    ContentValues values=new ContentValues();values.put("url",u);values.put("title",title.isEmpty()?new URL(u).getHost():title);values.put("folder",folder);if(db.insertWithOnConflict("feeds",null,values,SQLiteDatabase.CONFLICT_IGNORE)==-1)skipped++;else added++;
   }db.setTransactionSuccessful();
  }finally{db.endTransaction();}return added+" "+t("subscriptions added")+", "+skipped+" "+t("duplicates or unsupported addresses skipped");
 }
 private void getMiguelReads(){final String[] message={""};runJob(()->message[0]=importSubscriptions(fetch("https://mguhlin.github.io/rsssplat/downloads/MiguelsReads_RSSsplat.opml")),()->notice(message[0]),null);}

}
