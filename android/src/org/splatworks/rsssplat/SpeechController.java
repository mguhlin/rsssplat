package org.splatworks.rsssplat;
import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.*;
import android.widget.*;
import java.util.*;

/** Foreground, opt-in speech through an installed embedded voice. No article upload. */
final class SpeechController {
 private final MainActivity activity;
 private TextToSpeech tts;
 private boolean ready,closed,active,paused,initializing;
 private long article,epoch;
 private int index;
 private float rate;
 private ArrayList<String> parts=new ArrayList<>();
 private Button toggle,stop,speed;
 SpeechController(MainActivity activity){this.activity=activity;rate=activity.getSharedPreferences("speech",0).getFloat("rate",1f);if(rate<.75f||rate>2f)rate=1f;}
 static ArrayList<String> chunks(String text){
  ArrayList<String> out=new ArrayList<>();text=text.trim();int start=0;
  while(start<text.length()){
   int end=Math.min(text.length(),start+900);
   if(end<text.length()){
    int sentence=text.lastIndexOf(". ",end-1);if(sentence>start+200)end=sentence+2;
    else{int space=text.lastIndexOf(' ',end-1);if(space>start+200)end=space+1;}
    if(end>start&&Character.isHighSurrogate(text.charAt(end-1)))end--;
   }
   out.add(text.substring(start,end));start=end;
  }
  return out;
 }
 void addControls(LinearLayout parent,long id,String title,String body){
  LinearLayout row=new LinearLayout(activity);row.setOrientation(LinearLayout.HORIZONTAL);row.setTag("reader:speech");
  toggle=activity.button("Read aloud",()->{if(active&&article==id){if(paused)resume();else pause();}else start(id,title,body);});toggle.setTag("action:Read aloud");
  stop=activity.button("Stop",this::stop);stop.setTag("action:Stop speech");
  speed=activity.button("Speech speed",()->{String[] values={"0.75×","1×","1.25×","1.5×","2×"};new android.app.AlertDialog.Builder(activity).setTitle(activity.t("Speech speed")).setItems(values,(d,n)->{rate=new float[]{.75f,1f,1.25f,1.5f,2f}[n];activity.getSharedPreferences("speech",0).edit().putFloat("rate",rate).apply();if(ready)tts.setSpeechRate(rate);if(active&&!paused){++epoch;tts.stop();speak();}paint();}).show();});speed.setTag("action:Speech speed");
  row.addView(toggle,new LinearLayout.LayoutParams(0,-2,2));row.addView(stop,new LinearLayout.LayoutParams(0,-2,1));row.addView(speed,new LinearLayout.LayoutParams(0,-2,1));parent.addView(row);paint();
 }
 private void start(long id,String title,String body){
  stop();if(body.equals(SyncController.PLACEHOLDER)){activity.notice(activity.t("Refresh this subscription to download its article text first."));return;}
  String text=title+". "+body;
  if(body.trim().isEmpty()){activity.notice(activity.t("This article has no saved text to read aloud."));return;}
  if(text.length()>1024*1024){activity.notice(activity.t("This article is too long to read aloud (maximum 1 MiB of text)."));return;}
  article=id;parts=chunks(text);index=0;active=true;paused=false;
  if(ready){speak();paint();return;}
  paint();if(initializing)return;initializing=true;
  tts=new TextToSpeech(activity,status->activity.runOnUiThread(()->{
   initializing=false;if(closed)return;
   if(status!=TextToSpeech.SUCCESS){unavailable();return;}
   try{
    Voice selected=offlineVoice(tts.getVoices(),Locale.getDefault());
    if(selected==null||tts.setVoice(selected)!=TextToSpeech.SUCCESS){unavailable();return;}
    ready=true;tts.setSpeechRate(rate);
    tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
     public void onStart(String id){}
     public void onDone(String id){activity.runOnUiThread(()->{if(current(id)){index++;if(index>=parts.size())stop();else speak();}});}
     public void onError(String id){activity.runOnUiThread(()->{if(current(id)){stop();activity.notice(activity.t("The speech engine could not finish. Check your installed voice and audio output, then try again."));}});}
    });
    if(active&&!paused&&activity.foreground())speak();paint();
   }catch(RuntimeException error){unavailable();}
  }));
 }
 static Voice offlineVoice(Set<Voice> voices,Locale language){
  if(voices==null)return null;ArrayList<Voice> candidates=new ArrayList<>();
  for(Voice voice:voices)if(!voice.isNetworkConnectionRequired()&&voice.getLocale().getLanguage().equals(language.getLanguage())&&!voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))candidates.add(voice);
  candidates.sort((a,b)->a.getName().compareTo(b.getName()));return candidates.isEmpty()?null:candidates.get(0);
 }
 private void unavailable(){stop();ready=false;if(tts!=null){tts.shutdown();tts=null;}activity.notice(activity.t("Read aloud needs an installed offline voice for your device language. Open Android text-to-speech settings to install a voice."));}
 private String token(){return epoch+":"+index;}
 private boolean current(String token){return !closed&&active&&!paused&&token().equals(token);}
 private void speak(){if(!ready||!active||paused||closed||index>=parts.size())return;if(tts.speak(parts.get(index),TextToSpeech.QUEUE_FLUSH,new Bundle(),token())==TextToSpeech.ERROR){stop();activity.notice(activity.t("The speech engine could not start. Check Android text-to-speech settings."));}}
 private void pause(){if(!active)return;paused=true;++epoch;if(tts!=null)tts.stop();paint();}
 private void resume(){if(!active)return;paused=false;++epoch;speak();paint();}
 void leave(long id){if(article!=0&&article!=id)stop();}
 void stop(){++epoch;active=false;paused=false;article=0;parts.clear();index=0;if(tts!=null)tts.stop();paint();}
 void close(){closed=true;stop();if(tts!=null)tts.shutdown();tts=null;}
 private void paint(){if(toggle==null)return;toggle.setText(activity.t(!active?"Read aloud":paused?"Resume":"Pause"));toggle.setEnabled(!initializing||active);toggle.setContentDescription(activity.t(!active?"Read aloud":paused?"Resume":"Pause"));stop.setEnabled(active);speed.setText(rate+"×");speed.setContentDescription(activity.t("Speech speed")+": "+rate+"×");}
}
