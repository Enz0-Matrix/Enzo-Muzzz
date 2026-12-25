package ru.enzo.muzzz.player

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.RippleDrawable
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlin.concurrent.thread

class PlayerActivity : Activity() {
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private lateinit var skin: Skin
    private var radioTab = false
    private var tracks = listOf<Track>()
    private var request = 0

    private lateinit var title: TextView
    private lateinit var info: TextView
    private lateinit var seek: SeekBar
    private lateinit var time: TextView
    private lateinit var play: Button
    private lateinit var query: EditText
    private lateinit var list: ListView
    private lateinit var scope: Scope
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 500)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refresh()
            (list.adapter as? BaseAdapter)?.notifyDataSetChanged()
        }
        override fun onPlayerError(error: PlaybackException) = toast("Не играет: ${error.errorCodeName}")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        radioTab = playerPrefs().getBoolean("radioTab", false)
        build()
        requestPermissions(arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val f = MediaController.Builder(this, token).buildAsync()
        future = f
        f.addListener({
            if (future !== f) return@addListener
            controller = f.get().also { it.addListener(playerListener) }
            refresh()
        }, mainExecutor)
        handler.post(tick)
    }

    override fun onStop() {
        handler.removeCallbacks(tick)
        controller?.removeListener(playerListener)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
        super.onStop()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (!radioTab) load()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun font() = if (skin.mono) Typeface.MONOSPACE else if (skin.serif) Typeface.SERIF else null

    private fun text(size: Float, color: Int) = TextView(this).apply {
        textSize = size
        setTextColor(color)
        font()?.let { typeface = it }
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(skin.text)
        background = RippleDrawable(ColorStateList.valueOf(skin.accent and 0x55FFFFFF),
            Plate(skin, resources.displayMetrics.density), null)
        stateListAnimator = null
        font()?.let { typeface = it }
        setOnClickListener { action() }
    }

    private fun row(vararg views: View) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        views.forEach { addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
    }

    /** The whole screen is rebuilt when the theme or the tab changes. */
    private fun build() {
        val prefs = playerPrefs()
        skin = Skin.all.firstOrNull { it.name == prefs.getString("theme", null) } ?: Skin.all[0]
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(skin.background)
            setPadding(dp(12), dp(8), dp(12), 0)
            fitsSystemWindows = true
        }
        window.decorView.setBackgroundColor(skin.background)
        val light = Color.luminance(skin.background) > 0.5f
        val bars = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (light) bars else 0, bars)

        title = text(20f, skin.accent).apply { setTypeface(typeface, Typeface.BOLD) }
        info = text(13f, skin.dim)
        time = text(13f, skin.dim).apply { gravity = Gravity.END }
        seek = SeekBar(this).apply {
            max = 1000
            progressTintList = ColorStateList.valueOf(skin.accent)
            thumbTintList = ColorStateList.valueOf(skin.accent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) = Unit
                override fun onStartTrackingTouch(s: SeekBar) = Unit
                override fun onStopTrackingTouch(s: SeekBar) {
                    val c = controller ?: return
                    if (c.duration > 0) c.seekTo(c.duration * s.progress / 1000)
                }
            })
        }
        play = button("▶") {
            controller?.let {
                if (it.isPlaying) it.pause() else {
                    if (it.playbackState == Player.STATE_IDLE) it.prepare()
                    it.play()
                }
            }
        }
        if (skin.stripes) root.addView(Stripes(this, skin.accent), ViewGroup.LayoutParams.MATCH_PARENT, dp(8))
        root.addView(title)
        root.addView(info)
        scope = Scope(this, skin)
        root.addView(scope, ViewGroup.LayoutParams.MATCH_PARENT, dp(56))
        root.addView(seek)
        root.addView(time)
        root.addView(row(button("⏮") { controller?.seekToPrevious() }, play, button("⏭") { controller?.seekToNext() }))

        val ear = Ear.valueOf(prefs.getString("ear", Ear.BOTH.name)!!)
        root.addView(row(
            button(ear.title) {
                prefs.edit().putString("ear", Ear.entries[(ear.ordinal + 1) % Ear.entries.size].name).apply()
                build()
            },
            button("Куда играть") { chooseOutput() },
        ))
        val solo = prefs.getBoolean("solo", false)
        root.addView(row(
            button(if (solo) "Не замолкать: да" else "Не замолкать: нет") {
                prefs.edit().putBoolean("solo", !solo).apply()
                build()
            },
            button(skin.name) {
                val names = Skin.all.map { it.name }.toTypedArray<CharSequence>()
                AlertDialog.Builder(this).setTitle("Тема").setItems(names) { _, i ->
                    prefs.edit().putString("theme", Skin.all[i].name).apply()
                    build()
                }.show()
            },
            button("Маршрут") {
                startActivity(Intent().setClassName(packageName, "ru.enzo.muzzz.MainActivity"))
            },
        ))
        fun tab(label: String, radio: Boolean) = button(label) {
            prefs.edit().putBoolean("radioTab", radio).apply()
            radioTab = radio
            build()
        }.apply { if (radioTab == radio) setTextColor(skin.accent) }
        root.addView(row(tab("Файлы", false), tab("Радио", true)))

        query = EditText(this).apply {
            hint = if (radioTab) "Название станции" else "Поиск по файлам"
            setSingleLine()
            setTextColor(skin.text)
            setHintTextColor(skin.dim)
            setOnEditorActionListener { _, _, _ -> if (radioTab) searchRadio() else load(); true }
        }
        root.addView(LinearLayout(this).apply {
            addView(query, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(button("Найти") { if (radioTab) searchRadio() else load() })
        })
        if (radioTab) root.addView(row(
            button("★ Избранное") { request++; show(Library.favorites(this)) },
            button("+ Ссылка") { addLink() },
        ))

        list = ListView(this).apply {
            setOnItemClickListener { _, _, i, _ -> start(i) }
            setOnItemLongClickListener { _, _, i, _ ->
                val t = tracks[i]
                if (t.radio) toast(if (Library.toggleFavorite(context, t)) "Добавлено в избранное" else "Убрано из избранного")
                t.radio
            }
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        load()
        refresh()
    }

    private fun load() {
        request++
        if (radioTab) {
            val favorites = Library.favorites(this)
            if (favorites.isEmpty()) searchRadio() else show(favorites)
            return
        }
        if (checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        val id = request
        val text = query.text.toString()
        thread {
            val found = Library.files(this).filter {
                it.title.contains(text, true) || it.subtitle.contains(text, true)
            }
            runOnUiThread { if (id == request) show(found) }
        }
    }

    private fun searchRadio() {
        val id = ++request
        val text = query.text.toString()
        thread {
            val found = runCatching { Library.searchRadio(text) }
            runOnUiThread {
                if (id != request) return@runOnUiThread
                found.onSuccess { show(it) }.onFailure { toast("Каталог радио недоступен: ${it.message}") }
            }
        }
    }

    private fun show(items: List<Track>) {
        tracks = items
        list.adapter = object : BaseAdapter() {
            override fun getCount() = items.size
            override fun getItem(i: Int) = items[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                val view = old as? LinearLayout ?: LinearLayout(this@PlayerActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(4), dp(10), dp(4), dp(10))
                    addView(text(16f, skin.text))
                    addView(text(12f, skin.dim))
                }
                val current = controller?.currentMediaItem?.mediaId == items[i].url
                (view.getChildAt(0) as TextView).apply {
                    text = items[i].title
                    setTextColor(if (current) skin.accent else skin.text)
                }
                (view.getChildAt(1) as TextView).text = items[i].subtitle
                return view
            }
        }
    }

    private fun start(index: Int) {
        val c = controller ?: return
        val items = tracks.map {
            MediaItem.Builder().setMediaId(it.url).setUri(Uri.parse(it.url)).setMediaMetadata(
                MediaMetadata.Builder().setTitle(it.title).setArtist(it.subtitle).build()).build()
        }
        c.setMediaItems(items, index, C.TIME_UNSET)
        c.prepare()
        c.play()
    }

    private fun refresh() {
        val c = controller
        val playing = c?.isPlaying == true
        play.text = if (playing) "⏸" else "▶"
        if (scope.active != playing) scope.active = playing
        val meta = c?.mediaMetadata
        title.text = meta?.title ?: "Enzo-Muzzz"
        info.text = meta?.artist ?: "Выбери файл или станцию"
        val duration = c?.duration ?: C.TIME_UNSET
        val known = duration > 0
        seek.isEnabled = known && c?.isCurrentMediaItemSeekable == true
        if (!seek.isPressed) seek.progress = if (known) (c!!.currentPosition * 1000 / duration).toInt() else 0
        fun clock(ms: Long) = (ms / 1000).let { "%d:%02d".format(it / 60, it % 60) }
        time.text = when {
            c == null || c.currentMediaItem == null -> ""
            known -> "${clock(c.currentPosition)} / ${clock(duration)}"
            else -> "эфир"
        }
    }

    private fun chooseOutput() {
        val devices = getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type != AudioDeviceInfo.TYPE_TELEPHONY }
            .distinctBy { PlaybackService.deviceKey(it) }
        val names = listOf("Как решит система") + devices.map { "${it.productName} (тип ${it.type})" }
        AlertDialog.Builder(this).setTitle("Куда играть").setItems(names.toTypedArray()) { _, i ->
            playerPrefs().edit()
                .putString("output", if (i == 0) null else PlaybackService.deviceKey(devices[i - 1])).apply()
        }.show()
    }

    private fun addLink() {
        val input = EditText(this).apply { hint = "https://…" }
        AlertDialog.Builder(this).setTitle("Ссылка на поток или файл").setView(input)
            .setPositiveButton("Добавить") { _, _ ->
                val url = input.text.toString().trim()
                if (url.startsWith("http")) {
                    if (Library.favorites(this).none { it.url == url }) {
                        Library.toggleFavorite(this, Track(Uri.parse(url).host ?: url, url, url, radio = true))
                    }
                    request++
                    show(Library.favorites(this))
                }
            }
            .setNegativeButton("Отмена", null).show()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
