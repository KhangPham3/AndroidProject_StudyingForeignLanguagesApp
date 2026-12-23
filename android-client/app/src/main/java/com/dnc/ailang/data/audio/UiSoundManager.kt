package com.dnc.ailang.data.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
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

/**
 * Procedural zero-asset UI audio cues synthesized as clean PCM 16-bit 44.1 kHz clips.
 * Runs off the main thread and fails silently on headless/audio-less environments.
 */
class UiSoundManager(
    private val preferencesStore: UiPreferencesStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val clipCache = ConcurrentHashMap<UiSoundCue, ShortArray>()

    fun isHapticsEnabled(): Boolean = preferencesStore.preferences.value.hapticsEnabled

    fun play(cue: UiSoundCue, forcePlay: Boolean = false) {
        if (!forcePlay && !preferencesStore.preferences.value.soundEffectsEnabled) return
        scope.launch {
            playInternal(cue)
        }
    }

    private suspend fun playInternal(cue: UiSoundCue) {
        runCatching {
            val samples = clipCache.getOrPut(cue) { synthesize(cue) }
            val byteSize = samples.size * 2
            val minBuffer = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(byteSize)
            val bufferSize = maxOf(byteSize, minBuffer)

            val track = AudioTrack.Builder()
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
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            try {
                if (track.state != AudioTrack.STATE_INITIALIZED) return@runCatching
                track.write(samples, 0, samples.size)
                track.play()
                val durationMs = ((samples.size * 1000L) / SAMPLE_RATE) + 45L
                delay(durationMs)
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }
    }

    private fun synthesize(cue: UiSoundCue): ShortArray = when (cue) {
        UiSoundCue.TAP -> renderSweep(
            durationMs = 45,
            startHz = 660.0,
            endHz = 520.0,
            volume = 0.24,
            decay = 58.0,
        )
        UiSoundCue.TAB_SWITCH -> renderSweep(
            durationMs = 55,
            startHz = 520.0,
            endHz = 680.0,
            volume = 0.22,
            decay = 48.0,
        )
        UiSoundCue.TOGGLE -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 587.33, durationMs = 30, volume = 0.22),
                ToneNote(freqHz = 783.99, durationMs = 35, volume = 0.24),
            ),
            overlapMs = 6,
        )
        UiSoundCue.MIC_START -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 523.25, durationMs = 50, volume = 0.26),
                ToneNote(freqHz = 783.99, durationMs = 65, volume = 0.28),
            ),
            overlapMs = 10,
        )
        UiSoundCue.MIC_STOP -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 659.25, durationMs = 45, volume = 0.24),
                ToneNote(freqHz = 440.0, durationMs = 60, volume = 0.22),
            ),
            overlapMs = 8,
        )
        UiSoundCue.SUCCESS -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 523.25, durationMs = 65, volume = 0.24),
                ToneNote(freqHz = 659.25, durationMs = 65, volume = 0.25),
                ToneNote(freqHz = 783.99, durationMs = 70, volume = 0.27),
                ToneNote(freqHz = 1046.50, durationMs = 120, volume = 0.30, decay = 18.0),
            ),
            overlapMs = 18,
        )
        UiSoundCue.ERROR -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 311.13, durationMs = 75, volume = 0.25, harmonic = 0.22),
                ToneNote(freqHz = 261.63, durationMs = 95, volume = 0.25, harmonic = 0.18),
            ),
            overlapMs = 12,
            gapMs = 18,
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
        val decay: Double = 24.0,
        val harmonic: Double = 0.16,
    )

    private companion object {
        const val SAMPLE_RATE = 44100
    }
}
