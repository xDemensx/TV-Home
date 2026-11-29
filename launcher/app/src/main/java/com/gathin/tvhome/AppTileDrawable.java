package com.gathin.tvhome;
import android.graphics.*;
import android.graphics.drawable.*;
/** Original icons fill a rounded square; independent pack artwork keeps its intended padding. */
final class AppTileDrawable extends Drawable {
    private final Drawable icon;
    private final boolean fullBleed,youtube;
    private final int background;
    private final Path mask=new Path();
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private int alpha=255;
    AppTileDrawable(String pkg,Drawable icon,boolean fullBleed){
        this.icon=icon;this.fullBleed=fullBleed;youtube=fullBleed&&pkg.equals("com.google.android.youtube.tv");
        int color=0xff181c24;
        if(fullBleed){
            if(pkg.equals("com.google.android.youtube.tv"))color=0xffffffff;
            else if(pkg.equals("com.spotify.tv.android")||pkg.equals("ru.kinopoisk.tv"))color=0xff000000;
            else if(pkg.equals("io.github.romanvht.byedpi"))color=0xff124a7c;
            else if(pkg.equals("top.rootu.lampa")||pkg.equals("ru.yourok.torrserve"))color=0xff383838;
            if(icon instanceof BitmapDrawable){
                Bitmap bitmap=((BitmapDrawable)icon).getBitmap();
                if(bitmap!=null&&!bitmap.isRecycled()&&bitmap.getConfig()!=Bitmap.Config.HARDWARE){
                    int edge=bitmap.getPixel(0,0);if(Color.alpha(edge)==255)color=edge;
                }
            }
        }
        background=color;mask.addRoundRect(0,0,64,64,14,14,Path.Direction.CW);
    }
    @Override public void draw(Canvas canvas){
        Rect bounds=getBounds();canvas.save();canvas.translate(bounds.left,bounds.top);canvas.scale(bounds.width()/64f,bounds.height()/64f);
        if(fullBleed)canvas.clipPath(mask);
        paint.setColor(background);paint.setAlpha(alpha);canvas.drawRoundRect(0,0,64,64,14,14,paint);
        if(youtube&&icon!=null){
            icon.setBounds(12,12,52,52);icon.draw(canvas);
        }else if(fullBleed&&icon instanceof AdaptiveIconDrawable){
            AdaptiveIconDrawable adaptive=(AdaptiveIconDrawable)icon;
            int inset=Math.round(64*AdaptiveIconDrawable.getExtraInsetFraction());
            drawLayer(canvas,adaptive.getBackground(),inset);drawLayer(canvas,adaptive.getForeground(),inset);
        }else if(icon!=null){int inset=fullBleed?0:4;icon.setBounds(inset,inset,64-inset,64-inset);icon.draw(canvas);}
        canvas.restore();
    }
    private void drawLayer(Canvas canvas,Drawable layer,int inset){
        if(layer!=null){layer.setBounds(-inset,-inset,64+inset,64+inset);layer.draw(canvas);}
    }
    @Override public void setAlpha(int alpha){this.alpha=alpha;if(icon!=null)icon.setAlpha(alpha);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);if(icon!=null)icon.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
