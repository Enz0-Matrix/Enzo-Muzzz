package ru.enzo.muzzz

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import rikka.shizuku.Shizuku
import ru.enzo.muzzz.player.Backdrop
import ru.enzo.muzzz.player.Plate
import ru.enzo.muzzz.player.currentSkin
import ru.enzo.muzzz.player.modeSwitch

/** Test bench for stage 1; the AIMP-like UI comes with the player. */
class MainActivity : Activity() {
    private var shell: IShell? = null
    private lateinit var status: TextView
    private lateinit var spinner: Spinner
    private var devices = listOf<AudioDeviceInfo>()
    private val selected = mutableSetOf<String>()
    private val prefs by lazy { getSharedPreferences("muzzz", MODE_PRIVATE) }

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(packageName, ShellService::class.java.name))
            .daemon(false).processNameSuffix("shell").version(1)
    }
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            shell = IShell.Stub.asInterface(binder)
            say("Shizuku подключён")
        }
        override fun onServiceDisconnected(name: ComponentName) { shell = null }
    }
    private val binderReceived = Shizuku.OnBinderReceivedListener { connectShizuku() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selected += prefs.getStringSet("apps", emptySet())!!
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 32) }
        root.fitsSystemWindows = true
        val skin = currentSkin(this)
        root.background = Backdrop(skin)
        window.decorView.setBackgroundColor(skin.background)
        root.addView(modeSwitch(this, skin, routing = true) { finish() })
        status = TextView(this).apply { setTextColor(skin.accent) }
        spinner = Spinner(this)
        root.addView(status)
        root.addView(TextView(this).apply { text = "Наушник:"; setTextColor(skin.text) })
        root.addView(spinner)
        fun button(title: String, action: () -> Unit) =
            root.addView(Button(this).apply {
                text = title
                setTextColor(skin.text)
                background = Plate(skin, resources.displayMetrics.density)
                setOnClickListener { action() }
            })
        button("А: направить в наушник") { routeDirect() }
        button("Б: перехват в наушник") { startProjection() }
        button("Не приглушать остальное (вкл. для выбранных)") { focus("ignore") }
        button("ВЕРНУТЬ ВСЁ КАК БЫЛО") { reset() }
        button("Доступ к уведомлениям (для Навигатора)") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        button("Отправить лог") {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, Log.read(this).takeLast(60_000)), "Лог"))
        }
        root.addView(TextView(this).apply { text = "Что отправлять в наушник:"; setTextColor(skin.text) })
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        packageManager.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .distinctBy { it.first }.filter { it.first != packageName }.sortedBy { it.second.lowercase() }
            .forEach { (pkg, label) ->
                root.addView(CheckBox(this).apply {
                    text = label
                    setTextColor(skin.text)
                    buttonTintList = android.content.res.ColorStateList.valueOf(skin.accent)
                    isChecked = pkg in selected
                    setOnCheckedChangeListener { _, on ->
                        if (on) selected += pkg else selected -= pkg
                        prefs.edit().putStringSet("apps", selected.toSet()).apply()
                    }
                })
            }
        setContentView(ScrollView(this).apply { addView(root) })
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS), 1)
        Shizuku.addRequestPermissionResultListener { _, _ -> connectShizuku() }
        Shizuku.addBinderReceivedListenerSticky(binderReceived)
    }

    override fun onResume() {
        super.onResume()
        devices = getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type != AudioDeviceInfo.TYPE_TELEPHONY }
        val skin = currentSkin(this)
        spinner.setPopupBackgroundDrawable(android.graphics.drawable.ColorDrawable(skin.panel))
        spinner.adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item,
            devices.map { "${it.productName} (тип ${it.type})" }) {
            override fun getView(position: Int, view: View?, parent: android.view.ViewGroup) =
                super.getView(position, view, parent).also { (it as TextView).setTextColor(skin.text) }
            override fun getDropDownView(position: Int, view: View?, parent: android.view.ViewGroup) =
                super.getDropDownView(position, view, parent).also { (it as TextView).setTextColor(skin.text) }
        }
        val bt = devices.indexOfFirst { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
        if (bt >= 0) spinner.setSelection(bt)
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceived)
        super.onDestroy()
    }

    private fun connectShizuku() {
        if (!Shizuku.pingBinder()) return say("Запусти Shizuku")
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return Shizuku.requestPermission(1)
        Shizuku.bindUserService(args, connection)
    }

    private fun say(line: String) {
        status.text = line
        Log.add(this, line)
    }

    private fun uids() = selected.mapNotNull {
        runCatching { packageManager.getApplicationInfo(it, 0).uid }.getOrNull()
    }.toIntArray()

    private fun ready(): IShell? {
        val s = shell
        if (s == null) { connectShizuku(); say("Нет связи с Shizuku"); return null }
        if (selected.isEmpty()) { say("Отметь хотя бы одно приложение"); return null }
        if (devices.getOrNull(spinner.selectedItemPosition) == null) { say("Нет устройства вывода"); return null }
        return s
    }

    private fun routeDirect() {
        val s = ready() ?: return
        stopService(Intent(this, CaptureService::class.java))
        selected.forEach { s.sh("appops set $it PLAY_AUDIO allow") }
        val device = devices[spinner.selectedItemPosition]
        val result = s.route(uids(), device.id)
        say("Способ А -> ${device.productName}: $result; $selected")
    }

    private fun startProjection() {
        ready() ?: return
        startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(), 2)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != 2 || resultCode != RESULT_OK || data == null) return
        val s = ready() ?: return
        s.unroute()
        startForegroundService(Intent(this, CaptureService::class.java).putExtra("code", resultCode)
            .putExtra("data", data).putExtra("uids", uids())
            .putExtra("device", devices[spinner.selectedItemPosition].id))
        selected.forEach { s.sh("appops set $it PLAY_AUDIO deny") }
        prefs.edit().putStringSet("muted", selected.toSet()).apply()
        say("Способ Б включён; $selected")
    }

    private fun focus(mode: String) {
        val s = ready() ?: return
        selected.forEach { s.sh("appops set $it TAKE_AUDIO_FOCUS $mode") }
        prefs.edit().putStringSet("focus", selected.toSet()).apply()
        say("Аудиофокус = $mode (перезапусти плеер в этих приложениях)")
    }

    private fun reset() {
        val s = shell ?: return say("Нет связи с Shizuku: запусти его и нажми ещё раз")
        stopService(Intent(this, CaptureService::class.java))
        s.unroute()
        val touched = selected + prefs.getStringSet("muted", emptySet())!! + prefs.getStringSet("focus", emptySet())!!
        touched.forEach {
            s.sh("appops set $it PLAY_AUDIO allow")
            s.sh("appops set $it TAKE_AUDIO_FOCUS allow")
        }
        say("Всё возвращено")
    }
}
