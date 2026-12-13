package local.tvlite.home;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import rikka.shizuku.Shizuku;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

public final class HibernateService extends Service {
    static final String PREF="hibernate";
    static volatile String status="未启用";
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile IBinder binder;
    private volatile boolean stopped=false;
    private Shizuku.UserServiceArgs args;
    private long lastWall;
    private volatile boolean immediate=false;
    static boolean ready(Context c){
        try{return Shizuku.pingBinder()&&Shizuku.getUid()==2000&&Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED&&usageAllowed(c);}catch(Exception e){return false;}
    }
    static boolean usageAllowed(Context c){
        AppOpsManager a=c.getSystemService(AppOpsManager.class);return a!=null&&a.checkOpNoThrow("android:get_usage_stats",android.os.Process.myUid(),c.getPackageName())==AppOpsManager.MODE_ALLOWED;
    }
    static void maybeStart(Context c){
        if(c.getSharedPreferences(PREF,0).getBoolean("enabled",false)&&ready(c))try{c.startForegroundService(new Intent(c,HibernateService.class));}catch(Exception ignored){}
    }
    static String ruleJson(Context c){return c.getSharedPreferences(PREF,0).getString("rules","{}");}
    private final ServiceConnection connection=new ServiceConnection(){
        @Override public void onServiceConnected(ComponentName n,IBinder b){binder=b;status="监控中";worker.execute(()->cycle());}
        @Override public void onServiceDisconnected(ComponentName n){binder=null;status="授权服务已断开，休眠暂停";stopSelf();}
    };
    @Override public void onCreate(){
        super.onCreate();
        NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel("hibernate","应用休眠",NotificationManager.IMPORTANCE_LOW));
        Notification notice=new Notification.Builder(this,"hibernate").setContentTitle("TV Lite 应用休眠").setContentText("仅管理已选择的非前台应用").setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setOngoing(true).build();
        startForeground(8702,notice);
        lastWall=System.currentTimeMillis();
        if(!ready(this)){status="等待 Shizuku / 使用情况访问授权";stopSelf();return;}
        args=new Shizuku.UserServiceArgs(new ComponentName(getPackageName(),HibernateShell.class.getName())).processNameSuffix("hibernate_shell").daemon(false).version(1);
        try{Shizuku.bindUserService(args,connection);}catch(Exception e){status="无法绑定授权服务";stopSelf();return;}
        worker.scheduleWithFixedDelay(()->cycle(),20,20,TimeUnit.SECONDS);
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&i.getBooleanExtra("manual",false)){immediate=true;try{worker.execute(()->cycle());}catch(Exception ignored){}}
        return START_NOT_STICKY;
    }
    private void cycle(){
        if(stopped)return;
        if(!getSharedPreferences(PREF,0).getBoolean("enabled",false)||!ready(this)){status="休眠已暂停：授权或开关关闭";main.post(()->stopSelf());return;}
        IBinder b=binder;if(b==null){status="等待授权服务连接";return;}
        try{
            long now=System.currentTimeMillis();
            UsageStatsManager manager=getSystemService(UsageStatsManager.class);
            long begin=lastWall>now?now-20000:Math.max(0,lastWall-1000);
            UsageEvents events=manager.queryEvents(begin,now);if(events==null)throw new IllegalStateException("usage events");
            JSONArray touched=new JSONArray();HashSet<String> unique=new HashSet<>();UsageEvents.Event e=new UsageEvents.Event();
            while(events.hasNextEvent()){events.getNextEvent(e);if(e.getEventType()==UsageEvents.Event.ACTIVITY_RESUMED||e.getEventType()==UsageEvents.Event.ACTIVITY_PAUSED||e.getEventType()==UsageEvents.Event.ACTIVITY_STOPPED){if(unique.add(e.getPackageName()))touched.put(e.getPackageName());}}
            lastWall=now;
            JSONObject c=new JSONObject();c.put("rules",new JSONObject(ruleJson(this)));c.put("touched",touched);c.put("wake",getSharedPreferences(PREF,0).getBoolean("wake",true));
            Parcel in=Parcel.obtain(),out=Parcel.obtain();boolean manual=immediate;immediate=false;
            try{in.writeInterfaceToken(HibernateShell.DESCRIPTOR);in.writeString(c.toString());in.writeBoolean(manual);if(!b.transact(HibernateShell.TICK,in,out,0))throw new IllegalStateException("binder");out.readException();String result=out.readString();status=result;if(result!=null&&(result.contains("已休眠")||result.contains("再次停止")))append(result);}
            finally{in.recycle();out.recycle();}
        }catch(Exception e){status="休眠暂停：状态检测失败";lastWall=System.currentTimeMillis();}
    }
    private void append(String s){SharedPreferences p=getSharedPreferences(PREF,0);String log=new java.text.SimpleDateFormat("HH:mm:ss",Locale.getDefault()).format(new Date())+" "+s+"\n"+p.getString("log","");p.edit().putString("log",log.substring(0,Math.min(log.length(),5000))).apply();}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onDestroy(){stopped=true;worker.shutdownNow();if(args!=null)try{Shizuku.unbindUserService(args,connection,true);}catch(Exception ignored){}binder=null;stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}
