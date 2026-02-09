/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.openclaw

import android.util.Log
import com.meta.wearable.dat.visionclaw.gemini.GeminiConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * HTTP client for the OpenClaw gateway.
 *
 * Delegates tasks from Gemini tool calls to OpenClaw via the `/v1/chat/completions` endpoint.
 * Each Gemini session gets a fresh OpenClaw session key for clean context.
 */
class OpenClawBridge {
    companion object {
        private const val TAG = "OpenClaw"
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }

    private val _lastToolCallStatus = MutableStateFlow<ToolCallStatus>(ToolCallStatus.Idle)
    val lastToolCallStatus: StateFlow<ToolCallStatus> = _lastToolCallStatus.asStateFlow()

    private val client = OkHttpClient.Builder()
        .connectTimeout(120, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    private var sessionKey: String = newSessionKey()

    fun resetSession() {
        sessionKey = newSessionKey()
        Log.i(TAG, "New session: $sessionKey")
    }

    private fun newSessionKey(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        val ts = sdf.format(Date())
        return "agent:main:glass:$ts"
    }

    /**
     * Delegate a task to OpenClaw via the chat completions endpoint.
     * Maintains session continuity via the x-openclaw-session-key header.
     */
    suspend fun delegateTask(
        task: String,
        toolName: String = "execute"
    ): ToolResult = withContext(Dispatchers.IO) {
        _lastToolCallStatus.value = ToolCallStatus.Executing(toolName)

        val url = "${GeminiConfig.OPENCLAW_HOST}:${GeminiConfig.OPENCLAW_PORT}/v1/chat/completions"

        val body = JSONObject().apply {
            put("model", "openclaw")
            put("messages", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("content", task)
            }))
            put("stream", false)
        }

        try {
            val request = Request.Builder()
                .url(url)
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("Authorization", "Bearer ${GeminiConfig.OPENCLAW_GATEWAY_TOKEN}")
                .addHeader("Content-Type", "application/json")
                .addHeader("x-openclaw-session-key", sessionKey)
                .build()

            val response = client.newCall(request).execute()
            val responseBody = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                val code = response.code
                Log.w(TAG, "Chat failed: HTTP $code - ${responseBody.take(200)}")
                _lastToolCallStatus.value = ToolCallStatus.Failed(toolName, "HTTP $code")
                return@withContext ToolResult.Failure("Agent returned HTTP $code")
            }

            // Parse response
            try {
                val json = JSONObject(responseBody)
                val choices = json.optJSONArray("choices")
                val first = choices?.optJSONObject(0)
                val message = first?.optJSONObject("message")
                val content = message?.optString("content", null)

                if (content != null) {
                    Log.i(TAG, "Agent result: ${content.take(200)}")
                    _lastToolCallStatus.value = ToolCallStatus.Completed(toolName)
                    return@withContext ToolResult.Success(content)
                }
            } catch (_: Exception) {
                // Fall through to raw response
            }

            Log.i(TAG, "Agent raw: ${responseBody.take(200)}")
            _lastToolCallStatus.value = ToolCallStatus.Completed(toolName)
            ToolResult.Success(responseBody)
        } catch (e: Exception) {
            Log.e(TAG, "Agent error: ${e.localizedMessage}", e)
            _lastToolCallStatus.value = ToolCallStatus.Failed(toolName, e.localizedMessage ?: "Unknown")
            ToolResult.Failure("Agent error: ${e.localizedMessage}")
        }
    }

    fun setStatus(status: ToolCallStatus) {
        _lastToolCallStatus.value = status
    }
}
