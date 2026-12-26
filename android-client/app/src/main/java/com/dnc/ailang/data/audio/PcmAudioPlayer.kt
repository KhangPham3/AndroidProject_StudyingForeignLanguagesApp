package com.dnc.ailang.data.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Plays back raw PCM 16-bit, Mono, 16,000 Hz audio captured by AudioRecorderManager
 * so learners can hear their own pronunciation alongside the native American model.
 */
class PcmAudioPlayer(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var playJob: Job? = null
    private var focusRequest: AudioFocusRequest? = null
    private var noisyReceiverRegistered = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                stop()
            }
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS ||
            focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
        ) {
            stop()
        }
    }

    @Volatile
    private var activeTrack: AudioTrack? = null
    private val playbackGen = AtomicLong(0L)

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    fun play(pcmBytes: ByteArray) {
        if (pcmBytes.size < 320) return
        stop()
        val myGen = playbackGen.incrementAndGet()
        requestAudioFocus()
        registerNoisyReceiver()
        playJob = scope.launch {
            val sampleRate = AudioRecorderManager.SAMPLE_RATE_HZ
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(4096)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: run {
                if (playbackGen.get() == myGen) {
                    abandonAudioFocusAndReceiver()
                }
                return@launch
            }

            if (playbackGen.get() != myGen) {
                runCatching { track.release() }
                return@launch
            }
            activeTrack = track
            _isPlaying.value = true
            try {
                track.play()
                var offset = 0
                val step = 3200 // 100ms chunks
                while (isActive && playbackGen.get() == myGen && offset < pcmBytes.size) {
                    val count = minOf(step, pcmBytes.size - offset)
                    val written = track.write(pcmBytes, offset, count)
                    if (written <= 0) break
                    offset += written
                }
                val durationTailMs = ((minBuf / 2.0) / sampleRate * 1000.0).toLong().coerceIn(80L, 350L)
                kotlinx.coroutines.delay(durationTailMs)
            } catch (_: Throwable) {
                // Stop safely on interruption
            } finally {
                runCatching {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        track.stop()
                    }
                    track.release()
                }
                // Only clean up shared focus/receiver/state if this coroutine still owns playback
                if (playbackGen.get() == myGen) {
                    _isPlaying.value = false
                    if (activeTrack === track) {
                        activeTrack = null
                    }
                    abandonAudioFocusAndReceiver()
                }
            }
        }
    }

    fun stop() {
        playbackGen.incrementAndGet()
        playJob?.cancel()
        playJob = null
        activeTrack?.let { tr ->
            runCatching {
                if (tr.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    tr.pause()
                    tr.flush()
                    tr.stop()
                }
            }
        }
        activeTrack = null
        _isPlaying.value = false
        abandonAudioFocusAndReceiver()
    }

    private fun requestAudioFocus() {
        runCatching {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        }
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        runCatching {
            ContextCompat.registerReceiver(
                context.applicationContext,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            noisyReceiverRegistered = true
        }
    }

    private fun abandonAudioFocusAndReceiver() {
        focusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
            focusRequest = null
        }
        if (noisyReceiverRegistered) {
            runCatching { context.applicationContext.unregisterReceiver(noisyReceiver) }
            noisyReceiverRegistered = false
        }
    }
}
