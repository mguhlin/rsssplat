package org.splatworks.rsssplat;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;

/** A single expiring read grant for the verified update APK, never arbitrary app files. */
public final class UpdateProvider extends ContentProvider {
    public boolean onCreate() { return true; }
    private File checked(Uri uri) throws FileNotFoundException {
        Context context = getContext(); SharedPreferences prefs = context.getSharedPreferences("updates",0);
        List<String> path = uri.getPathSegments(); String token = prefs.getString("token", "");
        if (!"content".equals(uri.getScheme()) || !uri.getAuthority().equals(context.getPackageName()+".updates") || path.size()!=2 || !path.get(0).equals("install") || token.isEmpty() || !token.equals(path.get(1)) || System.currentTimeMillis() > prefs.getLong("expires",0)) throw new FileNotFoundException("Update grant expired");
        File file = new File(context.getCacheDir(),"rsssplat-update.apk");
        if (!file.isFile() || file.length() > UpdateController.LIMIT) throw new FileNotFoundException("Verified update is unavailable");
        try { if (!UpdateController.sha256(file).equals(prefs.getString("sha256",""))) throw new FileNotFoundException("Update changed"); }
        catch (Exception e) { throw new FileNotFoundException("Update cannot be verified"); }
        return file;
    }
    public String getType(Uri uri) { try { checked(uri);return "application/vnd.android.package-archive"; }catch(FileNotFoundException e){return null;} }
    public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order) {
        File file;try{file=checked(uri);}catch(FileNotFoundException e){return null;}
        String[] columns=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
        MatrixCursor cursor=new MatrixCursor(columns);Object[] values=new Object[columns.length];
        for(int n=0;n<columns.length;n++){if(columns[n].equals(OpenableColumns.DISPLAY_NAME))values[n]="RSSSplat-update.apk";else if(columns[n].equals(OpenableColumns.SIZE))values[n]=file.length();}cursor.addRow(values);return cursor;
    }
    public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException { if(!"r".equals(mode))throw new FileNotFoundException("Read-only update grant");return ParcelFileDescriptor.open(checked(uri),ParcelFileDescriptor.MODE_READ_ONLY); }
    public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException("Read only");}
    public int update(Uri uri,ContentValues values,String selection,String[] args){throw new UnsupportedOperationException("Read only");}
    public int delete(Uri uri,String selection,String[] args){throw new UnsupportedOperationException("Read only");}
}
