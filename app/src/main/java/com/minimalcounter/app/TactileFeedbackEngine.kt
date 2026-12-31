package com.minimalcounter.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.Collections
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SAMPLE_RATE = 44100
private const val ATTACK_SECONDS = 0.006
private const val ENVELOPE_FLOOR = 0.0001
private const val PCM_AMPLITUDE_SCALE = 4.0

internal fun synthesizeSineTonePcm(
    frequencyHz: Float,
    durationMs: Int,
    gainPeak: Float,
    sampleRate: Int = SAMPLE_RATE,
): ShortArray {
    val toneSamples = (sampleRate * durationMs) / 1000
    val silenceSamples = sampleRate / 100
    val pcm = ShortArray(toneSamples + silenceSamples)

    if (toneSamples <= 0 || gainPeak <= 0f) return pcm

    val durationSec = durationMs / 1000.0
    val peak = gainPeak.toDouble()
    val decayDuration = (durationSec - ATTACK_SECONDS).coerceAtLeast(0.001)
    val twoPiFreq = 2.0 * PI * frequencyHz.toDouble()

    for (i in 0 until toneSamples) {
        val t = i.toDouble() / sampleRate.toDouble()
        val gain = if (t <= ATTACK_SECONDS) {
            ENVELOPE_FLOOR * (peak / ENVELOPE_FLOOR).pow(t / ATTACK_SECONDS)
        } else {
            val decayRatio = ((t - ATTACK_SECONDS) / decayDuration).coerceIn(0.0, 1.0)
            peak * (ENVELOPE_FLOOR / peak).pow(decayRatio)
        }
        val sample = sin(twoPiFreq * t) * gain * PCM_AMPLITUDE_SCALE
        pcm[i] = (sample.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
    }

    return pcm
}

class TactileFeedbackEngine(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeTracks: MutableSet<AudioTrack> = Collections.synchronizedSet(mutableSetOf())
    private val vibrator: Vibrator? = resolveVibrator(context.applicationContext)

    fun playHoldStart() {
        triggerOneShotHaptic(12L)
        playMinimalTone(frequencyHz = 260f, durationMs = 40, gainPeak = 0.025f)
    }

    fun playHoldSecond(second: Int) {
        triggerOneShotHaptic(10L)
        playMinimalTone(frequencyHz = 320f + second * 42f, durationMs = 40, gainPeak = 0.028f)
    }

    fun playHoldComplete() {
        triggerWaveformHaptic(longArrayOf(0L, 24L, 45L, 24L))
        playMinimalTone(frequencyHz = 660f, durationMs = 70, gainPeak = 0.038f)
        scope.launch {
            delay(75L)
            playToneInternal(frequencyHz = 880f, durationMs = 100, gainPeak = 0.035f)
        }
    }

    fun playConfirm() {
        triggerOneShotHaptic(20L)
        playMinimalTone(frequencyHz = 740f, durationMs = 90, gainPeak = 0.040f)
    }

    fun playCancel() {
        triggerOneShotHaptic(8L)
        playMinimalTone(frequencyHz = 240f, durationMs = 45, gainPeak = 0.025f)
    }

    fun playBackTap() {
        triggerOneShotHaptic(10L)
        playMinimalTone(frequencyHz = 280f, durationMs = 40, gainPeak = 0.025f)
    }

    fun release() {
        scope.cancel()
        val snapshot = synchronized(activeTracks) {
            val copy = activeTracks.toList()
            activeTracks.clear()
            copy
        }
        snapshot.forEach { track ->
            releaseTrackSafely(track)
        }
    }

    private fun playMinimalTone(frequencyHz: Float, durationMs: Int, gainPeak: Float) {
        scope.launch {
            playToneInternal(frequencyHz, durationMs, gainPeak)
        }
    }

    private suspend fun playToneInternal(frequencyHz: Float, durationMs: Int, gainPeak: Float) {
        var track: AudioTrack? = null
        try {
            val rawPcm = synthesizeSineTonePcm(
                frequencyHz = frequencyHz,
                durationMs = durationMs,
                gainPeak = gainPeak,
                sampleRate = SAMPLE_RATE,
            )
            val minBufBytes = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            val requiredShorts = if (minBufBytes > 0) (minBufBytes + 1) / 2 else rawPcm.size
            val pcm = if (rawPcm.size < requiredShorts) {
                rawPcm.copyOf(requiredShorts)
            } else {
                rawPcm
            }
            val bufferSizeBytes = pcm.size * 2

            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSizeBytes)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            activeTracks.add(track)
            track.write(pcm, 0, pcm.size)
            track.play()
            delay(durationMs + 60L)
        } catch (_: Throwable) {
            // Audio playback is best-effort tactile feedback.
        } finally {
            if (track != null) {
                activeTracks.remove(track)
                releaseTrackSafely(track)
            }
        }
    }

    private fun releaseTrackSafely(track: AudioTrack) {
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
        } catch (_: Throwable) {
        }
        try {
            track.release()
        } catch (_: Throwable) {
        }
    }

    private fun triggerOneShotHaptic(durationMs: Long) {
        try {
            val v = vibrator ?: return
            if (!v.hasVibrator()) return
            v.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Throwable) {
        }
    }

    private fun triggerWaveformHaptic(timingsMs: LongArray) {
        try {
            val v = vibrator ?: return
            if (!v.hasVibrator()) return
            v.vibrate(VibrationEffect.createWaveform(timingsMs, -1))
        } catch (_: Throwable) {
        }
    }

    private fun resolveVibrator(context: Context): Vibrator? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Throwable) {
            null
        }
    }
}
