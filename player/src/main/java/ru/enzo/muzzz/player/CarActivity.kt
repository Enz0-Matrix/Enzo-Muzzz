package ru.enzo.muzzz.player

import android.app.Activity
import android.content.ComponentName
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

/** Four huge keys and a title, nothing to aim at. The screen stays on. */
class CarActivity : Activity() {
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private lateinit var title: TextView
    private lateinit var play: Key

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val skin = currentSkin(this)
        window.decorView.setBackgroundColor(skin.background)
        title = TextView(this).apply {
            textSize = 26f
            maxLines = 3
            setTextColor(skin.accent)
        }
        fun key(icon: Icon, action: (MediaController) -> Unit) =
            Key(this, skin, icon).apply { setOnClickListener { controller?.let(action) } }
        play = key(Icon.PLAY) {
            if (it.isPlaying) it.pause() else {
                if (it.playbackState == Player.STATE_IDLE) it.prepare()
                it.play()
            }
        }
        fun row(a: View, b: View) = LinearLayout(this).apply {
            addView(a, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Backdrop(skin)
            fitsSystemWindows = true
            setPadding(16, 16, 16, 16)
            addView(title)
            val half = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(row(play, key(Icon.NEXT) { it.seekToNext() }), half)
            addView(row(key(Icon.BACK30) { it.seekTo(maxOf(0, it.currentPosition - 30_000)) },
                key(Icon.PREV) { it.seekToPrevious() }), LinearLayout.LayoutParams(half))
        })
    }

    override fun onStart() {
        super.onStart()
        val f = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java)))
            .buildAsync()
        future = f
        f.addListener({
            if (future !== f) return@addListener
            controller = f.get().also { it.addListener(listener) }
            refresh()
        }, mainExecutor)
    }

    override fun onStop() {
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
        super.onStop()
    }

    private fun refresh() {
        title.text = controller?.mediaMetadata?.title ?: "Выбери, что слушать, в плеере"
        play.icon = if (controller?.isPlaying == true) Icon.PAUSE else Icon.PLAY
    }
}
