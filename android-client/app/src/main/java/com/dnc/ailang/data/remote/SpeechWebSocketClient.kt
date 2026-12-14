package com.dnc.ailang.data.remote

import com.dnc.ailang.domain.model.PhonemeColor
import com.dnc.ailang.domain.model.PhonemeDiagnostic
import com.dnc.ailang.domain.model.SpeechAssessmentResult
import com.dnc.ailang.domain.model.SpeechScores
import com.google.gson.Gson
import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString

class SpeechWebSocketClient(
    private val okHttpClient: OkHttpClient,
    private val wsBaseUrl: String,
    private val gson: Gson = Gson(),
) {
    private var webSocket: WebSocket? = null

    interface Listener {
        fun onPartialTranscript(text: String)
        fun onFinalAssessment(result: SpeechAssessmentResult)
        fun onError(message: String)
    }

    fun connect(itemId: String, jwtToken: String, listener: Listener) {
        val url = "${wsBaseUrl.trimEnd('/')}/ws/v1/speech/assess/$itemId?token=$jwtToken"
        val request = Request.Builder().url(url).build()
        webSocket = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching {
                        val root = JsonParser.parseString(text).asJsonObject
                        when (root.get("type")?.asString) {
                            "partial" -> {
                                listener.onPartialTranscript(root.get("text")?.asString ?: "")
                            }
                            "final" -> {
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
                                        assessmentId = root.get("assessment_id").asString,
                                        scores = scores,
                                        phonemes = phonemes,
                                        nextDueDate = root.get("next_due_date")?.takeIf { !it.isJsonNull }?.asString,
                                    )
                                )
                            }
                        }
                    }.onFailure { err ->
                        listener.onError(err.message ?: "Failed to parse WebSocket response")
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    listener.onError(t.message ?: "WebSocket connection failed")
                }
            },
        )
    }

    fun sendPcmChunk(pcm960Bytes: ByteArray) {
        webSocket?.send(pcm960Bytes.toByteString())
    }

    fun sendEndOfStream() {
        webSocket?.send(gson.toJson(mapOf("action" to "END_OF_STREAM")))
    }

    fun close() {
        webSocket?.close(1000, "Client closed")
        webSocket = null
    }
}
