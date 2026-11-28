package org.splatworks.rsssplat;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;
import java.util.regex.*;

/** Explicit preview-channel updates: fixed repository, digest, identity and signing checks. */
final class UpdateController {
    static final int LIMIT=32*1024*1024;
    private static final String RELEASES="https://api.github.com/repos/mguhlin/rsssplat/releases?per_page=10";
    private final MainActivity activity;
    private volatile HttpURLConnection connection;
    private boolean closed,pending;
    UpdateController(MainActivity activity){this.activity=activity;}
    static final class Candidate {
        final String version,url,hash;
        Candidate(String version,String url,String hash){this.version=version;this.url=url;this.hash=hash;}
    }
    static int compare(String left,String right){
        Pattern pattern=Pattern.compile("^(?:v|android-v)?(\\d{1,5})\\.(\\d{1,5})\\.(\\d{1,5})(?:-preview)?$");Matcher a=pattern.matcher(left),b=pattern.matcher(right);
        if(!a.matches()||!b.matches())return 0;
        for(int n=1;n<=3;n++){int result=Integer.compare(Integer.parseInt(a.group(n)),Integer.parseInt(b.group(n)));if(result!=0)return result;}return 0;
    }
    static Candidate latest(JSONArray releases,String current)throws Exception{
        Candidate result=null;
        for(int n=0;n<Math.min(releases.length(),20);n++){
            JSONObject release=releases.getJSONObject(n);if(release.optBoolean("draft"))continue;String version=release.optString("tag_name");
            if(compare(version,current)<=0||(result!=null&&compare(version,result.version)<=0))continue;
            JSONArray assets=release.optJSONArray("assets");if(assets==null)continue;
            for(int i=0;i<assets.length();i++){
                JSONObject asset=assets.getJSONObject(i);if(!asset.optString("name").equals("RSSSplat-Android-preview.apk"))continue;
                String url=asset.optString("browser_download_url"),digest=asset.optString("digest");URL parsed=MainActivity.validUrl(url);
                if(!parsed.getHost().equals("github.com")||!parsed.getPath().startsWith("/mguhlin/rsssplat/releases/download/")||!digest.matches("sha256:[0-9a-f]{64}")||asset.optLong("size",LIMIT+1)>LIMIT)continue;
                result=new Candidate(version,url,digest.substring(7));
            }
        }
        return result;
    }
    void check(){final Candidate[] selected={null};activity.runJob(()->{
        String current=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionName;
        byte[] bytes=SecureHttp.fetch(RELEASES,2*1024*1024,"application/vnd.github+json",c->connection=c);
        selected[0]=latest(new JSONArray(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)),current);
    },()->{if(closed)return;if(selected[0]==null){activity.notice(activity.t("You have the latest Android version."));return;}Candidate candidate=selected[0];new AlertDialog.Builder(activity).setTitle(activity.t("Update available")+" · "+candidate.version).setMessage(activity.t("Download and install this update? Your subscriptions and reading state stay in this app. Android will ask for installation approval.")).setPositiveButton(activity.t("Install update"),(d,w)->download(candidate)).setNegativeButton(activity.t("Cancel"),null).show();},null);}
    private void download(Candidate candidate){activity.runJob(()->{
        File temp=File.createTempFile("rsssplat-update-",".apk",activity.getCacheDir());
        try{
            SecureHttp.download(candidate.url,temp,LIMIT,"application/vnd.android.package-archive",c->connection=c,(a,b)->{});
            verify(activity,temp,candidate.hash);
            File target=new File(activity.getCacheDir(),"rsssplat-update.apk");if(target.exists()&&!target.delete())throw new IOException("Cannot replace previous update");if(!temp.renameTo(target))throw new IOException("Cannot save verified update");
            remember(activity,candidate.hash);
        }finally{temp.delete();}
    },this::install,null);}
    static String sha256(File file)throws Exception{MessageDigest digest=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] buffer=new byte[32768];int n;while((n=in.read(buffer))!=-1)digest.update(buffer,0,n);}StringBuilder out=new StringBuilder();for(byte value:digest.digest())out.append(String.format(Locale.ROOT,"%02x",value&255));return out.toString();}
    static void verify(Context context,File file,String expected)throws Exception{
        if(file.length()==0||file.length()>LIMIT||!expected.matches("[0-9a-f]{64}")||!sha256(file).equals(expected))throw new IOException("Update checksum verification failed");
        PackageManager manager=context.getPackageManager();int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo next=manager.getPackageArchiveInfo(file.toString(),flags),current=manager.getPackageInfo(context.getPackageName(),flags);
        if(next==null||!context.getPackageName().equals(next.packageName))throw new IOException("Update package identity does not match");
        long nextCode=Build.VERSION.SDK_INT>=28?next.getLongVersionCode():next.versionCode,currentCode=Build.VERSION.SDK_INT>=28?current.getLongVersionCode():current.versionCode;
        if(nextCode<=currentCode)throw new IOException("Update is not newer than this installation");
        android.content.pm.Signature[] a=Build.VERSION.SDK_INT>=28?next.signingInfo.getApkContentsSigners():next.signatures,b=Build.VERSION.SDK_INT>=28?current.signingInfo.getApkContentsSigners():current.signatures;
        if(a==null||b==null||a.length!=1||b.length!=1||!MessageDigest.isEqual(a[0].toByteArray(),b[0].toByteArray()))throw new IOException("Update signing identity does not match");
    }
    static void remember(Context context,String hash)throws IOException{
        String token=UUID.randomUUID().toString()+UUID.randomUUID().toString();
        if(!context.getSharedPreferences("updates",0).edit().putString("sha256",hash).putString("token",token).putLong("expires",System.currentTimeMillis()+60*60*1000).commit())throw new IOException("Cannot save update grant");
    }
    void install(){
        if(closed)return;
        if(!activity.getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(activity).setTitle(activity.t("Allow app updates")).setMessage(activity.t("Allow RSSSplat to request updates on the next Android screen, then return here. Installation still requires your confirmation.")).setPositiveButton(activity.t("Open settings"),(d,w)->{pending=true;activity.getSharedPreferences("updates",0).edit().putBoolean("pending",true).apply();activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));}).setNegativeButton(activity.t("Cancel"),null).show();return;
        }
        try{
            File file=new File(activity.getCacheDir(),"rsssplat-update.apk");String hash=activity.getSharedPreferences("updates",0).getString("sha256","");verify(activity,file,hash);remember(activity,hash);
            String token=activity.getSharedPreferences("updates",0).getString("token","");Uri uri=new Uri.Builder().scheme("content").authority(activity.getPackageName()+".updates").appendPath("install").appendPath(token).build();
            Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);intent.setClipData(ClipData.newRawUri("RSSSplat update",uri));activity.startActivity(intent);
        }catch(Exception e){activity.notice("Update could not be installed. Your existing app data is unchanged.");}
    }
    void onResume(){if(pending||activity.getSharedPreferences("updates",0).getBoolean("pending",false)){pending=false;activity.getSharedPreferences("updates",0).edit().putBoolean("pending",false).apply();if(activity.getPackageManager().canRequestPackageInstalls())install();else activity.notice(activity.t("Update installation was not allowed."));}}
    void clear(){pending=false;activity.revokeUriPermission(new Uri.Builder().scheme("content").authority(activity.getPackageName()+".updates").build(),Intent.FLAG_GRANT_READ_URI_PERMISSION);activity.getSharedPreferences("updates",0).edit().clear().commit();new File(activity.getCacheDir(),"rsssplat-update.apk").delete();}
    void close(){closed=true;if(connection!=null)connection.disconnect();}
}
