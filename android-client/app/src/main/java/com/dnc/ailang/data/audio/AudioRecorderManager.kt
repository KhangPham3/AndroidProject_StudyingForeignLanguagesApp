package com.dnc.ailang.data.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt

/**
 * Captures raw PCM 16-bit, Mono, 16,000 Hz audio and emits exact 30ms chunks
 * (960 bytes/chunk) matching the FastAPI WebSocket speech contract.
 */
class AudioRecorderManager {
    companion object {
        const val SAMPLE_RATE_HZ = 16000
        const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        // 16000 Hz * 0.030s * 2 bytes/sample = 960 bytes
        const val CHUNK_BYTES_30MS = 960
    }

    @Volatile
    private var isRecording = false

    @SuppressLint("MissingPermission")
    suspend fun startStreaming(
        onError: (String) -> Unit = {},
        onAmplitude: (Float) -> Unit = {},
        onChunk: (ByteArray) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val minBufSize = AudioRecord.getMinBufferSize(SAMPLE_RATE_HZ, CHANNEL_CONFIG, AUDIO_FORMAT)
        if (minBufSize <= 0) {
            onError("Thiết bị không hỗ trợ thu âm PCM 16kHz Mono")
            return@withContext
        }
        val bufferSize = maxOf(minBufSize, CHUNK_BYTES_30MS * 8)
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE_HZ,
            CHANNEL_CONFIG,
            AUDIO_FORMAT,
            bufferSize,
        )

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError("Không thể khởi tạo micro (AudioRecord)")
            return@withContext
        }

        isRecording = true
        val chunkBuffer = ByteArray(CHUNK_BYTES_30MS)
        var filled = 0
        try {
            recorder.startRecording()
            while (coroutineContext.isActive && isRecording) {
                val read = recorder.read(chunkBuffer, filled, CHUNK_BYTES_30MS - filled)
                if (read > 0) {
                    filled += read
                    if (filled == CHUNK_BYTES_30MS) {
                        val copy = chunkBuffer.copyOf()
                        onAmplitude(computeRmsNormalized(copy))
                        onChunk(copy)
                        filled = 0
                    }
                } else if (read < 0) {
                    onError("Lỗi đọc luồng âm thanh ($read)")
                    break
                }
            }
            if (filled > 0) {
                val tail = chunkBuffer.copyOf(filled)
                onAmplitude(computeRmsNormalized(tail))
                onChunk(tail)
            }
        } finally {
            isRecording = false
            onAmplitude(0f)
            runCatching { recorder.stop() }
            recorder.release()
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
