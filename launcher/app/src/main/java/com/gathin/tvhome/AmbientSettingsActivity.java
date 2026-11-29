package com.gathin.tvhome;
public final class AmbientSettingsActivity extends android.app.Activity {
    @Override public void onCreate(android.os.Bundle state){super.onCreate(state);startActivity(new android.content.Intent(this,TclSettingsActivity.class).putExtra("page","saver"));finish();}
}
