package com.gathin.tvhome;
import android.app.*;import android.os.*;import android.view.*;
public final class AmbientActivity extends Activity {
    private AmbientScene scene;
    @Override public void onCreate(Bundle state){super.onCreate(state);getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);getWindow().getDecorView().setSystemUiVisibility(5894);scene=new AmbientScene(this);setContentView(scene.root);}
    @Override protected void onResume(){super.onResume();scene.start();}
    @Override protected void onPause(){scene.stop();super.onPause();finish();}
    @Override protected void onDestroy(){scene.close();super.onDestroy();}
    @Override public boolean dispatchKeyEvent(KeyEvent event){if(event.getAction()==KeyEvent.ACTION_UP)finish();return true;}
    @Override public boolean dispatchTouchEvent(MotionEvent event){if(event.getAction()==MotionEvent.ACTION_UP)finish();return true;}
}
