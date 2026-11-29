package com.gathin.tvhome;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Resolution-independent media and library icons, without font-dependent symbols. */
final class MediaGlyph extends Drawable {
    static final int PREVIOUS=0, PLAY=1, NEXT=2, PAUSE=3, LIBRARY=4;
    private final int kind;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    MediaGlyph(int kind){this.kind=kind;paint.setColor(0xfff5f7fa);}
    @Override public void draw(Canvas canvas){
        Rect b=getBounds();canvas.save();canvas.translate(b.left,b.top);canvas.scale(b.width()/32f,b.height()/32f);
        if(kind==PAUSE){canvas.drawRoundRect(9,7,14,25,1.2f,1.2f,paint);canvas.drawRoundRect(18,7,23,25,1.2f,1.2f,paint);}
        else if(kind==LIBRARY){for(int y=0;y<2;y++)for(int x=0;x<2;x++)canvas.drawRoundRect(6+x*12,6+y*12,14+x*12,14+y*12,2,2,paint);}
        else{
            Path path=new Path();
            if(kind==PREVIOUS){path.moveTo(23,7);path.lineTo(10,16);path.lineTo(23,25);path.close();canvas.drawRoundRect(7,7,10,25,1,1,paint);}
            else if(kind==NEXT){path.moveTo(9,7);path.lineTo(22,16);path.lineTo(9,25);path.close();canvas.drawRoundRect(22,7,25,25,1,1,paint);}
            else{path.moveTo(11,6);path.lineTo(25,16);path.lineTo(11,26);path.close();}
            canvas.drawPath(path,paint);
        }
        canvas.restore();
    }
    @Override public void setAlpha(int alpha){paint.setAlpha(alpha);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
