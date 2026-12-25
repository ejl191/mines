package io.github.ejl191.mines

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

/** PC speaker noises, made on the spot. */
class Sound(private val on: () -> Boolean) {
    private val tick by lazy { track(30, 1000) }
    private val win by lazy { track(90, 523, 659, 784, 1047, 784, 1047) }
    private val lose by lazy { track(70, 220, 185, 156, 131, 110, 92, 78, 65) }
    private val made = mutableListOf<AudioTrack>()

    fun tick() = play { tick }
    fun win() = play { win }
    fun lose() = play { lose }

    // A phone with no free audio should still be able to play the game.
    private fun play(t: () -> AudioTrack) {
        if (!on()) return
        runCatching { t().run { stop(); reloadStaticData(); play() } }
    }

    fun release() = made.forEach { it.release() }

    private fun track(ms: Int, vararg notes: Int): AudioTrack {
        val pcm = square(ms, notes)
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build().also { it.write(pcm, 0, pcm.size); made += it }
    }

    companion object {
        private const val RATE = 22050

        /** Square-wave notes, each [ms] long, fading at the end so they do not click. */
        fun square(ms: Int, notes: IntArray): ShortArray {
            val n = RATE * ms / 1000
            return ShortArray(n * notes.size) { i ->
                val at = i % n
                val high = (at * notes[i / n] * 2L / RATE) % 2 == 0L
                val fade = minOf(1f, (n - at) / (n * 0.2f))
                ((if (high) 3000 else -3000) * fade).toInt().toShort()
            }
        }
    }
}
