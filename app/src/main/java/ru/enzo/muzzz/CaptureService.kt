package ru.enzo.muzzz

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.IBinder
import kotlin.concurrent.thread

/** Way B: copy the audio of the chosen apps to the headphone. The originals are muted by appops. */
class CaptureService : Service() {
    @Volatile private var running = false
    private var worker: Thread? = null
    private var projection: MediaProjection? = null

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("c", "Capture", NotificationManager.IMPORTANCE_LOW))
        val note = Notification.Builder(this, "c").setContentTitle("Enzo-Muzzz: перехват включён")
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off).build()
        startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        stopCapture()

        val uids = intent.getIntArrayExtra("uids")!!
        val deviceId = intent.getIntExtra("device", -1)
        val mp = getSystemService(MediaProjectionManager::class.java).getMediaProjection(
            intent.getIntExtra("code", 0), intent.getParcelableExtra("data", Intent::class.java)!!
        )!!
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, null)
        projection = mp

        val config = AudioPlaybackCaptureConfiguration.Builder(mp)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
        uids.forEach { config.addMatchingUid(it) }
        val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
        val record = AudioRecord.Builder().setAudioFormat(format).setBufferSizeInBytes(32768)
            .setAudioPlaybackCaptureConfig(config.build()).build()
        val outFormat = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
        val track = AudioTrack.Builder().setAudioFormat(outFormat)
            .setBufferSizeInBytes(AudioTrack.getMinBufferSize(48000, AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT) * 2)
            .build()
        val device = getSystemService(AudioManager::class.java)
            .getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == deviceId }
        Log.add(this, "capture: preferredDevice=${device?.let { track.setPreferredDevice(it) }}")

        running = true
        worker = thread {
            val buffer = ByteArray(4096)
            record.startRecording()
            track.play()
            while (running) {
                val n = record.read(buffer, 0, buffer.size)
                if (n > 0) track.write(buffer, 0, n) else if (n < 0) break
            }
            record.release()
            track.release()
        }
        return START_NOT_STICKY
    }

    private fun stopCapture() {
        running = false
        worker?.join(1000)
        projection?.stop()
        projection = null
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }
}
