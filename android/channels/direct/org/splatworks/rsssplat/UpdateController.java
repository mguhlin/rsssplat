package org.splatworks.rsssplat;
import android.app.AlertDialog;import android.content.*;import android.net.Uri;import org.json.*;import java.io.*;import java.net.*;import java.security.*;import java.util.*;import java.util.regex.*;
/** Checks release metadata only. Never downloads, grants or installs executable packages. */
final class UpdateController {
 private static final String RELEASES="https://api.github.com/repos/mguhlin/rsssplat/releases?per_page=10";
 private final MainActivity activity;private volatile HttpURLConnection connection;private boolean closed;
 UpdateController(MainActivity activity){this.activity=activity;}
 static final class Candidate{final String version,url;Candidate(String version,String url){this.version=version;this.url=url;}}
 static int compare(String left,String right){Pattern p=Pattern.compile("^(?:v|android-v)?(\\d{1,5})\\.(\\d{1,5})\\.(\\d{1,5})(?:-preview)?$");Matcher a=p.matcher(left),b=p.matcher(right);if(!a.matches()||!b.matches())return 0;for(int n=1;n<=3;n++){int c=Integer.compare(Integer.parseInt(a.group(n)),Integer.parseInt(b.group(n)));if(c!=0)return c;}return 0;}
 static Candidate latest(JSONArray releases,String current)throws Exception{
  Candidate result=null;for(int n=0;n<Math.min(releases.length(),20);n++){JSONObject r=releases.getJSONObject(n);String version=r.optString("tag_name");if(r.optBoolean("draft")||compare(version,current)<=0||(result!=null&&compare(version,result.version)<=0))continue;
   String link=r.optString("html_url");URL url=MainActivity.validUrl(link);if(!url.getHost().equals("github.com")||!url.getPath().equals("/mguhlin/rsssplat/releases/tag/"+version)||url.getQuery()!=null||url.getRef()!=null)continue;
   JSONArray assets=r.optJSONArray("assets");if(assets==null)continue;for(int i=0;i<assets.length();i++)if(assets.getJSONObject(i).optString("name").equals("RSSSplat-Android-preview.apk"))result=new Candidate(version,url.toString());
  }return result;
 }
 void check(){final Candidate[] selected={null};activity.runJob(()->{String current=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionName;String raw=new String(SecureHttp.fetch(RELEASES,2*1024*1024,"application/vnd.github+json",c->connection=c),java.nio.charset.StandardCharsets.UTF_8);MainActivity.jsonDepth(raw);selected[0]=latest(new JSONArray(raw),current);},()->{if(closed)return;if(selected[0]==null){activity.notice(activity.t("You have the latest Android version."));return;}Candidate candidate=selected[0];new AlertDialog.Builder(activity).setTitle(activity.t("Update available")+" · "+candidate.version).setMessage("Open the official release page? Download and install the APK using Android's normal controls. RSSSplat does not download or install app packages. Keep Play Protect enabled; do not override an unresolved warning.").setPositiveButton("View download page",(d,w)->activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(candidate.url)))).setNegativeButton(activity.t("Cancel"),null).show();},null);}
 void addDeveloperLinks(android.widget.LinearLayout view){activity.addRow(view,activity.button("About the Developer",()->activity.external("https://splatworks.org/wiki/about-developer")),activity.button("Buy Me a Coffee",()->activity.external("https://buymeacoffee.com/drawsplat")));}
 String privacyNote(){return "Check for updates reads GitHub release metadata and can open its public download page; it never downloads or installs APKs. ";}
 static String sha256(File file)throws Exception{MessageDigest digest=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] bytes=new byte[32768];int n;while((n=in.read(bytes))!=-1)digest.update(bytes,0,n);}StringBuilder out=new StringBuilder();for(byte b:digest.digest())out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}
 void clear(){activity.revokeUriPermission(new Uri.Builder().scheme("content").authority(activity.getPackageName()+".updates").build(),Intent.FLAG_GRANT_READ_URI_PERMISSION);activity.getSharedPreferences("updates",0).edit().clear().commit();new File(activity.getCacheDir(),"rsssplat-update.apk").delete();}
 void close(){closed=true;if(connection!=null)connection.disconnect();}
}
