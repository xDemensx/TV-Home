package com.gathin.tvhome;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;

/** Built-in photos stay available while GitHub catalogs and selected images load asynchronously. */
public final class WallpaperPickerActivity extends Activity {
    static final String EXTRA_AMBIENT="ambient";
    private boolean ambient,visible,busy;
    private String tab="builtin";
    private long uiGeneration;
    private WallpaperSources sources;
    private TextView status;
    private final Runnable changed=this::render;
    private int dp(int n){return(int)(n*getResources().getDisplayMetrics().density+.5f);}
    private TextView text(String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;}
    private GradientDrawable shape(boolean selected,boolean focused){GradientDrawable d=new GradientDrawable();d.setColor(focused?0xff385462:selected?0xff203936:0xff1a232b);d.setCornerRadius(dp(12));if(selected||focused)d.setStroke(dp(2),focused?0xffedf2f8:0xff53c9a0);return d;}
    @Override public void onCreate(Bundle saved){super.onCreate(saved);ambient=getIntent().getBooleanExtra(EXTRA_AMBIENT,false);sources=WallpaperSources.get(this);tab=saved==null?(sources.source()==null?"builtin":"github"):saved.getString("tab","builtin");if(!tab.equals("github"))tab="builtin";render();if(tab.equals("github")&&sources.source()!=null&&sources.items().isEmpty()&&!sources.loading())sources.refresh();}
    @Override protected void onStart(){super.onStart();visible=true;sources.subscribe(changed);}
    @Override protected void onStop(){visible=false;busy=false;uiGeneration++;sources.unsubscribe(changed);super.onStop();}
    @Override protected void onSaveInstanceState(Bundle state){state.putString("tab",tab);super.onSaveInstanceState(state);}
    private void switchTab(String next){uiGeneration++;busy=false;tab=next;render();}
    private void render(){
        if(busy)return;long generation=++uiGeneration;Object previous=getCurrentFocus()==null?null:getCurrentFocus().getTag();
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setBackgroundColor(0xff101419);page.setPadding(dp(46),dp(22),dp(46),0);page.addView(text(ambient?"Фон скринсейвера":"Фон главного экрана",25,0xffedf2f8));
        LinearLayout tabs=new LinearLayout(this);tabs.setGravity(Gravity.CENTER_VERTICAL);tabs.setClipChildren(false);LinearLayout.LayoutParams bar=new LinearLayout.LayoutParams(-1,dp(56));bar.topMargin=dp(6);page.addView(tabs,bar);
        TextView built=button(tabs,"builtin","Стандартные · 9",()->switchTab("builtin"));
        TextView remote=button(tabs,"github","GitHub · "+sources.items().size(),()->{switchTab("github");if(sources.source()!=null&&sources.items().isEmpty()&&!sources.loading())sources.refresh();});
        button(tabs,"sources","Источники",()->startActivity(new Intent(this,WallpaperSourcesActivity.class)));
        status=text(tab.equals("github")?sources.status():"Стандартные фотографии · 3840 × 2160",12,0xffaab6c2);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.bottomMargin=dp(8);page.addView(status,sp);
        ScrollView scroll=new ScrollView(this);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));LinearLayout grid=new LinearLayout(this);grid.setOrientation(LinearLayout.VERTICAL);grid.setPadding(0,dp(3),0,dp(28));grid.setClipChildren(false);scroll.addView(grid);
        List<View> tiles=new ArrayList<>();LinearLayout row=null;JSONObject selected=WallpaperSources.selectedEntry(this,ambient);String selectedKey=selected==null?"":selected.optString("local_key");int chosen=PhotoBackdrop.prefs(this).getInt(PhotoBackdrop.selectionKey(ambient),0);
        if(tab.equals("builtin")){
            JSONArray all=PhotoBackdrop.catalog(this);
            for(int i=0;i<all.length();i++){
                if(i%4==0){row=new LinearLayout(this);row.setClipChildren(false);grid.addView(row);}final int index=i;JSONObject entry=all.optJSONObject(i);String name=entry==null?"Обои":entry.optString("name");boolean checked=selected==null&&chosen==i;ImageView image=new ImageView(this);LinearLayout tile=tile(row,"builtin:"+i,name,checked,image);
                try(InputStream in=getAssets().open(PhotoBackdrop.thumbAsset(this,ambient,i))){image.setImageBitmap(BitmapFactory.decodeStream(in));}catch(Exception ignored){}
                tile.setOnClickListener(v->{WallpaperSources.selectBuiltIn(this,ambient,index);LiveWallpapers.setEnabled(this,ambient,false);setResult(RESULT_OK);finish();});tiles.add(tile);
            }
        }else{
            List<RemoteWallpaperCatalog.Item> items=sources.items();
            for(int i=0;i<items.size();i++){
                if(i%4==0){row=new LinearLayout(this);row.setClipChildren(false);grid.addView(row);}RemoteWallpaperCatalog.Item item=items.get(i);ImageView image=new ImageView(this);LinearLayout tile=tile(row,item.key,item.path,selectedKey.equals(item.key),image);
                if(sources.isCached(item.key))sources.thumbnail(item.key,bitmap->{if(visible&&generation==uiGeneration&&bitmap!=null)image.setImageBitmap(bitmap);});
                tile.setOnClickListener(v->{if(busy)return;busy=true;long request=uiGeneration;status.setText("Загрузка обоев…");sources.download(item,new WallpaperSources.Downloaded(){
                    @Override public void ready(JSONObject entry){if(!visible||request!=uiGeneration)return;busy=false;WallpaperSources.selectRemote(WallpaperPickerActivity.this,ambient,entry);LiveWallpapers.setEnabled(WallpaperPickerActivity.this,ambient,false);setResult(RESULT_OK);finish();}
                    @Override public void failed(String message){if(!visible||request!=uiGeneration)return;busy=false;status.setText(message);Toast.makeText(WallpaperPickerActivity.this,message,Toast.LENGTH_LONG).show();}
                });});tiles.add(tile);
            }
            if(items.isEmpty()){TextView empty=text(sources.source()==null?"Добавьте открытый GitHub-репозиторий в «Источниках»":"Здесь появится список изображений из выбранного репозитория",16,0xffaab6c2);empty.setPadding(dp(8),dp(24),dp(8),dp(14));grid.addView(empty);}
        }
        int rest=tiles.size()%4;if(row!=null&&rest!=0)for(int i=rest;i<4;i++)row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        for(int i=0;i<Math.min(4,tiles.size());i++)tiles.get(i).setNextFocusUpId((tab.equals("github")?remote:built).getId());if(!tiles.isEmpty()){built.setNextFocusDownId(tiles.get(0).getId());remote.setNextFocusDownId(tiles.get(0).getId());}
        setContentView(page);View initial=null;for(View tile:tiles)if(Objects.equals(previous,tile.getTag()))initial=tile;if(initial==null)initial=tab.equals("github")?remote:built;View focus=initial;focus.post(()->{focus.requestFocus();focus.requestRectangleOnScreen(new Rect(0,0,focus.getWidth(),focus.getHeight()),true);});
    }
    private TextView button(LinearLayout row,String key,String name,Runnable action){TextView button=text(name,13,0xffedf2f8);button.setTag(key);button.setId(View.generateViewId());button.setFocusable(true);button.setClickable(true);button.setGravity(Gravity.CENTER);button.setPadding(dp(17),0,dp(17),0);button.setBackground(shape(tab.equals(key),false));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(36));lp.rightMargin=dp(12);row.addView(button,lp);button.setOnFocusChangeListener((v,f)->button.setBackground(shape(tab.equals(key),f)));button.setOnClickListener(v->action.run());return button;}
    private LinearLayout tile(LinearLayout row,String key,String name,boolean selected,ImageView image){LinearLayout tile=new LinearLayout(this);tile.setId(View.generateViewId());tile.setTag(key);tile.setOrientation(LinearLayout.VERTICAL);tile.setPadding(dp(6),dp(6),dp(6),dp(8));tile.setFocusable(true);tile.setClickable(true);tile.setContentDescription(name+(selected?", выбрано":""));tile.setBackground(shape(selected,false));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(6),dp(7),dp(6),dp(7));row.addView(tile,lp);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setImageDrawable(new SettingsGlyph(SettingsGlyph.PICTURE));image.setBackgroundColor(0xff17242d);image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);tile.addView(image,new LinearLayout.LayoutParams(-1,dp(95)));TextView title=text(name,12,0xffedf2f8);title.setSingleLine();title.setEllipsize(TextUtils.TruncateAt.END);title.setPadding(dp(4),dp(7),dp(4),0);tile.addView(title,new LinearLayout.LayoutParams(-1,-2));tile.setOnFocusChangeListener((v,f)->tile.setBackground(shape(selected,f)));return tile;
    }
}
