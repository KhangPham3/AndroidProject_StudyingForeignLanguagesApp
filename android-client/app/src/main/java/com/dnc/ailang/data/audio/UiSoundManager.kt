package com.dnc.ailang.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.dnc.ailang.data.local.UiPreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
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
 * Low-latency UI sound manager backed by SoundPool (pre-synthesized WAV cache on USAGE_MEDIA)
 * with timed AudioTrack fallback, paired with Vibrator/VibratorManager using
 * VibrationAttributes.USAGE_MEDIA (API 33+) and hasAmplitudeControl() awareness.
 */
class UiSoundManager(
    private val context: Context,
    private val preferencesStore: UiPreferencesStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val clipCache = ConcurrentHashMap<UiSoundCue, ShortArray>()
    private val soundIds = ConcurrentHashMap<UiSoundCue, Int>()
    private val loadedIds: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    private val audioTrackSemaphore = Semaphore(2)

    private val soundPool: SoundPool? by lazy {
        runCatching {
            SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .build()
                .apply {
                    setOnLoadCompleteListener { _, sampleId, status ->
                        if (status == 0) {
                            loadedIds.add(sampleId)
                        }
                    }
                }
        }.getOrNull()
    }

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

    init {
        preloadSoundPool()
    }

    private fun preloadSoundPool() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val pool = soundPool ?: return@runCatching
                val dir = File(context.cacheDir, "ui_sfx_v3").apply { mkdirs() }
                UiSoundCue.entries.forEach { cue ->
                    val wavFile = File(dir, "${cue.name.lowercase()}.wav")
                    if (!wavFile.exists() || wavFile.length() <= 44L) {
                        val samples = clipCache.getOrPut(cue) { synthesizeWithTail(cue) }
                        writeWavFile(wavFile, samples, SAMPLE_RATE)
                    }
                    val id = pool.load(wavFile.absolutePath, 1)
                    if (id > 0) {
                        soundIds[cue] = id
                    }
                }
            }
        }
    }

    fun isSoundEnabled(): Boolean = preferencesStore.preferences.value.soundEffectsEnabled

    fun isHapticsEnabled(): Boolean = preferencesStore.preferences.value.hapticsEnabled

    fun play(cue: UiSoundCue, forcePlay: Boolean = false) {
        if (!forcePlay && !preferencesStore.preferences.value.soundEffectsEnabled) return
        val pool = soundPool
        val sid = soundIds[cue]
        if (pool != null && sid != null && sid in loadedIds) {
            val streamId = runCatching { pool.play(sid, 0.95f, 0.95f, 1, 0, 1.0f) }.getOrDefault(0)
            if (streamId != 0) return
        }
        scope.launch {
            playAudioTrackFallback(cue)
        }
    }

    fun vibrate(style: UiHapticStyle = UiHapticStyle.TAP, force: Boolean = false) {
        if (!force && !preferencesStore.preferences.value.hapticsEnabled) return
        runCatching {
            val vib = vibrator ?: return@runCatching
            if (!vib.hasVibrator()) return@runCatching
            val hasAmp = vib.hasAmplitudeControl()
            val effect = when (style) {
                UiHapticStyle.TAP -> VibrationEffect.createOneShot(
                    32L,
                    if (hasAmp) 180 else VibrationEffect.DEFAULT_AMPLITUDE,
                )
                UiHapticStyle.TOGGLE -> VibrationEffect.createOneShot(
                    45L,
                    if (hasAmp) 215 else VibrationEffect.DEFAULT_AMPLITUDE,
                )
                UiHapticStyle.HEAVY -> VibrationEffect.createOneShot(
                    70L,
                    if (hasAmp) 255 else VibrationEffect.DEFAULT_AMPLITUDE,
                )
                UiHapticStyle.SUCCESS -> if (hasAmp) {
                    VibrationEffect.createWaveform(
                        longArrayOf(0, 38, 55, 58),
                        intArrayOf(0, 200, 0, 255),
                        -1,
                    )
                } else {
                    VibrationEffect.createWaveform(longArrayOf(0, 38, 55, 58), -1)
                }
                UiHapticStyle.ERROR -> if (hasAmp) {
                    VibrationEffect.createWaveform(
                        longArrayOf(0, 60, 50, 60),
                        intArrayOf(0, 240, 0, 220),
                        -1,
                    )
                } else {
                    VibrationEffect.createWaveform(longArrayOf(0, 60, 50, 60), -1)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_MEDIA)
                    .build()
                vib.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(effect)
            }
        }
    }

    private suspend fun playAudioTrackFallback(cue: UiSoundCue) {
        if (!audioTrackSemaphore.tryAcquire()) return
        try {
            runCatching {
                val samples = clipCache.getOrPut(cue) { synthesizeWithTail(cue) }
                val minBuffer = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(SAMPLE_RATE / 8)
                val bufferSize = maxOf(minBuffer * 2, samples.size * 2, 4096)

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
                    val durationMs = ((samples.size * 1000L) / SAMPLE_RATE) + 140L
                    delay(durationMs)
                } finally {
                    runCatching { track.stop() }
                    runCatching { track.release() }
                }
            }
        } finally {
            audioTrackSemaphore.release()
        }
    }

    private fun writeWavFile(file: File, samples: ShortArray, sampleRate: Int) {
        val dataBytes = samples.size * 2
        val byteData = ByteArray(44 + dataBytes)
        val totalDataLen = 36 + dataBytes
        val byteRate = sampleRate * 2

        fun putAscii(offset: Int, text: String) {
            text.forEachIndexed { idx, ch -> byteData[offset + idx] = ch.code.toByte() }
        }
        fun putIntLE(offset: Int, value: Int) {
            byteData[offset] = (value and 0xFF).toByte()
            byteData[offset + 1] = ((value shr 8) and 0xFF).toByte()
            byteData[offset + 2] = ((value shr 16) and 0xFF).toByte()
            byteData[offset + 3] = ((value shr 24) and 0xFF).toByte()
        }
        fun putShortLE(offset: Int, value: Int) {
            byteData[offset] = (value and 0xFF).toByte()
            byteData[offset + 1] = ((value shr 8) and 0xFF).toByte()
        }

        putAscii(0, "RIFF")
        putIntLE(4, totalDataLen)
        putAscii(8, "WAVE")
        putAscii(12, "fmt ")
        putIntLE(16, 16)
        putShortLE(20, 1) // PCM
        putShortLE(22, 1) // Mono
        putIntLE(24, sampleRate)
        putIntLE(28, byteRate)
        putShortLE(32, 2) // Block align
        putShortLE(34, 16) // Bits per sample
        putAscii(36, "data")
        putIntLE(40, dataBytes)

        var pos = 44
        for (s in samples) {
            val v = s.toInt()
            byteData[pos++] = (v and 0xFF).toByte()
            byteData[pos++] = ((v shr 8) and 0xFF).toByte()
        }

        RandomAccessFile(file, "rw").use { raf ->
            raf.setLength(0)
            raf.write(byteData)
        }
    }

    private fun synthesizeWithTail(cue: UiSoundCue): ShortArray {
        val raw = synthesize(cue)
        val tailSamples = (SAMPLE_RATE * 50) / 1000
        return ShortArray(raw.size + tailSamples).also { out ->
            raw.copyInto(out, 0)
        }
    }

    private fun synthesize(cue: UiSoundCue): ShortArray = when (cue) {
        UiSoundCue.TAP -> renderSweep(
            durationMs = 60,
            startHz = 760.0,
            endHz = 560.0,
            volume = 0.68,
            decay = 28.0,
        )
        UiSoundCue.TAB_SWITCH -> renderSweep(
            durationMs = 70,
            startHz = 560.0,
            endHz = 790.0,
            volume = 0.66,
            decay = 24.0,
        )
        UiSoundCue.TOGGLE -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 587.33, durationMs = 50, volume = 0.68, decay = 18.0),
                ToneNote(freqHz = 880.00, durationMs = 65, volume = 0.74, decay = 18.0),
            ),
            overlapMs = 8,
        )
        UiSoundCue.MIC_START -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 523.25, durationMs = 70, volume = 0.75, decay = 15.0),
                ToneNote(freqHz = 783.99, durationMs = 95, volume = 0.82, decay = 15.0),
            ),
            overlapMs = 12,
        )
        UiSoundCue.MIC_STOP -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 659.25, durationMs = 65, volume = 0.72, decay = 16.0),
                ToneNote(freqHz = 440.00, durationMs = 85, volume = 0.75, decay = 16.0),
            ),
            overlapMs = 10,
        )
        UiSoundCue.SUCCESS -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 523.25, durationMs = 80, volume = 0.72, decay = 16.0),
                ToneNote(freqHz = 659.25, durationMs = 80, volume = 0.76, decay = 16.0),
                ToneNote(freqHz = 783.99, durationMs = 90, volume = 0.80, decay = 15.0),
                ToneNote(freqHz = 1046.50, durationMs = 165, volume = 0.85, decay = 13.0),
            ),
            overlapMs = 18,
        )
        UiSoundCue.ERROR -> renderSequence(
            notes = listOf(
                ToneNote(freqHz = 311.13, durationMs = 100, volume = 0.76, decay = 13.0, harmonic = 0.22),
                ToneNote(freqHz = 246.94, durationMs = 135, volume = 0.76, decay = 13.0, harmonic = 0.18),
            ),
            overlapMs = 10,
            gapMs = 22,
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
        val decay: Double = 18.0,
        val harmonic: Double = 0.16,
    )

    private companion object {
        const val SAMPLE_RATE = 44100
    }
}
