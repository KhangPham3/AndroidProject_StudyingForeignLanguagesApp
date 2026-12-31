package com.dnc.ailang.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.dnc.ailang.data.local.UiPreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class UiSoundCue {
    TAP,
    TAB_SWITCH,
    TOGGLE,
    SUCCESS,
    ERROR,
    MIC_START,
    MIC_STOP,
}

enum class UiHapticStyle {
    TAP,
    TOGGLE,
    HEAVY,
    SUCCESS,
    ERROR,
}

/**
 * Procedural zero-asset UI audio cues synthesized as clean PCM 16-bit 44.1 kHz clips,
 * routed via USAGE_MEDIA + MODE_STREAM for reliable playback across OEM Android builds,
 * paired with real hardware vibrator feedback (independent of system touch-feedback toggles).
 */
class UiSoundManager(
    private val context: Context,
    private val preferencesStore: UiPreferencesStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val clipCache = ConcurrentHashMap<UiSoundCue, ShortArray>()

    private val vibrator: Vibrator? by lazy {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }

    fun isHapticsEnabled(): Boolean = preferencesStore.preferences.value.hapticsEnabled

    fun play(cue: UiSoundCue, forcePlay: Boolean = false) {
        if (!forcePlay && !preferencesStore.preferences.value.soundEffectsEnabled) return
        scope.launch {
            playInternal(cue)
        }
    }

    fun vibrate(style: UiHapticStyle = UiHapticStyle.TAP, force: Boolean = false) {
        if (!force && !preferencesStore.preferences.value.hapticsEnabled) return
        runCatching {
            val vib = vibrator ?: return@runCatching
            if (!vib.hasVibrator()) return@runCatching
            val effect = when (style) {
                UiHapticStyle.TAP -> VibrationEffect.createOneShot(22L, 145)
                UiHapticStyle.TOGGLE -> VibrationEffect.createOneShot(32L, 185)
                UiHapticStyle.HEAVY -> VibrationEffect.createOneShot(55L, 240)
                UiHapticStyle.SUCCESS -> VibrationEffect.createWaveform(
                    longArrayOf(0, 28, 45, 42),
                    intArrayOf(0, 175, 0, 240),
                    -1,
                )
                UiHapticStyle.ERROR -> VibrationEffect.createWaveform(
                    longArrayOf(0, 48, 48, 48),
                    intArrayOf(0, 225, 0, 210),
                    -1,
                )
            }
            vib.vibrate(effect)
        }
    }

    private suspend fun playInternal(cue: UiSoundCue) {
        runCatching {
            val samples = clipCache.getOrPut(cue) { synthesizeWithTail(cue) }
            val minBuffer = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(SAMPLE_RATE / 10)
            val bufferSize = maxOf(minBuffer * 2, 4096)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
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
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            try {
                if (track.state != AudioTrack.STATE_INITIALIZED) return@runCatching
                track.play()
                var offset = 0
                while (offset < samples.size) {
                    val written = track.write(
                        samples,
                        offset,
                        samples.size - offset,
                        AudioTrack.WRITE_BLOCKING,
                    )
                    if (written <= 0) break
                    offset += written
                }
                delay(60L)
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }
    }

    private fun synthesizeWithTail(cue: UiSoundCue): ShortArray {
        val raw = synthesize(cue)
        val tailSamples = (SAMPLE_RATE * 40) / 1000
        return ShortArray(raw.size + tailSamples).also { out ->
            raw.copyInto(out, 0)
        }
    }

    private fun synthesize(cue: UiSoundCue): ShortArray = when (cue) {
        UiSoundCue.TAP -> renderSweep(
            durationMs = 55,
            startHz = 740.0,
            endHz = 560.0,
            volume = 0.58,
            decay = 32.0,
        )
        UiSoundCue.TAB_SWITCH -> renderSweep(
            durationMs = 65,
            startHz = 560.0,
            endHz = 760.0,
            volume = 0.56,
            decay = 28.0,
        )
        UiSoundCue.TOGGLE -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 587.33, durationMs = 45, volume = 0.58, decay = 20.0),
                ToneNote(freqHz = 880.00, durationMs = 55, volume = 0.64, decay = 20.0),
            ),
            overlapMs = 8,
        )
        UiSoundCue.MIC_START -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 523.25, durationMs = 65, volume = 0.65, decay = 16.0),
                ToneNote(freqHz = 783.99, durationMs = 85, volume = 0.72, decay = 16.0),
            ),
            overlapMs = 12,
        )
        UiSoundCue.MIC_STOP -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 659.25, durationMs = 60, volume = 0.62, decay = 18.0),
                ToneNote(freqHz = 440.00, durationMs = 80, volume = 0.65, decay = 18.0),
            ),
            overlapMs = 10,
        )
        UiSoundCue.SUCCESS -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 523.25, durationMs = 75, volume = 0.62, decay = 18.0),
                ToneNote(freqHz = 659.25, durationMs = 75, volume = 0.66, decay = 18.0),
                ToneNote(freqHz = 783.99, durationMs = 85, volume = 0.70, decay = 16.0),
                ToneNote(freqHz = 1046.50, durationMs = 150, volume = 0.75, decay = 14.0),
            ),
            overlapMs = 18,
        )
        UiSoundCue.ERROR -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 311.13, durationMs = 95, volume = 0.65, decay = 14.0, harmonic = 0.22),
                ToneNote(freqHz = 246.94, durationMs = 125, volume = 0.65, decay = 14.0, harmonic = 0.18),
            ),
            overlapMs = 10,
            gapMs = 20,
        )
    }

    private fun renderSweep(
        durationMs: Int,
        startHz: Double,
        endHz: Double,
        volume: Double,
        decay: Double,
    ): ShortArray {
        val count = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / count.coerceAtLeast(1)
            val freq = startHz + (endHz - startHz) * progress
            phase += (2.0 * PI * freq) / SAMPLE_RATE
            val attack = (progress / 0.08).coerceIn(0.0, 1.0)
            val env = attack * exp(-decay * t)
            val sample = (sin(phase) + 0.15 * sin(phase * 2.0)) * volume * env
            out[i] = (sample.coerceIn(-0.98, 0.98) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun renderSequence(
        notes: List<ToneNote>,
        overlapMs: Int = 0,
        gapMs: Int = 0,
    ): ShortArray {
        val stepOffsets = mutableListOf<Int>()
        var cursor = 0
        var totalSamples = 0
        notes.forEachIndexed { idx, note ->
            stepOffsets.add(cursor)
            val len = (SAMPLE_RATE * note.durationMs) / 1000
            totalSamples = maxOf(totalSamples, cursor + len)
            if (idx < notes.lastIndex) {
                cursor += len + ((SAMPLE_RATE * (gapMs - overlapMs)) / 1000)
                if (cursor < 0) cursor = 0
            }
        }
        val mix = DoubleArray(totalSamples)
        notes.forEachIndexed { idx, note ->
            val start = stepOffsets[idx]
            val len = (SAMPLE_RATE * note.durationMs) / 1000
            val phaseStep = (2.0 * PI * note.freqHz) / SAMPLE_RATE
            for (i in 0 until len) {
                val outIdx = start + i
                if (outIdx >= mix.size) break
                val t = i.toDouble() / SAMPLE_RATE
                val progress = i.toDouble() / len.coerceAtLeast(1)
                val attack = (progress / 0.09).coerceIn(0.0, 1.0)
                val release = ((1.0 - progress) / 0.14).coerceIn(0.0, 1.0)
                val env = attack * release * exp(-note.decay * t)
                val phase = phaseStep * i
                mix[outIdx] += (sin(phase) + note.harmonic * sin(phase * 2.0)) * note.volume * env
            }
        }
        return ShortArray(mix.size) { i ->
            (mix[i].coerceIn(-0.98, 0.98) * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private data class ToneNote(
        val freqHz: Double,
        val durationMs: Int,
        val volume: Double,
        val decay: Double = 20.0,
        val harmonic: Double = 0.16,
    )

    private companion object {
        const val SAMPLE_RATE = 44100
    }
}
