package com.gathin.tvhome;
import android.content.Context;import android.graphics.Typeface;import android.view.*;import android.widget.TextView;import java.util.*;
/** Independent local font profiles; all bundled families include Cyrillic. */
final class TclTypography {
    static final String[] KEYS={"system","condensed","serif","manrope","rubik","onest","montserrat","golostext","comfortaa","robotoslab","jetbrainsmono"};
    static final String[] NAMES={"Roboto · системный","Roboto Condensed","Noto Serif · системный","Manrope","Rubik","Onest","Montserrat","Golos Text","DM Launcher Comfort","Roboto Slab","JetBrains Mono"};
    private static final Map<String,Typeface> CACHE=new HashMap<>();
    private static final WeakHashMap<TextView,Integer> WEIGHTS=new WeakHashMap<>();
    static String label(String key){for(int i=0;i<KEYS.length;i++)if(KEYS[i].equals(key))return NAMES[i];return NAMES[0];}
    static Typeface face(Context c,String family,int weight){
        String key=family+":"+weight;Typeface cached=CACHE.get(key);if(cached!=null)return cached;
        Typeface base;
        switch(family){
            case "condensed":base=Typeface.create("sans-serif-condensed",Typeface.NORMAL);break;
            case "serif":base=Typeface.create("serif",Typeface.NORMAL);break;
            case "manrope":base=c.getResources().getFont(R.font.manrope);break;
            case "rubik":base=c.getResources().getFont(R.font.rubik);break;
            case "onest":base=c.getResources().getFont(R.font.onest);break;
            case "outfit":base=c.getResources().getFont(R.font.outfit);break;
            case "montserrat":base=c.getResources().getFont(R.font.tcl_montserrat);break;
            case "golostext":base=c.getResources().getFont(R.font.tcl_golostext);break;
            case "comfortaa":base=c.getResources().getFont(R.font.tcl_comfortaa);break;
            case "robotoslab":base=c.getResources().getFont(R.font.tcl_robotoslab);break;
            case "jetbrainsmono":base=c.getResources().getFont(R.font.tcl_jetbrainsmono);break;
            default:base=Typeface.create("sans-serif",Typeface.NORMAL);
        }
        Typeface result=android.os.Build.VERSION.SDK_INT>=28?Typeface.create(base,weight,false):base;CACHE.put(key,result);return result;
    }
    static void variation(TextView view,String family,int weight){
        boolean bundled=!family.equals("system")&&!family.equals("serif")&&!family.equals("condensed");
        view.setFontVariationSettings(null);
        view.setFontVariationSettings(bundled?"'wght' "+weight:null);
    }
    static void apply(View view,String family){
        if(view instanceof TextView){TextView t=(TextView)view;Integer weight=WEIGHTS.get(t);if(weight==null){weight=android.os.Build.VERSION.SDK_INT>=28?t.getTypeface().getWeight():400;WEIGHTS.put(t,weight);}t.setTypeface(face(view.getContext(),family,weight));variation(t,family,weight);}
        if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++)apply(g.getChildAt(i),family);}
    }
}
