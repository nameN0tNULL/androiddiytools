package local.tvlite.home;
import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public final class ProxyActivity extends Activity {
    private EditText host,port;
    private CheckBox auto;
    private TextView state,result;
    private final LinkedHashMap<String,CheckBox> apps=new LinkedHashMap<>();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private boolean destroyed;
    private final Runnable refresh=new Runnable(){public void run(){if(destroyed)return;state.setText(ProxyService.state);handler.postDelayed(this,1000);}};
    static final String PREF="network_proxy";
    private int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private TextView label(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextColor(Color.WHITE);t.setTextSize(size);return t;}
    private void row(LinearLayout root,View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(7);root.addView(v,p);}
    private Button button(String text,Runnable action){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setOnClickListener(v->action.run());return b;}
    private EditText field(String value,String hint,boolean numeric){EditText e=new EditText(this);e.setText(value);e.setHint(hint);e.setSingleLine(true);e.setTextColor(Color.WHITE);if(numeric)e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);else e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);return e;}
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);getWindow().getDecorView().setSystemUiVisibility(5894);
        SharedPreferences pref=getSharedPreferences(PREF,0);
        ScrollView scroll=new ScrollView(this);LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(42),dp(20),dp(42),dp(20));root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff334a66,0xff101721}));scroll.addView(root);setContentView(scroll);
        row(root,label("设置  /  网络代理",28));state=label(ProxyService.state,16);row(root,state);
        row(root,label("局域网 SOCKS5 / Clash Mixed 端口",17));
        LinearLayout addr=new LinearLayout(this);host=field(pref.getString("host",""),"代理服务器 IP",false);port=field(pref.getString("port","7890"),"端口",true);
        addr.addView(host,new LinearLayout.LayoutParams(0,-2,3));addr.addView(port,new LinearLayout.LayoutParams(0,-2,1));row(root,addr);
        auto=new CheckBox(this);auto.setText("开机自动连接（首次授权后）");auto.setChecked(pref.getBoolean("auto",false));row(root,auto);
        row(root,label("按应用分流 · 未选中应用直连",17));
        Set<String> chosen=pref.getStringSet("apps",Collections.singleton("org.smarttube.stable"));
        LinkedHashMap<String,String> installed=new LinkedHashMap<>();
        String[] cats={Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER};
        for(String cat:cats){Intent i=new Intent(Intent.ACTION_MAIN).addCategory(cat);for(ResolveInfo info:getPackageManager().queryIntentActivities(i,0)){String pkg=info.activityInfo.packageName;if(pkg.startsWith("local.tvlite.home")||pkg.equals("moe.shizuku.privileged.api")||pkg.equals("com.github.metacubex.clash.meta"))continue;installed.put(pkg,info.loadLabel(getPackageManager()).toString());}}
        for(String pkg:new String[]{"org.smarttube.stable","local.tvlite.player"})try{ApplicationInfo a=getPackageManager().getApplicationInfo(pkg,0);if(a.enabled)installed.put(pkg,pkg.equals("org.smarttube.stable")?"YouTube / SmartTube":"Player Lite (SMB)");}catch(Exception ignored){}
        for(Map.Entry<String,String> item:installed.entrySet()){CheckBox box=new CheckBox(this);box.setText(item.getValue()+"  ·  "+item.getKey());box.setChecked(chosen.contains(item.getKey()));apps.put(item.getKey(),box);row(root,box);}
        LinearLayout actions=new LinearLayout(this);
        actions.addView(button("保存并连接",()->connect()),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(button("断开代理",()->{getSharedPreferences(PREF,0).edit().putBoolean("enabled",false).apply();stopService(new Intent(this,ProxyService.class));}),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(button("连通性检查",()->test()),new LinearLayout.LayoutParams(0,-2,1));row(root,actions);
        result=label("尚未测试。仅选中的应用经过代理；本地 ADB 和系统服务直连。",15);row(root,result);
        row(root,button("返回",()->finish()));host.requestFocus();
    }
    private String valid(){String h=host.getText().toString().trim(),p=port.getText().toString().trim();if(!ProxyCheck.privateIpv4(h)){result.setText("请输入有效的局域网 IPv4 地址");return null;}try{int n=Integer.parseInt(p);if(n<1||n>65535)throw new Exception();}catch(Exception e){result.setText("端口必须在 1–65535");return null;}return h;}
    private void connect(){String h=valid();if(h==null)return;Set<String> selected=new HashSet<>();for(Map.Entry<String,CheckBox> e:apps.entrySet())if(e.getValue().isChecked())selected.add(e.getKey());if(selected.isEmpty()){result.setText("至少选择一个代理应用；全不选时请断开代理。");return;}getSharedPreferences(PREF,0).edit().putString("host",h).putString("port",port.getText().toString().trim()).putStringSet("apps",selected).putBoolean("auto",auto.isChecked()).putBoolean("enabled",true).commit();Intent ask=VpnService.prepare(this);if(ask!=null)startActivityForResult(ask,20);else startForegroundService(new Intent(this,ProxyService.class));}
    @Override protected void onActivityResult(int request,int code,Intent data){super.onActivityResult(request,code,data);if(request==20){if(code==RESULT_OK)startForegroundService(new Intent(this,ProxyService.class));else{getSharedPreferences(PREF,0).edit().putBoolean("enabled",false).apply();result.setText("未授权 VPN，代理未启动");}}}
    private void test(){String h=valid();if(h==null)return;int p=Integer.parseInt(port.getText().toString().trim());result.setText("正在测试 TCP → SOCKS5 → YouTube HTTPS…");io.submit(()->{String value=ProxyCheck.run(h,p);handler.post(()->{if(!destroyed)result.setText(value);});});}
    @Override protected void onResume(){super.onResume();handler.removeCallbacks(refresh);handler.post(refresh);}
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
    @Override protected void onDestroy(){destroyed=true;handler.removeCallbacks(refresh);io.shutdownNow();super.onDestroy();}
}
