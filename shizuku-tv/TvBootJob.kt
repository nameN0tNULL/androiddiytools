package moe.shizuku.manager.receiver

import android.Manifest.permission.WRITE_SECURE_SETTINGS
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.provider.Settings
import android.util.Log
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.adb.AdbClient
import moe.shizuku.manager.adb.AdbKey
import moe.shizuku.manager.adb.AdbMdns
import moe.shizuku.manager.adb.PreferenceAdbKeyStore
import moe.shizuku.manager.starter.Starter
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

/** Bounded, opt-in boot recovery using only upstream loopback wireless ADB. */
class TvBootJob : JobService() {
    companion object {
        private const val JOB = 13060
        private const val PREF = "tv_auto_start"
        private const val MAX_ATTEMPTS = 5
        fun enabled() = ShizukuSettings.getPreferences().getBoolean(PREF,false)
        fun setEnabled(context: Context, value: Boolean) {
            ShizukuSettings.getPreferences().edit().putBoolean(PREF,value).apply()
            if(!value) context.getSystemService(JobScheduler::class.java).cancel(JOB)
        }
        fun schedule(context: Context, attempt: Int = 0) {
            if(!enabled() || Build.VERSION.SDK_INT<33 || attempt>=MAX_ATTEMPTS || context.checkSelfPermission(WRITE_SECURE_SETTINGS)!=PackageManager.PERMISSION_GRANTED) return
            val extras=PersistableBundle().apply { putInt("attempt",attempt) }
            val delay=if(attempt==0) 2500L else 15000L * attempt
            context.getSystemService(JobScheduler::class.java).schedule(JobInfo.Builder(JOB,ComponentName(context,TvBootJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(delay).setExtras(extras).build())
        }
    }
    private val main=Handler(Looper.getMainLooper())
    private val worker=Executors.newSingleThreadExecutor()
    private var discovery: AdbMdns?=null
    private var current: JobParameters?=null
    private var generation=0
    override fun onStartJob(params: JobParameters): Boolean {
        if(!enabled() || Build.VERSION.SDK_INT<33 || checkSelfPermission(WRITE_SECURE_SETTINGS)!=PackageManager.PERMISSION_GRANTED || Shizuku.pingBinder()) return false
        current=params
        val token=++generation
        val latch=CountDownLatch(1); val port=AtomicInteger(-1)
        try {
            // The OS retains control over trusted networks and pairing authorization.
            Settings.Global.putInt(contentResolver,"adb_wifi_enabled",1)
            discovery=AdbMdns(this,AdbMdns.TLS_CONNECT) { p -> if(p in 1..65535){port.set(p);latch.countDown()} }
            discovery?.start()
        } catch (e: Exception) { main.post { complete(params,token,false) }; return true }
        worker.execute {
            var ok=false
            try {
                if(latch.await(10,TimeUnit.SECONDS) && enabled() && !Shizuku.pingBinder()) {
                    val key=AdbKey(PreferenceAdbKeyStore(ShizukuSettings.getPreferences()),"shizuku")
                    AdbClient("127.0.0.1",port.get(),key).use { client -> client.connect();client.shellCommand(Starter.internalCommand,null) }
                    for(i in 0..12){if(Shizuku.pingBinder()){ok=true;break};Thread.sleep(250)}
                } else ok=Shizuku.pingBinder()
            } catch(e: Exception){Log.w("TvBootJob","Wireless ADB startup unavailable: "+e.javaClass.simpleName)}
            main.post { complete(params,token,ok) }
        }
        return true
    }
    private fun complete(params: JobParameters, token: Int, ok: Boolean) {
        if(token!=generation || current!==params) return
        try{discovery?.stop()}catch(_:Exception){};discovery=null;current=null
        jobFinished(params,false)
        if(!ok && enabled()) schedule(this,params.extras.getInt("attempt",0)+1)
    }
    override fun onStopJob(params: JobParameters): Boolean {
        ++generation; current=null
        try{discovery?.stop()}catch(_:Exception){};discovery=null
        return false
    }
    override fun onDestroy(){++generation;try{discovery?.stop()}catch(_:Exception){};worker.shutdownNow();super.onDestroy()}
}
