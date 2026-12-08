package org.splatworks.rsssplat;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Locale;

/** The paid Play edition delegates purchase, delivery and updates to Google Play. */
final class UpdateController {
 private final MainActivity activity;
 UpdateController(MainActivity activity){this.activity=activity;}
 static Intent storeIntent(String packageName,boolean nativeStore){
  Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse((nativeStore?"market://details?id=":"https://play.google.com/store/apps/details?id=")+packageName));
  if(nativeStore)intent.setPackage("com.android.vending");
  return intent;
 }
 void check(){
  try{activity.startActivity(storeIntent(activity.getPackageName(),true));}
  catch(ActivityNotFoundException unavailable){try{activity.startActivity(storeIntent(activity.getPackageName(),false));}catch(ActivityNotFoundException noBrowser){activity.notice(activity.t("Google Play could not be opened on this device."));}}
 }
 void addDeveloperLinks(android.widget.LinearLayout view){view.addView(activity.button("About the Developer",()->activity.external("https://splatworks.org/wiki/about-developer")));}
 String privacyNote(){return "App purchases and updates are managed by Google Play. Open in Google Play opens this app's store listing. RSSsplat Plus does not receive payment-card details. ";}
 static String sha256(File file)throws Exception{
  MessageDigest digest=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] bytes=new byte[32768];int n;while((n=in.read(bytes))!=-1)digest.update(bytes,0,n);}
  StringBuilder out=new StringBuilder();for(byte b:digest.digest())out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();
 }
 void clear(){}
 void close(){}
}
