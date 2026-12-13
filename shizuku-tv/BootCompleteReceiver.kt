package moe.shizuku.manager.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import moe.shizuku.manager.utils.UserHandleCompat

class BootCompleteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Wait for normal boot completion, when the paired AndroidKeyStore key is usable.
        if(intent.action==Intent.ACTION_BOOT_COMPLETED && UserHandleCompat.myUserId()==0)
            TvBootJob.schedule(context)
    }
}
