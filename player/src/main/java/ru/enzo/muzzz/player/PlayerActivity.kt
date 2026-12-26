package ru.enzo.muzzz.player

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.RippleDrawable
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.util.Size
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
import java.net.URL
import kotlin.concurrent.thread

class PlayerActivity : Activity() {
    private companion object {
        const val FILES = 0
        const val RADIO = 1
        const val SERVER = 2
        const val LISTS = 3
        const val TORRENT = 4
        const val TORRENT_ITEM = "torrent:"
        const val BACK = "back"
        const val RESUME = "resume"
        const val OPEN_LIST = "list:"
        const val BOOKMARKS = "🔖 Закладки"
        const val DOWNLOADS = "⤓ Скачанное"
    }

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private lateinit var skin: Skin
    private var tab = FILES
    private val folders = mutableListOf<String>()
    private var tracks = listOf<Track>()
    private var playlist: String? = null
    /** Hash and title of the torrent whose files are shown. */
    private var torrent: Pair<String, String>? = null
    private var shownUrl: String? = null
    private var cover: Bitmap? = null
    private var words = listOf<Pair<Long, String>>()
    private var showWords = false
    private var request = 0

    private lateinit var title: TextView
    private lateinit var info: TextView
    private lateinit var seek: SeekBar
    private lateinit var time: TextView
    private lateinit var play: Key
    private lateinit var heart: Key
    private lateinit var deck: Deck
    private lateinit var lyrics: LyricsView
    private lateinit var library: LinearLayout
    private lateinit var wordsPanel: LinearLayout
    private lateinit var back30: Key
    private lateinit var forward30: Key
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
        tab = playerPrefs().getInt("tab", FILES)
        build()
        if (savedInstanceState == null) shared(intent)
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
        if (tab == FILES) load()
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
        skin = currentSkin(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Backdrop(skin)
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
        root.addView(modeSwitch(this, skin, routing = false) {
            startActivity(Intent().setClassName(packageName, "ru.enzo.muzzz.MainActivity"))
        })
        if (skin.stripes) root.addView(Stripes(this, skin.accent), ViewGroup.LayoutParams.MATCH_PARENT, dp(8))
        root.addView(title)
        root.addView(info)
        deck = Deck(this, skin).apply {
            cover = this@PlayerActivity.cover
            setOnClickListener { toggleWords() }
        }
        root.addView(deck, ViewGroup.LayoutParams.MATCH_PARENT, dp(if (resources.configuration.screenHeightDp > 800) 190 else 150))
        scope = Scope(this, skin)
        root.addView(scope, ViewGroup.LayoutParams.MATCH_PARENT, dp(36))
        root.addView(seek)
        root.addView(time)

        fun key(icon: Icon, round: Boolean = false, action: () -> Unit) =
            Key(this, skin, icon, round).apply { setOnClickListener { action() } }
        back30 = key(Icon.BACK30) { controller?.let { it.seekTo(maxOf(0, it.currentPosition - 30_000)) } }
        forward30 = key(Icon.FORWARD30) { controller?.let { it.seekTo(it.currentPosition + 30_000) } }
        play = key(Icon.PLAY, round = true) { playPause() }
        heart = key(Icon.HEART) { favorite() }
        root.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            fun put(v: View, weight: Float, height: Int) =
                addView(v, LinearLayout.LayoutParams(0, dp(height), weight))
            put(back30, 1f, 56)
            put(key(Icon.PREV) { controller?.seekToPrevious() }, 1.2f, 68)
            put(play, 1.7f, 92)
            put(key(Icon.NEXT) { controller?.seekToNext() }, 1.2f, 68)
            put(forward30, 1f, 56)
        })
        val big = !prefs.getBoolean("compact", false)
        root.addView(row(
            heart,
            button("Закладка") { bookmark() },
            button(if (big) "Обложка ▲" else "Обложка ▼") {
                prefs.edit().putBoolean("compact", big).apply()
                build()
            },
            button("⋯ Ещё") { more() },
        ).apply { heart.layoutParams.height = dp(46) })

        library = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun tabButton(label: String, id: Int) = button(label) {
            prefs.edit().putInt("tab", id).apply()
            tab = id
            build()
        }.apply { if (tab == id) setTextColor(skin.accent) }
        library.addView(row(tabButton("Файлы", FILES), tabButton("Радио", RADIO), tabButton("Сервер", SERVER),
            tabButton("Торрент", TORRENT), tabButton("Списки", LISTS)))

        query = EditText(this).apply {
            hint = if (tab == RADIO) "Название станции" else "Поиск"
            setSingleLine()
            setTextColor(skin.text)
            setHintTextColor(skin.dim)
            setOnEditorActionListener { _, _, _ -> find(); true }
        }
        library.addView(LinearLayout(this).apply {
            addView(query, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(button("Найти") { find() })
        })
        if (tab == RADIO) library.addView(row(
            button("Популярные") { query.setText(""); searchRadio() },
            button("+ Ссылка") { addLink() },
        ))
        if (tab == SERVER) library.addView(row(
            button("Войти") { login() },
            button("Выйти") { Jellyfin.logout(this); folders.clear(); load() },
        ))

        if (tab == TORRENT) library.addView(row(
            button("+ Magnet") { askMagnet() },
            button("+ Файл") {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 3)
            },
            button("Настройки") { torrentSettings() },
        ))
        if (tab == LISTS) library.addView(row(
            button("+ Список") { newList(emptyList()) },
            button("+ Ссылка") { addLink() },
            button("Удалить список") { deleteList() },
        ))

        list = ListView(this).apply {
            setOnItemClickListener { _, _, i, _ -> open(i) }
            setOnItemLongClickListener { _, _, i, _ -> menu(tracks[i]); true }
        }
        library.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(library, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        lyrics = LyricsView(this, skin)
        wordsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(button("✕ Закрыть слова") { toggleWords() })
            addView(lyrics, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        root.addView(wordsPanel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        showPanels()
        setContentView(root)
        shownUrl = null
        load()
        refresh()
    }

    private fun find() = if (tab == RADIO) searchRadio() else load()

    private fun load() {
        request++
        when (tab) {
            RADIO -> searchRadio()
            LISTS -> loadLists()
            SERVER -> loadServer()
            TORRENT -> loadTorrents()
            else -> {
                if (checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) return
                val text = query.text.toString()
                background({
                    Library.files(this).filter { it.title.contains(text, true) || it.subtitle.contains(text, true) }
                }, "Файлы недоступны")
            }
        }
    }

    private fun loadServer() {
        if (Jellyfin.server(this) == null) {
            show(emptyList())
            info.text = "Нажми «Войти», чтобы подключить Jellyfin"
            return
        }
        val folder = folders.lastOrNull()
        val text = query.text.toString()
        val back = if (folder == null) emptyList() else listOf(Track("⬆ Назад", "", "", folder = BACK))
        background({ back + Jellyfin.list(this, folder, text) }, "Jellyfin недоступен")
    }

    private fun searchRadio() {
        request++
        val text = query.text.toString()
        background({ Library.searchRadio(text) }, "Каталог радио недоступен", Library.builtIn)
    }

    /** Loads a list off the main thread; a newer request wins. */
    private fun background(work: () -> List<Track>, failed: String, fallback: List<Track> = emptyList()) {
        val id = request
        thread {
            val result = runCatching(work)
            runOnUiThread {
                if (id != request) return@runOnUiThread
                result.onSuccess { show(it) }.onFailure {
                    show(fallback)
                    toast("$failed: ${it.message}")
                }
            }
        }
    }

    private fun loadLists() {
        val name = playlist
        if (name == null) {
            show(listOf(
                Track("🔖 Закладки", "${Store.bookmarks(this).size}", "", folder = OPEN_LIST + BOOKMARKS),
                Track("⤓ Скачанное", "${Offline.list(this).size}", "", folder = OPEN_LIST + DOWNLOADS),
            ) + Store.names(this).map {
                Track(it, "${Store.get(this, it).size} треков", "", folder = OPEN_LIST + it)
            })
            return
        }
        if (name == BOOKMARKS) {
            show(listOf(Track("⬆ Все списки", "", "", folder = BACK)) + Store.bookmarks(this).map {
                it.track.copy(subtitle = "${clock(it.position)} · ${it.track.subtitle}")
            })
            return
        }
        if (name == DOWNLOADS) {
            show(listOf(Track("⬆ Все списки", "", "", folder = BACK)) + Offline.list(this))
            return
        }
        val items = Store.get(this, name).filter { it.title.contains(query.text, true) }
        val head = mutableListOf(Track("⬆ Все списки", name, "", folder = BACK))
        Store.resume(this, name)?.let { (url, position) ->
            items.firstOrNull { it.url == url }?.let {
                head += Track("▶ Продолжить: ${it.title}", clock(position), "", folder = RESUME)
            }
        }
        show(head + items)
    }

    private fun open(index: Int) {
        val item = tracks[index]
        val folder = item.folder
        if (folder == null) {
            // Row 0 is "back", so bookmark number is one less; each keeps its own place.
            if (tab == LISTS && playlist == BOOKMARKS) {
                val mark = Store.bookmarks(this).getOrNull(index - 1) ?: return
                return play(listOf(mark.track), 0, mark.position, null)
            }
            return start(item)
        }
        when {
            folder == RESUME -> playlist?.let { resume(it) }
            folder.startsWith(OPEN_LIST) -> { playlist = folder.removePrefix(OPEN_LIST); load() }
            folder.startsWith(TORRENT_ITEM) -> {
                torrent = folder.removePrefix(TORRENT_ITEM) to item.title
                query.setText("")
                load()
            }
            else -> {
                if (tab == TORRENT) torrent = null
                else if (folder != BACK) folders.add(folder)
                else if (tab == LISTS) playlist = null
                else folders.removeLastOrNull()
                query.setText("")
                load()
            }
        }
    }

    private fun resume(name: String) {
        val (url, position) = Store.resume(this, name) ?: return
        val items = Store.get(this, name)
        val index = items.indexOfFirst { it.url == url }
        if (index >= 0) play(items, index, position, name)
    }

    /** Long press: favorites and playlists. */
    private fun menu(item: Track) {
        val folder = item.folder
        if (folder == BACK || folder == RESUME || folder?.startsWith(OPEN_LIST) == true) return
        if (folder?.startsWith(TORRENT_ITEM) == true) return torrentMenu(item, folder.removePrefix(TORRENT_ITEM))
        val all = tracks.filter { it.folder == null }
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (folder == null && tab == LISTS && playlist == BOOKMARKS) {
            val position = tracks.indexOf(item) - 1
            actions += "Удалить закладку" to {
                Store.setBookmarks(this, Store.bookmarks(this).filterIndexed { i, _ -> i != position }); load()
            }
        } else if (folder == null) {
            if (Offline.has(this, item.url)) actions += "Удалить с телефона" to { Offline.delete(this, item.url); load() }
            else if (Offline.canDownload(this, item)) actions += "Скачать на телефон" to { download(listOf(item)) }
            actions += "В избранное" to { Store.add(this, Store.FAVORITES, listOf(item)); toast("Добавлено") }
            actions += "В плейлист…" to { pickList(listOf(item)) }
            actions += "Весь этот список в плейлист…" to { pickList(all) }
            val name = playlist
            if (tab == LISTS && name != null && name != DOWNLOADS) actions += "Убрать из списка" to {
                Store.remove(this, name, item.url); load()
            }
        } else {
            actions += "Всю папку в плейлист…" to { withFolder(folder) { pickList(it) } }
            actions += "Скачать всю папку" to { withFolder(folder) { download(it) } }
        }
        AlertDialog.Builder(this).setTitle(item.title)
            .setItems(actions.map { it.first }.toTypedArray<CharSequence>()) { _, i -> actions[i].second() }.show()
    }

    private fun withFolder(folder: String, use: (List<Track>) -> Unit) {
        val context = applicationContext
        thread {
            val result = runCatching { Jellyfin.list(context, folder, "").filter { it.folder == null } }
            runOnUiThread {
                result.onSuccess { if (it.isEmpty()) toast("В папке нет треков") else use(it) }
                    .onFailure { toast("Jellyfin недоступен: ${it.message}") }
            }
        }
    }

    private fun download(items: List<Track>) {
        val count = Offline.download(this, items)
        toast(if (count > 0) "Качаю: $count. Смотри «Списки» → «Скачанное»" else "Уже скачано")
    }

    private fun pickList(items: List<Track>) {
        val names = Store.names(this) + "+ Новый список"
        AlertDialog.Builder(this).setTitle("Куда добавить")
            .setItems(names.toTypedArray<CharSequence>()) { _, i ->
                if (i == names.lastIndex) newList(items) else { Store.add(this, names[i], items); toast("Добавлено") }
            }.show()
    }

    private fun newList(items: List<Track>) {
        val input = EditText(this).apply { hint = "Название" }
        AlertDialog.Builder(this).setTitle("Новый список").setView(input)
            .setPositiveButton("Создать") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    Store.add(this, name, items)
                    if (tab == LISTS) load()
                }
            }
            .setNegativeButton("Отмена", null).show()
    }

    private fun deleteList() {
        val name = playlist
        if (name == null || name == Store.FAVORITES || name == BOOKMARKS || name == DOWNLOADS) return toast("Сначала открой свой список")
        AlertDialog.Builder(this).setTitle("Удалить «$name»?")
            .setPositiveButton("Удалить") { _, _ -> Store.delete(this, name); playlist = null; load() }
            .setNegativeButton("Отмена", null).show()
    }

    private fun favorite() {
        val item = controller?.currentMediaItem ?: return
        val url = item.mediaId
        if (Store.isFavorite(this, url)) Store.remove(this, Store.FAVORITES, url)
        else {
            val meta = item.mediaMetadata
            Store.add(this, Store.FAVORITES, listOf(Track(meta.title?.toString() ?: url, meta.artist?.toString() ?: "",
                url, radio = meta.extras?.getBoolean("radio") == true, art = meta.extras?.getString("art"))))
        }
        refresh()
        if (tab == LISTS) load()
    }

    private fun more() {
        val prefs = playerPrefs()
        val ear = Ear.valueOf(prefs.getString("ear", Ear.BOTH.name)!!)
        val solo = prefs.getBoolean("solo", false)
        val books = prefs.getBoolean("headsetBook", true)
        val speed = prefs.getFloat("speed", 1f)
        val sleepLeft = prefs.getLong("sleepAt", 0) - System.currentTimeMillis()
        val items = listOf<Pair<String, () -> Unit>>(
            "Слова песни: ${if (showWords) "показаны" else "скрыты"}" to { toggleWords() },
            "Куда играть…" to { chooseOutput() },
            "Звук: ${ear.title}" to {
                prefs.edit().putString("ear", Ear.entries[(ear.ordinal + 1) % Ear.entries.size].name).apply()
                more()
            },
            "Не молчать из-за других: ${if (solo) "да" else "нет"}" to {
                prefs.edit().putBoolean("solo", !solo).apply()
                more()
            },
            "Скорость: ${speed}×" to { chooseSpeed() },
            "Таймер сна: ${if (sleepLeft > 0) "ещё ${sleepLeft / 60_000 + 1} мин" else "выкл"}" to { chooseSleep() },
            "Кнопки наушника в книгах ±30 с: ${if (books) "да" else "нет"}" to {
                prefs.edit().putBoolean("headsetBook", !books).apply()
                more()
            },
            "Режим машины" to { startActivity(Intent(this, CarActivity::class.java)) },
            "Тема: ${skin.name}" to { chooseSkin() },
        )
        AlertDialog.Builder(this).setTitle("Ещё")
            .setItems(items.map { it.first }.toTypedArray<CharSequence>()) { _, i -> items[i].second() }.show()
    }

    private fun chooseSpeed() {
        val speeds = listOf(0.75f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f)
        AlertDialog.Builder(this).setTitle("Скорость")
            .setItems(speeds.map { "${it}×" }.toTypedArray<CharSequence>()) { _, i ->
                playerPrefs().edit().putFloat("speed", speeds[i]).apply()
            }.show()
    }

    private fun chooseSleep() {
        val minutes = listOf(0, 10, 20, 30, 45, 60, 90)
        val names = minutes.map { if (it == 0) "Выключить" else "$it минут" }
        AlertDialog.Builder(this).setTitle("Остановить через")
            .setItems(names.toTypedArray<CharSequence>()) { _, i ->
                val at = if (minutes[i] == 0) 0 else System.currentTimeMillis() + minutes[i] * 60_000L
                playerPrefs().edit().putLong("sleepAt", at).apply()
            }.show()
    }

    private fun chooseSkin() {
        val names = Skin.all.map { it.name }.toTypedArray<CharSequence>()
        AlertDialog.Builder(this).setTitle("Тема").setItems(names) { _, i ->
            playerPrefs().edit().putString("theme", Skin.all[i].name).apply()
            build()
        }.show()
    }

    private fun bookmark() {
        val c = controller ?: return
        val item = c.currentMediaItem ?: return toast("Сначала включи что-нибудь")
        val meta = item.mediaMetadata
        if (meta.extras?.getBoolean("radio") == true) return toast("В эфире закладки не ставятся")
        val track = Track(meta.title?.toString() ?: item.mediaId, meta.artist?.toString() ?: "",
            item.mediaId, art = meta.extras?.getString("art"))
        Store.setBookmarks(this, listOf(Store.Bookmark(track, c.currentPosition)) + Store.bookmarks(this))
        toast("Закладка на ${clock(c.currentPosition)}")
        if (tab == LISTS) load()
    }

    private fun playPause() {
        val c = controller ?: return
        if (c.isPlaying) return c.pause()
        if (c.currentMediaItem == null) {
            // Nothing queued after a restart: continue the last playlist.
            playerPrefs().getString("lastQueue", null)?.let { resume(it) }
            return
        }
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        c.play()
    }

    private fun toggleWords() {
        showWords = !showWords
        showPanels()
        refresh()
    }

    /** Lyrics take the place of the cover and the lists. */
    private fun showPanels() {
        val big = !showWords && !playerPrefs().getBoolean("compact", false)
        deck.visibility = if (big) View.VISIBLE else View.GONE
        scope.visibility = deck.visibility
        library.visibility = if (showWords) View.GONE else View.VISIBLE
        wordsPanel.visibility = if (showWords) View.VISIBLE else View.GONE
    }

    /** Cover and lyrics of the current track, loaded off the main thread. */
    private fun details(item: MediaItem?) {
        cover = null
        words = emptyList()
        deck.cover = null
        val url = item?.mediaId ?: return
        val art = item.mediaMetadata.extras?.getString("art")
        val context = applicationContext
        thread {
            val bitmap = art?.let { a -> runCatching { loadArt(context, a) }.getOrNull() }
            val lines = runCatching { Jellyfin.lyrics(context, url) }.getOrDefault(emptyList())
            runOnUiThread {
                if (url != shownUrl) return@runOnUiThread
                cover = bitmap
                words = lines
                deck.cover = bitmap
            }
        }
    }

    private fun loadArt(context: Context, art: String): Bitmap? {
        val uri = Uri.parse(art)
        if (uri.scheme == "content") return context.contentResolver.loadThumbnail(uri, Size(600, 600), null)
        val http = URL(art).openConnection()
        http.connectTimeout = 10_000
        http.readTimeout = 10_000
        val server = Jellyfin.server(context)
        if (server != null && art.startsWith("$server/")) {
            http.setRequestProperty("Authorization", Jellyfin.authorization(context))
        }
        return http.getInputStream().use { BitmapFactory.decodeStream(it) }
    }

    private fun clock(ms: Long) = (ms / 1000).let {
        if (it >= 3600) "%d:%02d:%02d".format(it / 3600, it / 60 % 60, it % 60) else "%d:%02d".format(it / 60, it % 60)
    }

    private fun login() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), 0, dp(20), 0) }
        fun field(label: String, value: String, type: Int) = EditText(this).apply {
            hint = label
            setText(value)
            inputType = type
            box.addView(this)
        }
        val address = field("Адрес сервера", Jellyfin.server(this) ?: "",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val user = field("Имя пользователя", "", InputType.TYPE_CLASS_TEXT)
        val password = field("Пароль", "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        AlertDialog.Builder(this).setTitle("Jellyfin").setView(box)
            .setPositiveButton("Войти") { _, _ ->
                val values = Triple(address.text.toString(), user.text.toString(), password.text.toString())
                folders.clear()
                request++
                background({
                    Jellyfin.login(this, values.first, values.second, values.third)
                    Jellyfin.list(this, null, "")
                }, "Не удалось войти")
            }
            .setNegativeButton("Отмена", null).show()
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
                val current = items[i].folder == null && controller?.currentMediaItem?.mediaId == items[i].url
                (view.getChildAt(0) as TextView).apply {
                    text = items[i].title
                    setTextColor(if (current) skin.accent else skin.text)
                }
                (view.getChildAt(1) as TextView).text = items[i].subtitle
                return view
            }
        }
    }

    private fun start(chosen: Track) {
        val playable = tracks.filter { it.folder == null }
        val name = playlist.takeIf { tab == LISTS && it != DOWNLOADS }
        val saved = name?.let { Store.resume(this, it) }
        val position = if (saved?.first == chosen.url) saved.second else Store.position(this, chosen.url)
        play(playable, playable.indexOf(chosen), position, name)
    }

    private fun play(queue: List<Track>, index: Int, position: Long, name: String?) {
        val c = controller ?: return
        val items = queue.map {
            val extras = Bundle().apply {
                putString("queue", name)
                putString("art", it.art)
                putBoolean("radio", it.radio)
            }
            MediaItem.Builder().setMediaId(it.url).setUri(Uri.parse(it.url)).setMediaMetadata(
                MediaMetadata.Builder().setTitle(it.title).setArtist(it.subtitle).setExtras(extras).build()).build()
        }
        c.setMediaItems(items, index, if (position > 0 && !queue[index].radio) position else C.TIME_UNSET)
        c.prepare()
        c.play()
    }

    private fun refresh() {
        val c = controller
        val playing = c?.isPlaying == true
        play.icon = if (playing) Icon.PAUSE else Icon.PLAY
        if (scope.active != playing) {
            scope.active = playing
            deck.active = playing
        }
        val item = c?.currentMediaItem
        if (item?.mediaId != shownUrl) {
            shownUrl = item?.mediaId
            details(item)
        }
        heart.icon = if (item != null && Store.isFavorite(this, item.mediaId)) Icon.HEART_ON else Icon.HEART
        val meta = c?.mediaMetadata
        title.text = meta?.title ?: "Enzo-Muzzz"
        info.text = meta?.artist ?: "Выбери файл или станцию"
        val duration = c?.duration ?: C.TIME_UNSET
        val known = duration > 0
        val seekable = known && c?.isCurrentMediaItemSeekable == true
        seek.isEnabled = seekable
        back30.alpha = if (seekable) 1f else 0.35f
        forward30.alpha = back30.alpha
        if (!seek.isPressed) seek.progress = if (known) (c!!.currentPosition * 1000 / duration).toInt() else 0
        time.text = when {
            c == null || item == null -> ""
            known -> "${clock(c.currentPosition)} / ${clock(duration)}"
            else -> "эфир"
        }
        if (showWords) {
            lyrics.show(words)
            lyrics.follow(c?.currentPosition ?: 0, duration)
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

    private fun addLink(initial: String = "") {
        val input = EditText(this).apply { hint = "https://…"; setText(initial) }
        AlertDialog.Builder(this).setTitle("Поток, файл или страница с аудио").setView(input)
            .setPositiveButton("Открыть") { _, _ ->
                val url = input.text.toString().trim()
                if (url.startsWith("http")) openLink(url) else toast("Нужна ссылка, начинающаяся с http")
            }
            .setNeutralButton("В браузере") { _, _ -> browse(input.text.toString().trim()) }
            .setNegativeButton("Отмена", null).show()
    }

    private fun browse(url: String) {
        if (!url.startsWith("http")) return toast("Нужна ссылка, начинающаяся с http")
        startActivityForResult(Intent(this, BrowserActivity::class.java).putExtra(BrowserActivity.URL, url), 2)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode == 3) return openTorrentFile(data.data ?: return)
        if (requestCode != 2) return
        val links = data.getStringArrayListExtra(BrowserActivity.LINKS) ?: return
        val title = data.getStringExtra(BrowserActivity.TITLE)?.take(60)?.ifBlank { null } ?: "Из браузера"
        found(PageAudio.Result(title, links.map {
            Track(Uri.decode(it.substringBefore('?').substringAfterLast('/')), title, it)
        }))
    }

    private fun openLink(url: String) {
        toast("Смотрю, что по ссылке…")
        thread {
            val result = runCatching { PageAudio.open(url) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                // A site that refuses the app may still open for a person in the browser.
                result.onFailure { offerBrowser(url, "Не открылось: ${it.message}.") }
                    .onSuccess {
                        if (it.tracks.isEmpty()) offerBrowser(url, "Открытых ссылок на аудио не видно.")
                        else found(it)
                    }
            }
        }
    }

    private fun offerBrowser(url: String, reason: String) {
        AlertDialog.Builder(this).setTitle("Аудио не найдено")
            .setMessage("$reason Открой страницу во встроенном браузере и включи на ней плеер.")
            .setPositiveButton("Открыть") { _, _ -> browse(url) }
            .setNegativeButton("Отмена", null).show()
    }

    private fun found(result: PageAudio.Result) {
        if (result.tracks.isEmpty()) return
        val single = result.tracks.singleOrNull()
        if (single?.radio == true) {
            Store.add(this, Store.FAVORITES, result.tracks)
            toast("Поток добавлен в избранное")
        } else {
            Store.add(this, result.title, result.tracks)
        }
        playerPrefs().edit().putInt("tab", LISTS).apply()
        tab = LISTS
        playlist = if (single?.radio == true) Store.FAVORITES else result.title
        build()
        if (single != null) return
        AlertDialog.Builder(this).setTitle("Найдено файлов: ${result.tracks.size}")
            .setMessage("Сохранены в список «${result.title}»")
            .setPositiveButton("Слушать") { _, _ -> play(result.tracks, 0, 0, result.title) }
            .setNeutralButton("Скачать на телефон") { _, _ -> download(result.tracks) }
            .setNegativeButton("Позже", null).show()
    }

    /** "Share" from a browser, a magnet link, or an opened .torrent file. */
    private fun shared(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: ""
                val url = Regex("""(magnet:\?|https?://)\S+""").find(text)?.value ?: return
                if (url.startsWith("magnet:")) addTorrent { Torrent.addMagnet(it, url) } else addLink(url)
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                if (uri.scheme == "magnet") addTorrent { Torrent.addMagnet(it, uri.toString()) } else openTorrentFile(uri)
            }
            else -> return
        }
        intent.action = null
    }

    private fun loadTorrents() {
        if (Torrent.server(this) == null) {
            show(emptyList())
            info.text = "Нажми «Настройки» и укажи свой TorrServer"
            return
        }
        val context = applicationContext
        val text = query.text.toString()
        val open = torrent
        background({
            if (open == null) {
                Torrent.list(context).filter { it.title.contains(text, true) }.map {
                    Track(it.title, "${it.size / 1_000_000} МБ", "", folder = TORRENT_ITEM + it.hash)
                }
            } else {
                listOf(Track("⬆ Все раздачи", open.second, "", folder = BACK)) +
                    Torrent.files(context, open.first, open.second).filter { it.title.contains(text, true) }
            }
        }, "TorrServer недоступен")
    }

    private fun addTorrent(add: (Context) -> String) {
        if (Torrent.server(this) == null) {
            toast("Сначала укажи TorrServer в настройках вкладки «Торрент»")
            return torrentSettings()
        }
        toast("Добавляю торрент…")
        val context = applicationContext
        thread {
            val result = runCatching { add(context) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                result.onSuccess {
                    playerPrefs().edit().putInt("tab", TORRENT).apply()
                    tab = TORRENT
                    torrent = it to "Новая раздача"
                    build()
                }.onFailure { toast("Не добавилось: ${it.message}") }
            }
        }
    }

    private fun openTorrentFile(uri: Uri) {
        val resolver = applicationContext.contentResolver
        addTorrent { context ->
            val bytes = resolver.openInputStream(uri)!!.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16_384)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > 5_000_000) error("это не похоже на .torrent")
                }
                out.toByteArray()
            }
            Torrent.addFile(context, bytes)
        }
    }

    private fun askMagnet() {
        val input = EditText(this).apply { hint = "magnet:?xt=…" }
        AlertDialog.Builder(this).setTitle("Magnet-ссылка или ссылка на .torrent").setView(input)
            .setPositiveButton("Добавить") { _, _ ->
                val link = input.text.toString().trim()
                if (link.isNotEmpty()) addTorrent { Torrent.addMagnet(it, link) }
            }
            .setNegativeButton("Отмена", null).show()
    }

    private fun torrentSettings() {
        val prefs = playerPrefs()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), 0, dp(20), 0) }
        fun field(label: String, key: String, type: Int) = EditText(this).apply {
            hint = label
            setText(prefs.getString(key, ""))
            inputType = InputType.TYPE_CLASS_TEXT or type
            box.addView(this)
        }
        val uriType = InputType.TYPE_TEXT_VARIATION_URI
        val secret = InputType.TYPE_TEXT_VARIATION_PASSWORD
        val texts = listOf(
            "tsServer" to field("Адрес TorrServer", "tsServer", uriType),
            "tsUser" to field("TorrServer: имя", "tsUser", 0),
            "tsPassword" to field("TorrServer: пароль", "tsPassword", secret),
            "qbServer" to field("Адрес qBittorrent", "qbServer", uriType),
            "qbUser" to field("qBittorrent: имя", "qbUser", 0),
            "qbPassword" to field("qBittorrent: пароль", "qbPassword", secret),
            "qbPath" to field("Папка на сервере (как её видит qBittorrent)", "qbPath", 0),
        )
        AlertDialog.Builder(this).setTitle("Торренты")
            .setView(android.widget.ScrollView(this).apply { addView(box) })
            .setPositiveButton("Сохранить") { _, _ ->
                val edit = prefs.edit()
                texts.forEach { (key, view) ->
                    val value = view.text.toString()
                    if (key.endsWith("Server")) edit.putString(key, Torrent.address(value))
                    else edit.putString(key, value)
                }
                edit.apply()
                torrent = null
                load()
            }
            .setNegativeButton("Отмена", null).show()
    }

    private fun torrentMenu(item: Track, hash: String) {
        val context = applicationContext
        fun act(done: String, work: () -> Unit) {
            thread {
                val result = runCatching(work)
                runOnUiThread {
                    result.onSuccess { toast(done); load() }.onFailure { toast("Не вышло: ${it.message}") }
                }
            }
        }
        val actions = listOf<Pair<String, () -> Unit>>(
            "Скачать на сервер (qBittorrent)" to { act("Отдал qBittorrent") { Torrent.keepOnServer(context, hash) } },
            "Убрать из TorrServer" to { act("Убрано") { Torrent.remove(context, hash) } },
        )
        AlertDialog.Builder(this).setTitle(item.title)
            .setItems(actions.map { it.first }.toTypedArray<CharSequence>()) { _, i -> actions[i].second() }.show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        shared(intent)
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
