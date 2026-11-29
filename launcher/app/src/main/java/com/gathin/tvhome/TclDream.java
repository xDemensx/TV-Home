package com.gathin.tvhome;
public final class TclDream extends android.service.dreams.DreamService {
    private AmbientScene scene;
    @Override public void onAttachedToWindow(){super.onAttachedToWindow();setInteractive(false);getWindow().requestFeature(android.view.Window.FEATURE_NO_TITLE);getWindow().getDecorView().setSystemUiVisibility(5894);setFullscreen(true);setScreenBright(false);if(!PhotoBackdrop.prefs(this).getBoolean("saver_enabled",true)){finish();return;}scene=new AmbientScene(this);setContentView(scene.root);}
    @Override public void onDreamingStarted(){super.onDreamingStarted();if(scene!=null)scene.start();}
    @Override public void onDreamingStopped(){if(scene!=null)scene.stop();super.onDreamingStopped();}
    @Override public void onDetachedFromWindow(){if(scene!=null)scene.close();super.onDetachedFromWindow();}
}
