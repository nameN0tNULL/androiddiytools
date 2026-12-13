from pathlib import Path
import shutil, sys
root=Path(sys.argv[1])
overlay=Path(__file__).resolve().parent
src=root/'manager/src/main/java/moe/shizuku/manager'
def replace(path,old,new):
    p=root/path
    s=p.read_text()
    if s.count(old)!=1: raise SystemExit(f'Expected one matching anchor in {p}: {old[:70]}')
    p.write_text(s.replace(old,new,1))
for f,dest in [('TvHomeActivity.kt','home'),('TvBootJob.kt','receiver'),('BootCompleteReceiver.kt','receiver'),('TvPairingAssistant.kt','adb')]:
    shutil.copyfile(overlay/f,src/dest/f)
shutil.copyfile(overlay/'tv_pairing_accessibility.xml',root/'manager/src/main/res/xml/tv_pairing_accessibility.xml')
shutil.copyfile(overlay/'tv_pairing_strings.xml',root/'manager/src/main/res/values/tv_pairing_strings.xml')
replace('manager/src/main/java/moe/shizuku/manager/MainActivity.java','import moe.shizuku.manager.home.HomeActivity;','import moe.shizuku.manager.home.TvHomeActivity;')
replace('manager/src/main/java/moe/shizuku/manager/MainActivity.java','extends HomeActivity','extends TvHomeActivity')
replace('manager/src/main/AndroidManifest.xml','        <service\n            android:name=".adb.AdbPairingService"','        <service android:name=".receiver.TvBootJob" android:permission="android.permission.BIND_JOB_SERVICE" android:exported="false"/>\n\n        <service\n            android:name=".adb.AdbPairingService"')
replace('manager/src/main/AndroidManifest.xml','    <uses-permission android:name="android.permission.INTERNET" />','    <uses-permission android:name="android.permission.INTERNET" />\n    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />')
replace('manager/src/main/AndroidManifest.xml','android:name=".MainActivity"\n','android:name=".MainActivity"\n            android:screenOrientation="landscape"\n')
replace('manager/build.gradle','applicationId "moe.shizuku.privileged.api"','applicationId "moe.shizuku.privileged.api"\n        ndk { abiFilters "armeabi-v7a" }')
replace('build.gradle','versionName = "${baseVersionName}.r${gitCommitCount}.${gitCommitId}"','versionName = "13.6.0-tv.2"')
replace('build.gradle','versionCode = gitCommitCount','versionCode = gitCommitCount + 1')
replace('manager/src/main/AndroidManifest.xml','        <service android:name=".receiver.TvBootJob"','        <service android:name=".adb.TvPairingAssistant" android:label="@string/tv_pairing_accessibility_label" android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE" android:exported="true">\n            <intent-filter><action android:name="android.accessibilityservice.AccessibilityService"/></intent-filter>\n            <meta-data android:name="android.accessibilityservice" android:resource="@xml/tv_pairing_accessibility"/>\n        </service>\n        <service android:name=".receiver.TvBootJob"')
# Keep the normal system trust and expiration policies; never enable legacy USB/TCP debugging as a side effect.
p='manager/src/main/java/moe/shizuku/manager/home/AdbDialogFragment.kt'
replace(p,'            Settings.Global.putInt(cr, Settings.Global.ADB_ENABLED, 1)\n','')
replace(p,'            Settings.Global.putLong(cr, "adb_allowed_connection_time", 0L)\n','')
# Both pairing fields must be reachable even without mDNS, using the actual port shown by system settings.
p='manager/src/main/java/moe/shizuku/manager/home/AdbPairDialogFragment.kt'
replace(p,'\n        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isVisible = false','\n        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isVisible = true\n        binding.port.isVisible = true\n        binding.pairingCode.isVisible = true\n        binding.port.editText?.requestFocus()')
replace(p,'            val password = binding.pairingCode.editText!!.text.toString()\n\n            viewModel.run(port, password)','            val password = binding.pairingCode.editText!!.text.toString()\n            if (!password.matches(Regex("[0-9]{6}"))) { binding.pairingCode.error = "请输入六位配对码"; return@setOnClickListener }\n            viewModel.run(port, password)')
old='''            if (it == -1) {
                dialog.setTitle(R.string.dialog_adb_pairing_discovery)
                binding.text1.isVisible = true
                binding.pairingCode.isVisible = false
                binding.port.editText!!.setText(it.toString())
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isVisible = false
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isVisible = true
            } else {
                dialog.setTitle(R.string.dialog_adb_pairing_title)
                binding.text1.isVisible = false
                binding.pairingCode.isVisible = true
                binding.port.editText!!.setText(it.toString())
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isVisible = true
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isVisible = false
            }'''
new='''            dialog.setTitle(R.string.dialog_adb_pairing_title)
            binding.port.isVisible = true
            binding.pairingCode.isVisible = true
            if (it in 1..65535) binding.port.editText!!.setText(it.toString())
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isVisible = true
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isVisible = true'''
replace(p,old,new)
# Avoid wiping the manager task when entering settings, keep the pairing form available on Back.
replace(p,'Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK','Intent.FLAG_ACTIVITY_NEW_TASK')
# Preserve upstream confirmation UI and add explicit safe D-pad focus.
p='manager/src/main/res/layout/confirmation_dialog.xml'
replace(p,'android:id="@android:id/button1"','android:id="@android:id/button1"\n        android:focusable="true"\n        android:clickable="true"')
replace(p,'android:id="@android:id/button3"','android:id="@android:id/button3"\n        android:focusable="true"\n        android:clickable="true"')
p='manager/src/main/java/moe/shizuku/manager/authorization/RequestPermissionActivity.kt'
replace(p,'\n        dialog.show()','\n        dialog.show()\n        binding.button3.requestFocus()')
# Restore safe timeout bounds on loopback sockets. No changes to ADB authentication.
for f in ['AdbClient.kt','AdbPairingClient.kt']:
    p='manager/src/main/java/moe/shizuku/manager/adb/'+f
    replace(p,'socket = Socket(host, port)','socket = Socket().apply { connect(java.net.InetSocketAddress(host, port), 5000); soTimeout = 10000 }')
# Make app authorization rows focusable.
p='manager/src/main/java/moe/shizuku/manager/management/AppViewHolder.kt'
replace(p,'        itemView.setOnClickListener(this)','        itemView.isFocusable = true\n        itemView.setOnClickListener(this)')
# Do not log private key objects.
p='manager/src/main/java/moe/shizuku/manager/adb/AdbKey.kt'
replace(p,'        Log.d(TAG, privateKey.toString())','')
