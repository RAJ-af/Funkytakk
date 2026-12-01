package com.example.ui.components

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Lightweight synthesized tone generator for Fruit Slice.
 * Strictly OFF by default, zero bundled audio assets, and never alters Agora audio mode/focus.
 */
internal object FruitSliceSoundEffects {
    private const val SAMPLE_RATE = 16_000
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "fruit-slice-sfx").apply { isDaemon = true }
    }

    @Volatile
    private var slicePcm: ShortArray? = null

    @Volatile
    private var comboPcm: ShortArray? = null

    @Volatile
    private var bombPcm: ShortArray? = null

    @Volatile
    private var finishPcm: ShortArray? = null

    fun playSlice(enabled: Boolean, isCombo: Boolean) {
        if (!enabled) return
        executor.execute {
            val samples = if (isCombo) {
                comboPcm ?: buildTone(startHz = 620.0, endHz = 1120.0, durationMs = 75, gain = 0.22).also { comboPcm = it }
            } else {
                slicePcm ?: buildTone(startHz = 440.0, endHz = 780.0, durationMs = 55, gain = 0.20).also { slicePcm = it }
            }
            playPcm(samples)
        }
    }

    fun playBomb(enabled: Boolean) {
        if (!enabled) return
        executor.execute {
            val samples = bombPcm ?: buildTone(startHz = 190.0, endHz = 65.0, durationMs = 135, gain = 0.26).also { bombPcm = it }
            playPcm(samples)
        }
    }

    fun playFinish(enabled: Boolean) {
        if (!enabled) return
        executor.execute {
            val samples = finishPcm ?: buildTone(startHz = 523.0, endHz = 784.0, durationMs = 120, gain = 0.22).also { finishPcm = it }
            playPcm(samples)
        }
    }

    private fun buildTone(startHz: Double, endHz: Double, durationMs: Int, gain: Double): ShortArray {
        val count = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val progress = i.toDouble() / count.coerceAtLeast(1)
            val freq = startHz + (endHz - startHz) * progress
            phase += (2.0 * PI * freq) / SAMPLE_RATE
            val envelope = (1.0 - progress) * exp(-2.2 * progress)
            val sample = (sin(phase) * gain * envelope * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = sample.toShort()
        }
        return out
    }

    private fun playPcm(samples: ShortArray) {
        var track: AudioTrack? = null
        try {
            val byteSize = samples.size * 2
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setSampleRate(SAMPLE_RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            track = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(byteSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(samples, 0, samples.size)
            track.play()
            Thread.sleep(((samples.size * 1000L) / SAMPLE_RATE) + 25L)
        } catch (_: Throwable) {
            // Best-effort optional SFX
        } finally {
            runCatching { track?.stop() }
            runCatching { track?.release() }
        }
    }
}
