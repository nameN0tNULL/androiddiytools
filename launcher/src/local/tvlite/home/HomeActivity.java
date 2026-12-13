package local.tvlite.home;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.net.Uri;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.graphics.drawable.*;
import android.net.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.json.JSONArray;
import java.text.SimpleDateFormat;
import java.util.*;

public final class HomeActivity extends Activity {
    private static final String MORE="__more";
    private static final String PREF="desktop";
    private final ArrayList<App> apps=new ArrayList<>();
    private final LinkedHashMap<String,FrameLayout> tiles=new LinkedHashMap<>();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final rikka.shizuku.Shizuku.OnBinderReceivedListener shizukuReady=()->ui.post(this::resumeHibernateIfVisible);
    private void resumeHibernateIfVisible(){if(resumed&&!isFinishing())HibernateService.maybeStart(this);}
    private final Set<String> hidden=new HashSet<>();
    private ArrayList<String> before;
    private boolean expanded=false,editing=false,wasExpanded=false,resumed=false,holding=false,longFired=false;
    private String focus="",held="";
    private int columns=5;
    private TextView shelfTitle,shelfSubtitle,clock,network,proxy,hint;
    private FrameLayout settings;
    private ScrollView scroll;
    private SharedPreferences prefs;
    private AppArtwork artwork;
    private boolean originalArtwork;
    private String importingPackage="";
    private boolean artworkImportRunning;
    private static final int PICK_ARTWORK=501;
    private final ExecutorService artworkIo=Executors.newSingleThreadExecutor();
    private static final class App {
        final String pkg,label;final Intent intent;final Drawable icon,banner;final long updated;
        App(String p,String l,Intent i,Drawable d,Drawable b,long u){pkg=p;label=l;intent=i;icon=d;banner=b;updated=u;}
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int a,int b,float radius){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{a,b});d.setCornerRadius(dp(radius));return d;}
    private TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));return t;}
    private final Runnable timeTick=new Runnable(){public void run(){if(!resumed)return;updateStatus();ui.postDelayed(this,15000);}};
    private final Runnable longPress=()->{if(holding&&find(held)!=null){longFired=true;}};
    private final BroadcastReceiver changes=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){if(!resumed)return;artwork.clear();if(editing)finishEdit(false);reload();render(focus);}};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);getWindow().getDecorView().setSystemUiVisibility(5894);
        prefs=getSharedPreferences(PREF,0);artwork=new AppArtwork(this);originalArtwork=prefs.getBoolean("originalArtwork",false);if(state!=null)importingPackage=state.getString("importingPackage","");columns=Math.max(4,Math.min(6,prefs.getInt("columns",5)));hidden.addAll(prefs.getStringSet("hidden",Collections.emptySet()));
        IntentFilter filter=new IntentFilter();filter.addAction(Intent.ACTION_PACKAGE_ADDED);filter.addAction(Intent.ACTION_PACKAGE_REMOVED);filter.addAction(Intent.ACTION_PACKAGE_CHANGED);filter.addAction(Intent.ACTION_PACKAGE_REPLACED);filter.addDataScheme("package");
        if(Build.VERSION.SDK_INT>=33)registerReceiver(changes,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(changes,filter);
        reload();render("");
        rikka.shizuku.Shizuku.addBinderReceivedListenerSticky(shizukuReady);
    }
    @Override protected void onResume(){super.onResume();resumed=true;if(!editing){reload();render(focus);}ui.removeCallbacks(timeTick);ui.post(timeTick);HibernateService.maybeStart(this);}
    @Override protected void onPause(){resumed=false;ui.removeCallbacks(timeTick);cancelHold();super.onPause();}
    @Override protected void onDestroy(){rikka.shizuku.Shizuku.removeBinderReceivedListener(shizukuReady);ui.removeCallbacksAndMessages(null);unregisterReceiver(changes);artwork.clear();artworkIo.shutdown();super.onDestroy();}
    private void reload(){
        PackageManager pm=getPackageManager();LinkedHashMap<String,App> discovered=new LinkedHashMap<>();
        for(String cat:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER}){
            Intent q=new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for(ResolveInfo ri:pm.queryIntentActivities(q,0)){
                ActivityInfo a=ri.activityInfo;String pkg=a.packageName;
                if(pkg.startsWith("local.tvlite.home")||pkg.equals("moe.shizuku.privileged.api")||pkg.equals("com.lonelycatgames.Xplore")||pkg.equals("local.tvlite.files")||pkg.equals("com.android.tv.settings")||pkg.equals("com.github.metacubex.clash.meta")||discovered.containsKey(pkg)||!a.enabled||!a.applicationInfo.enabled)continue;
                if((a.applicationInfo.flags&ApplicationInfo.FLAG_SYSTEM)!=0&&!pkg.equals("com.google.android.youtube.tv"))continue;
                String label=pkg.equals("org.smarttube.stable")?"YouTube":pkg.equals("com.xiaodianshi.tv.yst")?"哔哩哔哩":pkg.equals("local.tvlite.player")?"Player":pkg.startsWith("com.webtv.cinema.chromecast.")?"Cinema":ri.loadLabel(pm).toString();
                Intent launch=new Intent(Intent.ACTION_MAIN).addCategory(cat).setComponent(new ComponentName(pkg,a.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                Drawable icon;try{icon=ri.loadIcon(pm);}catch(Exception e){icon=pm.getDefaultActivityIcon();}
                Drawable banner=null;try{banner=a.loadBanner(pm);}catch(Exception ignored){}
                long updated=0;try{updated=pm.getPackageInfo(pkg,0).lastUpdateTime;}catch(Exception ignored){}
                discovered.put(pkg,new App(pkg,label,launch,icon,banner,updated));
            }
        }
        ArrayList<String> order=new ArrayList<>();
        try{JSONArray a=new JSONArray(prefs.getString("order","[]"));for(int i=0;i<a.length();i++)order.add(a.getString(i));}catch(Exception ignored){}
        if(order.isEmpty())Collections.addAll(order,"org.smarttube.stable","com.xiaodianshi.tv.yst","local.tvlite.player");
        apps.clear();for(String p:order){App a=discovered.remove(p);if(a!=null)apps.add(a);}
        ArrayList<App> extra=new ArrayList<>(discovered.values());extra.sort(Comparator.comparing(a->a.label,String.CASE_INSENSITIVE_ORDER));apps.addAll(extra);
        hidden.retainAll(new HashSet<>(ids()));save();
    }
    private ArrayList<String> ids(){ArrayList<String> a=new ArrayList<>();for(App app:apps)a.add(app.pkg);return a;}
    private App find(String pkg){for(App a:apps)if(a.pkg.equals(pkg))return a;return null;}
    private void save(){prefs.edit().putString("order",new JSONArray(ids()).toString()).putStringSet("hidden",new HashSet<>(hidden)).putInt("columns",columns).apply();}
    private ArrayList<App> visible(){ArrayList<App> result=new ArrayList<>();for(App a:apps)if(!hidden.contains(a.pkg))result.add(a);return result;}
    private void render(String wanted){
        tiles.clear();getWindow().getDecorView().setSystemUiVisibility(5894);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(34),dp(18),dp(34),dp(22));root.setClipChildren(false);root.setClipToPadding(false);root.setBackground(bg(0xff526a88,0xff101824,0));
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);root.addView(top,new LinearLayout.LayoutParams(-1,dp(52)));
        TextView brand=text("TV Lite",20,0xffe8eff8);brand.setTypeface(Typeface.DEFAULT,Typeface.BOLD);top.addView(brand);
        top.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        clock=text("",15,0xffedf4ff);network=text("",14,0xffd5e1f0);proxy=text("",14,0xffd5e1f0);
        for(TextView t:new TextView[]{clock,network,proxy}){t.setPadding(dp(8),0,dp(8),0);top.addView(t);}
        settings=new FrameLayout(this);settings.setId(View.generateViewId());settings.setFocusable(true);settings.setClickable(true);settings.setContentDescription("设置");settings.setBackground(bg(0xff43566f,0xff29384b,24));TextView gear=text("⚙",27,Color.WHITE);gear.setGravity(Gravity.CENTER);settings.addView(gear,new FrameLayout.LayoutParams(-1,-1));top.addView(settings,new LinearLayout.LayoutParams(dp(46),dp(46)));
        settings.setOnClickListener(v->{if(!editing)showSettings();});settings.setOnFocusChangeListener((v,f)->{v.setBackground(bg(f?0xffeaf1fb:0xff43566f,f?0xffb9cce3:0xff29384b,24));gear.setTextColor(f?0xff25354a:Color.WHITE);if(f){shelfTitle.setText("设置");shelfSubtitle.setText("网络 · 应用管理 · 输入法");}});
        LinearLayout shelf=new LinearLayout(this);shelf.setOrientation(1);shelf.setGravity(Gravity.CENTER_VERTICAL);shelf.setPadding(dp(12),dp(5),dp(12),dp(5));
        shelfTitle=text("",33,Color.WHITE);shelfSubtitle=text("",16,0xffc2d1e3);shelf.addView(shelfTitle);shelf.addView(shelfSubtitle);root.addView(shelf,new LinearLayout.LayoutParams(-1,dp(expanded||editing?92:160)));
        LinearLayout section=new LinearLayout(this);section.setGravity(Gravity.CENTER_VERTICAL);TextView heading=text(editing?"排列应用":expanded?"全部应用":"我的应用",18,0xffedf4ff);section.addView(heading);section.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));hint=text(editing?"方向键移动 · OK 保存 · 返回取消":expanded?"返回收起":"长按 OK 编辑",13,0xffb6c7dd);section.addView(hint);root.addView(section,new LinearLayout.LayoutParams(-1,dp(32)));
        scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setClipChildren(false);scroll.setClipToPadding(false);scroll.setPadding(dp(4),dp(10),dp(4),dp(10));root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout grid=new LinearLayout(this);grid.setOrientation(1);grid.setClipChildren(false);grid.setClipToPadding(false);scroll.addView(grid);
        ArrayList<App> shown=expanded||editing?new ArrayList<>(apps):visible();
        boolean more=!expanded&&!editing&&(shown.size()>columns||shown.size()<apps.size());
        if(more&&shown.size()>columns-1)shown=new ArrayList<>(shown.subList(0,columns-1));
        ArrayList<String> keys=new ArrayList<>();for(App a:shown)keys.add(a.pkg);if(more)keys.add(MORE);
        LinearLayout line=null;
        int screen=getResources().getDisplayMetrics().widthPixels;
        int cardWidth=Math.max(dp(80),(screen-dp(76))/columns-dp(12));
        int rowHeight=Math.round(cardWidth*3f/5f)+dp(32);
        for(int i=0;i<keys.size();i++){
            if(i%columns==0){line=new LinearLayout(this);line.setClipChildren(false);line.setClipToPadding(false);grid.addView(line,new LinearLayout.LayoutParams(-1,rowHeight));}
            String key=keys.get(i);App a=find(key);FrameLayout tile=makeTile(key,a);tiles.put(key,tile);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.setMargins(dp(6),0,dp(6),0);line.addView(tile,lp);
            if(i==keys.size()-1)for(int j=i%columns+1;j<columns;j++)line.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        }
        if(keys.isEmpty()){TextView empty=text("尚无可启动应用",22,0xffb9c9dd);grid.addView(empty);}
        for(int i=0;i<keys.size();i++){FrameLayout t=tiles.get(keys.get(i));t.setNextFocusLeftId(tiles.get(keys.get(i%columns==0?i:i-1)).getId());t.setNextFocusRightId(tiles.get(keys.get(i%columns==columns-1||i==keys.size()-1?i:i+1)).getId());t.setNextFocusUpId(i>=columns?tiles.get(keys.get(i-columns)).getId():settings.getId());t.setNextFocusDownId(i+columns<keys.size()?tiles.get(keys.get(i+columns)).getId():t.getId());}
        if(!keys.isEmpty())settings.setNextFocusDownId(tiles.get(keys.get(Math.min(columns-1,keys.size()-1))).getId());
        setContentView(root);updateStatus();
        FrameLayout target=tiles.get(wanted);if(target==null&&!keys.isEmpty())target=tiles.get(keys.get(0));if(target!=null){target.requestFocus();updateShelf((String)target.getTag());}else settings.requestFocus();
    }
    private FrameLayout makeTile(String key,App app){
        FrameLayout outer=new FrameLayout(this);outer.setId(View.generateViewId());outer.setTag(key);outer.setFocusable(true);outer.setClickable(true);outer.setLongClickable(app!=null);outer.setClipChildren(false);outer.setClipToPadding(false);
        outer.setContentDescription(app==null?"更多应用":app.label);
        LinearLayout content=new LinearLayout(this);content.setOrientation(1);content.setGravity(Gravity.CENTER);content.setClipChildren(false);content.setClipToPadding(false);outer.addView(content,new FrameLayout.LayoutParams(-1,-1));
        FrameLayout art=new FrameLayout(this);art.setClipToOutline(true);art.setElevation(dp(4));
        art.setBackground(bg(0xff303c4d,0xff253143,16));
        content.addView(art,new LinearLayout.LayoutParams(-1,0,1));
        ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_XY);
        int mode=app==null?IconTheme.AUTO:prefs.getInt("artMode:"+key,IconTheme.AUTO);
        try{
            Bitmap card=artwork.get(key,app==null?"更多应用":app.label,app==null?null:app.icon,app==null?null:app.banner,app==null?0:app.updated,mode,app!=null&&originalArtwork);
            image.setImageBitmap(card);
        }catch(RuntimeException e){
            android.util.Log.w("TVLite","Invalid application artwork",e);
            image.setImageBitmap(artwork.get(key,app==null?"更多应用":app.label,null,null,app==null?0:app.updated,IconTheme.SYMBOL,false));
        }image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        art.addView(image,new FrameLayout.LayoutParams(-1,-1));
        TextView label=text(app==null?"更多应用":app.label,15,0xffcbd7e7);label.setGravity(Gravity.CENTER);label.setSingleLine(true);label.setEllipsize(android.text.TextUtils.TruncateAt.END);content.addView(label,new LinearLayout.LayoutParams(-1,dp(32)));
        outer.setOnFocusChangeListener((v,f)->{
            GradientDrawable border=new GradientDrawable();border.setColor(Color.TRANSPARENT);border.setCornerRadius(dp(16));
            if(f)border.setStroke(dp(editing?3:2),0xfff0f5ff);
            art.setForeground(border);label.setTextColor(f?Color.WHITE:0xffcbd7e7);
            art.animate().scaleX(f?1.085f:1).scaleY(f?1.085f:1).translationZ(f?dp(8):0).setDuration(160).start();
            outer.setTranslationZ(f?dp(6):0);if(f){focus=key;updateShelf(key);}
        });
        outer.setOnClickListener(v->{if(editing)finishEdit(true);else activate(key);});
        if(app!=null)outer.setOnLongClickListener(v->{showAppActions(key);return true;});
        return outer;
    }
    private void updateStatus(){if(clock==null)return;clock.setText(new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date()));try{ConnectivityManager cm=getSystemService(ConnectivityManager.class);NetworkCapabilities c=cm.getNetworkCapabilities(cm.getActiveNetwork());network.setText(c==null?"离线":c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"Wi-Fi":c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)?"有线":"网络");boolean vpn=false;for(Network n:cm.getAllNetworks()){NetworkCapabilities caps=cm.getNetworkCapabilities(n);if(caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)){vpn=true;break;}}proxy.setText(vpn?"代理 ✓":"代理 —");proxy.setTextColor(vpn?0xff9bddb8:0xffb6c7dd);}catch(Exception e){network.setText("");proxy.setText("");}}
    private void updateShelf(String key){
        if(shelfTitle==null)return;App a=find(key);
        if(editing){shelfTitle.setText(a==null?"排列应用":a.label);shelfSubtitle.setText("方向键直接移动应用 · OK 保存 · 返回取消");return;}
        if(key.equals(MORE)){shelfTitle.setText("全部应用");shelfSubtitle.setText("已安装 "+apps.size()+" 个应用 · 展开查看");return;}
        shelfTitle.setText(a==null?"私人影音中心":a.label);
        shelfSubtitle.setText(a==null?"选择应用开始使用":key.equals("org.smarttube.stable")?"观看 YouTube 视频":key.equals("com.xiaodianshi.tv.yst")?"发现感兴趣的视频":key.equals("local.tvlite.player")?"SMB · 私人影音库":key.startsWith("com.webtv.cinema.chromecast.")?"WebTV · 影院":"按 OK 打开应用");
    }
    private void showAppActions(String key){
        App a=find(key);if(a==null||editing)return;
        new AlertDialog.Builder(this).setTitle(a.label).setItems(new String[]{"排列应用","图标样式","导入本地图片","恢复默认图标"},(d,i)->{
            if(i==0)startEdit(key);else if(i==1)showIconStyle(key);else if(i==2)pickArtwork(key);else resetArtwork(key);
        }).setNegativeButton("返回",null).show();
    }
    private void showIconStyle(String key){
        String[] styles={"自动美化 / 自定义图片","原始图标","电视 Banner（可用时）","简约符号"};
        int selected=IconTheme.mode(prefs.getInt("artMode:"+key,IconTheme.AUTO));
        new AlertDialog.Builder(this).setTitle("应用图标样式").setSingleChoiceItems(styles,selected,(d,i)->{
            prefs.edit().putInt("artMode:"+key,i).apply();d.dismiss();artwork.clear();render(key);
        }).setNegativeButton("返回",null).show();
    }
    private void resetArtwork(String key){
        if(artworkImportRunning){Toast.makeText(this,"正在导入图片",Toast.LENGTH_SHORT).show();return;}
        new android.util.AtomicFile(artwork.customFile(key)).delete();
        prefs.edit().remove("artMode:"+key).apply();artwork.clear();render(key);
    }
    private void pickArtwork(String key){
        if(artworkImportRunning)return;
        importingPackage=key;
        try{Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(intent,PICK_ARTWORK);}
        catch(ActivityNotFoundException e){importingPackage="";Toast.makeText(this,"设备没有可用的图片选择器，可使用内置图标样式",Toast.LENGTH_LONG).show();}
    }
    @Override protected void onSaveInstanceState(Bundle state){state.putString("importingPackage",importingPackage);super.onSaveInstanceState(state);}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=PICK_ARTWORK)return;
        String pkg=importingPackage;importingPackage="";
        if(result!=RESULT_OK||data==null||data.getData()==null||find(pkg)==null)return;
        Uri uri=data.getData();artworkImportRunning=true;
        artworkIo.execute(()->{
            boolean success=false;
            try{ArtworkImport.save(getContentResolver(),uri,artwork.customFile(pkg));success=true;}catch(Exception e){android.util.Log.w("TVLite","Artwork import failed",e);}
            final boolean ok=success;
            ui.post(()->{
                if(isDestroyed()||isFinishing())return;artworkImportRunning=false;
                if(ok){prefs.edit().putInt("artMode:"+pkg,IconTheme.AUTO).apply();artwork.clear();render(pkg);}
                Toast.makeText(this,ok?(originalArtwork?"图片已保存 · 切换美化图标后显示":"图片已保存"):"图片导入失败",Toast.LENGTH_SHORT).show();
            });
        });
    }
    private void artworkSettings(){
        new AlertDialog.Builder(this).setTitle("图标显示").setSingleChoiceItems(new String[]{"Apple TV 风格美化","原始应用图标"},originalArtwork?1:0,(d,i)->{
            originalArtwork=i==1;prefs.edit().putBoolean("originalArtwork",originalArtwork).apply();artwork.clear();d.dismiss();render(focus);
        }).setNegativeButton("返回",null).show();
    }
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(artwork!=null&&level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)artwork.clear();}
    private void activate(String key){if(key.equals(MORE)){expanded=true;render(focus);return;}App a=find(key);if(a!=null)try{startActivity(a.intent);}catch(Exception e){Toast.makeText(this,"无法打开应用",Toast.LENGTH_SHORT).show();}}
    private void startEdit(String key){if(editing||find(key)==null)return;before=ids();wasExpanded=expanded;editing=true;expanded=true;render(key);}
    private void move(int delta){int i=ids().indexOf(focus),n=i+delta;if(i<0||n<0||n>=apps.size())return;Collections.swap(apps,i,n);String moving=focus;render(moving);FrameLayout t=tiles.get(moving);if(t!=null){t.setTranslationX(delta==1?-dp(20):delta==-1?dp(20):0);t.setTranslationY(delta==columns?-dp(20):delta==-columns?dp(20):0);t.animate().translationX(0).translationY(0).setDuration(160).start();}}
    private void finishEdit(boolean commit){if(!editing)return;if(!commit&&before!=null){ArrayList<App> restored=new ArrayList<>();for(String p:before){App a=find(p);if(a!=null)restored.add(a);}apps.clear();apps.addAll(restored);}else save();editing=false;expanded=wasExpanded;before=null;render(focus);}
    private void cancelHold(){ui.removeCallbacks(longPress);holding=false;longFired=false;held="";}
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        int k=e.getKeyCode();boolean ok=k==KeyEvent.KEYCODE_DPAD_CENTER||k==KeyEvent.KEYCODE_ENTER||k==KeyEvent.KEYCODE_NUMPAD_ENTER;
        View current=getCurrentFocus();String key=current!=null&&current.getTag() instanceof String?(String)current.getTag():"";
        if(editing){
            if(ok){if(e.getAction()==KeyEvent.ACTION_UP){if(longFired){cancelHold();return true;}finishEdit(true);}return true;}
            if(k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_RIGHT||k==KeyEvent.KEYCODE_DPAD_UP||k==KeyEvent.KEYCODE_DPAD_DOWN){if(e.getAction()==KeyEvent.ACTION_DOWN)move(k==KeyEvent.KEYCODE_DPAD_LEFT?-1:k==KeyEvent.KEYCODE_DPAD_RIGHT?1:k==KeyEvent.KEYCODE_DPAD_UP?-columns:columns);return true;}
            if(k==KeyEvent.KEYCODE_BACK){if(e.getAction()==KeyEvent.ACTION_UP){cancelHold();finishEdit(false);}return true;}
        }
        if(ok&&(find(key)!=null||holding)){
            if(e.getAction()==KeyEvent.ACTION_DOWN){if(!holding&&e.getRepeatCount()==0){holding=true;held=key;longFired=false;ui.postDelayed(longPress,ViewConfiguration.getLongPressTimeout());}return true;}
            if(e.getAction()==KeyEvent.ACTION_UP){String chosen=held;boolean fired=longFired;cancelHold();if(!e.isCanceled()&&!chosen.isEmpty()){if(fired)showAppActions(chosen);else activate(chosen);}return true;}
        }
        return super.dispatchKeyEvent(e);
    }
    @Override public void onBackPressed(){if(editing)finishEdit(false);else if(expanded){expanded=false;render(focus);}else if(!tiles.isEmpty())tiles.values().iterator().next().requestFocus();}
    private void showSettings(){new AlertDialog.Builder(this).setTitle("设置").setItems(new String[]{"文件管理","网络代理","应用休眠","Shizuku 授权管理","应用管理","首页显示","键盘与输入法","Android 系统设置","关于 TV Lite","图标显示"},(d,w)->{try{switch(w){case 0:startActivity(new Intent().setComponent(new ComponentName("local.tvlite.files","local.tvlite.files.MainActivity")));break;case 1:startActivity(new Intent(this,ProxyActivity.class));break;case 2:startActivity(new Intent(this,HibernateActivity.class));break;case 3:Intent sh=getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");if(sh!=null)startActivity(sh);else Toast.makeText(this,"Shizuku 未安装",Toast.LENGTH_SHORT).show();break;case 4:manage();break;case 5:capacity();break;case 6:startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));break;case 7:startActivity(new Intent(Settings.ACTION_SETTINGS));break;case 8:new AlertDialog.Builder(this).setTitle("TV Lite").setMessage("v0.5.0 · 品牌卡片 / 动态桌面 / 文件管理 / 应用休眠").setPositiveButton("返回",null).show();break;case 9:artworkSettings();break;}}catch(Exception e){Toast.makeText(this,"设置不可用",Toast.LENGTH_SHORT).show();}}).setNegativeButton("返回",null).show();}
    private void capacity(){new AlertDialog.Builder(this).setTitle("首页应用位置").setSingleChoiceItems(new String[]{"4 个","5 个","6 个"},columns-4,(d,w)->{columns=w+4;save();d.dismiss();render(focus);}).setNegativeButton("返回",null).show();}
    private void manage(){String[] names=new String[apps.size()];boolean[] checks=new boolean[apps.size()];for(int i=0;i<apps.size();i++){names[i]=apps.get(i).label;checks[i]=!hidden.contains(apps.get(i).pkg);}new AlertDialog.Builder(this).setTitle("首页显示的应用").setMultiChoiceItems(names,checks,(d,w,on)->checks[w]=on).setPositiveButton("保存",(d,w)->{hidden.clear();for(int i=0;i<apps.size();i++)if(!checks[i])hidden.add(apps.get(i).pkg);save();render(focus);}).setNegativeButton("取消",null).show();}
}
