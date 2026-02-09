/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.openclaw

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Routes Gemini tool calls to the OpenClaw gateway.
 *
 * Manages in-flight tool calls, supports cancellation when the user interrupts,
 * and builds properly formatted tool response messages for Gemini.
 */
class ToolCallRouter(
    private val bridge: OpenClawBridge
) {
    companion object {
        private const val TAG = "ToolCall"
    }

    private val scope = CoroutineScope(Dispatchers.Main)
    private val inFlightTasks = mutableMapOf<String, Job>()

    /**
     * Route a tool call from Gemini to OpenClaw.
     * Calls [sendResponse] with the JSON to send back as a toolResponse message.
     */
    fun handleToolCall(
        call: GeminiFunctionCall,
        sendResponse: (JSONObject) -> Unit
    ) {
        val callId = call.id
        val callName = call.name

        Log.i(TAG, "Received: $callName (id: $callId) args: ${call.args}")

        val job = scope.launch {
            val taskDesc = call.args["task"]?.toString() ?: call.args.toString()
            val result = bridge.delegateTask(taskDesc, callName)

            if (!isActive) {
                Log.i(TAG, "Task $callId was cancelled, skipping response")
                return@launch
            }

            Log.i(TAG, "Result for $callName (id: $callId): $result")

            val response = buildToolResponse(callId, callName, result)
            sendResponse(response)

            inFlightTasks.remove(callId)
        }

        inFlightTasks[callId] = job
    }

    /**
     * Cancel specific in-flight tool calls (from toolCallCancellation).
     */
    fun cancelToolCalls(ids: List<String>) {
        for (id in ids) {
            inFlightTasks[id]?.let { job ->
                Log.i(TAG, "Cancelling in-flight call: $id")
                job.cancel()
                inFlightTasks.remove(id)
            }
        }
        bridge.setStatus(ToolCallStatus.Cancelled(ids.firstOrNull() ?: "unknown"))
    }

    /**
     * Cancel all in-flight tool calls (on session stop).
     */
    fun cancelAll() {
        for ((id, job) in inFlightTasks) {
            Log.i(TAG, "Cancelling in-flight call: $id")
            job.cancel()
        }
        inFlightTasks.clear()
    }

    private fun buildToolResponse(
        callId: String,
        name: String,
        result: ToolResult
    ): JSONObject {
        return JSONObject().apply {
            put("toolResponse", JSONObject().apply {
                put("functionResponses", JSONArray().put(JSONObject().apply {
                    put("id", callId)
                    put("name", name)
                    put("response", result.toResponseJson())
                }))
            })
        }
    }
}
