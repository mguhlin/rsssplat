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
 private static final String privacyPolicyURL=Distribution.PRIVACY_POLICY;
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
 private String readFilter="unread";
 private static final long READ_GRACE_MS=3*60*1000L;
 private final Handler readGraceHandler=new Handler(Looper.getMainLooper());
 private final Runnable readGraceExpiry=this::expireReadGrace;
 private TextView entryCount;
 private AssetCache imageCache;
 private final ThreadPoolExecutor imageWorker=new ThreadPoolExecutor(2,2,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<Runnable>(32));
 private MediaController player;
 private SpeechController speech;
 private String selectedFolder=null;
 private final HashSet<String> collapsedFolders=new HashSet<>();
 private final HashSet<String> knownFolders=new HashSet<>();
 private UpdateController updater;
 private SyncController sync;
 private static final int IMPORT=41,EXPORT=42,LANGUAGE=43,MEDIA=44,SYNC_FILE=45,SYNC_CREATE=46,MAX_BYTES=4*1024*1024;
 private int purple=0xff7c3aed,ink=0xff0f172a,paper=Color.WHITE,surface=0xfff5f6fa,muted=0xff64748b,lineColor=0xffe2e5ec,stripe=0xfff8f5ff;
 private boolean dark,sidebarOpen=true,searchOpen=false;
 private LinearLayout workspace,mainPane;
 private ListView sidebar;
 private ScrollView articleScroll,articleListScroll;
 private long renderedArticleId;
 private String renderedListScope="";
 private int sidebarFirst,sidebarOffset,readingSize=18;
 private final HashMap<String,Integer> listOffsets=new HashMap<>();
 private final HashMap<Long,Integer> articleOffsets=new HashMap<>();

 // Keep preference names stable when application ID and Java namespace differ.
 @Override public SharedPreferences getPreferences(int mode){return getSharedPreferences("MainActivity",mode);}

 @Override public void onCreate(Bundle state){
  applyAppearance();setTheme(dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  super.onCreate(state);
  getWindow().setStatusBarColor(paper);getWindow().setNavigationBarColor(paper);getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
  packs=new File(getFilesDir(),"languages");packs.mkdirs();
  seedLanguages();
  db=ReaderStore.open(this);
  imageCache=new AssetCache(new File(getFilesDir(),"article-images"),64L*1024*1024);
  speech=new SpeechController(this);player=new MediaController(this);updater=new UpdateController(this);sync=new SyncController(this,db);
  readFilter=getPreferences(0).getBoolean("hideReadArticles",true)?"unread":"all";
  locale=getPreferences(0).getString("locale","en_US");loadLanguage();
  if(state!=null){ArrayList<String> known=state.getStringArrayList("knownFolders");if(known!=null)knownFolders.addAll(known);selectedFolder=state.getString("folder");ArrayList<String> collapsed=state.getStringArrayList("collapsedFolders");if(collapsed!=null)collapsedFolders.addAll(collapsed);readFilter=state.getString("readFilter",readFilter);selectedFeed=state.getLong("feed");articleId=state.getLong("article");starred=state.getBoolean("starred");search=state.getString("search","");sidebarOpen=state.getBoolean("sidebar",true);searchOpen=state.getBoolean("searchOpen",false);sidebarFirst=state.getInt("sidebarFirst");sidebarOffset=state.getInt("sidebarOffset");articleOffsets.put(articleId,state.getInt("articleOffset"));if(articleId!=0&&wide()!=state.getBoolean("wideLayout",wide()))sidebarOpen=wide();}
  if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,()->navigateBack());
  show();player.restore(state);sync.onOpen();FeedRefreshJob.schedule(this);
 }
 private void navigateBack(){if(articleId!=0){articleId=0;sidebarOpen=true;show();}else if(searchOpen){searchOpen=false;search="";show();}else finish();}
 @Override public void onBackPressed(){navigateBack();}
 @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putStringArrayList("knownFolders",new ArrayList<>(knownFolders));b.putString("folder",selectedFolder);b.putStringArrayList("collapsedFolders",new ArrayList<>(collapsedFolders));b.putString("readFilter",readFilter);b.putLong("feed",selectedFeed);b.putLong("article",articleId);b.putBoolean("starred",starred);b.putString("search",search);b.putBoolean("wideLayout",wide());b.putBoolean("sidebar",sidebarOpen);b.putBoolean("searchOpen",searchOpen);if(sidebar!=null){sidebarFirst=sidebar.getFirstVisiblePosition();View first=sidebar.getChildAt(0);sidebarOffset=first==null?0:first.getTop();}b.putInt("sidebarFirst",sidebarFirst);b.putInt("sidebarOffset",sidebarOffset);b.putInt("articleOffset",articleScroll==null?0:articleScroll.getScrollY());if(player!=null)player.save(b);}
 @Override protected void onResume(){super.onResume();resumed=true;if(sync!=null){sync.onOpen();if(!busy)show();}}
 @Override protected void onPause(){resumed=false;if(speech!=null)speech.stop();readGraceHandler.removeCallbacks(readGraceExpiry);extendReadGrace(articleId);if(player!=null)player.pause();super.onPause();}
 @Override public void onDestroy(){stopped=true;if(speech!=null)speech.close();if(refreshRun!=null)refreshRun.cancel();if(player!=null)player.close();if(updater!=null)updater.close();if(sync!=null)sync.close();if(imageCache!=null)imageCache.close();imageWorker.shutdownNow();if(activeConnection!=null)activeConnection.disconnect();worker.shutdownNow();if(db!=null)db.close();super.onDestroy();}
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
 int inkColor(){return ink;}
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 TextView label(String value,int size){TextView v=new TextView(this);v.setText(value);v.setTextColor(ink);v.setTextSize(size);v.setPadding(dp(8),dp(8),dp(8),dp(8));return v;}
 Button button(String text,Runnable action){Button b=new Button(this);b.setText(t(text));b.setAllCaps(false);b.setMinHeight(dp(48));b.setTextColor(purple);android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(paper);bg.setCornerRadius(dp(8));bg.setStroke(dp(1),lineColor);b.setBackground(bg);b.setElevation(0);b.setOnFocusChangeListener((v,focused)->{bg.setStroke(dp(focused?2:1),focused?purple:lineColor);bg.setColor(focused?stripe:paper);});b.setOnClickListener(v->{try{action.run();}catch(RuntimeException e){notice("This action could not be completed. Your saved data is still available.");}});return b;}
 private LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.HORIZONTAL);return r;}
 void addRow(LinearLayout parent,Button...buttons){LinearLayout r=row();for(Button b:buttons){LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(0,-2,1);layout.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(b,layout);}parent.addView(r);}
 private void installView() {
  SwipeFrame frame = new SwipeFrame(this, direction -> { if (articleId != 0) navigateArticle(direction); else navigateSubscription(direction); });
  frame.setLayoutDirection(root.getLayoutDirection()); frame.addView(root); setContentView(frame);
 }
 boolean foreground(){return resumed && alive();}
 boolean alive() { return !stopped && !isFinishing() && !isDestroyed(); }
 private void applyAppearance(){
  String mode=getPreferences(0).getString("appearance","system");dark=mode.equals("dark")||(mode.equals("system")&&(getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES);
  paper=dark?0xff17191f:0xffffffff;surface=dark?0xff1e2028:0xfff5f6fa;ink=dark?0xffedeef4:0xff172033;muted=dark?0xffb0b6c6:0xff667085;purple=dark?0xffc4a7ff:0xff7132cf;lineColor=dark?0xff343744:0xffe5e7ef;
  String highlight=getPreferences(0).getString("rowHighlight","purple");stripe=highlight.equals("none")?paper:highlight.equals("yellow")?(dark?0xff29271e:0xfffffbed):(dark?0xff23212e:0xfff8f5ff);
  readingSize=Math.max(14,Math.min(30,getPreferences(0).getInt("readingSize",18)));
 }
 private android.graphics.drawable.Drawable fill(int color){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);return d;}
 private ImageButton icon(String glyph,String name,Runnable action){ImageButton b=new ImageButton(this);b.setImageDrawable(new ReaderIcon(glyph,purple));b.setPadding(dp(12),dp(12),dp(12),dp(12));b.setContentDescription(t(name));b.setTooltipText(t(name));b.setTag("action:"+name);b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(dark?0x44c4a7ff:0x227132cf),fill(paper),null));b.setMinimumWidth(dp(48));b.setMinimumHeight(dp(48));b.setOnClickListener(v->{try{action.run();}catch(RuntimeException e){notice(t("This action could not be completed. Your saved data is still available."));}});b.setOnFocusChangeListener((v,f)->b.setBackgroundColor(f?stripe:paper));return b;}
 private void addIcon(LinearLayout bar,String glyph,String name,Runnable action){bar.addView(icon(glyph,name,action),new LinearLayout.LayoutParams(dp(48),dp(48)));}
 private boolean wide(){return getResources().getConfiguration().screenWidthDp>=600;}
 private void rememberScroll(){if(sidebar!=null){sidebarFirst=sidebar.getFirstVisiblePosition();View first=sidebar.getChildAt(0);sidebarOffset=first==null?0:first.getTop();}if(articleListScroll!=null)listOffsets.put(renderedListScope,articleListScroll.getScrollY());if(articleScroll!=null&&renderedArticleId!=0)articleOffsets.put(renderedArticleId,articleScroll.getScrollY());}
 private void show() {
  rememberScroll();
  if(speech!=null)speech.leave(articleId);
  if(renderedArticleId!=0&&renderedArticleId!=articleId)extendReadGrace(renderedArticleId);
  renderedArticleId=articleId;
  if(sync!=null)sync.flushPosition();pageGeneration++;imageCache.cancel();imageWorker.getQueue().clear();applyAppearance();articleScroll=null;articleListScroll=null;sidebar=null;body=null;
  root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(paper);root.setLayoutDirection((locale.equals("ar")||locale.equals("ur"))?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
  root.setOnApplyWindowInsetsListener((v,insets)->{int top,bottom;if(Build.VERSION.SDK_INT>=30){android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());top=i.top;bottom=i.bottom;}else{top=insets.getSystemWindowInsetTop();bottom=insets.getSystemWindowInsetBottom();}v.setPadding(0,top,0,bottom);return insets;});
  LinearLayout band=row();for(int color:new int[]{0xff7c3aed,0xffa855f7,0xfff97316,0xffef4444,0xff22c55e,0xfffacc15}){View segment=new View(this);segment.setBackgroundColor(color);band.addView(segment,new LinearLayout.LayoutParams(0,dp(2),1));}root.addView(band);
  LinearLayout toolbar=row();toolbar.setGravity(Gravity.CENTER_VERTICAL);toolbar.setTag("reader:toolbar");
  addIcon(toolbar,articleId==0?"menu":"back",articleId==0?"Subscriptions":"Back to list",()->{if(articleId==0){sidebarOpen=!sidebarOpen;show();}else navigateBack();});
  TextView title=label(articleId==0?Distribution.APP_NAME:articleSubscriptionName(articleId),16);title.setPadding(dp(8),0,dp(8),0);title.setTooltipText(articleId==0?Distribution.APP_NAME:articleSubscriptionName(articleId));title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setTypeface(null,1);toolbar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  if(articleId==0){addIcon(toolbar,"refresh","Refresh feeds",()->refresh());addIcon(toolbar,"search","Search articles",()->{searchOpen=!searchOpen;if(!searchOpen)search="";show();});}else addIcon(toolbar,"share","Share",()->shareArticle(articleId));
  ImageButton more=icon("more","More options",()->{});more.setOnClickListener(v->overflow(more));toolbar.addView(more,new LinearLayout.LayoutParams(dp(48),dp(48)));root.addView(toolbar,new LinearLayout.LayoutParams(-1,dp(48)));
  status=label(busy?t("Working…"):"",12);status.setVisibility(busy?View.VISIBLE:View.GONE);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);root.addView(status);
  workspace=row();workspace.setTag("reader:workspace");root.addView(workspace,new LinearLayout.LayoutParams(-1,0,1));
  if(sidebarOpen)buildSidebar();mainPane=new LinearLayout(this);mainPane.setOrientation(1);workspace.addView(mainPane,new LinearLayout.LayoutParams(0,-1,1));
  if(articleId!=0){articleScreen();}else{
   TextView context=label(scopeName(),14);context.setTypeface(null,1);context.setTextColor(muted);mainPane.addView(context);
   LinearLayout filters=row();filters.setGravity(Gravity.CENTER_VERTICAL);Spinner reading=new Spinner(this);reading.setTag("reader:read-filter");reading.setContentDescription(t("Reading status"));String[] labels={t("Unread"),t("Read"),t("All articles")},values={"unread","read","all"};ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,labels){public View getView(int p,View v,ViewGroup parent){TextView label=(TextView)super.getView(p,v,parent);label.setTextColor(ink);return label;}};adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);reading.setAdapter(adapter);reading.setSelection(readFilter.equals("read")?1:readFilter.equals("all")?2:0);reading.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int n,long id){if(!readFilter.equals(values[n])){readFilter=values[n];listPage=0;show();}}});filters.addView(reading,new LinearLayout.LayoutParams(0,dp(48),1));entryCount=label("",13);entryCount.setTag("reader:entry-count");entryCount.setTextColor(muted);entryCount.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);filters.addView(entryCount);mainPane.addView(filters);
   if(searchOpen){LinearLayout searchRow=row();EditText query=new EditText(this);query.setSingleLine(true);query.setTextColor(ink);query.setHintTextColor(muted);query.setText(search);query.setHint(t("Search articles"));query.setContentDescription(t("Search articles"));query.setFilters(new InputFilter[]{new InputFilter.LengthFilter(250)});searchRow.addView(query,new LinearLayout.LayoutParams(0,dp(48),1));addIcon(searchRow,"close","Close search",()->{search="";searchOpen=false;show();});mainPane.addView(searchRow);query.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){search=s.toString();listPage=0;renderArticles();}public void afterTextChanged(Editable e){}});}
   articleListScroll=new ScrollView(this);articleListScroll.setTag("reader:entries");body=new LinearLayout(this);body.setOrientation(1);articleListScroll.addView(body);articleListScroll.setFillViewport(true);PullRefreshLayout pull=new PullRefreshLayout(this,articleListScroll,()->!busy&&articleId==0,()->{listPage=0;listOffsets.put(scopeKey(),0);refresh();});mainPane.addView(pull,new LinearLayout.LayoutParams(-1,0,1));renderedListScope=scopeKey();renderArticles();ScrollView list=articleListScroll;list.post(()->list.scrollTo(0,listOffsets.getOrDefault(renderedListScope,0)));
  }
  installView();scheduleReadGraceExpiry();
 }
 private void expireReadGrace(){
  if(!foreground()||articleId!=0||body==null||!readFilter.equals("unread"))return;
  int offset=articleListScroll==null?0:articleListScroll.getScrollY();renderArticles();
  if(articleListScroll!=null)articleListScroll.scrollTo(0,offset);
  scheduleReadGraceExpiry();
 }
 private void extendReadGrace(long id){if(id!=0&&db!=null&&db.isOpen())db.execSQL("UPDATE read_grace SET hide_after=? WHERE article_id=?",new Object[]{System.currentTimeMillis()+READ_GRACE_MS,id});}
 private void openedRead(long id){setRead(id,true);db.execSQL("INSERT OR REPLACE INTO read_grace(article_id,hide_after) VALUES(?,?)",new Object[]{id,System.currentTimeMillis()+READ_GRACE_MS});}
 private void scheduleReadGraceExpiry(){
  readGraceHandler.removeCallbacks(readGraceExpiry);
  if(!foreground()||articleId!=0||!readFilter.equals("unread"))return;
  long now=System.currentTimeMillis();
  db.execSQL("DELETE FROM read_grace WHERE hide_after<=? OR article_id NOT IN (SELECT id FROM articles)",new Object[]{now});
  try(Cursor c=db.rawQuery("SELECT MIN(hide_after) FROM read_grace",null)){if(c.moveToFirst()&&!c.isNull(0))readGraceHandler.postDelayed(readGraceExpiry,Math.max(1,c.getLong(0)-now));}
 }
 private String scopeKey(){return selectedFeed+":"+selectedFolder+":"+starred+":"+search+":"+readFilter+":"+listPage;}
 private void selectFeed(long id,boolean stars){selectedFolder=null;articleId=0;selectedFeed=id;starred=stars;search="";listPage=0;sidebarOpen=true;show();}
 private static final class FeedRow{long id;String title,folder;int unread;boolean stars,nested;FeedRow(long id,String title,int unread,boolean stars){this.id=id;this.title=title;this.unread=unread;this.stars=stars;}}
 private void selectSidebar(FeedRow row){if(row.folder!=null){selectedFolder=row.folder;selectedFeed=0;articleId=0;starred=false;search="";listPage=0;show();}else selectFeed(row.id,row.stars);}
 private void appendFeeds(ArrayList<FeedRow> rows,String folder,boolean nested){try(Cursor c=db.rawQuery("SELECT f.id,f.title,(SELECT count(*) FROM articles a WHERE a.feed_id=f.id AND a.read=0) FROM feeds f WHERE folder=? COLLATE NOCASE ORDER BY title COLLATE NOCASE,id",new String[]{folder})){while(c.moveToNext()){FeedRow row=new FeedRow(c.getLong(0),c.getString(1),c.getInt(2),false);row.nested=nested;rows.add(row);}}}
 private void buildSidebar(){
  ArrayList<FeedRow> feeds=new ArrayList<>();feeds.add(new FeedRow(0,t("All Items"),(int)count(new Scope("read=0",new String[]{})),false));feeds.add(new FeedRow(0,t("Starred Items"),(int)count(new Scope("star=1 AND read=0",new String[]{})),true));
  for(String folder:FolderStore.names(db)){if(knownFolders.add(folder))collapsedFolders.add(folder);int unread=(int)count(new Scope("read=0 AND feed_id IN (SELECT id FROM feeds WHERE folder=? COLLATE NOCASE)",new String[]{folder}));FeedRow row=new FeedRow(0,folder,unread,false);row.folder=folder;feeds.add(row);if(!collapsedFolders.contains(folder))appendFeeds(feeds,folder,true);}appendFeeds(feeds,"",false);
  sidebar=new ListView(this);sidebar.setTag("reader:subscriptions");sidebar.setBackgroundColor(surface);sidebar.setDivider(new android.graphics.drawable.ColorDrawable(lineColor));sidebar.setDividerHeight(dp(1));sidebar.setContentDescription(t("Subscriptions"));
  sidebar.setAdapter(new BaseAdapter(){public int getCount(){return feeds.size();}public Object getItem(int n){return feeds.get(n);}public long getItemId(int n){return n;}public View getView(int n,View convert,ViewGroup parent){FeedRow feed=feeds.get(n);boolean selected=feed.folder!=null?feed.folder.equals(selectedFolder):selectedFolder==null&&selectedFeed==feed.id&&starred==feed.stars;LinearLayout item=new LinearLayout(MainActivity.this);item.setOrientation(1);item.setGravity(Gravity.CENTER_VERTICAL);item.setMinimumHeight(dp(60));item.setPadding(dp(feed.nested?20:10),dp(8),dp(8),dp(8));item.setBackgroundColor(selected?stripe:surface);TextView name=label((feed.folder==null?"":collapsedFolders.contains(feed.folder)?"▸ ":"▾ ")+feed.title,13);name.setPadding(0,0,0,0);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setTypeface(null,selected||feed.folder!=null?1:0);item.addView(name);TextView count=label(feed.unread+" "+t("Unread"),11);count.setPadding(0,dp(3),0,0);count.setTextColor(muted);item.addView(count);name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);count.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);item.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);item.setContentDescription((feed.folder!=null?t("Folder")+": ":"")+feed.title+". "+feed.unread+" "+t("Unread")+(selected?". "+t("Selected"):""));item.setSelected(selected);item.setOnClickListener(v->selectSidebar(feed));item.setTooltipText(feed.title);if(feed.folder!=null)item.setOnLongClickListener(v->{folderActions(feed.folder);return true;});else if(feed.id>0)item.setOnLongClickListener(v->{subscriptionActions(feed.id);return true;});return item;}});
  sidebar.setOnItemClickListener((parent,view,n,id)->selectSidebar(feeds.get(n)));workspace.addView(sidebar,new LinearLayout.LayoutParams(dp(wide()?190:116),-1));sidebar.setSelectionFromTop(sidebarFirst,sidebarOffset);
 }
 private void folderDialog(String old){EditText input=new EditText(this);input.setSingleLine(true);input.setHint(t("Folder name"));if(old!=null)input.setText(old);AlertDialog dialog=new AlertDialog.Builder(this).setTitle(t(old==null?"Add a new Folder":"Rename Folder…")).setView(input).setPositiveButton(t("Save"),null).setNegativeButton(t("Cancel"),null).create();dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{try{if(old==null)FolderStore.create(db,input.getText().toString());else{FolderStore.rename(db,old,input.getText().toString());if(old.equals(selectedFolder))selectedFolder=input.getText().toString().trim();collapsedFolders.remove(old);}sync.subscriptionsChanged();dialog.dismiss();show();}catch(Exception error){input.setError(t(error.getMessage()));}}));dialog.show();}
 private void folderActions(String folder){boolean collapsed=collapsedFolders.contains(folder);new AlertDialog.Builder(this).setTitle(folder).setItems(new String[]{t(collapsed?"Expand folder":"Collapse folder"),t("Mark Folder as Read"),t("Mark Folder as Unread"),t("Rename Folder…"),t("Delete Folder (keep feeds)")},(d,n)->{if(n==0){if(collapsed)collapsedFolders.remove(folder);else collapsedFolders.add(folder);show();}else if(n==1||n==2){boolean read=n==1;job(()->markRange(new Scope("feed_id IN (SELECT id FROM feeds WHERE folder=? COLLATE NOCASE)",new String[]{folder}),read),t("Reading state saved"));}else if(n==3)folderDialog(folder);else new AlertDialog.Builder(this).setTitle(t("Delete Folder (keep feeds)")).setMessage(folder+"\n\n"+t("Subscriptions and saved articles will be kept outside this folder.")).setNegativeButton(t("Cancel"),null).setPositiveButton(t("Delete"),(x,w)->{FolderStore.remove(db,folder);if(folder.equals(selectedFolder))selectedFolder=null;collapsedFolders.remove(folder);knownFolders.remove(folder);sync.subscriptionsChanged();show();}).show();}).setNegativeButton(t("Cancel"),null).show();}
 private void manageFolders(){ArrayList<String> folders=FolderStore.names(db);ArrayList<String> labels=new ArrayList<>();labels.add(t("Add a new Folder"));labels.addAll(folders);new AlertDialog.Builder(this).setTitle(t("Folders")).setItems(labels.toArray(new String[0]),(d,n)->{if(n==0)folderDialog(null);else folderActions(folders.get(n-1));}).setNegativeButton(t("Close"),null).show();}
 private void organizeSubscriptions(){
  ArrayList<Long> ids=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();try(Cursor c=db.rawQuery("SELECT id,title,folder FROM feeds ORDER BY folder COLLATE NOCASE,title COLLATE NOCASE,id",null)){while(c.moveToNext()){ids.add(c.getLong(0));labels.add((c.getString(2).isEmpty()?"":c.getString(2)+" / ")+c.getString(1));}}
  if(ids.isEmpty()){notice(t("Add or import feeds first."));return;}HashSet<Long> selected=new HashSet<>();
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle(t("Organize feeds")).setMultiChoiceItems(labels.toArray(new String[0]),new boolean[ids.size()],(d,n,on)->{if(on)selected.add(ids.get(n));else selected.remove(ids.get(n));AlertDialog current=(AlertDialog)d;current.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!selected.isEmpty());current.getButton(AlertDialog.BUTTON_POSITIVE).setText(t("Move selected…")+" ("+selected.size()+")");}).setPositiveButton(t("Move selected…"),null).setNegativeButton(t("Cancel"),null).setNeutralButton(t("Select all subscriptions"),null).create();
  dialog.setOnShowListener(v->{Button move=dialog.getButton(AlertDialog.BUTTON_POSITIVE);move.setEnabled(false);move.setOnClickListener(b->{long[] picked=new long[selected.size()];int n=0;for(long id:selected)picked[n++]=id;moveSubscriptionsDialog(picked,dialog::dismiss);});dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(b->{boolean all=selected.size()==ids.size();selected.clear();for(int n=0;n<ids.size();n++){dialog.getListView().setItemChecked(n,!all);if(!all)selected.add(ids.get(n));}move.setEnabled(!selected.isEmpty());move.setText(t("Move selected…")+" ("+selected.size()+")");dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setText(t(all?"Select all subscriptions":"Clear"));});});dialog.show();
 }
 private void moveFeedDialog(long id){moveSubscriptionsDialog(new long[]{id},null);}
 private void moveSubscriptionsDialog(long[] ids,Runnable success){
  ArrayList<String> folders=FolderStore.names(db),labels=new ArrayList<>();labels.add(t("Create new folder…"));labels.add(t("(No folder)"));labels.addAll(folders);
  LinearLayout form=new LinearLayout(this);form.setOrientation(1);form.setPadding(dp(16),0,dp(16),0);form.addView(label(ids.length+" "+t("subscriptions selected"),14));form.addView(label(t("Folder"),14));Spinner destination=new Spinner(this);destination.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels));form.addView(destination);
  TextView nameLabel=label(t("New folder name"),14);form.addView(nameLabel);EditText name=new EditText(this);name.setSingleLine(true);name.setContentDescription(t("New folder name"));name.setHint(t("e.g. EdTech, Security, News"));name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});form.addView(name);
  destination.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> parent,View view,int n,long id){name.setVisibility(n==0?View.VISIBLE:View.GONE);nameLabel.setVisibility(n==0?View.VISIBLE:View.GONE);}public void onNothingSelected(android.widget.AdapterView<?> parent){}});
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle(t("Move subscriptions")).setView(form).setPositiveButton(t("Move subscriptions"),null).setNegativeButton(t("Cancel"),null).create();
  dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{try{int n=destination.getSelectedItemPosition();FolderStore.moveMany(db,ids,n<2?"":folders.get(n-2),n==0?name.getText().toString():null);sync.subscriptionsChanged();dialog.dismiss();if(success!=null)success.run();show();notice(t("Subscriptions moved."));}catch(Exception error){name.setError(t(error.getMessage()));notice(t(error.getMessage()));}}));dialog.show();
 }
 private void overflow(View anchor){PopupMenu menu=new PopupMenu(this,anchor);String[] actions=articleId==0?new String[]{"Organize feeds","Add a new Feed","Add a new Folder","Folders","Settings","Continue reading","Undo read changes","Previous feed","Next feed"}:new String[]{"Subscriptions","Open original","Settings","Undo read changes"};for(String text:actions)menu.getMenu().add(t(text)).setOnMenuItemClickListener(item->{if(text.equals("Organize feeds"))organizeSubscriptions();else if(text.equals("Settings"))settings();else if(text.equals("Add a new Feed"))addFeedDialog();else if(text.equals("Add a new Folder"))folderDialog(null);else if(text.equals("Folders"))manageFolders();else if(text.equals("Subscriptions")){sidebarOpen=!sidebarOpen;show();}else if(text.equals("Undo read changes"))undoReadChanges();else if(text.equals("Previous feed"))navigateSubscription(-1);else if(text.equals("Next feed"))navigateSubscription(1);else if(text.equals("Open original")){try(Cursor c=db.rawQuery("SELECT url FROM articles WHERE id=?",new String[]{""+articleId})){if(c.moveToFirst())external(c.getString(0));}}else if(text.equals("Continue reading")){LinearLayout holder=new LinearLayout(this);sync.addContinueButton(holder);if(holder.getChildCount()>0)holder.getChildAt(0).performClick();else notice(t("No shared reading position yet."));}return true;});long feed=currentSubscription();if(feed>0)menu.getMenu().add(t("Move to folder…")).setOnMenuItemClickListener(item->{moveFeedDialog(feed);return true;});if(selectedFolder!=null)menu.getMenu().add(t("Folder actions")).setOnMenuItemClickListener(item->{folderActions(selectedFolder);return true;});if(feed>0)menu.getMenu().add(t("Delete subscription")).setOnMenuItemClickListener(item->{confirmDeleteSubscription(feed);return true;});menu.show();}
 private long currentSubscription(){if(articleId==0)return selectedFeed;try(Cursor c=db.rawQuery("SELECT feed_id FROM articles WHERE id=?",new String[]{""+articleId})){return c.moveToFirst()?c.getLong(0):0;}}
 private String subscriptionName(long id){try(Cursor c=db.rawQuery("SELECT CASE WHEN trim(title)='' THEN url ELSE title END FROM feeds WHERE id=?",new String[]{""+id})){return c.moveToFirst()?c.getString(0):t("Subscriptions");}}
 private String articleSubscriptionName(long id){try(Cursor c=db.rawQuery("SELECT CASE WHEN trim(f.title)='' THEN f.url ELSE f.title END FROM articles a JOIN feeds f ON f.id=a.feed_id WHERE a.id=?",new String[]{""+id})){return c.moveToFirst()?c.getString(0):t("Subscriptions");}}
 private void subscriptionActions(long id){new AlertDialog.Builder(this).setTitle(subscriptionName(id)).setItems(new String[]{t("Move to folder…"),t("Delete subscription")},(d,n)->{if(n==0)moveFeedDialog(id);else confirmDeleteSubscription(id);}).setNegativeButton(t("Cancel"),null).show();}
 private void confirmDeleteSubscription(long id){if(busy){notice(t("An operation is already running."));return;}new AlertDialog.Builder(this).setTitle(t("Delete subscription")).setMessage(subscriptionName(id)+"\n\n"+t("Remove this subscription and all its saved articles, including starred articles, from this device? Other subscriptions, other devices and exported OPML files are kept. Sync will not add it back; you can add or import it again."))
  .setNegativeButton(t("Cancel"),null).setPositiveButton(t("Delete subscription"),(d,w)->runJob(()->deleteSubscriptionData(id),()->{
   boolean reset=selectedFeed==id;if(reset){selectedFeed=0;starred=false;search="";listPage=0;}
   if(articleId!=0){try(Cursor c=db.rawQuery("SELECT id FROM articles WHERE id=?",new String[]{""+articleId})){if(!c.moveToFirst()){speech.stop();player.dismiss();articleId=0;articleScroll=null;renderedArticleId=0;sidebarOpen=true;}}}
   if(renderedListScope.startsWith(id+":"))articleListScroll=null;
   listOffsets.keySet().removeIf(key->key.startsWith(id+":"));articleOffsets.keySet().removeIf(key->{try(Cursor c=db.rawQuery("SELECT id FROM articles WHERE id=?",new String[]{""+key})){return !c.moveToFirst();}});
  },t("Subscription deleted"))).show();}
 void deleteSubscriptionData(long id)throws Exception{if(id<=0)throw new IllegalArgumentException("Choose an individual subscription");db.beginTransaction();try{
  String url;try(Cursor c=db.rawQuery("SELECT url FROM feeds WHERE id=?",new String[]{""+id})){if(!c.moveToFirst()){db.setTransactionSuccessful();return;}url=c.getString(0);}
  sync.feedRemoved(url);
  db.execSQL("DELETE FROM article_content WHERE article_id IN (SELECT id FROM articles WHERE feed_id=?)",new Object[]{id});db.execSQL("DELETE FROM read_undo WHERE article_id IN (SELECT id FROM articles WHERE feed_id=?)",new Object[]{id});db.execSQL("DELETE FROM read_grace WHERE article_id IN (SELECT id FROM articles WHERE feed_id=?)",new Object[]{id});db.delete("articles","feed_id=?",new String[]{""+id});db.delete("feed_refresh","feed_id=?",new String[]{""+id});db.delete("feeds","id=?",new String[]{""+id});db.setTransactionSuccessful();
 }finally{db.endTransaction();}}
 private void changeReadingSize(int delta){int next=Math.max(14,Math.min(30,readingSize+delta));if(next==readingSize)return;getPreferences(0).edit().putInt("readingSize",next).apply();show();notice(t("Text size")+": "+next);}
 private static final class Scope {
  final String where; final String[] args;
  Scope(String where,String[] args){this.where=where;this.args=args;}
  Scope and(String clause,String... extra){ArrayList<String> values=new ArrayList<>(Arrays.asList(args));values.addAll(Arrays.asList(extra));return new Scope(where+" AND "+clause,values.toArray(new String[0]));}
 }
 private Scope scope(){String where="(title LIKE ? OR body LIKE ?)";ArrayList<String> args=new ArrayList<>();args.add("%"+search+"%");args.add("%"+search+"%");if(selectedFolder!=null){where+=" AND feed_id IN (SELECT id FROM feeds WHERE folder=? COLLATE NOCASE)";args.add(selectedFolder);}if(selectedFeed!=0){where+=" AND feed_id=?";args.add(""+selectedFeed);}if(starred)where+=" AND star=1";if(readFilter.equals("unread")){where+=" AND (read=0 OR id IN (SELECT article_id FROM read_grace WHERE hide_after>? OR article_id=?))";args.add(""+System.currentTimeMillis());args.add(""+articleId);}else if(readFilter.equals("read"))where+=" AND read=1";return new Scope(where,args.toArray(new String[0]));}
 private String scopeName(){if(selectedFolder!=null)return selectedFolder;if(selectedFeed==0)return t(starred?"Starred Items":"All Items");try(Cursor c=db.rawQuery("SELECT title,folder FROM feeds WHERE id=?",new String[]{""+selectedFeed})){if(c.moveToFirst())return(c.getString(1).isEmpty()?"":c.getString(1)+" / ")+c.getString(0);}return t("Subscriptions");}
 String articleDate(long seconds){
  if(seconds<=0||seconds>253402300799L)return t("Date unavailable");
  java.util.Locale language=Locale.forLanguageTag(locale.replace('_','-'));
  return java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT,language).format(new Date(seconds*1000));
 }
 private CharSequence entryText(String name,String subscription,String date){
  SpannableString value=new SpannableString(name+"\n"+(subscription.isEmpty()?"":subscription+" · ")+date);int start=name.length()+1;
  value.setSpan(new android.text.style.RelativeSizeSpan(.8f),start,value.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
  value.setSpan(new android.text.style.ForegroundColorSpan(muted),start,value.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
  value.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.NORMAL),start,value.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);return value;
 }
 private long published(long id){try(Cursor c=db.rawQuery("SELECT published FROM articles WHERE id=?",new String[]{""+id})){return c.moveToFirst()?c.getLong(0):0;}}
 private long count(Scope scope){try(Cursor c=db.rawQuery("SELECT count(*) FROM articles WHERE "+scope.where,scope.args)){return c.moveToFirst()?c.getLong(0):0;}}
 private void renderArticles(){
  if(body==null)return;body.removeAllViews();Scope scope=scope();long total=count(scope);if(entryCount!=null)entryCount.setText(total+" "+t("Entries"));if(listPage*100>=total)listPage=Math.max(0,(int)(total-1)/100);
  try(Cursor c=db.query("articles",new String[]{"id","title","read","star","published","(SELECT CASE WHEN trim(title)='' THEN url ELSE title END FROM feeds WHERE id=articles.feed_id) AS subscription_title"},scope.where,scope.args,null,null,"published DESC,id DESC","100 OFFSET "+listPage*100)){
   int rowIndex=0;while(c.moveToNext()){
    final int rowColor=(rowIndex++%2==0)?paper:stripe;final long id=c.getLong(0);String name=(c.getInt(3)==1?"★ ":"")+c.getString(1);String date=articleDate(c.getLong(4));Button b=button(name,()->openArticle(id));b.setText(entryText(name,selectedFeed==0?c.getString(5):"",date));b.setBackgroundColor(rowColor);b.setPadding(dp(12),dp(12),dp(12),dp(12));b.setTextSize(16);b.setTag("entry:"+id);b.setTextColor(ink);b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);b.setTypeface(null,c.getInt(2)==0?1:0);b.setContentDescription(name+". "+c.getString(5)+". "+date+". "+t(c.getInt(2)==0?"Unread":"Read"));b.setOnLongClickListener(v->{articleActions(id);return true;});body.addView(b,new LinearLayout.LayoutParams(-1,-2));
   }
  }
  if(total==0)body.addView(label(t("No matching entries. Add a feed or refresh your subscriptions."),18));
  if(total>100){body.addView(label(t("Entries:")+" "+(listPage*100+1)+"–"+Math.min((listPage+1)*100,total)+" / "+total,14));Button previous=button("Previous page",()->{listPage--;renderArticles();((ScrollView)body.getParent()).fullScroll(View.FOCUS_UP);});previous.setEnabled(listPage>0);Button next=button("Next page",()->{listPage++;renderArticles();((ScrollView)body.getParent()).fullScroll(View.FOCUS_UP);});next.setEnabled((listPage+1)*100<total);addRow(body,previous,next);}
 }
 private void setRead(long id,boolean value){db.beginTransaction();try{db.execSQL("UPDATE articles SET read=? WHERE id=?",new Object[]{value?1:0,id});db.execSQL("DELETE FROM read_undo WHERE article_id=?",new Object[]{id});db.execSQL("DELETE FROM read_grace WHERE article_id=?",new Object[]{id});if(sync!=null)sync.articleChanged(id,!value);db.setTransactionSuccessful();}finally{db.endTransaction();}}
 void openArticle(long id){boolean placeholder=false;try(Cursor c=db.rawQuery("SELECT body FROM articles WHERE id=?",new String[]{""+id})){placeholder=c.moveToFirst()&&c.getString(0).equals(SyncController.PLACEHOLDER);}articleId=id;sidebarOpen=wide();if(placeholder){show();runJob(()->refreshEntry(id),()->{if(articleId==id&&!isPlaceholder(id)){openedRead(id);if(sync!=null)sync.opened(id,sync.positionFor(id));}},null);}else{openedRead(id);show();if(sync!=null)sync.opened(id,sync.positionFor(id));}}
 private boolean isPlaceholder(long id){try(Cursor c=db.rawQuery("SELECT body FROM articles WHERE id=?",new String[]{""+id})){return c.moveToFirst()&&c.getString(0).equals(SyncController.PLACEHOLDER);}}
 void refreshEntry(long id)throws Exception{try(Cursor c=db.rawQuery("SELECT f.id,f.url FROM articles a JOIN feeds f ON f.id=a.feed_id WHERE a.id=?",new String[]{""+id})){if(c.moveToFirst())saveEntries(c.getLong(0),parse(fetch(c.getString(1))));}}

 void navigateArticle(int direction){long published=published(articleId);Scope next=scope().and(direction>0?"(published,id)<(?,?)":"(published,id)>(?,?)",""+published,""+articleId);try(Cursor c=db.query("articles",new String[]{"id"},next.where,next.args,null,null,direction>0?"published DESC,id DESC":"published ASC,id ASC","1")){if(c.moveToFirst())openArticle(c.getLong(0));else notice(t(direction>0?"No next article":"No previous article"));}}
 void navigateSubscription(int direction){ArrayList<Long> ids=new ArrayList<>();ids.add(0L);try(Cursor c=db.rawQuery("SELECT id FROM feeds ORDER BY folder COLLATE NOCASE,title COLLATE NOCASE,id",null)){while(c.moveToNext())ids.add(c.getLong(0));}int index=ids.indexOf(selectedFeed),next=index+direction;if(next<0||next>=ids.size()){notice(t(direction>0?"No next subscription":"No previous subscription"));return;}selectedFolder=null;selectedFeed=ids.get(next);articleId=0;starred=false;listPage=0;show();}
 private void articleActions(long id){String[] keys={"Mark read","Mark unread","Mark this and above read","Mark this and below read","Mark this and above unread","Mark this and below unread","Share"};String[] labels=new String[keys.length];for(int n=0;n<keys.length;n++)labels[n]=t(keys[n]);String title="";try(Cursor c=db.rawQuery("SELECT title FROM articles WHERE id=?",new String[]{""+id})){if(c.moveToFirst())title=c.getString(0);}
  new AlertDialog.Builder(this).setTitle(title).setItems(labels,(dialog,n)->{if(n<2){setRead(id,n==0);show();}else if(n==6)shareArticle(id);else confirmRange(id,n==2||n==4,n==2||n==3);}).setNegativeButton(t("Cancel"),null).show();
 }
 private void confirmRange(long anchor,boolean above,boolean read){Scope target=scope().and(above?"(published,id)>=(?,?)":"(published,id)<=(?,?)",""+published(anchor),""+anchor);long total=count(target);if(total==0){notice(t("No matching entries"));return;}String action=above?(read?"Mark this and above read":"Mark this and above unread"):(read?"Mark this and below read":"Mark this and below unread");new AlertDialog.Builder(this).setTitle(t(action)).setMessage(t("Entries affected:")+" "+total+"\n"+scopeName()+"\n"+t("Includes this entry and matching entries on other pages.")).setPositiveButton(t("Confirm"),(d,w)->job(()->markRange(target,read),t("Reading state saved"))).setNegativeButton(t("Cancel"),null).show();}
 private void markRange(Scope target,boolean read){db.beginTransaction();try{db.delete("read_undo",null,null);ArrayList<Object> args=new ArrayList<>();args.add(read?1:0);args.addAll(Arrays.asList(target.args));args.add(read?1:0);db.execSQL("INSERT INTO read_undo(article_id,previous_read,next_read) SELECT id,read,? FROM articles WHERE "+target.where+" AND read<>?",args.toArray());db.execSQL("DELETE FROM read_grace WHERE article_id IN (SELECT id FROM articles WHERE "+target.where+")",target.args);db.execSQL("UPDATE articles SET read=? WHERE id IN (SELECT article_id FROM read_undo)",new Object[]{read?1:0});if(sync!=null){if(read)sync.changedIDs("SELECT article_id FROM read_undo");else sync.unreadIDs("SELECT id FROM articles WHERE "+target.where+" UNION SELECT article_id FROM read_undo",target.args);}db.setTransactionSuccessful();}finally{db.endTransaction();}}
 private void undoReadChanges(){job(()->{db.beginTransaction();try{db.execSQL("UPDATE articles SET read=(SELECT previous_read FROM read_undo WHERE article_id=articles.id) WHERE id IN (SELECT article_id FROM read_undo) AND read=(SELECT next_read FROM read_undo WHERE article_id=articles.id)");if(sync!=null)sync.changedIDs("SELECT article_id FROM read_undo");db.delete("read_undo",null,null);db.setTransactionSuccessful();}finally{db.endTransaction();}},t("Reading state restored"));}
 static Intent shareIntent(String title,String url){if(title.length()>1000)title=title.substring(0,1000);String safe=ArticleContent.shareURL(url);if(safe.isEmpty())throw new IllegalArgumentException("This entry has no shareable web link.");return new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,safe).putExtra(Intent.EXTRA_SUBJECT,title).putExtra(Intent.EXTRA_TITLE,title);}
 private void shareArticle(long id){try(Cursor c=db.rawQuery("SELECT title,url FROM articles WHERE id=?",new String[]{""+id})){if(c.moveToFirst())try{startActivity(Intent.createChooser(shareIntent(c.getString(0),c.getString(1)),t("Share")));}catch(Exception e){notice(e.getMessage());}}}
 private void articleScreen(){
  try(Cursor c=db.rawQuery("SELECT a.title,a.body,a.url,a.star,a.read,coalesce(h.html,''),f.url,a.published,f.title FROM articles a JOIN feeds f ON f.id=a.feed_id LEFT JOIN article_content h ON h.article_id=a.id WHERE a.id=?",new String[]{""+articleId})){
   if(!c.moveToFirst()){articleId=0;show();return;}String title=c.getString(0),text=c.getString(1),url=c.getString(2),html=c.getString(5),base=url.isEmpty()?c.getString(6):url;boolean star=c.getInt(3)==1,read=c.getInt(4)==1;
   ScrollView scroll=new ScrollView(this);articleScroll=scroll;renderedArticleId=articleId;scroll.setTag("reader:article");LinearLayout content=new LinearLayout(this);content.setOrientation(1);content.setPadding(dp(8),dp(6),dp(8),dp(20));TextView subscription=label(c.getString(8).trim().isEmpty()?c.getString(6):c.getString(8),14);subscription.setTextColor(purple);subscription.setTypeface(null,1);subscription.setTag("reader:subscription");subscription.setTextIsSelectable(true);subscription.setContentDescription(t("Subscription")+": "+subscription.getText());content.addView(subscription);TextView heading=label(title,24);heading.setTextIsSelectable(true);content.addView(heading);TextView date=label(articleDate(c.getLong(7)),13);date.setTextColor(muted);date.setTag("reader:date");date.setTextIsSelectable(true);content.addView(date);
   speech.addControls(content,articleId,title,text);
   for(ArticleContent.Block block:ArticleContent.blocks(html,text,base)){
    if(block.source.isEmpty()){
     SpannableStringBuilder styled=new SpannableStringBuilder(block.text);for(android.text.style.URLSpan link:styled.getSpans(0,styled.length(),android.text.style.URLSpan.class)){int start=styled.getSpanStart(link),end=styled.getSpanEnd(link);String safe=ArticleContent.assetURL(link.getURL(),base,false);styled.removeSpan(link);if(!safe.isEmpty())styled.setSpan(new android.text.style.ClickableSpan(){public void onClick(View v){if(ArticleContent.supportedMedia(safe,""))player.open(safe,title,ArticleContent.isVideo(safe,""));else external(safe);}},start,end,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}
     for(android.text.style.ForegroundColorSpan color:styled.getSpans(0,styled.length(),android.text.style.ForegroundColorSpan.class))styled.removeSpan(color);for(android.text.style.BackgroundColorSpan color:styled.getSpans(0,styled.length(),android.text.style.BackgroundColorSpan.class))styled.removeSpan(color);
     TextView article=label("",readingSize);article.setTag("reader:body");article.setLinkTextColor(purple);article.setText(styled);article.setTextIsSelectable(true);article.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());article.setLineSpacing(dp(4),1.1f);content.addView(article);
    }else addImage(content,block);
   }
   if(html.isEmpty()&&text.indexOf('\ufffc')>=0)content.addView(label(t("Refresh feeds once to recover images in older saved entries."),15));
   for(ArticleContent.Media media:ArticleContent.media(html,base))content.addView(button(t(media.external?"Watch embedded video":"Play in app")+": "+media.title,()->{if(media.external)external(media.url);else player.open(media.url,media.title,media.video);}));
   scroll.addView(content);mainPane.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
   LinearLayout tools=row();tools.setTag("reader:actions");tools.setBackgroundColor(paper);String[] glyphs={"previous",star?"starred":"star",read?"read":"unread","minus","plus","next"};String[] names={"Previous",star?"Unstar":"Star",read?"Mark unread":"Mark read","Decrease text size","Increase text size","Next"};Runnable[] actions={()->navigateArticle(-1),()->{db.beginTransaction();try{db.execSQL("UPDATE articles SET star=? WHERE id=?",new Object[]{star?0:1,articleId});sync.articleChanged(articleId);db.setTransactionSuccessful();}finally{db.endTransaction();}show();},()->{setRead(articleId,!read);show();},()->changeReadingSize(-1),()->changeReadingSize(1),()->navigateArticle(1)};for(int n=0;n<names.length;n++)tools.addView(icon(glyphs[n],names[n],actions[n]),new LinearLayout.LayoutParams(0,dp(48),1));root.addView(tools,new LinearLayout.LayoutParams(-1,dp(48)));
   Integer offset=articleOffsets.get(articleId);if(offset!=null)scroll.post(()->scroll.scrollTo(0,offset));final long open=articleId;scroll.setOnScrollChangeListener((v,x,y,oldX,oldY)->{if(sync!=null&&articleId==open&&!Boolean.TRUE.equals(scroll.getTag())){float fraction=(float)y/Math.max(1,content.getHeight()-scroll.getHeight());sync.opened(open,fraction);}});if(sync!=null)sync.restorePosition(scroll,content,articleId);
  }
 }
 private void addImage(LinearLayout content,ArticleContent.Block block){
  LinearLayout imageBox=new LinearLayout(this);imageBox.setOrientation(1);TextView message=label(t("Loading image…"),14);imageBox.addView(message);content.addView(imageBox);ImageView view=new ImageView(this);view.setAdjustViewBounds(true);view.setScaleType(ImageView.ScaleType.FIT_CENTER);view.setContentDescription(block.alt.isEmpty()?t("Article image"):block.alt);view.setMaxHeight(dp(1200));final long generation=pageGeneration;java.util.concurrent.atomic.AtomicBoolean requested=new java.util.concurrent.atomic.AtomicBoolean();
  Runnable load=()->{message.setText(t("Loading image…"));try{imageWorker.execute(()->{try{File file=imageCache.obtain(block.source,3*1024*1024,(requested.get()||getPreferences(0).getBoolean("loadImages",true)),(a,b)->{});android.graphics.Bitmap bitmap=ArticleContent.bitmap(file);runOnUiThread(()->{if(!alive()||generation!=pageGeneration){bitmap.recycle();return;}imageBox.removeAllViews();view.setImageBitmap(bitmap);imageBox.addView(view,new LinearLayout.LayoutParams(-1,-2));if(!block.alt.isEmpty())imageBox.addView(label(block.alt,14));});}catch(Exception e){runOnUiThread(()->{if(!alive()||generation!=pageGeneration)return;message.setText(t("Image unavailable. Tap to retry.")+(block.alt.isEmpty()?"":" "+block.alt));});}});}catch(RejectedExecutionException e){message.setText(t("Image unavailable. Tap to retry."));}};
  message.setMinHeight(dp(48));message.setFocusable(true);message.setOnClickListener(v->{requested.set(true);load.run();});message.setContentDescription(t("Image unavailable. Tap to retry."));load.run();
 }
 private void feedList(){sidebarOpen=true;show();}
 private void appendOPMLFeeds(StringBuilder b,String folder){try(Cursor c=db.rawQuery("SELECT url,title FROM feeds WHERE folder=? COLLATE NOCASE ORDER BY title",new String[]{folder})){while(c.moveToNext())b.append("<outline type=\"rss\" text=\"").append(escape(c.getString(1))).append("\" xmlUrl=\"").append(escape(c.getString(0))).append("\"/>");}}
 private void addFeedDialog(){LinearLayout form=new LinearLayout(this);form.setOrientation(1);EditText url=new EditText(this);url.setHint("https://…/feed.xml");url.setInputType(17);url.setSingleLine(true);form.addView(url);form.addView(label(t("Folder"),14));ArrayList<String> folders=FolderStore.names(db);ArrayList<String> labels=new ArrayList<>();labels.add(t("(No folder)"));labels.addAll(folders);Spinner choice=new Spinner(this);choice.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels));if(selectedFolder!=null)choice.setSelection(folders.indexOf(selectedFolder)+1);form.addView(choice);new AlertDialog.Builder(this).setTitle(t("Add a new Feed")).setView(form).setPositiveButton(t("Save"),(d,w)->{String raw=url.getText().toString().trim(),folder=choice.getSelectedItemPosition()==0?"":folders.get(choice.getSelectedItemPosition()-1);job(()->{String u=validUrl(raw).toString();List<Entry> entries=parse(fetch(u));sync.allowFeed(u);db.execSQL("INSERT OR IGNORE INTO feeds(url,title,folder) VALUES(?,?,?)",new Object[]{u,new URL(u).getHost(),folder});long id;try(Cursor c=db.rawQuery("SELECT id FROM feeds WHERE url=?",new String[]{u})){c.moveToFirst();id=c.getLong(0);}saveEntries(id,entries);sync.subscriptionsChanged();},"Feed saved");}).setNegativeButton(t("Cancel"),null).show();}

 List<String[]> feedsForRefresh(long target){ArrayList<String[]> feeds=new ArrayList<>();try(Cursor c=db.query("feeds",new String[]{"id","url"},target>0?"id=?":null,target>0?new String[]{""+target}:null,null,null,"id")){while(c.moveToNext())feeds.add(new String[]{c.getString(0),c.getString(1)});}return feeds;}
 private volatile FeedRefresh.Run refreshRun;
 private void refresh(){
  if(busy){notice(t("An operation is already running."));return;}
  final long target=selectedFeed;final String folder=selectedFolder;
  job(()->{
   FeedRefresh.Run run=new FeedRefresh.Run();refreshRun=run;
   try{
    FeedRefresh.Result result=FeedRefresh.refresh(this,target,folder,run,(done,total)->runOnUiThread(()->{
     if(alive()&&status!=null)status.setText(t("Refreshing feeds")+" · "+done+" / "+total);
    }),FeedRefresh.HTTP);
    if(result.failed>0)throw new IOException(result.failed+" feed(s) failed; saved articles remain available.");
   }finally{refreshRun=null;}
  },"Refresh complete");
 }

 void job(Work action,String done){runJob(action,null,done);}
 void runJob(Work action,Runnable success,String done){if(busy){notice(t("An operation is already running."));return;}busy=true;if(status!=null){status.setVisibility(View.VISIBLE);status.setText(t("Working…"));}worker.execute(()->{String error=null;try{action.run();}catch(Exception e){error=e.getMessage()==null?"Operation failed":e.getMessage();}final String failure=error;runOnUiThread(()->{if(!alive())return;busy=false;if(failure!=null){show();notice(failure);}else{if(success!=null)success.run();show();if(done!=null&&!done.isEmpty())notice(done);}if(sync!=null)sync.schedule();});});}
 interface Work{void run()throws Exception;}
 void notice(String text){if(!stopped)Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
 boolean isWorking(){return busy;}
 void openSyncedArticle(long id){selectedFolder=null;try(Cursor c=db.rawQuery("SELECT feed_id FROM articles WHERE id=?",new String[]{""+id})){if(c.moveToFirst())selectedFeed=c.getLong(0);}starred=false;search="";readFilter="all";openArticle(id);}
 private void settings(){if(speech!=null)speech.stop();
  LinearLayout view=new LinearLayout(this);view.setOrientation(1);view.setPadding(dp(12),dp(8),dp(12),dp(16));view.setBackgroundColor(paper);
  CheckBox hideRead=new CheckBox(this);hideRead.setText(t("Hide read articles by default"));hideRead.setTextColor(ink);hideRead.setChecked(getPreferences(0).getBoolean("hideReadArticles",true));hideRead.setOnCheckedChangeListener((b,on)->{getPreferences(0).edit().putBoolean("hideReadArticles",on).apply();readFilter=on?"unread":"all";listPage=0;show();});view.addView(hideRead);
  FeedRefreshJob.addSettings(this,view);
  view.addView(label(t("Appearance"),18));RadioGroup modes=new RadioGroup(this);String[] modeKeys={"system","light","dark"},modeLabels={"System","Light","Dark"};for(int n=0;n<modeKeys.length;n++){final String mode=modeKeys[n];RadioButton choice=new RadioButton(this);choice.setId(View.generateViewId());choice.setText(t(modeLabels[n]));choice.setTextColor(ink);choice.setButtonTintList(android.content.res.ColorStateList.valueOf(purple));modes.addView(choice);choice.setChecked(getPreferences(0).getString("appearance","system").equals(mode));choice.setOnClickListener(v->{getPreferences(0).edit().putString("appearance",mode).apply();recreate();});}view.addView(modes);
  TextView sizeLabel=label(t("Text size")+": "+readingSize,16);view.addView(sizeLabel);LinearLayout textTools=row();addIcon(textTools,"minus","Decrease text size",()->{changeReadingSize(-1);sizeLabel.setText(t("Text size")+": "+readingSize);});addIcon(textTools,"plus","Increase text size",()->{changeReadingSize(1);sizeLabel.setText(t("Text size")+": "+readingSize);});view.addView(textTools);
  view.addView(button("Alternating article rows",()->new AlertDialog.Builder(this).setTitle(t("Alternating article rows")).setItems(new String[]{t("Pale purple"),t("Pale yellow"),t("None")},(d,n)->{getPreferences(0).edit().putString("rowHighlight",new String[]{"purple","yellow","none"}[n]).apply();show();}).show()));
  addRow(view,button("Import OPML",()->pick(IMPORT,"text/*")),button("Export OPML",()->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("text/x-opml");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_TITLE,"rsssplat-subscriptions.opml");startActivityForResult(i,EXPORT);}));
  view.addView(button("Get Miguel’s Reads",()->getMiguelReads()));
  view.addView(button(Distribution.PLAY_STORE?"Open in Google Play":"Check for updates",()->updater.check()));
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
  updater.addDeveloperLinks(view);
  view.addView(button("Open source licenses",()->{try(InputStream input=getAssets().open("LICENSE.txt")){TextView license=label(new String(read(input,512*1024),StandardCharsets.UTF_8),14);license.setTextIsSelectable(true);ScrollView scroll=new ScrollView(this);scroll.addView(license);new AlertDialog.Builder(this).setTitle(t("Open source licenses")).setView(scroll).setPositiveButton(t("Close"),null).show();}catch(Exception error){notice(t("The license text could not be opened."));}}));
  view.addView(button("Privacy",()->new AlertDialog.Builder(this).setTitle(t("Privacy")).setMessage(Distribution.APP_NAME+" stores subscriptions, article text, read/star state, images and media privately on this device. Feed, image and media hosts receive requests when content is loaded. Optional automatic refresh contacts feed hosts on your chosen schedule, including with the app closed; Wi-Fi only is the default network choice. Saved content works offline. "+updater.privacyNote()+"Get Miguel’s Reads downloads the featured OPML. Sharing sends the selected link to the app you choose. Optional shared-file sync is off by default. When connected, subscriptions, article headers, reading state and positions go to your chosen document provider; article bodies and media stay local. No analytics, ads or RSSSplat account. Android backup and transfer are excluded by app rules; device behavior can vary. Erasing local data disconnects sync but cannot erase exported, shared or provider copies or guarantee forensic erasure. Android uses native Java; desktop uses Go/Wails. Desktop rules and math rendering remain desktop features.").setPositiveButton(t("Close"),null).setNeutralButton("Online policy",(d,w)->external(privacyPolicyURL)).show()));
  view.addView(button("Erase All Local Data",()->new AlertDialog.Builder(this).setTitle(t("Erase All Local Data")).setMessage("Delete subscriptions, saved articles and reading state? Export OPML first if needed.").setPositiveButton(t("Delete"),(d,w)->eraseLocalData()).setNegativeButton(t("Cancel"),null).show()));
  ScrollView settingsScroll=new ScrollView(this);settingsScroll.addView(view);view.setLayoutDirection(root.getLayoutDirection());new AlertDialog.Builder(this).setTitle(t("Settings")).setView(settingsScroll).setPositiveButton(t("Close"),null).show();
 }
 void eraseLocalData(){
  if(busy){notice("Wait for the active operation to finish.");return;}
  // Revoke sync and pending work before deleting any records. Cache I/O must not skip revocation.
  FeedRefreshJob.disable(this);FeedRefresh.cancelActive();
  pageGeneration++;imageCache.cancel();imageWorker.getQueue().clear();
  try{sync.clear();}catch(Exception error){notice("Could not finish disconnecting sync. Local records were kept; retry erasing.");return;}
  try{updater.clear();}catch(Exception error){notice("Update cleanup needs retry; verified update access was revoked.");}
  db.beginTransaction();try{db.delete("article_content",null,null);db.delete("read_undo",null,null);db.delete("read_grace",null,null);db.delete("articles",null,null);db.delete("feed_refresh",null,null);db.delete("feeds",null,null);db.delete("folders",null,null);db.setTransactionSuccessful();}catch(Exception error){notice("Could not erase the database. Sync is disconnected; retry erasing.");return;}finally{db.endTransaction();}
  boolean cacheFailure=false;try{imageCache.clear();}catch(Exception error){cacheFailure=true;}
  try{player.clear();}catch(Exception error){cacheFailure=true;}
  selectedFolder=null;articleId=0;selectedFeed=0;listPage=0;search="";starred=false;show();
  if(cacheFailure)notice("Subscriptions and reading state were erased and sync disconnected. Some cached files remain; retry cache cleanup.");else notice(t("Local data erased"));
 }
 private void pick(int request,String type){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(type);if(request==IMPORT){i.setType("*/*");i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"text/xml","text/x-opml","application/xml","application/octet-stream"});}if(request==MEDIA){i.setType("*/*");i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"audio/*","video/*","application/ogg"});}startActivityForResult(i,request);}
 @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;Uri uri=data.getData();if(!"content".equals(uri.getScheme())){notice("Choose a document provider file.");return;}if(request==SYNC_FILE||request==SYNC_CREATE){sync.selected(uri,data.getFlags(),request==SYNC_CREATE);return;}if(request==MEDIA){player.openDocument(uri);return;}if(!"content".equals(uri.getScheme())){notice("Choose a document provider file.");return;}job(()->{
  if(request==IMPORT){try(InputStream in=getContentResolver().openInputStream(uri)){String message=importSubscriptions(read(in,MAX_BYTES));runOnUiThread(()->notice(message));}}
  else if(request==EXPORT){StringBuilder b=new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><opml version=\"2.0\"><head><title>RSSSplat</title></head><body>");for(String folder:FolderStore.names(db)){b.append("<outline text=\"").append(escape(folder)).append("\">");appendOPMLFeeds(b,folder);b.append("</outline>");}appendOPMLFeeds(b,"");b.append("</body></opml>");try(OutputStream out=getContentResolver().openOutputStream(uri,"w")){if(out==null)throw new IOException("Provider refused output");out.write(b.toString().getBytes(StandardCharsets.UTF_8));out.flush();}catch(Exception e){throw new IOException("Export failed; provider document may be incomplete. Try a new file.",e);}}
  else if(request==LANGUAGE){JSONObject pack;try(InputStream in=getContentResolver().openInputStream(uri)){String raw=new String(read(in,512*1024),StandardCharsets.UTF_8);jsonDepth(raw);pack=new JSONObject(raw);}String code=pack.getString("code"),dir=pack.getString("direction");if(!code.matches("[a-z]{2}")||code.equals("en")||(!dir.equals("ltr")&&!dir.equals("rtl"))||pack.getString("name").length()>80)throw new IOException("Invalid language pack");JSONObject dict=pack.getJSONObject("strings");Iterator<String> keys=dict.keys();while(keys.hasNext()){String k=keys.next();if(!(dict.get(k) instanceof String))throw new IOException("Pack values must be text");}File target=new File(packs,code+".json"),temp=new File(packs,code+".tmp");try(FileOutputStream out=new FileOutputStream(temp)){out.write(pack.toString().getBytes(StandardCharsets.UTF_8));out.getFD().sync();}if(!temp.renameTo(target))throw new IOException("Could not install pack");}
 },"Done");}
 private static String escape(String s){return s.replace("&","&amp;").replace("\"","&quot;").replace("<","&lt;").replace(">","&gt;");}
 void external(String url){try{String safe=ArticleContent.shareURL(url);if(safe.isEmpty())throw new IOException("Invalid link");startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(safe)));}catch(Exception e){notice("Cannot open this web link.");}}
 static URL validUrl(String input)throws Exception{if(input.length()>4096)throw new IOException("URL too long");URL u=new URL(input);if(!u.getProtocol().equals("https")||u.getHost().isEmpty()||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))throw new IOException("Use an HTTPS feed URL on port 443.");return u;}
 private byte[] fetch(String input)throws Exception{return SecureHttp.fetch(input,MAX_BYTES,"application/rss+xml, application/atom+xml, application/feed+json, application/xml",connection->activeConnection=connection);}
 static byte[] read(InputStream in,int limit)throws IOException{if(in==null)throw new IOException("Provider refused input");ByteArrayOutputStream out=new ByteArrayOutputStream();copy(in,out,limit);return out.toByteArray();}
 static void copy(InputStream in,OutputStream out,int limit)throws IOException{byte[] buffer=new byte[8192];int count,total=0;while((count=in.read(buffer))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("Cancelled");total+=count;if(total>limit)throw new IOException("Input exceeds size limit");out.write(buffer,0,count);}}
 static Document xml(byte[] bytes)throws Exception{String data=new String(bytes,StandardCharsets.UTF_8);if(data.indexOf('\0')>=0||data.toUpperCase(Locale.ROOT).contains("<!DOCTYPE")||data.toUpperCase(Locale.ROOT).contains("<!ENTITY"))throw new IOException("XML declarations with entities are not supported");if(bytes.length>MAX_BYTES)throw new IOException("XML exceeds 4 MiB");javax.xml.parsers.SAXParserFactory sf=javax.xml.parsers.SAXParserFactory.newInstance();sf.setNamespaceAware(true);org.xml.sax.XMLReader reader=sf.newSAXParser().getXMLReader();reader.setEntityResolver((p,s)->{throw new org.xml.sax.SAXException("External entities disabled");});reader.setContentHandler(new org.xml.sax.helpers.DefaultHandler(){int depth=0,count=0;public void startElement(String u,String l,String q,org.xml.sax.Attributes a)throws org.xml.sax.SAXException{if(++depth>64||++count>20000||a.getLength()>100)throw new org.xml.sax.SAXException("XML structure exceeds limits");}public void endElement(String u,String l,String q){depth--;}});reader.parse(new org.xml.sax.InputSource(new ByteArrayInputStream(bytes)));DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setExpandEntityReferences(false);DocumentBuilder b=f.newDocumentBuilder();b.setEntityResolver((p,s)->{throw new org.xml.sax.SAXException("External entities disabled");});return b.parse(new ByteArrayInputStream(bytes));}
 static class Entry{String guid,title,body,url,html;long published;Entry(String g,String t,String b,String u){this(g,t,b,u,"");}Entry(String g,String t,String b,String u,String h){guid=g;title=t;body=b;url=u;html=h;}}
 static String child(Element e,String...names){for(String n:names){NodeList all=e.getElementsByTagNameNS("*",n);if(all.getLength()>0)return all.item(0).getTextContent();all=e.getElementsByTagName(n);if(all.getLength()>0)return all.item(0).getTextContent();}return "";}
 static long parseDates(String...values){for(String value:values){long time=parseDate(value);if(time>0)return time;}return 0;}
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
  if(!name.matches("(?i)p|div|span|br|b|strong|i|em|u|ul|ol|li|blockquote|h[1-6]|a|img|audio|video|source|iframe|embed"))return;
  html.append('<').append(name);for(String attribute:new String[]{"src","href","alt","type","title","data-src","srcset","data-media-type"})if(element.hasAttribute(attribute))html.append(' ').append(attribute).append("=\"").append(escape(element.getAttribute(attribute))).append('"');html.append('>');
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
    html=ArticleContent.clean(html);Entry parsed=new Entry(id,item.optString("title",url),plain(html),url,html);parsed.published=parseDates(item.optString("date_published",""),item.optString("date_modified",""));result.add(parsed);
   }return result;
  }
  Document doc=xml(bytes);NodeList items=doc.getElementsByTagNameNS("*","item");if(items.getLength()==0)items=doc.getElementsByTagNameNS("*","entry");if(items.getLength()==0)items=doc.getElementsByTagName("item");if(items.getLength()==0)items=doc.getElementsByTagName("entry");
  for(int i=0;i<Math.min(items.getLength(),1000);i++){
   Element item=(Element)items.item(i);String title=plain(child(item,"title")),url=child(item,"link"),html=content(item);NodeList links=item.getElementsByTagNameNS("*","link");
   for(int n=0;n<links.getLength();n++){Element link=(Element)links.item(n);if(link.hasAttribute("href")&&(!link.hasAttribute("rel")||link.getAttribute("rel").equals("alternate"))){url=link.getAttribute("href");break;}}
   for(String name:new String[]{"enclosure","content","thumbnail","link"}){
    NodeList enclosed=item.getElementsByTagNameNS("*",name);if(enclosed.getLength()==0)enclosed=item.getElementsByTagName(name);
    for(int n=0;n<Math.min(enclosed.getLength(),12);n++){Element element=(Element)enclosed.item(n);String src=element.getAttribute("url");if(src.isEmpty()&&name.equals("content"))src=element.getAttribute("src");if(name.equals("link")&&element.getAttribute("rel").equals("enclosure"))src=element.getAttribute("href");String type=element.getAttribute("type");if(name.equals("thumbnail")||element.getAttribute("medium").equals("image"))type="image/*";html=attachment(html,src,type,title);}
   }
   String guid=child(item,"guid","id").trim();if(guid.isEmpty()){guid=url.trim();if(guid.isEmpty())guid=AssetCache.key(child(item,"title")+"|"+child(item,"pubDate","published","date","updated")+"|"+child(item,"description","summary")).substring(0,32);}html=ArticleContent.clean(html);Entry parsed=new Entry(guid,title,plain(html),url,html);parsed.published=parseDates(child(item,"pubDate"),child(item,"published"),child(item,"date"),child(item,"updated"));result.add(parsed);
  }
  if(result.isEmpty())throw new IOException("No RSS, Atom, RDF or JSON Feed entries found.");return result;
 }
 private void saveEntries(long id,List<Entry> items){ReaderStore.saveEntries(db,id,items,sync!=null&&sync.isEnabled());}
 private String importSubscriptions(byte[] bytes)throws Exception{
  Document document=xml(bytes);if(!document.getDocumentElement().getTagName().equals("opml"))throw new IOException("Choose an OPML subscription file");NodeList nodes=document.getElementsByTagName("outline");if(nodes.getLength()>5000)throw new IOException("Too many subscriptions");int added=0,skipped=0;
  db.beginTransaction();try{
   for(int n=0;n<nodes.getLength();n++){Element e=(Element)nodes.item(n);String u=e.getAttribute("xmlUrl");if(u.isEmpty()){String name=e.getAttribute("text");if(name.isEmpty())name=e.getAttribute("title");if(!name.trim().isEmpty())db.execSQL("INSERT OR IGNORE INTO folders(name) VALUES(?)",new Object[]{name});continue;}try{u=validUrl(u).toString();}catch(Exception ignored){skipped++;continue;}String title=e.getAttribute("title");if(title.isEmpty())title=e.getAttribute("text");String folder="";if(e.getParentNode() instanceof Element){Element parent=(Element)e.getParentNode();if(parent.getTagName().equals("outline"))folder=parent.getAttribute("text");}
    sync.allowFeed(u);ContentValues values=new ContentValues();values.put("url",u);values.put("title",title.isEmpty()?new URL(u).getHost():title);values.put("folder",folder);if(db.insertWithOnConflict("feeds",null,values,SQLiteDatabase.CONFLICT_IGNORE)==-1)skipped++;else added++;
   }db.setTransactionSuccessful();
  }finally{db.endTransaction();}return added+" "+t("subscriptions added")+", "+skipped+" "+t("duplicates or unsupported addresses skipped");
 }
 private void getMiguelReads(){final String[] message={""};runJob(()->message[0]=importSubscriptions(fetch("https://mguhlin.github.io/rsssplat/downloads/MiguelsReads_RSSsplat.opml")),()->notice(message[0]),null);}

}
