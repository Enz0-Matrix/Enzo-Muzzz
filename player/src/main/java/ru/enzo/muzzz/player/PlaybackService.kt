package ru.enzo.muzzz.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Settings are shared through preferences; the service applies every change at once. */
fun Context.playerPrefs(): SharedPreferences = getSharedPreferences("player", Context.MODE_PRIVATE)

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null
    private val ear = EarProcessor()

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> apply(key) }
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = applyOutput()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = applyOutput()
    }

    /** A controller may strip the address from items; it travels as the media id. */
    private val callback = object : MediaSession.Callback {
        override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo,
                                     mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { it.buildUpon().setUri(it.mediaId).build() }.toMutableList())
    }

    private val handler = Handler(Looper.getMainLooper())
    private val saver = object : Runnable {
        override fun run() {
            save()
            handler.postDelayed(this, 5_000)
        }
    }

    private val progress = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            handler.removeCallbacks(saver)
            if (isPlaying) handler.postDelayed(saver, 5_000) else save()
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            val item = old.mediaItem ?: return
            if (item.mediaId == new.mediaItem?.mediaId) return
            // A finished track starts over next time.
            val finished = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
            remember(item, if (finished) 0 else old.positionMs, if (finished) Long.MAX_VALUE else durations[item.mediaId] ?: 0)
        }
    }
    private val durations = mutableMapOf<String, Long>()

    private fun save() {
        val item = player.currentMediaItem ?: return
        if (player.playbackState == Player.STATE_IDLE) return
        if (player.duration > 0) durations[item.mediaId] = player.duration
        remember(item, player.currentPosition, durations[item.mediaId] ?: 0)
    }

    private fun remember(item: MediaItem, position: Long, duration: Long) {
        val extras = item.mediaMetadata.extras ?: return
        if (extras.getBoolean("radio")) return
        Store.remember(this, extras.getString("queue"), item.mediaId, position, duration)
    }

    override fun onCreate() {
        super.onCreate()
        val factory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean,
                                        enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(ear)).build()
        }
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        val source = ResolvingDataSource.Factory(DefaultDataSource.Factory(this, http)) { spec ->
            val server = Jellyfin.server(this)
            if (server != null && spec.uri.toString().startsWith("$server/"))
                spec.withAdditionalHeaders(mapOf("Authorization" to Jellyfin.authorization(this)))
            else spec
        }
        player = ExoPlayer.Builder(this, factory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(source))
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        val open = PendingIntent.getActivity(this, 0, Intent(this, PlayerActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this, player).setSessionActivity(open).setCallback(callback).build()
        apply(null)
        player.addListener(progress)
        playerPrefs().registerOnSharedPreferenceChangeListener(listener)
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(devices, null)
    }

    private fun apply(key: String?) {
        val prefs = playerPrefs()
        if (key == null || key == "ear") ear.ear = Ear.valueOf(prefs.getString("ear", Ear.BOTH.name)!!)
        if (key == null || key == "solo") {
            val attributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
            // "solo" = never pause or duck because of other apps.
            player.setAudioAttributes(attributes, !prefs.getBoolean("solo", false))
        }
        if (key == null || key == "output") applyOutput()
    }

    private fun applyOutput() {
        val wanted = playerPrefs().getString("output", null)
        val device = getSystemService(AudioManager::class.java)
            .getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { deviceKey(it) == wanted }
        player.setPreferredAudioDevice(device)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        save()
        handler.removeCallbacks(saver)
        playerPrefs().unregisterOnSharedPreferenceChangeListener(listener)
        getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(devices)
        session?.release()
        player.release()
        session = null
        super.onDestroy()
    }

    companion object {
        /** Device ids change after reconnect, so remember type and name. */
        fun deviceKey(d: AudioDeviceInfo) = "${d.type}:${d.productName}"
    }
}
