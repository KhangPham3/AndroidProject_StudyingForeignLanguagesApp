package com.dnc.ailang.data.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Captures raw PCM 16-bit, Mono, 16,000 Hz audio in 30ms chunks (960 bytes/chunk)
 * matching the FastAPI WebSocket speech contract.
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
    suspend fun startStreaming(onChunk: (ByteArray) -> Unit) = withContext(Dispatchers.IO) {
        val minBufSize = AudioRecord.getMinBufferSize(SAMPLE_RATE_HZ, CHANNEL_CONFIG, AUDIO_FORMAT)
        val bufferSize = maxOf(minBufSize, CHUNK_BYTES_30MS * 4)
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE_HZ,
            CHANNEL_CONFIG,
            AUDIO_FORMAT,
            bufferSize,
        )

        isRecording = true
        val chunkBuffer = ByteArray(CHUNK_BYTES_30MS)
        try {
            recorder.startRecording()
            while (coroutineContext.isActive && isRecording) {
                val read = recorder.read(chunkBuffer, 0, CHUNK_BYTES_30MS)
                if (read > 0) {
                    onChunk(chunkBuffer.copyOf(read))
                }
            }
        } finally {
            isRecording = false
            runCatching { recorder.stop() }
            recorder.release()
        }
    }

    fun stopStreaming() {
        isRecording = false
    }
}
