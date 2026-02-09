/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.openclaw

import org.json.JSONArray
import org.json.JSONObject

// MARK: - Gemini Tool Call (parsed from server JSON)

data class GeminiFunctionCall(
    val id: String,
    val name: String,
    val args: Map<String, Any>
)

data class GeminiToolCall(
    val functionCalls: List<GeminiFunctionCall>
) {
    companion object {
        fun fromJson(json: JSONObject): GeminiToolCall? {
            val toolCall = json.optJSONObject("toolCall") ?: return null
            val calls = toolCall.optJSONArray("functionCalls") ?: return null

            val functionCalls = mutableListOf<GeminiFunctionCall>()
            for (i in 0 until calls.length()) {
                val call = calls.getJSONObject(i)
                val id = call.optString("id", "") .takeIf { it.isNotEmpty() } ?: continue
                val name = call.optString("name", "").takeIf { it.isNotEmpty() } ?: continue
                val argsJson = call.optJSONObject("args")
                val args = mutableMapOf<String, Any>()
                argsJson?.keys()?.forEach { key ->
                    argsJson.opt(key)?.let { args[key] = it }
                }
                functionCalls.add(GeminiFunctionCall(id, name, args))
            }

            return if (functionCalls.isNotEmpty()) GeminiToolCall(functionCalls) else null
        }
    }
}

// MARK: - Gemini Tool Call Cancellation

data class GeminiToolCallCancellation(
    val ids: List<String>
) {
    companion object {
        fun fromJson(json: JSONObject): GeminiToolCallCancellation? {
            val cancellation = json.optJSONObject("toolCallCancellation") ?: return null
            val idsArray = cancellation.optJSONArray("ids") ?: return null
            val ids = mutableListOf<String>()
            for (i in 0 until idsArray.length()) {
                ids.add(idsArray.getString(i))
            }
            return if (ids.isNotEmpty()) GeminiToolCallCancellation(ids) else null
        }
    }
}

// MARK: - Tool Result

sealed class ToolResult {
    data class Success(val result: String) : ToolResult()
    data class Failure(val error: String) : ToolResult()

    fun toResponseJson(): JSONObject {
        return when (this) {
            is Success -> JSONObject().put("result", result)
            is Failure -> JSONObject().put("error", error)
        }
    }
}

// MARK: - Tool Call Status (for UI)

sealed class ToolCallStatus {
    data object Idle : ToolCallStatus()
    data class Executing(val name: String) : ToolCallStatus()
    data class Completed(val name: String) : ToolCallStatus()
    data class Failed(val name: String, val error: String) : ToolCallStatus()
    data class Cancelled(val name: String) : ToolCallStatus()

    val displayText: String
        get() = when (this) {
            is Idle -> ""
            is Executing -> "Running: $name..."
            is Completed -> "Done: $name"
            is Failed -> "Failed: $name - $error"
            is Cancelled -> "Cancelled: $name"
        }

    val isActive: Boolean
        get() = this is Executing
}

// MARK: - Tool Declarations (for Gemini setup message)

object ToolDeclarations {

    fun allDeclarationsJson(): JSONArray {
        return JSONArray().put(executeDeclaration())
    }

    private fun executeDeclaration(): JSONObject {
        return JSONObject().apply {
            put("name", "execute")
            put(
                "description",
                "Your only way to take action. You have no memory, storage, or ability to do anything on your own " +
                        "-- use this tool for everything: sending messages, searching the web, adding to lists, " +
                        "setting reminders, creating notes, research, drafts, scheduling, smart home control, " +
                        "app interactions, or any request that goes beyond answering a question. When in doubt, use this tool."
            )
            put("parameters", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("task", JSONObject().apply {
                        put("type", "string")
                        put(
                            "description",
                            "Clear, detailed description of what to do. Include all relevant context: names, content, platforms, quantities, etc."
                        )
                    })
                })
                put("required", JSONArray().put("task"))
            })
        }
    }
}
