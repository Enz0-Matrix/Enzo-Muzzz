package ru.enzo.muzzz.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

enum class Ear(val title: String) { BOTH("Оба уха"), LEFT("Левое ухо"), RIGHT("Правое ухо") }

/** Mixes stereo to mono and puts it into one ear. Switching takes effect immediately. */
@OptIn(UnstableApi::class)
class EarProcessor : BaseAudioProcessor() {
    @Volatile var ear = Ear.BOTH

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount in 1..2
        if (!supported) return AudioProcessor.AudioFormat.NOT_SET
        return AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val mono = inputAudioFormat.channelCount == 1
        val frames = inputBuffer.remaining() / (if (mono) 2 else 4)
        val out = replaceOutputBuffer(frames * 4)
        val target = ear
        repeat(frames) {
            val l = inputBuffer.short
            val r = if (mono) l else inputBuffer.short
            val mix = ((l + r) / 2).toShort()
            when (target) {
                Ear.BOTH -> out.putShort(l).putShort(r)
                Ear.LEFT -> out.putShort(mix).putShort(0)
                Ear.RIGHT -> out.putShort(0).putShort(mix)
            }
        }
        out.flip()
    }
}
