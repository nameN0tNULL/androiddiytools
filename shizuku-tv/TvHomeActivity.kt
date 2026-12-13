package moe.shizuku.manager.home

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.app.AppActivity
import moe.shizuku.manager.adb.AdbPairingTutorialActivity
import moe.shizuku.manager.adb.TvPairingAssistant
import moe.shizuku.manager.management.ApplicationManagementActivity
import moe.shizuku.manager.receiver.TvBootJob
import rikka.shizuku.Shizuku

/** TV-only manager UI. All ADB and authorization operations use upstream Shizuku. */
open class TvHomeActivity : AppActivity() {
    private lateinit var state: TextView
    private lateinit var auto: Button
    private lateinit var start: Button
    private val received = Shizuku.OnBinderReceivedListener { runOnUiThread { refresh() } }
    private val dead = Shizuku.OnBinderDeadListener { runOnUiThread { refresh() } }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun shape(color: Int, stroke: Boolean = false) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(14).toFloat()
        if (stroke) setStroke(dp(2), Color.WHITE)
    }
    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 18f; isFocusable = true
        minHeight = dp(54); gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setPadding(dp(20), dp(8), dp(20), dp(8))
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), shape(0xffe8edf5.toInt(), true))
            addState(intArrayOf(), shape(0xff273447.toInt()))
        }
        setTextColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()), intArrayOf(0xff141b25.toInt(), Color.WHITE)))
        setOnClickListener { action() }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = 5894
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(40), dp(24), dp(40), dp(20))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xff344861.toInt(), 0xff101722.toInt()))
            descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
        }
        scroll.addView(root); setContentView(scroll)
        root.addView(TextView(this).apply { text = "Shizuku · TV"; textSize = 29f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD })
        state = TextView(this).apply { textSize = 17f; setTextColor(0xffc8d5e5.toInt()); setPadding(0, dp(9), 0, dp(14)) }
        root.addView(state)
        fun add(b: Button) { root.addView(b, LinearLayout.LayoutParams(-1, dp(55)).apply { bottomMargin = dp(7) }) }
        start = button("无线调试启动") { if (android.os.Build.VERSION.SDK_INT >= 30) AdbDialogFragment().show(supportFragmentManager) else Toast.makeText(this,"需要 Android 11 或以上",Toast.LENGTH_LONG).show() }; add(start)
        add(button("无线调试配对 · 电视单屏助手") {
            AlertDialog.Builder(this).setTitle("使用电视配对助手？")
                .setMessage("请在系统无障碍设置中启用 Shizuku TV 配对助手，再用遥控器打开无线调试的配对码窗口。助手仅在本次配对时读取该系统窗口，完成或两分钟超时后关闭，不保存配对码。")
                .setNegativeButton("取消",null)
                .setPositiveButton("继续"){_,_->TvPairingAssistant.request(this)}.show()
        })
        add(button("系统开发者选项") { try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) } catch (_: Exception) { Toast.makeText(this,"请从系统设置打开开发者选项",Toast.LENGTH_LONG).show() } })
        add(button("应用授权管理") { if (Shizuku.pingBinder()) startActivity(Intent(this, ApplicationManagementActivity::class.java)) else Toast.makeText(this,"请先启动 Shizuku",Toast.LENGTH_SHORT).show() })
        auto = button("开机自动启动") { toggleAuto() }; add(auto)
        add(button("手动配对 / 官方配对帮助") { if (android.os.Build.VERSION.SDK_INT >= 30) AlertDialog.Builder(this).setItems(arrayOf("手动输入端口和配对码","官方通知配对")){_,which->if(which==0) AdbPairDialogFragment().show(supportFragmentManager) else startActivity(Intent(this, AdbPairingTutorialActivity::class.java))}.show() })
        add(button("停止 Shizuku") { AlertDialog.Builder(this).setTitle("停止 Shizuku？").setMessage("依赖 Shizuku 的应用休眠将暂停。").setNegativeButton("取消",null).setPositiveButton("停止"){_,_-> try{if(Shizuku.pingBinder()) Shizuku.exit()}catch(_:Exception){}; refresh()}.show() })
        Shizuku.addBinderReceivedListenerSticky(received)
        Shizuku.addBinderDeadListener(dead)
        start.requestFocus(); refresh()
    }
    private fun refresh() {
        if (!::state.isInitialized || isFinishing || isDestroyed) return
        val uid = try { if(Shizuku.pingBinder()) Shizuku.getUid() else -1 } catch (_: Exception) {-1}
        if(uid==2000) ShizukuSettings.setLastLaunchMode(ShizukuSettings.LaunchMethod.ADB)
        state.text = when(uid){2000->"服务运行中 · ADB Shell";0->"服务运行中 · Root";else->"服务未运行 · 请通过无线调试启动"}
        auto.text = "开机自动启动："+(if(TvBootJob.enabled()) "开启" else "关闭")
    }
    private fun toggleAuto() {
        if (TvBootJob.enabled()) { TvBootJob.setEnabled(this,false); refresh(); return }
        if (android.os.Build.VERSION.SDK_INT<33 || checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS)!=PackageManager.PERMISSION_GRANTED) {
            AlertDialog.Builder(this).setTitle("需要一次性授权").setMessage("Android 13+，需要通过已授权 ADB 为 Shizuku 授予 WRITE_SECURE_SETTINGS，并完成无线调试配对。").setPositiveButton("返回",null).show(); return
        }
        AlertDialog.Builder(this).setTitle("启用开机自动启动？").setMessage("仅在已信任 Wi-Fi 和有效无线调试配对下启动。开机时会尝试恢复无线调试；不设置固定端口，不延长 ADB 授权有效期。").setNegativeButton("取消",null).setPositiveButton("启用"){_,_->TvBootJob.setEnabled(this,true);refresh()}.show()
    }
    private fun onPairingComplete() {
        if(supportFragmentManager.isStateSaved || !TvPairingAssistant.consumeCompleted()) return
        if(android.os.Build.VERSION.SDK_INT>=30 && !Shizuku.pingBinder()) AdbDialogFragment().show(supportFragmentManager)
        refresh()
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); window.decorView.post{onPairingComplete()} }
    override fun onResume() { super.onResume(); refresh(); window.decorView.post{onPairingComplete()} }
    override fun onDestroy() { Shizuku.removeBinderReceivedListener(received);Shizuku.removeBinderDeadListener(dead);super.onDestroy() }
}
