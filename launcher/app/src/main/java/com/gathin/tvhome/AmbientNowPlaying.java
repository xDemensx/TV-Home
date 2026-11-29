package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;


/** Read-only media card: visible only for a playing session with a real track title. */
final class AmbientNowPlaying extends LinearLayout {
    private final Context context;
    private final MediaPlaybackRepository repository;
    private final ImageView artwork;
    private final TextView title,artist;
    private final PlaybackEqualizer equalizer;
    private boolean active,closed;
    private final Runnable changed=this::refreshPlayback;

    AmbientNowPlaying(Context c){
        super(c);context=c;repository=MediaPlaybackRepository.get(c);
        setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);setPadding(dp(12),dp(10),dp(14),dp(10));
        GradientDrawable panel=new GradientDrawable();panel.setColor(0x28111e29);panel.setCornerRadius(dp(14));panel.setStroke(dp(1),0x0affffff);setBackground(panel);
        setVisibility(GONE);setFocusable(false);setClickable(false);
        artwork=new ImageView(c);artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable tile=new GradientDrawable();tile.setColor(0x301c2c35);tile.setCornerRadius(dp(7));artwork.setBackground(tile);artwork.setClipToOutline(true);
        addView(artwork,new LayoutParams(dp(42),dp(42)));
        LinearLayout labels=new LinearLayout(c);labels.setOrientation(VERTICAL);
        LayoutParams lp=new LayoutParams(0,LayoutParams.WRAP_CONTENT,1);lp.leftMargin=dp(12);addView(labels,lp);
        title=label(14,0xfff7fafc);artist=label(11,0xffc2cbd4);
        labels.addView(title,new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT));
        LayoutParams ap=new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT);ap.topMargin=dp(3);labels.addView(artist,ap);
        equalizer=new PlaybackEqualizer(c,1.5f);equalizer.setAlpha(.8f);
        LayoutParams ep=new LayoutParams(dp(38),dp(42));ep.leftMargin=dp(10);addView(equalizer,ep);
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(int sp,int color){TextView v=new TextView(context);v.setTextSize(sp);v.setTextColor(color);v.setSingleLine(true);v.setEllipsize(TextUtils.TruncateAt.END);v.setShadowLayer(dp(2),0,dp(1),0xaa000000);return v;}
    void refreshPlayback() {
        if(!active||closed)return;
        MediaPlaybackRepository.Snapshot selected=repository.snapshot();
        if(!selected.playing||!selected.hasTrack){hide();return;}
        title.setText(selected.title);artist.setText(selected.artist);artist.setVisibility(selected.artist.isEmpty()?GONE:VISIBLE);
        setVisibility(VISIBLE);equalizer.setPlaying(true);
        if(selected.cover!=null)showCover(selected.cover);
        else{artwork.setPadding(dp(9),dp(9),dp(9),dp(9));artwork.setImageDrawable(new SettingsGlyph(SettingsGlyph.MUSIC));}
    }
    private void showCover(Bitmap bitmap){artwork.setPadding(0,0,0,0);artwork.setImageBitmap(bitmap);}
    private void hide(){
        equalizer.setPlaying(false);setVisibility(GONE);title.setText("");artist.setText("");artwork.setImageDrawable(null);
    }
    void start(){if(active||closed)return;active=true;repository.subscribe(changed);repository.refresh();refreshPlayback();}
    void stop(){active=false;repository.unsubscribe(changed);hide();}
    void close(){if(closed)return;stop();closed=true;}
}
