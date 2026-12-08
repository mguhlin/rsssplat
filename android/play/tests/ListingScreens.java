package org.splatworks.rsssplat;
import android.app.*;import android.os.*;import android.database.sqlite.*;import android.graphics.Bitmap;import android.widget.*;import java.io.*;
/** Actual native screenshots with authored sample content, on the QA emulator only. */
public class ListingScreens extends ReadingToolsChecks {
 void shot(String name)throws Exception{waitForIdleSync();Thread.sleep(350);Bitmap bitmap=getUiAutomation().takeScreenshot();if(bitmap==null)throw new IOException("Screenshot unavailable");File dir=new File(getTargetContext().getExternalFilesDir(null),"listing");dir.mkdirs();try(FileOutputStream out=new FileOutputStream(new File(dir,name))){if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("Screenshot export failed");}finally{bitmap.recycle();}}
 public void onStart(){Bundle result=new Bundle();try{
  getUiAutomation();startReader();activity.getPreferences(0).edit().putString("locale","en_US").putString("appearance","light").putBoolean("hideReadArticles",false).putBoolean("loadImages",false).commit();
  db.execSQL("INSERT INTO folders(name) VALUES('Learning'),('Technology'),('For later')");
  db.execSQL("INSERT INTO feeds(id,url,title,folder) VALUES(6000,'https://example.org/learning','Classroom reflections','Learning'),(6001,'https://example.org/technology','Technology notes','Technology'),(6002,'https://example.org/arts','Arts and ideas','For later')");
  String body="Keep the stories you care about together. RSSsplat Plus saves article text on your device so you can return to it offline.\n\nBuild a reading list from the publishers you choose. Topic folders help you separate professional reading, personal interests and stories to revisit.\n\nWhen you want to listen, Read aloud uses an installed offline voice. Adjust the speed or pause while you take a note.\n\nYour subscriptions stay in private app storage. Export OPML to take your subscriptions and folders to another reader.";
  db.execSQL("INSERT INTO articles(id,feed_id,guid,title,body,url,published,read,star) VALUES(60000,6000,'reading','Make room for thoughtful reading',?,'https://example.org/reading',1740830400,0,1),(60001,6001,'tools','Choose tools that leave room for thinking','Save the ideas that matter and come back to them when you have time.','https://example.org/tools',1740744000,0,0),(60002,6002,'ideas','A place for your next good idea','A small reading list can make space for a new perspective.','https://example.org/ideas',1740657600,0,0)",new Object[]{body});
  list(0,false,"");shot("01-topic-folders.png");ui(()->activity.openArticle(60000));shot("02-offline-reading.png");list(0,false,"");
  ui(()->call(activity,"organizeSubscriptions",new Class<?>[]{}));if(!clickDialog("Learning / Classroom reflections",false)||!clickDialog("Technology / Technology notes",false))throw new IOException("Selection dialog unavailable");shot("03-select-subscriptions.png");
  ui(()->activity.finish());result.putString("result","PASS: native listing screenshots saved with sample content");finish(0,result);
 }catch(Throwable error){result.putString("result","FAIL: "+error);finish(1,result);}}
}
