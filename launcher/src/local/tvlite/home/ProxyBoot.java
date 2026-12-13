package local.tvlite.home;
import android.content.*;
import android.net.VpnService;
public final class ProxyBoot extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        if(!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()))return;
        android.content.SharedPreferences pref=context.getSharedPreferences(ProxyActivity.PREF,0);
        if(pref.getBoolean("auto",false)&&pref.getBoolean("enabled",false)&&VpnService.prepare(context)==null)context.startForegroundService(new Intent(context,ProxyService.class));
    }
}
