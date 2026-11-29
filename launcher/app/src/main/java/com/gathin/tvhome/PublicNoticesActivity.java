package com.gathin.tvhome;

import android.app.Activity;
import android.os.Bundle;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Offline notices bundled with this APK, never a web page with tracking. */
public final class PublicNoticesActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String asset = "privacy".equals(getIntent().getStringExtra("document")) ? "PRIVACY.txt" : "THIRD-PARTY-NOTICES.txt";
        String contents;
        try (InputStream in = getAssets().open(asset); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int n;
            while ((n = in.read(buffer)) != -1) { if (out.size() + n > 1024 * 1024) throw new java.io.IOException(); out.write(buffer, 0, n); }
            contents = out.toString("UTF-8");
        } catch (Exception unavailable) { contents = "Документ временно недоступен"; }
        TextView text = new TextView(this); text.setText(contents); text.setTextSize(14); text.setTextColor(0xffedf2f8);
        int padding = Math.round(32 * getResources().getDisplayMetrics().density); text.setPadding(padding, padding, padding, padding);
        ScrollView scroll = new ScrollView(this); scroll.setBackgroundColor(0xff101923); scroll.setFillViewport(true); scroll.setFocusable(true); scroll.addView(text); setContentView(scroll);
    }
}
