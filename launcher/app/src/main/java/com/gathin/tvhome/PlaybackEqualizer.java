package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import java.util.Arrays;

/** Five real FFT bands; paused, hidden and unavailable views do not redraw continuously. */
final class PlaybackEqualizer extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final float[] levels=new float[5];
    private final float barScale;
    private final PlaybackAnalyzer analyzer;
    // A weak plain token: the analyzer never holds a View or Activity.
    private final Object lease=new Object();
    private boolean playing,attached,leased,live;
    PlaybackEqualizer(Context context){this(context,1f);}
    PlaybackEqualizer(Context context,float barScale){
        super(context);this.barScale=barScale;analyzer=PlaybackAnalyzer.get(context);
        setFocusable(false);setClickable(false);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    void setPlaying(boolean value){if(playing==value)return;playing=value;updateMotion();}
    private boolean visible(){return attached&&getWindowVisibility()==VISIBLE&&isShown();}
    private void updateMotion(){
        // View's constructor can dispatch visibility callbacks before field initialization.
        if(handler==null||analyzer==null)return;
        handler.removeCallbacks(tick);
        boolean motion=visible()&&!PerformancePrefs.economy(getContext())&&ValueAnimator.areAnimatorsEnabled(),wanted=motion&&playing;
        if(leased!=wanted){leased=wanted;analyzer.setConsumerVisible(lease,wanted);}
        if(!motion){live=false;Arrays.fill(levels,0);invalidate();return;}
        handler.post(tick);
    }
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(!visible())return;
            if(PerformancePrefs.economy(getContext())||!ValueAnimator.areAnimatorsEnabled()){updateMotion();return;}
            PlaybackAnalyzer.Snapshot frame=analyzer.snapshot();
            boolean wasLive=live;
            live=leased&&frame.enabled&&frame.fresh(SystemClock.elapsedRealtime());
            boolean settling=false,changed=wasLive!=live;
            for(int i=0;i<5;i++){
                float previous=levels[i];
                float target=live?frame.level(i):0,speed=!playing||!live?.35f:target>levels[i]?.65f:.18f;
                levels[i]+=(target-levels[i])*speed;
                if(levels[i]<.003f)levels[i]=0;if(levels[i]>.005f)settling=true;
                changed|=Math.abs(previous-levels[i])>.001f;
            }
            if(changed)invalidate();
            if(leased||settling)handler.postDelayed(this,leased&&!frame.enabled&&!settling?500:50);
        }
    };
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();attached=true;updateMotion();}
    @Override protected void onDetachedFromWindow(){
        attached=false;handler.removeCallbacks(tick);
        if(leased){leased=false;analyzer.setConsumerVisible(lease,false);}
        live=false;super.onDetachedFromWindow();
    }
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);updateMotion();}
    @Override protected void onVisibilityChanged(View changed,int visibility){super.onVisibilityChanged(changed,visibility);updateMotion();}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);float d=getResources().getDisplayMetrics().density*barScale;
        float width=1.8f*d,gap=2.4f*d,total=5*width+4*gap,left=(getWidth()-total)/2f,cy=getHeight()/2f;
        paint.setColor(0xff67cfa6);paint.setAlpha(live?205:65);
        for(int i=0;i<5;i++){float height=(2.4f+8.4f*levels[i])*d;float x=left+i*(width+gap);canvas.drawRoundRect(x,cy-height/2,x+width,cy+height/2,width/2,width/2,paint);}
    }
}
