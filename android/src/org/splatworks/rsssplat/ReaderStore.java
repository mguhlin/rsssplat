package org.splatworks.rsssplat;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.net.URL;
import java.util.List;
/** The same local store is used by the reader and the system refresh job. */
final class ReaderStore {
 static synchronized SQLiteDatabase open(Context context){
  SQLiteDatabase db=context.openOrCreateDatabase("reader.db",0,null);
  db.enableWriteAheadLogging();db.execSQL("PRAGMA synchronous=FULL");
  db.execSQL("CREATE TABLE IF NOT EXISTS feeds(id INTEGER PRIMARY KEY,url TEXT UNIQUE NOT NULL,title TEXT NOT NULL,folder TEXT NOT NULL DEFAULT '')");
  db.execSQL("CREATE TABLE IF NOT EXISTS articles(id INTEGER PRIMARY KEY,feed_id INTEGER NOT NULL,guid TEXT NOT NULL,title TEXT NOT NULL,body TEXT NOT NULL,url TEXT NOT NULL,read INTEGER NOT NULL DEFAULT 0,star INTEGER NOT NULL DEFAULT 0,UNIQUE(feed_id,guid))");
  db.execSQL("CREATE TABLE IF NOT EXISTS article_content(article_id INTEGER PRIMARY KEY,html TEXT NOT NULL)");
  db.execSQL("CREATE TABLE IF NOT EXISTS read_undo(article_id INTEGER PRIMARY KEY,previous_read INTEGER NOT NULL,next_read INTEGER NOT NULL)");
  // Local navigation grace only; read flags still sync immediately.
  db.execSQL("CREATE TABLE IF NOT EXISTS read_grace(article_id INTEGER PRIMARY KEY,hide_after INTEGER NOT NULL)");
  boolean hasPublished=false;try(Cursor columns=db.rawQuery("PRAGMA table_info(articles)",null)){while(columns.moveToNext())if(columns.getString(1).equals("published"))hasPublished=true;}if(!hasPublished)db.execSQL("ALTER TABLE articles ADD COLUMN published INTEGER NOT NULL DEFAULT 0");
  FolderStore.ensure(db);
  FeedRefresh.ensureSchema(db);
  return db;
 }
 static void saveEntries(SQLiteDatabase db,long id,List<MainActivity.Entry> items,boolean synced){
  db.beginTransaction();try{
   String base;try(Cursor c=db.rawQuery("SELECT url FROM feeds WHERE id=?",new String[]{""+id})){if(!c.moveToFirst()){db.setTransactionSuccessful();return;}base=c.getString(0);}
   for(MainActivity.Entry e:items){if(e.guid.isEmpty())continue;try{if(!e.url.isEmpty())e.url=new URL(new URL(base),e.url).toString();}catch(Exception ignored){}
    db.execSQL("UPDATE articles SET guid=? WHERE feed_id=? AND guid<>? AND TRIM(guid,CHAR(9)||CHAR(10)||CHAR(13)||' ')=? AND NOT EXISTS(SELECT 1 FROM articles other WHERE other.feed_id=? AND other.guid=?)",new Object[]{e.guid,id,e.guid,e.guid,id,e.guid});
    db.execSQL("INSERT OR IGNORE INTO articles(feed_id,guid,title,body,url) VALUES(?,?,?,?,?)",new Object[]{id,e.guid,e.title,e.body,e.url});
    db.execSQL("UPDATE articles SET title=?,body=?,url=?,published=CASE WHEN ?>0 THEN ? ELSE published END WHERE feed_id=? AND guid=?",new Object[]{e.title,e.body,e.url,e.published,e.published,id,e.guid});
    db.execSQL("INSERT OR REPLACE INTO article_content(article_id,html) SELECT id,? FROM articles WHERE feed_id=? AND guid=?",new Object[]{e.html,id,e.guid});
   }
   if(!synced)db.execSQL("DELETE FROM articles WHERE feed_id=? AND star=0 AND id NOT IN (SELECT id FROM articles WHERE feed_id=? ORDER BY id DESC LIMIT 500)",new Object[]{id,id});
   if(synced)db.execSQL("DELETE FROM article_content WHERE article_id IN (SELECT id FROM articles WHERE feed_id=? AND star=0 AND id NOT IN (SELECT id FROM articles WHERE feed_id=? ORDER BY published DESC,id DESC LIMIT 500))",new Object[]{id,id});
   db.execSQL("DELETE FROM article_content WHERE article_id NOT IN (SELECT id FROM articles)");db.execSQL("DELETE FROM read_undo WHERE article_id NOT IN (SELECT id FROM articles)");db.execSQL("DELETE FROM read_grace WHERE article_id NOT IN (SELECT id FROM articles)");
   applySavedStates(db);db.setTransactionSuccessful();
  }finally{db.endTransaction();}
 }
 static void applySavedStates(SQLiteDatabase db){
  try(Cursor table=db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='sync_records'",null)){if(!table.moveToFirst())return;}
  try(Cursor c=db.rawQuery("SELECT record FROM sync_records WHERE kind IN ('read','star')",null)){
   while(c.moveToNext())try{
    org.json.JSONObject record=new org.json.JSONObject(c.getString(0)),v=record.getJSONObject("value");String column=record.getString("kind"),guid=v.optString("guid","");
    db.execSQL("UPDATE articles SET "+column+"=? WHERE feed_id IN (SELECT id FROM feeds WHERE url=?) AND "+(guid.isEmpty()?"url=?":"TRIM(guid,CHAR(9)||CHAR(10)||CHAR(13)||' ')=?"),new Object[]{v.getBoolean("value")?1:0,v.getString("feed"),guid.isEmpty()?v.optString("url",""):guid});
   }catch(org.json.JSONException ignored){}
  }
 }
}
