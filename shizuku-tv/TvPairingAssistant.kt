package moe.shizuku.manager.adb

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import moe.shizuku.manager.MainActivity
import moe.shizuku.manager.ShizukuSettings
import java.util.concurrent.Executors

/**
 * Single-use Android TV pairing aid. The user explicitly enables it and opens
 * the system pairing screen. No UI actions, data export, or persistent access.
 */
class TvPairingAssistant : AccessibilityService() {
    companion object {
        private var completed = false
        fun consumeCompleted(): Boolean = completed.also { completed = false }
        private const val SETTINGS_PACKAGE = "com.android.tv.settings"
        private const val SESSION_MS = 120000L
        @Volatile private var deadline = 0L
        private var active: TvPairingAssistant? = null

        fun request(context: Context) {
            if (Build.VERSION.SDK_INT < 30 ||
                (context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) != Configuration.UI_MODE_TYPE_TELEVISION) {
                Toast.makeText(context, "仅支持 Android 11+ 电视", Toast.LENGTH_LONG).show()
                return
            }
            deadline = SystemClock.elapsedRealtime() + SESSION_MS
            completed = false
            val service = active
            if (service != null) {
                service.begin()
                return
            }
            // Android's own accessibility consent screen, never grant the service silently.
            try {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (_: Exception) {
                deadline = 0L
                Toast.makeText(context, "请从系统设置打开无障碍功能", Toast.LENGTH_LONG).show()
            }
        }

        private fun armed() = deadline > SystemClock.elapsedRealtime()
    }

    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var discovery: AdbMdns? = null
    private var discoveredPort = -1
    private var busy = false
    @Volatile private var finished = false
    private val timeout = Runnable { finishSession(false, "配对助手已超时，请重新发起") }
    private val scan = object : Runnable {
        override fun run() {
            if (finished) return
            if (!armed()) { finishSession(false, "配对助手已超时"); return }
            inspect()
            if (!finished && !busy) ui.postDelayed(this, 350)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        active = this
        if (!armed()) { disableSelf(); return }
        begin()
    }

    private fun begin() {
        if (busy || finished || !armed()) return
        try {
            discovery?.stop()
            discoveredPort = -1
            discovery = AdbMdns(this, AdbMdns.TLS_PAIRING) { p ->
                ui.post { discoveredPort = p; inspect() }
            }.also { it.start() }
            ui.removeCallbacks(timeout)
            ui.postDelayed(timeout, (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(1L))
            Toast.makeText(this, "请打开无线调试 → 使用配对码配对设备", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ui.removeCallbacks(scan)
            ui.post(scan)
        } catch (_: Exception) {
            finishSession(false, "无法打开开发者选项")
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.packageName?.toString() == SETTINGS_PACKAGE && armed() && !busy && !finished) inspect()
    }

    private fun inspect() {
        if (!armed() || busy || finished || discoveredPort !in 1..65535) return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != SETTINGS_PACKAGE) return
        // Only one active system window. Require the actual pairing label, exactly
        // one six-digit value, and the matching local mDNS pairing port.
        val nodes = ArrayDeque<AccessibilityNodeInfo>()
        nodes.add(root)
        var pairingLabel = false
        val codes = mutableSetOf<String>()
        val ports = mutableSetOf<Int>()
        var visited = 0
        val addressPattern = Regex("""(?:[0-9]{1,3}\.){3}[0-9]{1,3}:([0-9]{1,5})""")
        while (nodes.isNotEmpty() && visited++ < 200) {
            val node = nodes.removeFirst()
            if (!node.isVisibleToUser || node.packageName?.toString() != SETTINGS_PACKAGE) continue
            val value = node.text?.toString()?.trim().orEmpty()
            if (value.contains("配对码") || value.contains("配對碼") ||
                value.contains("pairing code", ignoreCase = true)) pairingLabel = true
            if (value.matches(Regex("[0-9]{6}"))) codes.add(value)
            addressPattern.matchEntire(value)?.groupValues?.get(1)?.toIntOrNull()?.let { ports.add(it) }
            for (i in 0 until node.childCount) node.getChild(i)?.let { nodes.add(it) }
        }
        if (nodes.isNotEmpty() || !pairingLabel || codes.size != 1 || !ports.contains(discoveredPort)) return
        val code = codes.single()
        val port = discoveredPort
        busy = true
        ui.removeCallbacks(scan)
        try { discovery?.stop() } catch (_: Exception) {}
        discovery = null
        worker.execute {
            val paired = try {
                if (!armed() || finished) false
                else {
                    val key = AdbKey(PreferenceAdbKeyStore(ShizukuSettings.getPreferences()), "shizuku")
                    AdbPairingClient("127.0.0.1", port, code, key).use { it.start() }
                }
            } catch (_: Exception) { false }
            ui.post {
                if (!finished) finishSession(paired, if (paired) "无线调试配对成功" else "配对失败，请重新发起")
            }
        }
    }

    private fun finishSession(paired: Boolean, message: String) {
        if (finished) return
        finished = true
        deadline = 0L
        ui.removeCallbacksAndMessages(null)
        try { discovery?.stop() } catch (_: Exception) {}
        discovery = null
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        if (paired) {
            completed = true
            try {
                startActivity(Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            } catch (_: Exception) {}
        }
        disableSelf()
    }

    override fun onInterrupt() { finishSession(false, "配对助手已结束") }
    override fun onDestroy() {
        finished = true
        deadline = 0L
        if (active === this) active = null
        ui.removeCallbacksAndMessages(null)
        try { discovery?.stop() } catch (_: Exception) {}
        worker.shutdownNow()
        super.onDestroy()
    }
}
