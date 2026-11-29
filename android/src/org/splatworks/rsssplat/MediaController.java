package org.splatworks.rsssplat;

import android.app.*;
import android.content.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

/** Foreground native playback of bounded private files, including SAF-selected media. */
final class MediaController {
    static final int LIMIT = 256 * 1024 * 1024;
    private final MainActivity activity;
    private final AssetCache cache;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private AlertDialog dialog;
    private MediaPlayer player;
    private TextView status;
    private Button play;
    private SeekBar seek;
    private boolean prepared, scrubbing, stopped,autoStart=true;
    private long generation;
    private File file;
    private String title;
    private boolean video;
    private volatile InputStream providerInput;
    private int resumeAt;
    private AudioFocusRequest focusRequest;
    private AudioManager audioManager;
    MediaController(MainActivity activity) { this.activity = activity; cache = new AssetCache(new File(activity.getFilesDir(), "media-cache"), 512L * 1024 * 1024); }
    void open(String url, String title, boolean video) {
        display(title, video); long version = generation;
        if (!ArticleContent.shareURL(url).isEmpty()) { Button fallback=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);fallback.setVisibility(View.VISIBLE);fallback.setOnClickListener(v->{pause();activity.external(url);}); }
        worker.execute(() -> {
            try {
                File downloaded = cache.obtain(url, LIMIT, true, (bytes, total) -> progress(version, bytes, total));
                activity.runOnUiThread(() -> { if (valid(version)) prepare(downloaded); });
            } catch (Exception e) { fail(version, "Media could not be loaded. Check the connection or file size (256 MiB maximum)."); }
        });
    }
    void openDocument(Uri uri) {
        String mime=activity.getContentResolver().getType(uri);boolean isVideo=mime!=null?mime.startsWith("video/"):uri.toString().toLowerCase(java.util.Locale.ROOT).contains(".mp4");display("Media file",isVideo); long version = generation;
        worker.execute(() -> {
            File temp = null;
            try {
                temp = File.createTempFile("provider-", ".tmp", cache.directory);
                try (InputStream input = activity.getContentResolver().openInputStream(uri); FileOutputStream output = new FileOutputStream(temp)) {
                    if (input == null) throw new IOException("Provider refused input");
                    providerInput = input; byte[] buffer = new byte[32768]; int count; long bytes = 0;
                    while ((count = input.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted() || version != generation) throw new IOException("Cancelled");
                        bytes += count; if (bytes > LIMIT) throw new IOException("File exceeds 256 MiB");
                        output.write(buffer, 0, count); progress(version, bytes, -1);
                    }
                    output.getFD().sync();
                } finally { providerInput = null; }
                File destination = new File(cache.directory, AssetCache.key(uri.toString()) + ".cache");
                synchronized (this) {
                    if (version != generation) throw new IOException("Cancelled");
                    if (destination.exists() && !destination.delete()) throw new IOException("Cannot replace cached media");
                    if (!temp.renameTo(destination)) throw new IOException("Cannot cache selected media");cache.trim(destination);
                }
                activity.runOnUiThread(() -> { if (valid(version)) prepare(destination); });
            } catch (Exception e) { fail(version, "Media file could not be opened. Choose an MP4, M4A, OGG or MP3 file up to 256 MiB."); }
            finally { if (temp != null) temp.delete(); }
        });
    }
    private boolean valid(long value) { return !stopped && value == generation && activity.alive() && dialog != null && dialog.isShowing(); }
    private void display(String name, boolean isVideo) {
        dismiss(); generation++; title = name; video = isVideo; file = null; resumeAt = 0; autoStart=true;
        LinearLayout layout = new LinearLayout(activity); layout.setOrientation(1); layout.setPadding(activity.dp(12), 0, activity.dp(12), 0);
        status = activity.label(activity.t("Loading media…"), 16); status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); layout.addView(status);
        SurfaceView surface = new SurfaceView(activity); surface.setVisibility(isVideo ? View.VISIBLE : View.GONE);
        layout.addView(surface, new LinearLayout.LayoutParams(-1, activity.dp(190)));
        surface.getHolder().addCallback(new SurfaceHolder.Callback() {
            public void surfaceCreated(SurfaceHolder holder) { if (player != null) player.setDisplay(holder); }
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) { }
            public void surfaceDestroyed(SurfaceHolder holder) { if (player != null) { pause(); player.setDisplay(null); } }
        });
        seek = new SeekBar(activity); seek.setContentDescription(activity.t("Playback position")); seek.setMax(1000); seek.setEnabled(false); layout.addView(seek);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean user) { }
            public void onStartTrackingTouch(SeekBar bar) { scrubbing = true; }
            public void onStopTrackingTouch(SeekBar bar) { if (prepared) player.seekTo((int)((long)player.getDuration() * bar.getProgress() / 1000)); scrubbing = false; }
        });
        LinearLayout controls = new LinearLayout(activity); controls.setOrientation(0);
        play = activity.button("Play", () -> { if (!prepared) return; if (player.isPlaying()) pause(); else startPlayback(); }); play.setEnabled(false);
        Button stop = activity.button("Stop", () -> { if (prepared) { pause(); player.seekTo(0); } });
        controls.addView(play, new LinearLayout.LayoutParams(0,-2,1)); controls.addView(stop, new LinearLayout.LayoutParams(0,-2,1)); layout.addView(controls);
        dialog = new AlertDialog.Builder(activity).setTitle(name).setView(layout).setNegativeButton(activity.t("Close"), (d,w) -> {}).setNeutralButton(activity.t("Open media in browser"),null).create();
        dialog.setOnDismissListener(d -> release()); dialog.show();dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setVisibility(View.GONE);
        // The surface already exists when downloaded data is prepared.
        layout.setTag(surface);
    }
    private void prepare(File downloaded) {
        try {
            final long version=generation; file = downloaded;
            player = new MediaPlayer(); player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build());
            SurfaceView surface = findSurface(dialog.getWindow().getDecorView());
            if (video && surface != null && surface.getHolder().getSurface().isValid()) player.setDisplay(surface.getHolder());
            try (FileInputStream input = new FileInputStream(downloaded)) { player.setDataSource(input.getFD()); }
            player.setOnPreparedListener(p -> { if(!valid(version)||p!=player)return; prepared = true; seek.setEnabled(true); play.setEnabled(true); if (resumeAt > 0) p.seekTo(resumeAt); status.setText(activity.t("Ready to play")); if (autoStart && activity.foreground()) startPlayback(); tick(); });
            player.setOnCompletionListener(p -> { if(!valid(version)||p!=player)return; play.setText(activity.t("Play")); status.setText(activity.t("Playback complete")); });
            player.setOnErrorListener((p, what, extra) -> { if(!valid(version)||p!=player)return true; prepared = false; play.setEnabled(false); seek.setEnabled(false); status.setText(activity.t("This file uses a format or codec the phone cannot play.")); return true; });
            player.prepareAsync();
        } catch (Exception e) { status.setText(activity.t("Media could not be opened.")); }
    }
    private SurfaceView findSurface(View view) { if (view instanceof SurfaceView) return (SurfaceView)view; if (view instanceof ViewGroup) { ViewGroup group=(ViewGroup)view; for(int i=0;i<group.getChildCount();i++){SurfaceView found=findSurface(group.getChildAt(i));if(found!=null)return found;}}return null; }
    private void tick() {
        if (!prepared || dialog == null || !dialog.isShowing()) return;
        int position = player.getCurrentPosition(), duration = player.getDuration();
        if (!scrubbing && duration > 0) seek.setProgress((int)((long) position * 1000 / duration));
        status.setText(time(position) + " / " + time(duration)); handler.postDelayed(this::tick, 500);
    }
    private String time(int ms) { int seconds = Math.max(0, ms / 1000); return String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60); }
    private void progress(long version, long bytes, long total) { if (bytes % (256 * 1024) < 32768) activity.runOnUiThread(() -> { if(valid(version)) status.setText(activity.t("Loading media…")+" "+bytes/(1024*1024)+" MiB"+(total>0?" / "+total/(1024*1024)+" MiB":"")); }); }
    private void fail(long version, String message) { activity.runOnUiThread(() -> { if (valid(version)) status.setText(activity.t(message)); }); }
    private void startPlayback() {
        if(!prepared||!activity.foreground())return;
        if(audioManager==null)audioManager=(AudioManager)activity.getSystemService(Context.AUDIO_SERVICE);
        if(focusRequest==null)focusRequest=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setWillPauseWhenDucked(true).setOnAudioFocusChangeListener(change->{if(change<0)pause();},handler).build();
        if(audioManager.requestAudioFocus(focusRequest)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){status.setText(activity.t("Audio is in use. Try Play again."));return;}
        player.start();play.setText(activity.t("Pause"));
    }
    void pause() { if (prepared && player != null && player.isPlaying()) { player.pause(); play.setText(activity.t("Play")); } if(audioManager!=null&&focusRequest!=null)audioManager.abandonAudioFocusRequest(focusRequest); }
    private synchronized void release() { pause();generation++; cache.cancel(); try { if(providerInput!=null)providerInput.close(); } catch(IOException ignored){} prepared=false;handler.removeCallbacksAndMessages(null);if(player!=null){player.release();player=null;} }
    void dismiss() { if(dialog!=null){dialog.dismiss();dialog=null;}else release(); }
    void clear() throws IOException { dismiss(); cache.clear(); }
    void close() { stopped=true;dismiss();cache.close();worker.shutdownNow(); }
    void save(Bundle state) { if(prepared && file!=null && file.isFile()){state.putString("mediaFile",file.getName());state.putString("mediaTitle",title);state.putBoolean("mediaVideo",video);state.putInt("mediaPosition",player.getCurrentPosition());} }
    void restore(Bundle state) { if(state==null)return;String name=state.getString("mediaFile","");if(!name.matches("[0-9a-f]{64}\\.cache"))return;File cached=new File(cache.directory,name);if(!cached.isFile())return;display(state.getString("mediaTitle","Media"),state.getBoolean("mediaVideo"));resumeAt=state.getInt("mediaPosition");autoStart=false;prepare(cached); }
}
