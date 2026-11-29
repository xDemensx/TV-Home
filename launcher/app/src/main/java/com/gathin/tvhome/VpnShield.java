package com.gathin.tvhome;
import android.content.Context;import android.graphics.*;import android.graphics.drawable.Drawable;
/** Official Google Material Symbols Rounded shield_lock, tinted by VPN connection state. */
final class VpnShield extends Drawable {
    private final Drawable symbol;private boolean connected;
    VpnShield(Context context){symbol=context.getDrawable(R.drawable.vpn_material_shield).mutate();symbol.setTint(0xff89949d);}
    void setConnected(boolean value){if(value!=connected){connected=value;symbol.setTint(value?0xff4de4a4:0xff89949d);invalidateSelf();}}
    @Override public void draw(Canvas canvas){symbol.setBounds(getBounds());symbol.draw(canvas);}
    @Override public void setAlpha(int alpha){symbol.setAlpha(alpha);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){symbol.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
