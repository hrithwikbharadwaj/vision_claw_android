/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.gemini

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.meta.wearable.dat.visionclaw.openclaw.GeminiFunctionCall
import com.meta.wearable.dat.visionclaw.openclaw.GeminiToolCall
import com.meta.wearable.dat.visionclaw.openclaw.GeminiToolCallCancellation
import com.meta.wearable.dat.visionclaw.openclaw.ToolDeclarations
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * Connection state for the Gemini Live WebSocket.
 */
sealed class GeminiConnectionState {
    data object Disconnected : GeminiConnectionState()
    data object Connecting : GeminiConnectionState()
    data object SettingUp : GeminiConnectionState()
    data object Ready : GeminiConnectionState()
    data class Error(val message: String) : GeminiConnectionState()
}

/**
 * WebSocket client for the Gemini Live API.
 *
 * Handles bidirectional communication: sending audio/video frames and receiving
 * audio responses, transcriptions, tool calls, and session events.
 */
class GeminiLiveService {
    companion object {
        private const val TAG = "GeminiLive"
    }

    private val _connectionState = MutableStateFlow<GeminiConnectionState>(GeminiConnectionState.Disconnected)
    val connectionState: StateFlow<GeminiConnectionState> = _connectionState.asStateFlow()

    private val _isModelSpeaking = MutableStateFlow(false)
    val isModelSpeaking: StateFlow<Boolean> = _isModelSpeaking.asStateFlow()

    var onAudioReceived: ((ByteArray) -> Unit)? = null
    var onTurnComplete: (() -> Unit)? = null
    var onInterrupted: (() -> Unit)? = null
    var onDisconnected: ((String?) -> Unit)? = null
    var onInputTranscription: ((String) -> Unit)? = null
    var onOutputTranscription: ((String) -> Unit)? = null
    var onToolCall: ((GeminiToolCall) -> Unit)? = null
    var onToolCallCancellation: ((GeminiToolCallCancellation) -> Unit)? = null

    // Latency tracking
    private var lastUserSpeechEnd: Long = 0
    private var responseLatencyLogged = false

    @Volatile  // Ensures cross-thread visibility between Main and OkHttp threads
    private var webSocket: WebSocket? = null
    private var connectDeferred: CompletableDeferred<Boolean>? = null
    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private var timeoutJob: Job? = null

    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS) // No read timeout for WebSocket
        .connectTimeout(30, TimeUnit.SECONDS)
        .pingInterval(30, TimeUnit.SECONDS) // Keep connection alive (iOS URLSession does this automatically)
        .build()

    suspend fun connect(): Boolean {
        val url = GeminiConfig.websocketUrl() ?: run {
            _connectionState.value = GeminiConnectionState.Error("No API key configured")
            return false
        }

        Log.i(TAG, "Connecting to Gemini Live API...")
        _connectionState.value = GeminiConnectionState.Connecting

        val deferred = CompletableDeferred<Boolean>()
        connectDeferred = deferred

        val request = Request.Builder()
            .url(url)
            .build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.i(TAG, "WebSocket opened, sending setup message...")
                // Send setup immediately on OkHttp's thread — send() is thread-safe.
                // IMPORTANT: Use the callback parameter `webSocket` directly, NOT the
                // class field. The class field is written on Main thread and may not be
                // visible yet on OkHttp's background thread (Java memory model).
                sendSetupMessage(webSocket)
                scope.launch {
                    _connectionState.value = GeminiConnectionState.SettingUp
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                Log.d(TAG, "<<< recv TEXT (${text.length} chars): ${text.take(200)}")
                scope.launch {
                    handleMessage(text)
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
                val text = bytes.utf8()
                Log.d(TAG, "<<< recv BINARY (${bytes.size} bytes): ${text.take(200)}")
                scope.launch {
                    handleMessage(text)
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                Log.w(TAG, "WebSocket closing: code=$code reason=$reason")
                scope.launch {
                    // Use Error (not Disconnected) so the close reason is visible to the user
                    val msg = "Connection closed (code $code: $reason)"
                    resolveConnect(false)
                    _connectionState.value = GeminiConnectionState.Error(msg)
                    _isModelSpeaking.value = false
                    onDisconnected?.invoke(msg)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val msg = t.localizedMessage ?: "Unknown error"
                Log.e(TAG, "WebSocket failure: $msg", t)
                scope.launch {
                    resolveConnect(false)
                    _connectionState.value = GeminiConnectionState.Error(msg)
                    _isModelSpeaking.value = false
                    onDisconnected?.invoke(msg)
                }
            }
        })

        // Timeout after 30 seconds
        timeoutJob = scope.launch {
            delay(30_000)
            if (_connectionState.value is GeminiConnectionState.Connecting ||
                _connectionState.value is GeminiConnectionState.SettingUp
            ) {
                Log.w(TAG, "Connection timed out after 30s (state: ${_connectionState.value})")
                resolveConnect(false)
                _connectionState.value = GeminiConnectionState.Error("Connection timed out")
            }
        }

        return deferred.await()
    }

    fun disconnect() {
        timeoutJob?.cancel()
        timeoutJob = null
        webSocket?.close(1000, null)
        webSocket = null
        onToolCall = null
        onToolCallCancellation = null
        _connectionState.value = GeminiConnectionState.Disconnected
        _isModelSpeaking.value = false
        resolveConnect(false)
    }

    fun sendAudio(data: ByteArray) {
        if (_connectionState.value != GeminiConnectionState.Ready) return
        val base64 = Base64.encodeToString(data, Base64.NO_WRAP)
        val json = JSONObject().apply {
            put("realtimeInput", JSONObject().apply {
                put("audio", JSONObject().apply {
                    put("mimeType", "audio/pcm;rate=${GeminiConfig.INPUT_AUDIO_SAMPLE_RATE}")
                    put("data", base64)
                })
            })
        }
        webSocket?.send(json.toString())
    }

    fun sendVideoFrame(bitmap: Bitmap) {
        if (_connectionState.value != GeminiConnectionState.Ready) return
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, GeminiConfig.VIDEO_JPEG_QUALITY, stream)
        val jpegData = stream.toByteArray()
        val base64 = Base64.encodeToString(jpegData, Base64.NO_WRAP)
        val json = JSONObject().apply {
            put("realtimeInput", JSONObject().apply {
                put("video", JSONObject().apply {
                    put("mimeType", "image/jpeg")
                    put("data", base64)
                })
            })
        }
        webSocket?.send(json.toString())
    }

    fun sendToolResponse(response: JSONObject) {
        webSocket?.send(response.toString())
    }

    // -- Private --

    private fun resolveConnect(success: Boolean) {
        connectDeferred?.let {
            if (it.isActive) it.complete(success)
        }
        connectDeferred = null
    }

    /**
     * Build and send the setup message. [ws] should be the WebSocket instance
     * from the onOpen callback to avoid cross-thread visibility issues.
     */
    private fun sendSetupMessage(ws: WebSocket) {
        Log.i(TAG, "Building setup message for model: ${GeminiConfig.MODEL}")
        val setupContent = JSONObject().apply {
            put("model", GeminiConfig.MODEL)

            put("generationConfig", JSONObject().apply {
                put("responseModalities", JSONArray().put("AUDIO"))
                put("thinkingConfig", JSONObject().apply {
                    put("thinkingBudget", 0)
                })
            })

            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().apply {
                    put("text", GeminiConfig.SYSTEM_INSTRUCTION)
                }))
            })

            put("tools", JSONArray().put(JSONObject().apply {
                put("functionDeclarations", ToolDeclarations.allDeclarationsJson())
            }))

            put("realtimeInputConfig", JSONObject().apply {
                put("automaticActivityDetection", JSONObject().apply {
                    put("disabled", false)
                    put("startOfSpeechSensitivity", "START_SENSITIVITY_HIGH")
                    put("endOfSpeechSensitivity", "END_SENSITIVITY_LOW")
                    put("silenceDurationMs", 500)
                    put("prefixPaddingMs", 40)
                })
                put("activityHandling", "START_OF_ACTIVITY_INTERRUPTS")
                put("turnCoverage", "TURN_INCLUDES_ALL_INPUT")
            })

            put("inputAudioTranscription", JSONObject())
            put("outputAudioTranscription", JSONObject())
        }

        val setup = JSONObject().put("setup", setupContent)
        // Android's JSONObject escapes "/" as "\/" which is valid JSON but differs
        // from Swift's JSONSerialization output. Remove the escaping to match exactly.
        val jsonStr = setup.toString().replace("\\/", "/")
        Log.i(TAG, ">>> FULL setup JSON: $jsonStr")
        val sent = ws.send(jsonStr)
        Log.i(TAG, "Setup message sent: $sent")
        if (!sent) {
            Log.e(TAG, "FAILED to enqueue setup message — WebSocket may already be closing")
        }
    }

    private fun handleMessage(text: String) {
        val json = try {
            JSONObject(text)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse message as JSON: ${text.take(200)}")
            return
        }

        // Setup complete
        if (json.has("setupComplete")) {
            Log.i(TAG, "Received setupComplete — connection ready")
            _connectionState.value = GeminiConnectionState.Ready
            resolveConnect(true)
            timeoutJob?.cancel()
            return
        }

        // Session resumption update (safe to ignore but don't treat as unknown)
        if (json.has("sessionResumptionUpdate")) {
            Log.d(TAG, "Received sessionResumptionUpdate")
            return
        }

        // GoAway - server will close soon
        if (json.has("goAway")) {
            val goAway = json.optJSONObject("goAway")
            val timeLeft = goAway?.optJSONObject("timeLeft")
            val seconds = timeLeft?.optInt("seconds", 0) ?: 0
            _connectionState.value = GeminiConnectionState.Disconnected
            _isModelSpeaking.value = false
            onDisconnected?.invoke("Server closing (time left: ${seconds}s)")
            return
        }

        // Tool call from model
        GeminiToolCall.fromJson(json)?.let { toolCall ->
            Log.i(TAG, "Tool call received: ${toolCall.functionCalls.size} function(s)")
            onToolCall?.invoke(toolCall)
            return
        }

        // Tool call cancellation
        GeminiToolCallCancellation.fromJson(json)?.let { cancellation ->
            Log.i(TAG, "Tool call cancellation: ${cancellation.ids.joinToString(", ")}")
            onToolCallCancellation?.invoke(cancellation)
            return
        }

        // Server content
        val serverContent = json.optJSONObject("serverContent")
        if (serverContent == null) {
            // Catch-all: log any unrecognized message so we can diagnose issues
            Log.w(TAG, "Unrecognized message keys: ${json.keys().asSequence().toList()}")
            return
        }

        // Interrupted
        if (serverContent.optBoolean("interrupted", false)) {
            _isModelSpeaking.value = false
            onInterrupted?.invoke()
            return
        }

        // Model turn with audio data
        val modelTurn = serverContent.optJSONObject("modelTurn")
        if (modelTurn != null) {
            val parts = modelTurn.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.getJSONObject(i)
                    val inlineData = part.optJSONObject("inlineData")
                    if (inlineData != null) {
                        val mimeType = inlineData.optString("mimeType", "")
                        if (mimeType.startsWith("audio/pcm")) {
                            val base64Data = inlineData.optString("data", "")
                            if (base64Data.isNotEmpty()) {
                                val audioData = Base64.decode(base64Data, Base64.DEFAULT)
                                if (!_isModelSpeaking.value) {
                                    _isModelSpeaking.value = true
                                    // Log latency
                                    if (lastUserSpeechEnd > 0 && !responseLatencyLogged) {
                                        val latency = System.currentTimeMillis() - lastUserSpeechEnd
                                        Log.i(TAG, "[Latency] ${latency}ms (user speech end -> first audio)")
                                        responseLatencyLogged = true
                                    }
                                }
                                onAudioReceived?.invoke(audioData)
                            }
                        }
                    }
                    val textContent = part.optString("text", "")
                    if (textContent.isNotEmpty()) {
                        Log.i(TAG, textContent)
                    }
                }
            }
        }

        // Turn complete
        if (serverContent.optBoolean("turnComplete", false)) {
            _isModelSpeaking.value = false
            responseLatencyLogged = false
            onTurnComplete?.invoke()
        }

        // Input transcription
        val inputTranscription = serverContent.optJSONObject("inputTranscription")
        if (inputTranscription != null) {
            val transcriptText = inputTranscription.optString("text", "")
            if (transcriptText.isNotEmpty()) {
                Log.i(TAG, "You: $transcriptText")
                lastUserSpeechEnd = System.currentTimeMillis()
                responseLatencyLogged = false
                onInputTranscription?.invoke(transcriptText)
            }
        }

        // Output transcription
        val outputTranscription = serverContent.optJSONObject("outputTranscription")
        if (outputTranscription != null) {
            val transcriptText = outputTranscription.optString("text", "")
            if (transcriptText.isNotEmpty()) {
                Log.i(TAG, "AI: $transcriptText")
                onOutputTranscription?.invoke(transcriptText)
            }
        }
    }
}
