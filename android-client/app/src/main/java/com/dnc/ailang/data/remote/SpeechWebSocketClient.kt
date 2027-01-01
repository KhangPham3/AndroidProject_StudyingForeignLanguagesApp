package com.dnc.ailang.data.remote

import com.dnc.ailang.data.local.TokenStore
import com.dnc.ailang.domain.model.PhonemeColor
import com.dnc.ailang.domain.model.PhonemeDiagnostic
import com.dnc.ailang.domain.model.SpeechAssessmentResult
import com.dnc.ailang.domain.model.SpeechScores
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import java.util.concurrent.atomic.AtomicLong

class SpeechWebSocketClient(
    private val okHttpClient: OkHttpClient,
    private val tokenStore: TokenStore,
    private val serverAutoDiscoverer: ServerAutoDiscoverer,
    private val gson: Gson = Gson(),
) {
    @Volatile
    private var webSocket: WebSocket? = null
    private val connectionGen = AtomicLong(0L)
    @Volatile
    private var retryJob: Job? = null

    interface Listener {
        fun onPartialTranscript(text: String)
        fun onFinalAssessment(result: SpeechAssessmentResult)
        fun onError(message: String)
    }

    fun connect(itemId: String, jwtToken: String, listener: Listener) {
        connectPath("/ws/v1/speech/assess/$itemId?token=$jwtToken", listener, remainingRetries = 2)
    }

    fun connectAssignment(assignmentId: String, jwtToken: String, listener: Listener) {
        connectPath("/ws/v1/speech/assess-assignment/$assignmentId?token=$jwtToken", listener, remainingRetries = 2)
    }

    private fun connectPath(relativePath: String, listener: Listener, remainingRetries: Int) {
        close()
        val myGen = connectionGen.incrementAndGet()
        val wsBaseUrl = tokenStore.getWsBaseUrl().trimEnd('/')
        val request = Request.Builder()
            .url("$wsBaseUrl$relativePath")
            .header("Bypass-Tunnel-Reminder", "true")
            .build()
        var receivedFinal = false
        var closedByClient = false
        var opened = false
        var retried = false
        val currentWs = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (myGen != connectionGen.get()) return
                    opened = true
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (myGen != connectionGen.get()) return
                    runCatching {
                        val root = JsonParser.parseString(text).asJsonObject
                        when (root.get("type")?.asString) {
                            "partial" -> {
                                listener.onPartialTranscript(root.get("text")?.asString ?: "")
                            }
                            "final" -> {
                                receivedFinal = true
                                val scoresObj = root.getAsJsonObject("scores")
                                val scores = SpeechScores(
                                    accuracy = scoresObj.get("accuracy").asDouble,
                                    fluency = scoresObj.get("fluency").asDouble,
                                    completeness = scoresObj.get("completeness").asDouble,
                                    prosody = scoresObj.get("prosody").asDouble,
                                    overall = scoresObj.get("overall").asDouble,
                                )
                                val phonemes = root.getAsJsonArray("phonemes").map { elem ->
                                    val obj = elem.asJsonObject
                                    PhonemeDiagnostic(
                                        word = obj.get("word").asString,
                                        expected = obj.get("expected").asString,
                                        actual = obj.get("actual").asString,
                                        gop = obj.get("gop").asDouble,
                                        startTs = obj.get("start_ts").asDouble,
                                        endTs = obj.get("end_ts").asDouble,
                                        color = PhonemeColor.valueOf(obj.get("color").asString),
                                        isError = obj.get("is_error").asBoolean,
                                    )
                                }
                                listener.onFinalAssessment(
                                    SpeechAssessmentResult(
                                        assessmentId = root.get("assessment_id")?.takeIf { !it.isJsonNull }?.asString ?: "",
                                        scores = scores,
                                        phonemes = phonemes,
                                        nextDueDate = root.get("next_due_date")?.takeIf { !it.isJsonNull }?.asString,
                                        submissionId = root.get("submission_id")?.takeIf { !it.isJsonNull }?.asString,
                                        transcript = root.get("transcript")?.takeIf { !it.isJsonNull }?.asString ?: "",
                                        feedbackNote = root.get("feedback_note")?.takeIf { !it.isJsonNull }?.asString,
                                    )
                                )
                            }
                        }
                    }.onFailure { err ->
                        if (myGen == connectionGen.get()) {
                            listener.onError(err.message ?: "Failed to parse WebSocket response")
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (myGen != connectionGen.get()) return
                    if (!receivedFinal && !closedByClient && webSocket === this@SpeechWebSocketClient.webSocket) {
                        val code = response?.code
                        if (remainingRetries > 0 && !opened && !retried) {
                            retried = true
                            retryJob?.cancel()
                            retryJob = CoroutineScope(Dispatchers.IO).launch {
                                if (code in GATEWAY_ERROR_CODES) {
                                    delay(GATEWAY_RETRY_DELAY_MS)
                                }
                                if (myGen != connectionGen.get()) return@launch
                                val recovered = serverAutoDiscoverer.discoverAndSave(forceRefresh = true)
                                if (myGen != connectionGen.get()) return@launch
                                if (recovered != null || code in GATEWAY_ERROR_CODES) {
                                    connectPath(relativePath, listener, remainingRetries = remainingRetries - 1)
                                } else {
                                    listener.onError(formatFailureMessage(code, t))
                                }
                            }
                        } else {
                            listener.onError(formatFailureMessage(code, t))
                        }
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    if (myGen != connectionGen.get()) return
                    closedByClient = true
                    webSocket.close(1000, null)
                }
            },
        )
        webSocket = currentWs
    }

    private fun formatFailureMessage(code: Int?, t: Throwable): String {
        return if (code in GATEWAY_ERROR_CODES) {
            "Máy chủ phát âm tạm gián đoạn ($code). Vui lòng thử lại."
        } else {
            t.message ?: "Không thể kết nối máy chủ phát âm"
        }
    }

    fun sendPcmChunk(pcm960Bytes: ByteArray) {
        webSocket?.send(pcm960Bytes.toByteString())
    }

    fun sendEndOfStream() {
        webSocket?.send(gson.toJson(mapOf("action" to "END_OF_STREAM")))
    }

    fun close() {
        connectionGen.incrementAndGet()
        retryJob?.cancel()
        retryJob = null
        webSocket?.close(1000, "Client closed")
        webSocket = null
    }

    companion object {
        private val GATEWAY_ERROR_CODES = setOf(502, 503, 504)
        private const val GATEWAY_RETRY_DELAY_MS = 1000L
    }
}
