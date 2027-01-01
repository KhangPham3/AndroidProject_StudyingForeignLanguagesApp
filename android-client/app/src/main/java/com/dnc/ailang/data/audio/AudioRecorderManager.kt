package com.dnc.ailang.data.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt

/**
 * Captures raw PCM 16-bit, Mono, 16,000 Hz audio and emits exact 30ms chunks
 * (960 bytes/chunk) matching the FastAPI WebSocket speech contract.
 */
class AudioRecorderManager(private val context: Context? = null) {
    companion object {
        const val SAMPLE_RATE_HZ = 16000
        const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        // 16000 Hz * 0.030s * 2 bytes/sample = 960 bytes
        const val CHUNK_BYTES_30MS = 960
        private const val MAX_BUFFER_BYTES = 960_000 // ~30 seconds PCM
        private const val SPEECH_ONSET_AMPLITUDE = 0.08f
        private const val SILENCE_THRESHOLD_AMPLITUDE = 0.045f
        private const val REQUIRED_SPEECH_CHUNKS = 4 // ~120ms speech onset
        private const val AUTO_STOP_SILENCE_CHUNKS = 50 // ~1.5s silence after speaking
        private const val MAX_INITIAL_SILENCE_CHUNKS = 100 // ~3.0s if user never speaks
        private const val MAX_TOTAL_CHUNKS = 833 // 25s max utterance
    }

    @Volatile
    private var isRecording = false

    private val bufferLock = Any()
    private val pcmCapture = ByteArrayOutputStream()

    fun getLastRecordedPcm(): ByteArray = synchronized(bufferLock) { pcmCapture.toByteArray() }

    fun clearRecordedPcm() = synchronized(bufferLock) { pcmCapture.reset() }

    @SuppressLint("MissingPermission")
    suspend fun startStreaming(
        autoStopOnSilence: Boolean = true,
        onError: (String) -> Unit = {},
        onAmplitude: (Float) -> Unit = {},
        onAutoStop: () -> Unit = {},
        onChunk: (ByteArray) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val minBufSize = AudioRecord.getMinBufferSize(SAMPLE_RATE_HZ, CHANNEL_CONFIG, AUDIO_FORMAT)
        if (minBufSize <= 0) {
            onError("Thiết bị không hỗ trợ thu âm PCM 16kHz Mono")
            return@withContext
        }
        val bufferSize = maxOf(minBufSize, CHUNK_BYTES_30MS * 8)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE_HZ,
                CHANNEL_CONFIG,
                AUDIO_FORMAT,
                bufferSize,
            )
        } catch (se: SecurityException) {
            onError("Ứng dụng chưa được cấp quyền sử dụng micro.")
            return@withContext
        } catch (iae: IllegalArgumentException) {
            onError("Cấu hình thu âm không được hỗ trợ trên thiết bị này.")
            return@withContext
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { recorder.release() }
            onError("Không thể khởi tạo micro (AudioRecord)")
            return@withContext
        }

        clearRecordedPcm()
        isRecording = true
        val lostAudioFocus = AtomicBoolean(false)
        val audioManager = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val focusRequest = audioManager?.let { mgr ->
            runCatching {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setOnAudioFocusChangeListener { change ->
                        if (change == AudioManager.AUDIOFOCUS_LOSS ||
                            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                        ) {
                            lostAudioFocus.set(true)
                            isRecording = false
                        }
                    }
                    .build()
                mgr.requestAudioFocus(req)
                req
            }.getOrNull()
        }
        val chunkBuffer = ByteArray(CHUNK_BYTES_30MS)
        var filled = 0
        var totalChunks = 0
        var speechChunks = 0
        var hasDetectedSpeech = false
        var trailingSilenceChunks = 0
        var triggeredAutoStop = false

        try {
            try {
                recorder.startRecording()
            } catch (se: SecurityException) {
                onError("Không có quyền truy cập micro để bắt đầu ghi âm.")
                return@withContext
            } catch (ise: IllegalStateException) {
                onError("Micro đang bận bởi ứng dụng khác.")
                return@withContext
            }
            while (coroutineContext.isActive && isRecording) {
                val read = recorder.read(chunkBuffer, filled, CHUNK_BYTES_30MS - filled)
                if (read > 0) {
                    filled += read
                    if (filled == CHUNK_BYTES_30MS) {
                        val copy = chunkBuffer.copyOf()
                        synchronized(bufferLock) {
                            if (pcmCapture.size() + copy.size <= MAX_BUFFER_BYTES) {
                                pcmCapture.write(copy)
                            }
                        }
                        val amp = computeRmsNormalized(copy)
                        onAmplitude(amp)
                        onChunk(copy)
                        filled = 0
                        totalChunks += 1

                        if (autoStopOnSilence) {
                            if (amp >= SPEECH_ONSET_AMPLITUDE) {
                                speechChunks += 1
                                if (speechChunks >= REQUIRED_SPEECH_CHUNKS) {
                                    hasDetectedSpeech = true
                                }
                                trailingSilenceChunks = 0
                            } else if (hasDetectedSpeech && amp < SILENCE_THRESHOLD_AMPLITUDE) {
                                trailingSilenceChunks += 1
                            } else if (hasDetectedSpeech) {
                                trailingSilenceChunks = 0
                            }

                            val silenceDone = hasDetectedSpeech && trailingSilenceChunks >= AUTO_STOP_SILENCE_CHUNKS
                            val noSpeechTimeout = !hasDetectedSpeech && totalChunks >= MAX_INITIAL_SILENCE_CHUNKS
                            val maxLenReached = totalChunks >= MAX_TOTAL_CHUNKS
                            if (silenceDone || noSpeechTimeout || maxLenReached) {
                                triggeredAutoStop = true
                                isRecording = false
                                break
                            }
                        }
                    }
                } else if (read < 0) {
                    onError("Lỗi đọc luồng âm thanh ($read)")
                    break
                }
            }
            if (!triggeredAutoStop && filled > 0) {
                val tail = chunkBuffer.copyOf(filled)
                synchronized(bufferLock) {
                    if (pcmCapture.size() + tail.size <= MAX_BUFFER_BYTES) {
                        pcmCapture.write(tail)
                    }
                }
                onAmplitude(computeRmsNormalized(tail))
                onChunk(tail)
            }
        } finally {
            isRecording = false
            onAmplitude(0f)
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            focusRequest?.let { req ->
                runCatching { audioManager?.abandonAudioFocusRequest(req) }
            }
            if (lostAudioFocus.get()) {
                onError("Ghi âm đã dừng do ứng dụng khác sử dụng âm thanh.")
            } else if (triggeredAutoStop) {
                onAutoStop()
            }
        }
    }

    fun stopStreaming() {
        isRecording = false
    }

    private fun computeRmsNormalized(pcmBytes: ByteArray): Float {
        val sampleCount = pcmBytes.size / 2
        if (sampleCount <= 0) return 0f
        var sumSq = 0.0
        for (i in 0 until sampleCount) {
            val lo = pcmBytes[2 * i].toInt() and 0xFF
            val hi = pcmBytes[2 * i + 1].toInt()
            val sample = (hi shl 8) or lo
            sumSq += sample.toDouble() * sample.toDouble()
        }
        val rms = sqrt(sumSq / sampleCount)
        return (rms / 6000.0).toFloat().coerceIn(0f, 1f)
    }
}
