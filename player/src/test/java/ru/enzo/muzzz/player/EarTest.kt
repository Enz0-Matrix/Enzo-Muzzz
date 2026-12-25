package ru.enzo.muzzz.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class EarTest {
    private fun run(ear: Ear, channels: Int, vararg samples: Short): ShortArray {
        val p = EarProcessor()
        p.ear = ear
        p.configure(AudioProcessor.AudioFormat(48000, channels, C.ENCODING_PCM_16BIT))
        p.flush()
        val input = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
        samples.forEach { input.putShort(it) }
        input.flip()
        p.queueInput(input)
        val out = p.output
        return ShortArray(out.remaining() / 2) { out.short }
    }

    @Test fun left() = assertArrayEquals(shortArrayOf(200, 0), run(Ear.LEFT, 2, 100, 300))
    @Test fun right() = assertArrayEquals(shortArrayOf(0, 200), run(Ear.RIGHT, 2, 100, 300))
    @Test fun both() = assertArrayEquals(shortArrayOf(100, 300), run(Ear.BOTH, 2, 100, 300))
    @Test fun monoToOneEar() = assertArrayEquals(shortArrayOf(0, 7), run(Ear.RIGHT, 1, 7))
}
