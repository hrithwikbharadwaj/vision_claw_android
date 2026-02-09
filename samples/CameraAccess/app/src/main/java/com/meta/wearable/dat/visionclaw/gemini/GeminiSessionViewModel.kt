/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.gemini

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meta.wearable.dat.visionclaw.openclaw.OpenClawBridge
import com.meta.wearable.dat.visionclaw.openclaw.ToolCallRouter
import com.meta.wearable.dat.visionclaw.openclaw.ToolCallStatus
import com.meta.wearable.dat.visionclaw.stream.StreamingMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * ViewModel managing the Gemini Live session lifecycle.
 *
 * Wires together the Gemini WebSocket service, audio capture/playback,
 * OpenClaw tool calling, and UI state for transcripts and connection status.
 */
class GeminiSessionViewModel : ViewModel() {
    companion object {
        private const val TAG = "GeminiSessionVM"
    }

    private val _isGeminiActive = MutableStateFlow(false)
    val isGeminiActive: StateFlow<Boolean> = _isGeminiActive.asStateFlow()

    private val _connectionState = MutableStateFlow<GeminiConnectionState>(GeminiConnectionState.Disconnected)
    val connectionState: StateFlow<GeminiConnectionState> = _connectionState.asStateFlow()

    private val _isModelSpeaking = MutableStateFlow(false)
    val isModelSpeaking: StateFlow<Boolean> = _isModelSpeaking.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _userTranscript = MutableStateFlow("")
    val userTranscript: StateFlow<String> = _userTranscript.asStateFlow()

    private val _aiTranscript = MutableStateFlow("")
    val aiTranscript: StateFlow<String> = _aiTranscript.asStateFlow()

    private val _toolCallStatus = MutableStateFlow<ToolCallStatus>(ToolCallStatus.Idle)
    val toolCallStatus: StateFlow<ToolCallStatus> = _toolCallStatus.asStateFlow()

    private val geminiService = GeminiLiveService()
    private val openClawBridge = OpenClawBridge()
    private var toolCallRouter: ToolCallRouter? = null
    private val audioManager = AudioManager()
    private var lastVideoFrameTime = 0L
    private var stateObservation: Job? = null

    var streamingMode: StreamingMode = StreamingMode.GLASSES

    fun startSession() {
        if (_isGeminiActive.value) return

        if (!GeminiConfig.isConfigured) {
            _errorMessage.value =
                "Gemini API key not configured. Open GeminiConfig.kt and replace YOUR_GEMINI_API_KEY with your key from https://aistudio.google.com/apikey"
            return
        }

        _isGeminiActive.value = true

        // Wire audio callbacks
        audioManager.onAudioCaptured = onCapture@{ data ->
            // Phone mode: mute mic while model speaks to prevent echo feedback
            if (streamingMode == StreamingMode.PHONE && geminiService.isModelSpeaking.value) return@onCapture
            geminiService.sendAudio(data)
        }

        geminiService.onAudioReceived = { data ->
            audioManager.playAudio(data)
        }

        geminiService.onInterrupted = {
            audioManager.stopPlayback()
        }

        geminiService.onTurnComplete = {
            viewModelScope.launch {
                _userTranscript.value = ""
            }
        }

        geminiService.onInputTranscription = { text ->
            viewModelScope.launch {
                _userTranscript.value += text
                _aiTranscript.value = ""
            }
        }

        geminiService.onOutputTranscription = { text ->
            viewModelScope.launch {
                _aiTranscript.value += text
            }
        }

        // Handle unexpected disconnection (only when already connected)
        geminiService.onDisconnected = { reason ->
            viewModelScope.launch {
                if (!_isGeminiActive.value) return@launch
                // Only show "Connection lost" if we were already past the setup phase.
                // During initial connect, the connect() return path handles the error.
                val wasReady = _connectionState.value == GeminiConnectionState.Ready
                stopSession()
                if (wasReady) {
                    _errorMessage.value = "Connection lost: ${reason ?: "Unknown error"}"
                }
            }
        }

        // New OpenClaw session per Gemini session (fresh context)
        openClawBridge.resetSession()

        // Wire tool call handling
        toolCallRouter = ToolCallRouter(openClawBridge)

        geminiService.onToolCall = { toolCall ->
            viewModelScope.launch {
                for (call in toolCall.functionCalls) {
                    toolCallRouter?.handleToolCall(call) { response ->
                        geminiService.sendToolResponse(response)
                    }
                }
            }
        }

        geminiService.onToolCallCancellation = { cancellation ->
            viewModelScope.launch {
                toolCallRouter?.cancelToolCalls(cancellation.ids)
            }
        }

        // Observe service state
        stateObservation = viewModelScope.launch {
            while (true) {
                delay(100)
                _connectionState.value = geminiService.connectionState.value
                _isModelSpeaking.value = geminiService.isModelSpeaking.value
                _toolCallStatus.value = openClawBridge.lastToolCallStatus.value
            }
        }

        // Connect to Gemini
        viewModelScope.launch {
            // Start audio
            try {
                audioManager.startCapture(usePhoneMode = streamingMode == StreamingMode.PHONE)
            } catch (e: Exception) {
                _errorMessage.value = "Audio setup failed: ${e.localizedMessage}"
                _isGeminiActive.value = false
                return@launch
            }

            // Connect WebSocket and wait for setup
            val setupOk = geminiService.connect()

            if (!setupOk) {
                val msg = when (val state = geminiService.connectionState.value) {
                    is GeminiConnectionState.Error -> state.message
                    else -> "Failed to connect to Gemini"
                }
                _errorMessage.value = msg
                geminiService.disconnect()
                audioManager.stopCapture()
                stateObservation?.cancel()
                stateObservation = null
                _isGeminiActive.value = false
                _connectionState.value = GeminiConnectionState.Disconnected
                return@launch
            }

            Log.i(TAG, "Gemini session started successfully")
        }
    }

    fun stopSession() {
        toolCallRouter?.cancelAll()
        toolCallRouter = null
        audioManager.stopCapture()
        geminiService.disconnect()
        stateObservation?.cancel()
        stateObservation = null
        _isGeminiActive.value = false
        _connectionState.value = GeminiConnectionState.Disconnected
        _isModelSpeaking.value = false
        _userTranscript.value = ""
        _aiTranscript.value = ""
        _toolCallStatus.value = ToolCallStatus.Idle
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun sendVideoFrameIfThrottled(bitmap: Bitmap) {
        if (!_isGeminiActive.value || _connectionState.value != GeminiConnectionState.Ready) return
        val now = System.currentTimeMillis()
        if (now - lastVideoFrameTime < GeminiConfig.VIDEO_FRAME_INTERVAL_MS) return
        lastVideoFrameTime = now
        geminiService.sendVideoFrame(bitmap)
    }

    override fun onCleared() {
        super.onCleared()
        stopSession()
    }
}
