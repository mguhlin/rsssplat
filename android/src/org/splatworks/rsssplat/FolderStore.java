package org.splatworks.rsssplat;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.ArrayList;

/** Additive local registry keeps empty folders without rewriting subscription data. */
final class FolderStore {
 static void ensure(SQLiteDatabase db){db.execSQL("CREATE TABLE IF NOT EXISTS folders(name TEXT PRIMARY KEY COLLATE NOCASE NOT NULL)");}
 static ArrayList<String> names(SQLiteDatabase db){ArrayList<String> names=new ArrayList<>();try(Cursor c=db.rawQuery("SELECT name FROM folders UNION SELECT folder FROM feeds WHERE folder<>'' ORDER BY 1 COLLATE NOCASE",null)){while(c.moveToNext())names.add(c.getString(0));}return names;}
 static String valid(String value){String name=value.trim();if(name.isEmpty()||name.length()>80||name.matches("(?s).*[\\p{Cntrl}].*"))throw new IllegalArgumentException("Use a folder name of 1–80 characters without control characters.");return name;}
 static void create(SQLiteDatabase db,String value){String name=valid(value);db.beginTransaction();try{for(String existing:names(db))if(existing.equalsIgnoreCase(name))throw new IllegalArgumentException("A folder with that name already exists.");db.execSQL("INSERT INTO folders(name) VALUES(?)",new Object[]{name});db.setTransactionSuccessful();}finally{db.endTransaction();}}
 static void rename(SQLiteDatabase db,String old,String value){String name=valid(value);db.beginTransaction();try{for(String existing:names(db))if(!existing.equalsIgnoreCase(old)&&existing.equalsIgnoreCase(name))throw new IllegalArgumentException("A folder with that name already exists.");db.execSQL("DELETE FROM folders WHERE name=?",new Object[]{old});db.execSQL("INSERT INTO folders(name) VALUES(?)",new Object[]{name});db.execSQL("UPDATE feeds SET folder=? WHERE folder=? COLLATE NOCASE",new Object[]{name,old});db.setTransactionSuccessful();}finally{db.endTransaction();}}
 static void remove(SQLiteDatabase db,String name){db.beginTransaction();try{db.execSQL("UPDATE feeds SET folder='' WHERE folder=? COLLATE NOCASE",new Object[]{name});db.delete("folders","name=?",new String[]{name});db.setTransactionSuccessful();}finally{db.endTransaction();}}
 static void move(SQLiteDatabase db,long id,String folder){if(!folder.isEmpty()){boolean found=false;for(String name:names(db))if(name.equals(folder))found=true;if(!found)throw new IllegalArgumentException("Choose an existing folder.");}db.execSQL("UPDATE feeds SET folder=? WHERE id=?",new Object[]{folder,id});}
 static void moveMany(SQLiteDatabase db,long[] ids,String folder,String newName){
  if(ids.length==0||ids.length>5000)throw new IllegalArgumentException("Select between 1 and 5,000 subscriptions.");
  db.beginTransaction();try{
   java.util.HashSet<Long> unique=new java.util.HashSet<>();for(long id:ids){if(id<=0)throw new IllegalArgumentException("Choose valid subscriptions.");if(!unique.add(id))continue;try(Cursor c=db.rawQuery("SELECT id FROM feeds WHERE id=?",new String[]{""+id})){if(!c.moveToFirst())throw new IllegalArgumentException("A selected subscription no longer exists. Close this dialog and select again.");}}
   if(newName!=null){folder=valid(newName);for(String name:names(db))if(name.equalsIgnoreCase(folder))throw new IllegalArgumentException("A folder with that name already exists. Choose it from the folder list.");db.execSQL("INSERT INTO folders(name) VALUES(?)",new Object[]{folder});}
   else if(!folder.isEmpty()){boolean exists=false;for(String name:names(db))if(name.equals(folder))exists=true;if(!exists)throw new IllegalArgumentException("Choose an existing folder or create a new one.");}
   for(long id:unique)db.execSQL("UPDATE feeds SET folder=? WHERE id=?",new Object[]{folder,id});db.setTransactionSuccessful();
  }finally{db.endTransaction();}
 }
}
