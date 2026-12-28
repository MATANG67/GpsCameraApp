package com.me.gpscam.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaActionSound
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class ShutterSound(val label: String) {
    SILENT("Silent"),
    CLASSIC_DSLR("DSLR"),
    CRISP_CLICK("Crisp"),
    RETRO_FILM("Film"),
    SOFT_GLASS("Glass"),
    PRO_BURST("Burst")
}

/**
 * Lightweight, zero-asset, offline shutter sound engine.
 * Synthesizes crisp camera clicks on a background thread so capture stays instant.
 */
class ShutterSoundPlayer {
    private val executor = Executors.newSingleThreadExecutor()
    private val mediaSound = runCatching {
        MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) }
    }.getOrNull()

    fun play(sound: ShutterSound) {
        if (sound == ShutterSound.SILENT) return
        executor.execute {
            runCatching {
                when (sound) {
                    ShutterSound.SILENT -> Unit
                    ShutterSound.CLASSIC_DSLR -> {
                        if (mediaSound != null) {
                            mediaSound.play(MediaActionSound.SHUTTER_CLICK)
                        } else {
                            playPcm(buildCrispClick())
                        }
                    }
                    ShutterSound.CRISP_CLICK -> playPcm(buildCrispClick())
                    ShutterSound.RETRO_FILM -> playPcm(buildRetroFilm())
                    ShutterSound.SOFT_GLASS -> playPcm(buildSoftGlass())
                    ShutterSound.PRO_BURST -> playPcm(buildProBurst())
                }
            }
        }
    }

    fun release() {
        runCatching { mediaSound?.release() }
        executor.shutdown()
    }

    private fun playPcm(samples: ShortArray) {
        val sampleRate = 44100
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()

        track.write(samples, 0, samples.size)
        track.play()
        val durationMs = (samples.size * 1000L / sampleRate) + 40L
        Thread.sleep(durationMs)
        track.stop()
        track.release()
    }

    private fun buildCrispClick(): ShortArray {
        val sr = 44100
        val count = (sr * 0.055).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            val env = exp(-t * 95.0)
            val noise = (Random.nextDouble() * 2.0 - 1.0) * 0.65
            val snap = sin(2.0 * PI * 1850.0 * t) * 0.35
            out[i] = ((noise + snap) * env * 26000).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun buildRetroFilm(): ShortArray {
        val sr = 44100
        val count = (sr * 0.14).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            val slap1 = exp(-t * 70.0) * (sin(2.0 * PI * 420.0 * t) * 0.55 + (Random.nextDouble() * 2 - 1) * 0.45)
            val t2 = t - 0.048
            val slap2 = if (t2 > 0) {
                exp(-t2 * 85.0) * (sin(2.0 * PI * 1150.0 * t2) * 0.45 + (Random.nextDouble() * 2 - 1) * 0.55)
            } else 0.0
            out[i] = ((slap1 * 0.8 + slap2 * 0.7) * 26000).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun buildSoftGlass(): ShortArray {
        val sr = 44100
        val count = (sr * 0.09).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            val env = exp(-t * 42.0)
            val tone = sin(2.0 * PI * 2100.0 * t) * 0.45 + sin(2.0 * PI * 3150.0 * t) * 0.35
            out[i] = (tone * env * 16000).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun buildProBurst(): ShortArray {
        val sr = 44100
        val count = (sr * 0.038).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            val env = exp(-t * 140.0)
            val noise = (Random.nextDouble() * 2.0 - 1.0) * 0.8
            val click = sin(2.0 * PI * 2800.0 * t) * 0.25
            out[i] = ((noise + click) * env * 28000).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }
}
