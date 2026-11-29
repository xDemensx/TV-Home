package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Context;
import android.media.AudioManager;
import android.media.audiofx.Visualizer;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** One output-mix effect, sampled only for a visible, playing media card. */
final class PlaybackAnalyzer {
    private static final float[] EDGES={55,180,500,1500,4500,14000};
    private static final float[] REFERENCE={110,90,75,30,12};
    private static final long MONITOR_MS=5000;
    private static final int MAX_OPEN_ATTEMPTS=3;
    private static final long IDLE_RELEASE_MS=500;
    private static PlaybackAnalyzer instance;
    static synchronized PlaybackAnalyzer get(Context context){
        if(instance==null)instance=new PlaybackAnalyzer(context.getApplicationContext());
        return instance;
    }

    /** Immutable publication; UI polling cannot deliver callbacks to a detached View. */
    static final class Snapshot {
        private final float[] levels;
        final boolean enabled;
        private final long capturedAt;
        private Snapshot(float[] levels,boolean enabled,long capturedAt){this.levels=levels;this.enabled=enabled;this.capturedAt=capturedAt;}
        float level(int band){return levels[band];}
        boolean fresh(long now){return capturedAt>0&&now-capturedAt<=500;}
    }
    private volatile Snapshot latest=new Snapshot(new float[5],false,0);
    Snapshot snapshot(){return latest;}

    private final Context context;
    private final Handler worker;
    private final AudioManager audio;
    private final MediaSessionManager manager;
    private final ComponentName access;
    private final Map<MediaSession.Token,MediaController> sessions=new HashMap<>();
    private final WeakHashMap<Object,Boolean> consumers=new WeakHashMap<>();
    private final PlaybackAnalyzerPolicy policy=new PlaybackAnalyzerPolicy();
    private final double[] totals=new double[5];
    private Visualizer visualizer;
    private byte[] fft;
    private float sampleRate=48000;
    private boolean listening,sessionsKnown,sampling,stopped,audioPermission;
    private Boolean musicActive;
    private PlaybackAnalyzerPolicy.MediaState mediaState=PlaybackAnalyzerPolicy.MediaState.UNKNOWN;
    private int openAttempts;
    private long nextAttempt,creations,releases,enables,disables,frames,nonSilentFrames,lastReport;
    private double minEnergy=Double.MAX_VALUE,maxEnergy;
    private String error="",observerError="";
    private final MediaController.Callback callback=new MediaController.Callback(){
        @Override public void onPlaybackStateChanged(PlaybackState state){reconcile();}
        @Override public void onSessionDestroyed(){refreshSessions();}
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener listener=this::bindSessions;
    private final Runnable monitor=this::refreshSessions;
    private final Runnable idle=this::releaseIdle;

    private PlaybackAnalyzer(Context context){
        this.context=context;audio=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
        manager=(MediaSessionManager)context.getSystemService(Context.MEDIA_SESSION_SERVICE);
        access=new ComponentName(context,SpotifySessionAccess.class);
        HandlerThread thread=new HandlerThread("TclPlaybackAnalyzer");thread.start();worker=new Handler(thread.getLooper());
    }
    /** Runtime and Settings grants are reconciled on the same worker as the effect. */
    void permissionsChanged(){worker.post(()->{if(!consumers.isEmpty())refreshSessions();});}
    void setConsumerVisible(Object token,boolean visible){
        worker.post(()->{
            boolean wasEmpty=consumers.isEmpty();
            if(visible)consumers.put(token,Boolean.TRUE);else consumers.remove(token);
            worker.removeCallbacks(idle);
            if(!consumers.isEmpty()&&wasEmpty)refreshSessions();
            else if(consumers.isEmpty())worker.postDelayed(idle,IDLE_RELEASE_MS);
            updateSampling();report();
        });
    }
    private void releaseIdle(){
        if(!consumers.isEmpty())return;
        worker.removeCallbacks(monitor);
        if(listening){try{manager.removeOnActiveSessionsChangedListener(listener);}catch(RuntimeException ignored){}listening=false;}
        for(MediaController controller:sessions.values())try{controller.unregisterCallback(callback);}catch(RuntimeException ignored){}
        sessions.clear();sessionsKnown=false;
        close();updateSampling();openAttempts=0;nextAttempt=0;
        report();
    }
    private void refreshSessions(){
        if(consumers.isEmpty())return;
        try{
            if(manager==null)throw new IllegalStateException("Media session manager unavailable");
            if(!listening){manager.addOnActiveSessionsChangedListener(listener,access,worker);listening=true;}
            bindSessions(manager.getActiveSessions(access),true);
        }catch(RuntimeException e){
            sessionsKnown=false;observerError=e.toString();
            if(listening){try{manager.removeOnActiveSessionsChangedListener(listener);}catch(RuntimeException ignored){}listening=false;}
            reconcile();
        }
    }
    private void bindSessions(List<MediaController> controllers){bindSessions(controllers,false);}
    private void bindSessions(List<MediaController> controllers,boolean freshQuery){
        if(consumers.isEmpty())return;
        if(controllers==null){sessionsKnown=false;reconcile();return;}
        Map<MediaSession.Token,MediaController> next=new HashMap<>();
        try{
            for(MediaController candidate:controllers){
                MediaSession.Token token=candidate.getSessionToken();MediaController existing=sessions.get(token);
                if(existing==null){candidate.registerCallback(callback,worker);existing=candidate;}
                next.put(token,existing);
            }
            for(Map.Entry<MediaSession.Token,MediaController> entry:sessions.entrySet())
                if(!next.containsKey(entry.getKey()))entry.getValue().unregisterCallback(callback);
            sessions.clear();sessions.putAll(next);sessionsKnown=true;observerError="";
        }catch(RuntimeException e){
            // Access failure is not an observed stop; the monitor will rebind.
            for(Map.Entry<MediaSession.Token,MediaController> entry:next.entrySet())
                if(!sessions.containsKey(entry.getKey()))try{entry.getValue().unregisterCallback(callback);}catch(RuntimeException ignored){}
            sessionsKnown=false;observerError=e.toString();
        }
        reconcile(freshQuery&&sessionsKnown);
    }
    private PlaybackAnalyzerPolicy.MediaState readMediaState(){
        if(!sessionsKnown)return PlaybackAnalyzerPolicy.MediaState.UNKNOWN;
        boolean unknown=false,transitioning=false;
        for(MediaController controller:sessions.values()){
            PlaybackState state=controller.getPlaybackState();
            if(state==null){unknown=true;continue;}
            switch(state.getState()){
                case PlaybackState.STATE_PLAYING:return PlaybackAnalyzerPolicy.MediaState.PLAYING;
                case PlaybackState.STATE_BUFFERING:case PlaybackState.STATE_CONNECTING:
                case PlaybackState.STATE_FAST_FORWARDING:case PlaybackState.STATE_REWINDING:
                case PlaybackState.STATE_SKIPPING_TO_PREVIOUS:case PlaybackState.STATE_SKIPPING_TO_NEXT:
                case PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM:transitioning=true;break;
                default:break;
            }
        }
        if(unknown)return PlaybackAnalyzerPolicy.MediaState.UNKNOWN;
        return transitioning?PlaybackAnalyzerPolicy.MediaState.TRANSITIONING:PlaybackAnalyzerPolicy.MediaState.STOPPED;
    }
    private void reconcile(){reconcile(false);}
    private void reconcile(boolean freshQuery){
        worker.removeCallbacks(monitor);long now=SystemClock.elapsedRealtime();
        if(consumers.isEmpty()){updateSampling();return;}
        boolean permissionNow=canVisualize();
        if(permissionNow!=audioPermission){
            audioPermission=permissionNow;openAttempts=0;nextAttempt=0;
            if(!audioPermission)close();else error="";
        }
        try{mediaState=readMediaState();}catch(RuntimeException e){mediaState=PlaybackAnalyzerPolicy.MediaState.UNKNOWN;observerError=e.toString();}
        try{musicActive=audio==null?null:audio.isMusicActive();}catch(RuntimeException e){musicActive=null;observerError=e.toString();}
        boolean confirmedStop=policy.confirmedStop(now,mediaState,musicActive!=null,Boolean.TRUE.equals(musicActive));
        boolean reportStop=false;
        if(mediaState==PlaybackAnalyzerPolicy.MediaState.PLAYING){
            stopped=false;
            if(audioPermission&&visualizer==null&&openAttempts<MAX_OPEN_ATTEMPTS&&now>=nextAttempt)open();
        }else if(confirmedStop&&freshQuery){
            // The final timer also refreshes sessions/audio; cached callbacks alone never release.
            reportStop=!stopped||visualizer!=null;
            stopped=true;close();openAttempts=0;nextAttempt=0;
        }
        updateSampling();
        if(reportStop)report();
        long delay=MONITOR_MS,remaining=policy.remainingStopDelay(now);
        if((!confirmedStop||!freshQuery)&&remaining>=0)delay=Math.min(delay,Math.max(1,remaining));
        if(audioPermission&&mediaState==PlaybackAnalyzerPolicy.MediaState.PLAYING&&visualizer==null&&openAttempts<MAX_OPEN_ATTEMPTS)
            delay=Math.min(delay,Math.max(1,nextAttempt-SystemClock.elapsedRealtime()));
        worker.postDelayed(monitor,delay);
    }
    private boolean canVisualize(){
        try{return VisualizationAccess.allowed(context);}
        catch(RuntimeException unavailable){return false;}
    }
    private void open(){
        // A denial is an optional disabled feature, not a failed DSP attempt.
        // Recheck here as the permission can be revoked between reconciliation and creation.
        if(!canVisualize()){
            audioPermission=false;openAttempts=0;nextAttempt=0;close();return;
        }
        openAttempts++;
        try{
            visualizer=new Visualizer(0);creations++;
            int[] range=Visualizer.getCaptureSizeRange();int size=Math.max(range[0],Math.min(range[1],1024));
            check(visualizer.setCaptureSize(size),"Capture size");check(visualizer.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED),"Scaling mode");
            fft=new byte[size];sampleRate=visualizer.getSamplingRate()/1000f;if(sampleRate<=0)sampleRate=48000;
            check(visualizer.setEnabled(true),"Enable");enables++;error="";latest=new Snapshot(new float[5],true,0);
        }catch(RuntimeException e){error=e.toString();close();retryLater();}
        report();
    }
    private static void check(int status,String operation){if(status!=Visualizer.SUCCESS)throw new IllegalStateException(operation+" status "+status);}
    private void retryLater(){nextAttempt=SystemClock.elapsedRealtime()+(1000L<<Math.min(2,Math.max(0,openAttempts-1)));}
    private void close(){
        if(visualizer!=null){
            try{if(visualizer.getEnabled()){check(visualizer.setEnabled(false),"Disable");disables++;}}catch(RuntimeException e){error=e.toString();}
            try{visualizer.release();releases++;}catch(RuntimeException e){error=e.toString();}
            visualizer=null;fft=null;
        }
        latest=new Snapshot(new float[5],false,0);
    }
    private void updateSampling(){
        boolean wanted=visualizer!=null&&!consumers.isEmpty();
        if(wanted==sampling)return;
        sampling=wanted;worker.removeCallbacks(sample);
        if(sampling)worker.post(sample);else latest=new Snapshot(new float[5],visualizer!=null,0);
    }
    private final Runnable sample=new Runnable(){
        @Override public void run(){
            if(!sampling)return;
            if(visualizer==null||consumers.isEmpty()){updateSampling();report();return;}
            try{
                check(visualizer.getFft(fft),"FFT");float[] targets=new float[5];double frameEnergy=0;
                for(int band=0;band<5;band++){
                    int low=Math.max(1,(int)Math.ceil(EDGES[band]*fft.length/sampleRate));
                    int high=Math.min(fft.length/2-1,Math.max(low,(int)Math.floor(EDGES[band+1]*fft.length/sampleRate)));
                    double sum=0,peak=0;int count=0;
                    for(int k=low;k<=high;k++){int real=fft[2*k],imaginary=fft[2*k+1];double squared=real*real+imaginary*imaginary;sum+=squared;peak=Math.max(peak,squared);count++;}
                    double energy=count==0?0:.65*Math.sqrt(sum/count)+.35*Math.sqrt(peak);
                    totals[band]+=energy;frameEnergy+=energy;
                    targets[band]=(float)Math.pow(Math.min(1,Math.max(0,energy-1.1)/REFERENCE[band]),.65);
                }
                frames++;if(frameEnergy>2)nonSilentFrames++;minEnergy=Math.min(minEnergy,frameEnergy);maxEnergy=Math.max(maxEnergy,frameEnergy);
                latest=new Snapshot(targets,true,SystemClock.elapsedRealtime());
            }catch(RuntimeException e){error=e.toString();close();retryLater();reconcile();report();}
            if(sampling)worker.postDelayed(this,50);
            if(SystemClock.elapsedRealtime()-lastReport>=1000)report();
        }
    };
    private void report(){
        // Developer diagnostics must never write a file every second in the public release.
        if(!BuildConfig.DEBUG)return;
        lastReport=SystemClock.elapsedRealtime();
        // Aggregate health only; never persist FFT buffers, waveform or audio samples.
        try{
            org.json.JSONObject data=new org.json.JSONObject();data.put("source","Android Visualizer output mix, session 0");
            data.put("creations",creations);data.put("releases",releases);data.put("enables",enables);data.put("disables",disables);
            data.put("enabled",visualizer!=null);data.put("consumers",consumers.size());data.put("sampling",sampling);
            data.put("audioPermission",audioPermission);data.put("listening",listening);
            data.put("frames",frames);data.put("nonSilentFrames",nonSilentFrames);data.put("minEnergy",minEnergy==Double.MAX_VALUE?0:minEnergy);data.put("maxEnergy",maxEnergy);
            data.put("mediaState",mediaState.name());data.put("musicActive",musicActive==null?org.json.JSONObject.NULL:musicActive);
            data.put("openAttempts",openAttempts);data.put("error",error);data.put("observerError",observerError);
            org.json.JSONArray bands=new org.json.JSONArray();for(double sum:totals)bands.put(frames==0?0:sum/frames);data.put("meanBandEnergy",bands);
            File dir=context.getExternalFilesDir("diagnostics");
            if(dir!=null){File temp=new File(dir,"equalizer.json.tmp");Files.write(temp.toPath(),data.toString().getBytes(StandardCharsets.UTF_8));Files.move(temp.toPath(),new File(dir,"equalizer.json").toPath(),StandardCopyOption.REPLACE_EXISTING);}
        }catch(Exception ignored){}
    }
}
