package local.tvlite.home;
import android.app.*;
import android.content.*;
import android.net.VpnService;
import android.os.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import hev.htproxy.TProxyService;

public final class ProxyService extends VpnService {
    static volatile String state="代理未连接";
    private ParcelFileDescriptor tun;
    private boolean nativeStarted=false;
    private static final int ID=8701;
    @Override public void onCreate(){super.onCreate();NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel("proxy","网络代理",NotificationManager.IMPORTANCE_LOW));}
    private Notification notice(String text){Intent i=new Intent(this,ProxyActivity.class);PendingIntent pi=PendingIntent.getActivity(this,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);return new Notification.Builder(this,"proxy").setSmallIcon(android.R.drawable.ic_menu_info_details).setContentTitle("TV Lite 网络代理").setContentText(text).setContentIntent(pi).setOngoing(true).build();}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        startForeground(ID,notice("正在连接"));
        stopTunnel();
        android.content.SharedPreferences pref=getSharedPreferences(ProxyActivity.PREF,0);
        if(!pref.getBoolean("enabled",false)||VpnService.prepare(this)!=null){state="代理未授权或已关闭";stopSelf();return START_NOT_STICKY;}
        try{
            String host=pref.getString("host","");int port=Integer.parseInt(pref.getString("port","7890"));if(!ProxyCheck.privateIpv4(host)||port<1||port>65535)throw new IOException("地址无效");
            Set<String> selected=pref.getStringSet("apps",Collections.singleton("org.smarttube.stable"));Builder b=new Builder().setSession("TV Lite 网络代理").setMtu(1500).addAddress("198.18.0.1",30).addRoute("0.0.0.0",0).addAddress("fd00:198:18::1",64).addRoute("::",0).addDnsServer("198.18.0.2");
            int count=0;for(String pkg:selected){if(pkg.equals(getPackageName())||pkg.equals("local.tvlite.home"))continue;try{b.addAllowedApplication(pkg);count++;}catch(Exception ignored){}}
            if(count==0)throw new IOException("没有已安装的选中应用");
            String config="tunnel:\n  mtu: 1500\n  ipv4: 198.18.0.1\n  ipv6: 'fd00:198:18::1'\nsocks5:\n  address: "+host+"\n  port: "+port+"\n  udp: 'udp'\nmapdns:\n  address: 198.18.0.2\n  port: 53\n  network: 100.64.0.0\n  netmask: 255.192.0.0\n  cache-size: 4096\nmisc:\n  connect-timeout: 8000\n  log-level: warn\n  max-session-count: 256\n";
            File path=new File(getFilesDir(),"tunnel.yml");try(FileOutputStream o=new FileOutputStream(path)){o.write(config.getBytes(StandardCharsets.UTF_8));}
            tun=b.establish();if(tun==null)throw new IOException("VPN 建立失败");
            if(!TProxyService.TProxyStartService(path.getAbsolutePath(),tun.getFd()))throw new IOException("转发核心启动失败");
            nativeStarted=true;state="VPN 已建立 · "+count+" 个应用 · "+host+":"+port+"（请检查连通性）";getSystemService(NotificationManager.class).notify(ID,notice(state));
            return START_STICKY;
        }catch(Throwable e){stopTunnel();state="代理启动失败 · "+e.getClass().getSimpleName()+(e.getMessage()==null?"":"："+e.getMessage());stopSelf();return START_NOT_STICKY;}
    }
    private void stopTunnel(){if(nativeStarted){try{TProxyService.TProxyStopService();}catch(Throwable ignored){}nativeStarted=false;}if(tun!=null){try{tun.close();}catch(Exception ignored){}tun=null;}}
    @Override public void onRevoke(){getSharedPreferences(ProxyActivity.PREF,0).edit().putBoolean("enabled",false).apply();stopTunnel();state="VPN 授权已撤销";stopSelf();}
    @Override public void onDestroy(){stopTunnel();if(!state.startsWith("代理启动失败"))state="代理未连接";stopForeground(true);super.onDestroy();}
}
