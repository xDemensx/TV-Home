package com.gathin.tvhome;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Antialiased weather symbols in the launcher's quiet outline style. */
final class WeatherGlyph extends Drawable {
    final int code;final boolean day;private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    WeatherGlyph(int code,boolean day,int color){this.code=code;this.day=day;p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.65f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
    private Path cloud(){Path c=new Path();c.moveTo(5,17);c.cubicTo(0,17,1,10,6,10);c.cubicTo(6,3,16,2,18,9);c.cubicTo(24,8,25,17,19,17);c.close();return c;}
    private void sun(Canvas c,float x,float y,float radius){
        c.drawCircle(x,y,radius,p);for(int i=0;i<8;i++){c.save();c.rotate(i*45,x,y);c.drawLine(x,y-radius-2,x,y-radius-3.4f,p);c.restore();}
    }
    private void moon(Canvas c){Path m=new Path();m.moveTo(17,3);m.cubicTo(8,-1,1,7,4,15);m.cubicTo(7,23,17,24,22,16);m.cubicTo(13,20,7,10,17,3);m.close();c.drawPath(m,p);}
    private void flake(Canvas c,float x,float y){for(int i=0;i<3;i++){c.save();c.rotate(i*60,x,y);c.drawLine(x-1.8f,y,x+1.8f,y,p);c.restore();}}
    @Override public void draw(Canvas c){
        Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
        if(code==0){if(day)sun(c,12,12,4.4f);else moon(c);}
        else if(code==1||code==2){
            Path cloud=cloud();c.save();c.clipOutPath(cloud);if(day)sun(c,7.5f,7,3);else{c.save();c.scale(.58f,.58f);c.translate(0,1);moon(c);c.restore();}c.restore();c.drawPath(cloud,p);
        }else{
            c.drawPath(cloud(),p);
            if(code==45||code==48){c.drawLine(4,20,21,20,p);c.drawLine(7,23,18,23,p);}
            else if(code>=95){Path bolt=new Path();bolt.moveTo(13,16);bolt.lineTo(10,20);bolt.lineTo(14,20);bolt.lineTo(12,23);c.drawPath(bolt,p);}
            else if((code>=71&&code<=77)||code==85||code==86){flake(c,8,21);flake(c,17,21);}
            else if((code>=51&&code<=67)||(code>=80&&code<=82)){
                if(code<=57){p.setStyle(Paint.Style.FILL);c.drawCircle(7,21,1,p);c.drawCircle(12,23,1,p);c.drawCircle(17,21,1,p);p.setStyle(Paint.Style.STROKE);}
                else{c.drawLine(8,20,6,23,p);c.drawLine(14,20,12,23,p);c.drawLine(20,20,18,23,p);}
            }
        }
        c.restore();
    }
    @Override public void setAlpha(int alpha){p.setAlpha(alpha);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
