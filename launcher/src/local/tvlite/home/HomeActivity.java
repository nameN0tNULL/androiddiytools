package local.tvlite.home;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Offline, D-pad-first home. No permissions, background services or network access. */
public final class HomeActivity extends Activity {
    private TextView shelfTitle, shelfSubtitle, clock;
    private final FrameLayout[] tiles = new FrameLayout[3];
    private final String[] titles = {"YouTube", "Player", "设置"};
    private final String[] descriptions = {"观看 YouTube 视频", "SMB · 私人影音库", "网络 · 显示 · 音频"};
    private int selected = 0;
    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private GradientDrawable gradient(int a,int b,float radius) {
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{a,b});
        d.setCornerRadius(dp(radius)); return d;
    }
    private TextView text(String value,int sp,int color) {
        TextView t=new TextView(this); t.setText(value); t.setTextSize(sp); t.setTextColor(color);
        t.setFontFeatureSettings("kern"); t.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL)); return t;
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(5894);
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(45),dp(22),dp(45),dp(30)); root.setClipChildren(false); root.setClipToPadding(false);
        root.setBackground(gradient(0xff526a88,0xff101824,0));
        clock=text("",16,0xffeef4ff); clock.setGravity(Gravity.RIGHT);
        root.addView(clock,new LinearLayout.LayoutParams(-1,dp(28)));
        LinearLayout shelf=new LinearLayout(this); shelf.setOrientation(LinearLayout.VERTICAL); shelf.setGravity(Gravity.CENTER_VERTICAL);
        shelf.setPadding(dp(26),dp(8),dp(26),dp(8));
        shelfTitle=text("",34,Color.WHITE); shelfSubtitle=text("",17,0xffb8c9df);
        shelf.addView(shelfTitle); shelf.addView(shelfSubtitle);
        root.addView(shelf,new LinearLayout.LayoutParams(-1,0,1.15f));
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER); row.setClipChildren(false); row.setClipToPadding(false);
        root.addView(row,new LinearLayout.LayoutParams(-1,0,1f));
        for(int i=0;i<3;i++) {
            final int index=i;
            LinearLayout column=new LinearLayout(this); column.setOrientation(LinearLayout.VERTICAL); column.setGravity(Gravity.CENTER); column.setClipChildren(false); column.setClipToPadding(false);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-1,1); cp.setMargins(dp(12),0,dp(12),0); row.addView(column,cp);
            FrameLayout tile=new FrameLayout(this); tiles[i]=tile; tile.setId(View.generateViewId());
            tile.setFocusable(true); tile.setClickable(true); tile.setContentDescription(titles[i]); tile.setClipToOutline(true);
            int[][] colors={{0xfffafafa,0xffe5e7ed},{0xff6bd8ff,0xff1757d5},{0xffe1e4e9,0xff8d96a4}};
            tile.setBackground(gradient(colors[i][0],colors[i][1],12)); tile.setElevation(dp(4));
            tile.addView(new TileIcon(i),new FrameLayout.LayoutParams(-1,-1));
            column.addView(tile,new LinearLayout.LayoutParams(-1,0,1));
            TextView label=text(titles[i],16,0xffe3ebf5); label.setGravity(Gravity.CENTER); label.setPadding(0,dp(14),0,0); column.addView(label,new LinearLayout.LayoutParams(-1,dp(40)));
            tile.setOnFocusChangeListener((v,f)->{v.animate().scaleX(f?1.11f:1f).scaleY(f?1.11f:1f).translationZ(dp(f?14:0)).setDuration(150).start(); if(f){selected=index; updateShelf();} });
            tile.setOnClickListener(v->launch(index));
        }
        for(int i=0;i<3;i++){tiles[i].setNextFocusLeftId(tiles[Math.max(0,i-1)].getId());tiles[i].setNextFocusRightId(tiles[Math.min(2,i+1)].getId());tiles[i].setNextFocusUpId(tiles[i].getId());tiles[i].setNextFocusDownId(tiles[i].getId());}
        setContentView(root); tiles[selected].requestFocus(); updateShelf();
    }
    @Override protected void onResume(){super.onResume();if(clock!=null)clock.setText(new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date()));}
    private void updateShelf(){shelfTitle.setText(titles[selected]);shelfSubtitle.setText(descriptions[selected]);}
    private boolean openPackage(String pkg){try{Intent intent=getPackageManager().getLeanbackLaunchIntentForPackage(pkg);if(intent==null)intent=getPackageManager().getLaunchIntentForPackage(pkg);if(intent==null)return false;startActivity(intent);return true;}catch(Exception e){return false;}}
    private void launch(int i){if(i==0){if(!openPackage("org.smarttube.stable")&&!openPackage("com.google.android.youtube.tv"))Toast.makeText(this,"YouTube 未安装",Toast.LENGTH_SHORT).show();}else if(i==1){if(!openPackage("local.tvlite.player")&&!openPackage("org.courville.nova"))Toast.makeText(this,"播放器未安装",Toast.LENGTH_SHORT).show();}else{new android.app.AlertDialog.Builder(this).setTitle("设置").setItems(new String[]{"网络代理","Android 系统设置"},(d,which)->{try{if(which==0)startActivity(new Intent(this,ProxyActivity.class));else startActivity(new Intent(Settings.ACTION_SETTINGS));}catch(Exception e){Toast.makeText(this,"设置不可用",Toast.LENGTH_SHORT).show();}}).setNegativeButton("返回",null).show();}}
    @Override public void onBackPressed(){tiles[selected].requestFocus();}
    private final class TileIcon extends View {
        private final int index; private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        TileIcon(int i){super(HomeActivity.this);index=i;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        private void triangle(Canvas c,float x,float y,float s,int color){p.setColor(color);Path path=new Path();path.moveTo(x-s*.28f,y-s*.45f);path.lineTo(x+s*.48f,y);path.lineTo(x-s*.28f,y+s*.45f);path.close();c.drawPath(path,p);}
        @Override protected void onDraw(Canvas c){float x=getWidth()/2f,y=getHeight()/2f,s=Math.min(getWidth(),getHeight())*.48f;if(index==0){p.setColor(0xffff0033);c.drawRoundRect(x-s*.8f,y-s*.48f,x+s*.8f,y+s*.48f,s*.23f,s*.23f,p);triangle(c,x,y,s*.67f,Color.WHITE);}else if(index==1){p.setColor(Color.WHITE);c.drawCircle(x,y,s*.62f,p);triangle(c,x,y,s*.73f,0xff287be3);}else{p.setColor(0xff4b5565);for(int k=0;k<12;k++){c.save();c.rotate(k*30,x,y);c.drawRoundRect(x-s*.12f,y-s*.7f,x+s*.12f,y-s*.4f,s*.045f,s*.045f,p);c.restore();}c.drawCircle(x,y,s*.55f,p);p.setColor(0xffc7cdd6);c.drawCircle(x,y,s*.30f,p);p.setColor(0xff4b5565);c.drawCircle(x,y,s*.17f,p);}}
    }
}
