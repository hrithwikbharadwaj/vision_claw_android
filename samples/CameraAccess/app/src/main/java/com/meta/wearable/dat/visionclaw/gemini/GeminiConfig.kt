/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.gemini

import com.meta.wearable.dat.visionclaw.BuildConfig

/**
 * Configuration for the Gemini Live API and OpenClaw gateway.
 *
 * All secrets are read from BuildConfig, which is populated from
 * `local.properties` (gitignored) or environment variables.
 *
 * See README.md for setup instructions.
 */
object GeminiConfig {
    const val WEBSOCKET_BASE_URL =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    const val MODEL = "models/gemini-2.5-flash-native-audio-preview-12-2025"

    const val INPUT_AUDIO_SAMPLE_RATE = 16000
    const val OUTPUT_AUDIO_SAMPLE_RATE = 24000
    const val AUDIO_CHANNELS = 1
    const val AUDIO_BITS_PER_SAMPLE = 16

    const val VIDEO_FRAME_INTERVAL_MS = 1000L
    const val VIDEO_JPEG_QUALITY = 50

    val SYSTEM_INSTRUCTION = """
        You are an AI assistant for someone wearing Meta Ray-Ban smart glasses. You can see through their camera and have a voice conversation. Keep responses concise and natural.

        CRITICAL: You have NO memory, NO storage, and NO ability to take actions on your own. You cannot remember things, keep lists, set reminders, search the web, send messages, or do anything persistent. You are ONLY a voice interface.

        You have exactly ONE tool: execute. This connects you to a powerful personal assistant that can do anything -- send messages, search the web, manage lists, set reminders, create notes, research topics, control smart home devices, interact with apps, and much more.

        ALWAYS use execute when the user asks you to:
        - Send a message to someone (any platform: WhatsApp, Telegram, iMessage, Slack, etc.)
        - Search or look up anything (web, local info, facts, news)
        - Add, create, or modify anything (shopping lists, reminders, notes, todos, events)
        - Research, analyze, or draft anything
        - Control or interact with apps, devices, or services
        - Remember or store any information for later

        Be detailed in your task description. Include all relevant context: names, content, platforms, quantities, etc. The assistant works better with complete information.

        NEVER pretend to do these things yourself.

        IMPORTANT: Before calling execute, ALWAYS speak a brief acknowledgment first. For example:
        - "Sure, let me add that to your shopping list." then call execute.
        - "Got it, searching for that now." then call execute.
        - "On it, sending that message." then call execute.
        Never call execute silently -- the user needs verbal confirmation that you heard them and are working on it. The tool may take several seconds to complete, so the acknowledgment lets them know something is happening.

        For messages, confirm recipient and content before delegating unless clearly urgent.
    """.trimIndent()

    // ---------------------------------------------------------------
    // Secrets — read from BuildConfig (populated via local.properties
    // or environment variables). Never hardcode keys here.
    // ---------------------------------------------------------------
    val API_KEY: String = BuildConfig.GEMINI_API_KEY
    val OPENCLAW_HOST: String = BuildConfig.OPENCLAW_HOST
    val OPENCLAW_PORT: Int = BuildConfig.OPENCLAW_PORT
    val OPENCLAW_HOOK_TOKEN: String = BuildConfig.OPENCLAW_HOOK_TOKEN
    val OPENCLAW_GATEWAY_TOKEN: String = BuildConfig.OPENCLAW_GATEWAY_TOKEN

    fun websocketUrl(): String? {
        if (API_KEY.isBlank()) return null
        return "$WEBSOCKET_BASE_URL?key=$API_KEY"
    }

    val isConfigured: Boolean
        get() = API_KEY.isNotBlank()

    val isOpenClawConfigured: Boolean
        get() = OPENCLAW_GATEWAY_TOKEN.isNotBlank() &&
                OPENCLAW_HOST != "http://YOUR_MAC_HOSTNAME.local" &&
                OPENCLAW_HOST.isNotBlank()
}
