package com.gathin.tvhome;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;
import java.io.FileDescriptor;
import java.io.IOException;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CountDownLatch;

/** Video-only Surface decoder. It never creates or registers an audio player. */
final class SilentVideoPlayer {
    static final int MEDIA_INFO_VIDEO_RENDERING_START=3;
    static final int SEEK_CLOSEST=3;
    static final int VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING=MediaCodec.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING;
    interface OnPreparedListener { void onPrepared(SilentVideoPlayer player); }
    interface OnSeekCompleteListener { void onSeekComplete(SilentVideoPlayer player); }
    interface OnInfoListener { boolean onInfo(SilentVideoPlayer player,int what,int extra); }
    interface OnErrorListener { boolean onError(SilentVideoPlayer player,int what,int extra); }

    // All instances share this FIFO: old teardown precedes the next scene's decoder allocation.
    private static final class DecoderThread {
        static final Handler HANDLER=create();
        private static Handler create(){HandlerThread thread=new HandlerThread("TclSilentVideo");thread.start();return new Handler(thread.getLooper());}
    }
    private final Handler worker=DecoderThread.HANDLER,main=new Handler(Looper.getMainLooper());
    private static int activeCodecCount;
    private final Context context;
    private final String scene;
    private final SilentVideoClock clock=new SilentVideoClock();
    private final CountDownLatch releaseComplete=new CountDownLatch(1);
    private final MediaCodec.BufferInfo outputInfo=new MediaCodec.BufferInfo();
    private volatile boolean released,looping,playRequested;
    private volatile int durationMs,positionMs;
    private volatile long callbackEpoch;
    private volatile String codecName="unknown";
    private OnPreparedListener preparedListener;
    private OnSeekCompleteListener seekListener;
    private OnInfoListener infoListener;
    private OnErrorListener errorListener;
    private ParcelFileDescriptor sourceFd;
    private long sourceOffset,sourceLength;
    private Surface surface;
    private MediaExtractor extractor;
    private MediaCodec codec;
    private Runnable firstFrameFallback;
    private boolean prepareRequested,prepared,failed,inputEnded,outputEnded,firstFrame,counted;
    private long queued,submitted,rendered,loops,lastHealth;
    private int outputWidth,outputHeight;
    private String state="NEW",error="";
    private int scalingMode=VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING,pendingOutput=-1,pendingFlags;
    private long durationUs,minimumPtsUs,lastInputUs,lastOutputUs,pendingPtsUs,frameIntervalUs=66667,loopAtNs;

    SilentVideoPlayer(Context context,String scene){this.context=context.getApplicationContext();this.scene=scene;}

    void setOnPreparedListener(OnPreparedListener listener){preparedListener=listener;}
    void setOnSeekCompleteListener(OnSeekCompleteListener listener){seekListener=listener;}
    void setOnInfoListener(OnInfoListener listener){infoListener=listener;}
    void setOnErrorListener(OnErrorListener listener){errorListener=listener;}
    void setLooping(boolean value){looping=value;}
    int getDuration(){return durationMs;}
    int getCurrentPosition(){return positionMs;}
    String getCodecName(){return codecName;}

    void setDataSource(FileDescriptor fd,long offset,long length)throws IOException{
        if(released||prepareRequested||sourceFd!=null)throw new IllegalStateException("Data source already assigned");
        // AssetFileDescriptor belongs to the caller and closes before asynchronous prepare executes.
        sourceFd=ParcelFileDescriptor.dup(fd);sourceOffset=offset;sourceLength=length;
    }
    void setSurface(Surface value){if(prepareRequested)throw new IllegalStateException("Surface already configured");surface=value;}
    void setVideoScalingMode(int value){
        worker.post(()->{if(released||failed)return;scalingMode=value;try{if(codec!=null)codec.setVideoScalingMode(value);}catch(RuntimeException e){fail(e);}});
    }
    void prepareAsync(){
        if(released||prepareRequested)throw new IllegalStateException("Player unavailable");
        prepareRequested=true;worker.post(this::prepare);
    }
    private void prepare(){
        if(released)return;
        state="PREPARING";reportHealth();
        try{
            if(sourceFd==null||surface==null||!surface.isValid())throw new IllegalStateException("Missing source or Surface");
            extractor=new MediaExtractor();
            extractor.setDataSource(sourceFd.getFileDescriptor(),sourceOffset,sourceLength);closeSource();
            MediaFormat format=null;
            for(int i=0;i<extractor.getTrackCount();i++){
                MediaFormat candidate=extractor.getTrackFormat(i);String mime=candidate.getString(MediaFormat.KEY_MIME);
                if(mime!=null&&mime.startsWith("video/")){format=candidate;extractor.selectTrack(i);break;}
            }
            if(format==null)throw new IllegalStateException("No video track");
            String mime=format.getString(MediaFormat.KEY_MIME);
            if(!"video/avc".equals(mime))throw new IllegalStateException("Expected packaged AVC video");
            durationUs=format.containsKey(MediaFormat.KEY_DURATION)?format.getLong(MediaFormat.KEY_DURATION):0;
            durationMs=(int)Math.min(Integer.MAX_VALUE,durationUs/1000);
            if(format.containsKey(MediaFormat.KEY_FRAME_RATE)){
                try{int fps=format.getInteger(MediaFormat.KEY_FRAME_RATE);if(fps>0)frameIntervalUs=Math.max(1,Math.round(1000000d/fps));}
                catch(RuntimeException ignored){} // The packaged scenes are 15fps if the key is absent/noninteger.
            }
            codec=MediaCodec.createDecoderByType(mime);counted=true;activeCodecCount++;codecName=codec.getName();
            if(Build.VERSION.SDK_INT>=29&&!codec.getCodecInfo().isHardwareAccelerated())throw new IllegalStateException("Hardware AVC decoder required");
            // Keep the original track dimensions: no proxy, resize, or lower-resolution format.
            codec.configure(format,surface,null,0);codec.setVideoScalingMode(scalingMode);installFrameListener();codec.start();
            prepared=true;clock.reset(0,System.nanoTime(),false);state="PREPARED";reportHealth();
            long epoch=callbackEpoch;
            dispatch(epoch,()->{if(preparedListener!=null)preparedListener.onPrepared(this);});
        }catch(IOException|RuntimeException e){fail(e);}
    }
    void seekTo(long position,int ignoredMode){
        worker.post(()->{
            if(released||failed)return;
            try{
                if(!prepared)throw new IllegalStateException("Seek before prepare");
                long target=Math.max(0,position)*1000L;
                if(durationUs>0)target=Math.min(target,Math.max(0,durationUs-1));
                resetDecoder(target,playRequested,true);
                long epoch=callbackEpoch;
                // No output is needed to acknowledge a prepared seek; frontend calls start next.
                dispatch(epoch,()->{if(seekListener!=null)seekListener.onSeekComplete(this);});
                if(playRequested)schedule(0);
            }catch(RuntimeException e){fail(e);}
        });
    }
    void start(){
        if(released)return;playRequested=true;
        worker.post(()->{
            if(released||failed||!playRequested)return;
            if(!prepared){fail(new IllegalStateException("Start before prepare"));return;}
            clock.start(System.nanoTime());state="PLAYING";reportHealth();schedule(0);
        });
    }
    void pause(){
        playRequested=false;
        worker.post(()->{if(released)return;worker.removeCallbacks(pump);cancelFrameFallback();clock.pause(System.nanoTime());state="PAUSED";reportHealth();});
    }
    void release(){release(null);}
    synchronized void release(Runnable completion){
        if(!released){
            released=true;playRequested=false;
            // All native work remains FIFO. A repeat release attaches to the same teardown.
            worker.post(this::finishRelease);
        }
        if(completion!=null)worker.post(()->main.post(completion));
    }
    private void finishRelease(){
        if(releaseComplete.getCount()==0)return;
        try{worker.removeCallbacks(pump);dispose();}
        finally{state="RELEASED";releaseComplete.countDown();}
        // Signal native quiescence BEFORE filesystem I/O or any callback to the main thread.
        reportHealth();
    }
    void releaseAndWait(){
        release();
        if(Looper.myLooper()==worker.getLooper()){finishRelease();return;}
        boolean interrupted=false;
        // Only SurfaceHolder.surfaceDestroyed uses this barrier. Worker teardown never waits
        // for main-thread callbacks, and await holds no monitor needed by the worker.
        for(;;)try{releaseComplete.await();break;}catch(InterruptedException e){interrupted=true;}
        if(interrupted)Thread.currentThread().interrupt();
    }

    private void installFrameListener(){
        cancelFrameFallback();
        long epoch=++callbackEpoch;
        codec.setOnFrameRenderedListener((decoder,ptsUs,renderedNs)->{
            if(released||failed||epoch!=callbackEpoch||decoder!=codec||!playRequested||ptsUs<minimumPtsUs)return;
            rendered++;
            // Some vendor codecs deliver old notifications through a newly installed listener
            // after flush. Position follows our submitted buffers, never these delayed events.
            signalFirstFrame(epoch);
        },worker);
    }
    private void signalFirstFrame(long epoch){
        if(firstFrame)return;
        firstFrame=true;cancelFrameFallback();reportHealth();
        dispatch(epoch,()->{if(infoListener!=null)infoListener.onInfo(this,MEDIA_INFO_VIDEO_RENDERING_START,0);});
    }
    private void cancelFrameFallback(){if(firstFrameFallback!=null){worker.removeCallbacks(firstFrameFallback);firstFrameFallback=null;}}
    private void guardFirstSubmission(){
        if(firstFrame||firstFrameFallback!=null)return;
        long epoch=callbackEpoch;
        firstFrameFallback=()->{
            firstFrameFallback=null;
            // OEMs can omit frame-rendered notifications. Frontend still requires PixelCopy SUCCESS
            // and its two-frame cover gate, so this signal alone never uncovers an empty Surface.
            if(!released&&!failed&&prepared&&playRequested&&epoch==callbackEpoch)signalFirstFrame(epoch);
        };
        worker.postDelayed(firstFrameFallback,150);
    }
    private void resetDecoder(long targetUs,boolean running,boolean notifyFirstFrame){
        worker.removeCallbacks(pump);
        // A prepared initial seek has fed no input: flushing here can discard the AVC CSD
        // supplied by configure() before the first output format is available (MediaCodec API).
        boolean pristine=queued==0&&submitted==0&&outputWidth==0&&outputHeight==0
            &&!inputEnded&&!outputEnded&&pendingOutput<0;
        if(!pristine)codec.flush();
        extractor.seekTo(targetUs,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        pendingOutput=-1;inputEnded=outputEnded=false;minimumPtsUs=targetUs;lastInputUs=lastOutputUs=targetUs;
        positionMs=(int)Math.min(Integer.MAX_VALUE,targetUs/1000);clock.reset(targetUs,System.nanoTime(),running);
        if(notifyFirstFrame)firstFrame=false;
        installFrameListener();
    }
    private void schedule(long delayMs){
        worker.removeCallbacks(pump);
        if(SystemClock.elapsedRealtime()-lastHealth>=2000)reportHealth();
        if(!released&&!failed&&playRequested)worker.postDelayed(pump,delayMs);
    }
    private final Runnable pump=new Runnable(){
        @Override public void run(){
            if(released||failed||!playRequested||!prepared)return;
            try{
                if(pendingOutput>=0){if(!renderPending())return;}
                if(outputEnded){finishLoop();return;}
                // Nonblocking, bounded work so pause/release and other scene initialization can run.
                for(int work=0;work<4;work++){
                    feedInput();
                    int index=codec.dequeueOutputBuffer(outputInfo,0);
                    if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                        MediaFormat format=codec.getOutputFormat();outputWidth=format.getInteger(MediaFormat.KEY_WIDTH);outputHeight=format.getInteger(MediaFormat.KEY_HEIGHT);
                        codec.setVideoScalingMode(scalingMode);reportHealth();continue;
                    }
                    if(index<0)break;
                    boolean eos=(outputInfo.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                    if((outputInfo.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)!=0||outputInfo.presentationTimeUs<minimumPtsUs||(eos&&outputInfo.size==0)){
                        codec.releaseOutputBuffer(index,false);
                        if(eos){endOutput();break;}
                        continue;
                    }
                    pendingOutput=index;pendingPtsUs=outputInfo.presentationTimeUs;pendingFlags=outputInfo.flags;
                    if(!renderPending())return;
                    if(outputEnded)break;
                }
                if(outputEnded)finishLoop();else schedule(10);
            }catch(RuntimeException e){fail(e);}
        }
    };
    private void feedInput(){
        if(inputEnded)return;
        int index=codec.dequeueInputBuffer(0);if(index<0)return;
        ByteBuffer input=codec.getInputBuffer(index);if(input==null)throw new IllegalStateException("Missing decoder input");
        input.clear();int size=extractor.readSampleData(input,0);
        if(size<0){codec.queueInputBuffer(index,0,0,lastInputUs,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputEnded=true;}
        else{
            lastInputUs=extractor.getSampleTime();
            int flags=(extractor.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_SYNC)!=0?MediaCodec.BUFFER_FLAG_KEY_FRAME:0;
            codec.queueInputBuffer(index,0,size,lastInputUs,flags);queued++;extractor.advance();
        }
    }
    private boolean renderPending(){
        long due=clock.renderTimeNs(pendingPtsUs),remaining=due-System.nanoTime();
        // Hold one output locally rather than enqueue a long future run into the Surface.
        if(remaining>10000000L){schedule(Math.max(1,Math.min(50,(remaining-10000000L+999999L)/1000000L)));return false;}
        codec.releaseOutputBuffer(pendingOutput,Math.max(System.nanoTime(),due));
        submitted++;
        positionMs=(int)Math.min(Integer.MAX_VALUE,Math.max(0,pendingPtsUs)/1000);
        guardFirstSubmission();
        lastOutputUs=pendingPtsUs;pendingOutput=-1;
        if((pendingFlags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)endOutput();
        return true;
    }
    private void endOutput(){
        outputEnded=true;
        loopAtNs=clock.renderTimeNs(Math.max(durationUs,lastOutputUs+frameIntervalUs));
    }
    private void finishLoop(){
        long remaining=loopAtNs-System.nanoTime();
        if(remaining>0){schedule(Math.max(1,Math.min(50,(remaining+999999L)/1000000L)));return;}
        if(looping){loops++;resetDecoder(0,true,false);reportHealth();schedule(0);}
        else{playRequested=false;clock.pause(System.nanoTime());}
    }
    private void dispatch(long epoch,Runnable event){main.post(()->{if(!released&&!failed&&epoch==callbackEpoch)event.run();});}
    private void fail(Exception failure){
        if(failed||released)return;
        failed=true;playRequested=false;worker.removeCallbacks(pump);Log.w("TclSilentVideo","Video decoder failed",failure);error=failure.toString();dispose();state="ERROR";reportHealth();
        main.post(()->{if(!released&&errorListener!=null)errorListener.onError(this,1,0);});
    }
    private void closeSource(){
        if(sourceFd!=null){try{sourceFd.close();}catch(IOException ignored){}sourceFd=null;}
    }
    private void dispose(){
        prepared=false;pendingOutput=-1;callbackEpoch++;cancelFrameFallback();
        if(codec!=null){try{codec.stop();}catch(RuntimeException ignored){}try{codec.release();}catch(RuntimeException ignored){}codec=null;}
        if(counted){counted=false;activeCodecCount--;}
        if(extractor!=null){try{extractor.release();}catch(RuntimeException ignored){}extractor=null;}
        closeSource();
    }
    private void reportHealth(){
        lastHealth=SystemClock.elapsedRealtime();
        // Counters/format only; no pixels, compressed samples or frame data are persisted.
        try{
            org.json.JSONObject data=new org.json.JSONObject();data.put("scene",scene);data.put("backend","MediaExtractor + MediaCodec, video only");
            data.put("codec",codecName);data.put("outputWidth",outputWidth);data.put("outputHeight",outputHeight);
            data.put("queued",queued);data.put("submitted",submitted);data.put("renderedCallbacks",rendered);data.put("loops",loops);
            data.put("positionMs",positionMs);data.put("durationMs",durationMs);data.put("state",state);data.put("error",error);data.put("activeCodecCount",activeCodecCount);
            File dir=context.getExternalFilesDir("diagnostics");
            if(dir!=null){File temp=new File(dir,"video.json.tmp");Files.write(temp.toPath(),data.toString().getBytes(StandardCharsets.UTF_8));Files.move(temp.toPath(),new File(dir,"video.json").toPath(),StandardCopyOption.REPLACE_EXISTING);}
        }catch(Exception ignored){}
    }
}
