package com.gathin.tvhome;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Separate live video collection, with quality/category filters and static thumbnails. */
public final class LiveWallpaperPickerActivity extends Activity {
    static final String EXTRA_AMBIENT = "ambient";
    private static final int COLUMNS = 3;
    private boolean ambient;
    private String filter = "all";

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private TextView label(String value, int size, int color, int weight) {
        TextView text = new TextView(this);
        text.setText(value); text.setTextSize(size); text.setTextColor(color);
        text.setTypeface(TclTypography.face(this, "system", weight));
        return text;
    }
    private GradientDrawable shape(int fill, int radius, int border) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill); drawable.setCornerRadius(dp(radius));
        if (border != 0) drawable.setStroke(dp(2), border);
        return drawable;
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ambient = getIntent().getBooleanExtra(EXTRA_AMBIENT, false);
        if(!ambient){
            startActivity(new Intent(this,WallpaperPickerActivity.class)
                .putExtra(WallpaperPickerActivity.EXTRA_AMBIENT,false).addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT));
            finish();return;
        }
        if (state != null) filter = state.getString("filter", "all");
        render(false);
    }
    private boolean matches(int index, String category) {
        return "all".equals(category) || "4k".equals(category) && LiveWallpapers.is4k(this,index)
            || "harry".equals(category) && LiveWallpapers.isHarry(this,index)
            || "macos".equals(category) && LiveWallpapers.isMacos(this,index);
    }
    private int count(String category) {
        int total = 0;
        for (int i = 0; i < LiveWallpapers.count(this); i++) if (matches(i, category)) total++;
        return total;
    }
    private void render(boolean focusHeader) {
        int selected = LiveWallpapers.selected(this, ambient);
        List<Integer> shown = new ArrayList<>();
        for (int i = 0; i < LiveWallpapers.count(this); i++) if (matches(i, filter)) shown.add(i);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xff101419);
        page.setPadding(dp(46), dp(22), dp(46), 0);
        page.setClipChildren(true);
        page.addView(label(ambient ? "Живые обои скринсейвера" : "Живые обои главного экрана",
            25, 0xffedf2f8, 500));
        TextView caption = label("Отдельная коллекция · " + LiveWallpapers.count(this) + " сцен",
            12, 0xffaab6c2, 400);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1,-2);cp.topMargin=dp(5);
        page.addView(caption,cp);
        LinearLayout filters = new LinearLayout(this);
        filters.setGravity(Gravity.CENTER_VERTICAL);filters.setClipChildren(false);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1,dp(52));
        fp.topMargin=dp(7);fp.bottomMargin=dp(6);page.addView(filters,fp);
        List<TextView> buttons = new ArrayList<>();
        TextView activeButton = null;
        String[] keys = {"all","4k","harry","macos"};
        String[] names = {"Все","4K","Гарри Поттер","macOS"};
        for (int i=0;i<keys.length;i++) {
            final String key=keys[i];
            int total=count(key);
            if(total==0&&!key.equals("all"))continue;
            boolean chosen=key.equals(filter);
            TextView button=label(names[i]+" · "+total,13,0xffedf2f8,500);
            button.setId(View.generateViewId());button.setGravity(Gravity.CENTER);
            button.setPadding(dp(17),0,dp(17),0);button.setFocusable(true);button.setClickable(true);
            button.setBackground(shape(chosen?0xff203936:0xff1a232b,18,chosen?0xff53c9a0:0));
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,dp(36));bp.rightMargin=dp(12);
            filters.addView(button,bp);buttons.add(button);
            button.setOnFocusChangeListener((v,focused)->button.setBackground(shape(
                focused?0xff385462:chosen?0xff203936:0xff1a232b,18,
                focused?0xffedf2f8:chosen?0xff53c9a0:0)));
            button.setOnClickListener(v->{filter=key;render(true);});
            if(chosen)activeButton=button;
        }
        ScrollView scroll=new ScrollView(this);scroll.setClipChildren(true);scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0,dp(3),0,dp(28));body.setClipChildren(false);scroll.addView(body);
        LinearLayout row=null;
        View selectedTile=null,firstTile=null;
        for(int position=0;position<shown.size();position++){
            if(position%COLUMNS==0){row=new LinearLayout(this);row.setClipChildren(false);body.addView(row,new LinearLayout.LayoutParams(-1,-2));}
            final int choice=shown.get(position);boolean chosen=choice==selected;
            LinearLayout tile=new LinearLayout(this);tile.setId(View.generateViewId());
            tile.setOrientation(LinearLayout.VERTICAL);tile.setPadding(dp(6),dp(6),dp(6),dp(8));
            tile.setFocusable(true);tile.setClickable(true);tile.setSelected(chosen);
            tile.setContentDescription(LiveWallpapers.title(this,choice)+", "+LiveWallpapers.quality(this,choice)+(chosen?", выбрано":""));
            tile.setBackground(shape(chosen?0xff203936:0xff1a232b,12,chosen?0xff53c9a0:0));
            LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,-2,1);tp.setMargins(dp(6),dp(7),dp(6),dp(7));row.addView(tile,tp);
            ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setBackground(shape(0xff17242d,8,0));image.setClipToOutline(true);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            try(InputStream in=getAssets().open(LiveWallpapers.thumb(this,choice))){
                BitmapFactory.Options options=new BitmapFactory.Options();options.inPreferredConfig=Bitmap.Config.RGB_565;
                image.setImageBitmap(BitmapFactory.decodeStream(in,null,options));
            }catch(Exception ignored){}
            tile.addView(image,new LinearLayout.LayoutParams(-1,dp(125)));
            LinearLayout nameRow=new LinearLayout(this);nameRow.setGravity(Gravity.CENTER_VERTICAL);
            nameRow.setPadding(dp(5),dp(7),dp(5),0);tile.addView(nameRow,new LinearLayout.LayoutParams(-1,-2));
            TextView name=label(LiveWallpapers.title(this,choice),13,0xffedf2f8,500);
            name.setSingleLine(true);name.setEllipsize(TextUtils.TruncateAt.END);nameRow.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            if(chosen){TextView check=label("✓",16,0xff64d8ac,500);check.setGravity(Gravity.CENTER);check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);nameRow.addView(check,new LinearLayout.LayoutParams(dp(22),-2));}
            TextView quality=label(LiveWallpapers.quality(this,choice),11,LiveWallpapers.is4k(this,choice)?0xff78dbb6:0xffaab6c2,400);
            quality.setPadding(dp(5),dp(3),dp(5),0);tile.addView(quality,new LinearLayout.LayoutParams(-1,-2));
            tile.setOnFocusChangeListener((v,focused)->tile.setBackground(shape(focused?0xff385462:chosen?0xff203936:0xff1a232b,12,focused?0xffedf2f8:chosen?0xff53c9a0:0)));
            tile.setOnClickListener(v->{LiveWallpapers.select(this,ambient,choice);setResult(RESULT_OK);finish();});
            if(position<COLUMNS&&activeButton!=null)tile.setNextFocusUpId(activeButton.getId());
            if(firstTile==null)firstTile=tile;if(chosen)selectedTile=tile;
        }
        int remainder=shown.size()%COLUMNS;
        if(row!=null&&remainder!=0)for(int i=remainder;i<COLUMNS;i++){
            View spacer=new View(this);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,1,1);
            sp.setMargins(dp(6),dp(7),dp(6),dp(7));row.addView(spacer,sp);
        }
        if(shown.isEmpty())body.addView(label("В этой категории пока нет обоев",16,0xffaab6c2,400));
        if(firstTile!=null)for(TextView button:buttons)button.setNextFocusDownId(firstTile.getId());
        setContentView(page);
        View initial=focusHeader?activeButton:selectedTile!=null?selectedTile:firstTile!=null?firstTile:activeButton;
        if(initial!=null)initial.post(()->{initial.requestFocus();if(!focusHeader)initial.requestRectangleOnScreen(new Rect(0,0,initial.getWidth(),initial.getHeight()),true);});
    }
    @Override protected void onSaveInstanceState(Bundle state){state.putString("filter",filter);super.onSaveInstanceState(state);}
    @Override public void finish(){super.finish();overridePendingTransition(R.anim.tcl_page_enter,R.anim.tcl_page_exit);}
}
