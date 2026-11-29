package com.gathin.tvhome;
import android.graphics.*;
import android.graphics.drawable.Drawable;
/** One stroke style for launcher navigation and settings. */
final class SettingsGlyph extends Drawable {
    static final int INPUT=0,PANEL=1,DOCK=2,MUSIC=3,APPS=4,PICTURE=5,LOCK=6,SETTINGS=7,HOME=8,REMOTE=12;
    final int kind; final Paint p=new Paint(3);
    SettingsGlyph(int kind){this.kind=kind;p.setColor(0xffe4edf4);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
    @Override public void draw(Canvas c){Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
        switch(kind){
        case INPUT:c.drawRoundRect(3,4,21,17,2,2,p);c.drawLine(8,21,16,21,p);c.drawLine(12,17,12,21,p);c.drawLine(8,10,16,10,p);break;
        case PANEL:c.drawRoundRect(3,4,21,20,2,2,p);c.drawLine(3,15,21,15,p);c.drawLine(7,18,17,18,p);break;
        case DOCK:c.drawRoundRect(2,8,22,17,3,3,p);for(int x=6;x<=18;x+=6)c.drawRoundRect(x-1,11,x+1,14,0.5f,0.5f,p);break;
        case MUSIC:c.drawLine(9,17,9,5,p);c.drawLine(9,5,20,3,p);c.drawLine(20,3,20,15,p);c.drawOval(3,16,9,21,p);c.drawOval(14,14,20,19,p);break;
        case APPS:for(int y=0;y<2;y++)for(int x=0;x<2;x++)c.drawRoundRect(4+x*10,4+y*10,10+x*10,10+y*10,1.5f,1.5f,p);break;
        case PICTURE:c.drawRoundRect(3,3,21,21,2,2,p);c.drawCircle(8,8,1.5f,p);Path path=new Path();path.moveTo(4,19);path.lineTo(10,12);path.lineTo(14,16);path.lineTo(17,12);path.lineTo(21,17);c.drawPath(path,p);break;
        case LOCK:c.drawRoundRect(5,10,19,21,2,2,p);c.drawArc(8,3,16,16,180,180,false,p);c.drawLine(12,14,12,17,p);break;
        case SETTINGS:
            Path gear=new Path();
            for(int i=0;i<32;i++){double angle=Math.toRadians(i*11.25-90);float radius=(i%4==1||i%4==2)?10:7.8f;float x=12+(float)Math.cos(angle)*radius,y=12+(float)Math.sin(angle)*radius;if(i==0)gear.moveTo(x,y);else gear.lineTo(x,y);}
            gear.close();gear.addCircle(12,12,3.4f,Path.Direction.CCW);gear.setFillType(Path.FillType.EVEN_ODD);p.setStyle(Paint.Style.FILL);c.drawPath(gear,p);p.setStyle(Paint.Style.STROKE);break;
        case 11:p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextSize(18);c.drawText("Aa",1,18,p);p.setStyle(Paint.Style.STROKE);break;
        case REMOTE:c.drawRoundRect(7,1,17,23,3,3,p);c.drawCircle(12,5,1,p);c.drawCircle(12,11,3,p);c.drawLine(10,11,14,11,p);c.drawLine(12,9,12,13,p);c.drawCircle(10,17,0.6f,p);c.drawCircle(14,17,0.6f,p);c.drawLine(10,20,14,20,p);break;
        case 10:c.drawCircle(12,12,4,p);for(int i=0;i<8;i++){c.save();c.rotate(i*45,12,12);c.drawLine(12,2,12,5,p);c.restore();}break;
        case 9:c.drawCircle(12,12,9,p);c.drawLine(12,6,12,12,p);c.drawLine(12,12,17,15,p);break;
        case HOME:Path h=new Path();h.moveTo(3,11);h.lineTo(12,3);h.lineTo(21,11);h.moveTo(6,9);h.lineTo(6,21);h.lineTo(10,21);h.lineTo(10,15);h.lineTo(14,15);h.lineTo(14,21);h.lineTo(18,21);h.lineTo(18,9);c.drawPath(h,p);break;
        }c.restore();}
    @Override public void setAlpha(int a){p.setAlpha(a);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
