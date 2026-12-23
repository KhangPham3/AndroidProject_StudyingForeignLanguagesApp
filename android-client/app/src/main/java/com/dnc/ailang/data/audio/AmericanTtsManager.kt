package com.dnc.ailang.data.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

/**
 * Offline General American English audio playback using Android's built-in TextToSpeech engine.
 * Fails gracefully if no TTS engine is installed on the host device or emulator.
 */
class AmericanTtsManager(context: Context) {

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private var tts: TextToSpeech? = null

    @Volatile
    private var baseSpeechRate: Float = 1.0f

    fun setBaseSpeechRate(rate: Float) {
        baseSpeechRate = rate.coerceIn(0.65f, 1.4f)
    }

    init {
        runCatching {
            var engine: TextToSpeech? = null
            engine = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val langResult = engine?.setLanguage(Locale.US) ?: TextToSpeech.LANG_NOT_SUPPORTED
                    val supported = langResult != TextToSpeech.LANG_MISSING_DATA &&
                        langResult != TextToSpeech.LANG_NOT_SUPPORTED
                    _isReady.value = supported
                } else {
                    _isReady.value = false
                }
            }
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _isSpeaking.value = true
                }

                override fun onDone(utteranceId: String?) {
                    _isSpeaking.value = false
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _isSpeaking.value = false
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    _isSpeaking.value = false
                }
            })
            tts = engine
        }.onFailure {
            _isReady.value = false
            _isSpeaking.value = false
        }
    }

    fun speak(text: String, slow: Boolean = false) {
        val cleanText = text.trim()
        val engine = tts
        if (cleanText.isEmpty() || engine == null || !_isReady.value) {
            _isSpeaking.value = false
            return
        }
        runCatching {
            val targetRate = if (slow) (baseSpeechRate * 0.75f).coerceIn(0.55f, 0.9f) else baseSpeechRate
            engine.setSpeechRate(targetRate)
            val utteranceId = UUID.randomUUID().toString()
            _isSpeaking.value = true
            val res = engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
            if (res == TextToSpeech.ERROR) {
                _isSpeaking.value = false
            }
        }.onFailure {
            _isSpeaking.value = false
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
        _isSpeaking.value = false
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        _isReady.value = false
        _isSpeaking.value = false
    }
}
