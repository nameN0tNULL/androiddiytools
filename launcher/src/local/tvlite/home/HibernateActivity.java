package local.tvlite.home;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import rikka.shizuku.Shizuku;
import java.util.*;
import org.json.*;

public final class HibernateActivity extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final int[] seconds={30,60,120,300,600,1800};
    private final String[] times={"30 秒","1 分钟","2 分钟","5 分钟","10 分钟","30 分钟"};
    private final Map<String,CheckBox> boxes=new LinkedHashMap<>();
    private final Map<String,Spinner> delays=new HashMap<>();
    private CheckBox enabled,wake;private TextView state;
    private final Shizuku.OnRequestPermissionResultListener permission=(r,g)->{if(r==31)refresh();};
    private final Runnable ticker=new Runnable(){public void run(){refresh();ui.postDelayed(this,1500);}};
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(Color.WHITE);return t;}
    private void row(LinearLayout l,View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(8);l.addView(v,p);}
    private Button button(String s,Runnable r){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->r.run());return b;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);getWindow().getDecorView().setSystemUiVisibility(5894);
        Shizuku.addRequestPermissionResultListener(permission);
        SharedPreferences p=getSharedPreferences(HibernateService.PREF,0);
        ScrollView scroll=new ScrollView(this);LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(42),dp(20),dp(42),dp(20));l.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff425a78,0xff101824}));scroll.addView(l);setContentView(scroll);
        row(l,text("设置 / 应用休眠",28));state=text("",16);row(l,state);
        enabled=new CheckBox(this);enabled.setText("启用应用休眠（仅管理勾选的应用）");enabled.setChecked(p.getBoolean("enabled",false));row(l,enabled);
        LinearLayout permissions=new LinearLayout(this);permissions.addView(button("Shizuku 授权",()->authorize()),new LinearLayout.LayoutParams(0,-2,1));permissions.addView(button("使用情况访问权限",()->{try{startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));}catch(Exception e){Toast.makeText(this,"此电视需通过 ADB 授权使用情况访问",Toast.LENGTH_LONG).show();}}),new LinearLayout.LayoutParams(0,-2,1));row(l,permissions);
        JSONObject rules;try{rules=new JSONObject(HibernateService.ruleJson(this));}catch(Exception e){rules=new JSONObject();}
        LinkedHashMap<String,String> installed=new LinkedHashMap<>();PackageManager pm=getPackageManager();
        for(String cat:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER})for(ResolveInfo info:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat),0)){ApplicationInfo a=info.activityInfo.applicationInfo;String pkg=a.packageName;if((a.flags&ApplicationInfo.FLAG_SYSTEM)==0&&a.enabled&&!HibernateShell.excluded(pkg))installed.put(pkg,info.loadLabel(pm).toString());}
        for(Map.Entry<String,String> e:installed.entrySet()){
            String pkg=e.getKey();LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);
            CheckBox check=new CheckBox(this);check.setText(pkg.equals("org.smarttube.stable")?"YouTube":pkg.equals("com.xiaodianshi.tv.yst")?"哔哩哔哩":pkg.equals("local.tvlite.player")?"Player":e.getValue());check.setChecked(rules.has(pkg));boxes.put(pkg,check);line.addView(check,new LinearLayout.LayoutParams(0,-2,2));
            Spinner delay=new Spinner(this);ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,times);adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);delay.setAdapter(adapter);int n=rules.optInt(pkg,pkg.equals("com.xiaodianshi.tv.yst")?120:300);int i=0;while(i<seconds.length-1&&seconds[i]!=n)i++;delay.setSelection(i);delays.put(pkg,delay);line.addView(delay,new LinearLayout.LayoutParams(0,-2,1));row(l,line);
        }
        wake=new CheckBox(this);wake.setText("防后台复活（限频再次停止）");wake.setChecked(p.getBoolean("wake",true));row(l,wake);
        row(l,text("仅处理非系统、非前台、无活动播放的应用；保护桌面、VPN、输入法及共享 UID。强制停止可能中断下载和投屏。",14));
        LinearLayout actions=new LinearLayout(this);actions.addView(button("保存",()->save(false)),new LinearLayout.LayoutParams(0,-2,1));actions.addView(button("立即休眠",()->new AlertDialog.Builder(this).setTitle("立即休眠勾选的后台应用？").setMessage("可能中断后台下载或投屏，当前前台和活动播放仍受保护。").setPositiveButton("确认",(d,w)->save(true)).setNegativeButton("取消",null).show()),new LinearLayout.LayoutParams(0,-2,1));row(l,actions);
        row(l,button("休眠日志",()->new AlertDialog.Builder(this).setTitle("休眠记录").setMessage(p.getString("log","暂无记录")).setPositiveButton("返回",null).show()));row(l,button("返回",()->finish()));
        refresh();
    }
    private void authorize(){try{if(!Shizuku.pingBinder()){Toast.makeText(this,"请先安装并启动 Shizuku 服务",Toast.LENGTH_LONG).show();return;}if(Shizuku.getUid()!=2000){Toast.makeText(this,"仅支持 ADB Shell 模式",Toast.LENGTH_LONG).show();return;}if(Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED)Shizuku.requestPermission(31);else refresh();}catch(Exception e){Toast.makeText(this,"授权服务不可用",Toast.LENGTH_SHORT).show();}}
    private void save(boolean manual){JSONObject rules=new JSONObject();try{for(String pkg:boxes.keySet())if(boxes.get(pkg).isChecked())rules.put(pkg,seconds[delays.get(pkg).getSelectedItemPosition()]);}catch(Exception e){return;}
        boolean on=enabled.isChecked()&&rules.length()>0;
        getSharedPreferences(HibernateService.PREF,0).edit().putBoolean("enabled",on).putBoolean("wake",wake.isChecked()).putString("rules",rules.toString()).commit();
        if(!on){stopService(new Intent(this,HibernateService.class));HibernateService.status="未启用";}
        else if(HibernateService.ready(this)){Intent i=new Intent(this,HibernateService.class).putExtra("manual",manual);startForegroundService(i);}
        refresh();Toast.makeText(this,on&&!HibernateService.ready(this)?"已保存，等待授权":"已保存",Toast.LENGTH_SHORT).show();
    }
    private void refresh(){if(state!=null)state.setText("授权："+(HibernateService.ready(this)?"可用":"需要 Shizuku 与使用情况访问")+"  ·  "+HibernateService.status);}
    @Override protected void onResume(){super.onResume();ui.removeCallbacks(ticker);ui.post(ticker);}
    @Override protected void onPause(){ui.removeCallbacks(ticker);super.onPause();}
    @Override protected void onDestroy(){Shizuku.removeRequestPermissionResultListener(permission);super.onDestroy();}
}
