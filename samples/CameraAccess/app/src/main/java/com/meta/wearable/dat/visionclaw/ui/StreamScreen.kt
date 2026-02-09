/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.meta.wearable.dat.visionclaw.gemini.GeminiSessionViewModel
import com.meta.wearable.dat.visionclaw.stream.StreamUiState
import com.meta.wearable.dat.visionclaw.stream.StreamingMode
import com.meta.wearable.dat.visionclaw.ui.components.ButtonStyle
import com.meta.wearable.dat.visionclaw.ui.components.CircleButton
import com.meta.wearable.dat.visionclaw.ui.components.CustomButton
import com.meta.wearable.dat.visionclaw.ui.components.GeminiStatusBar
import com.meta.wearable.dat.visionclaw.ui.components.SpeakingBadge
import com.meta.wearable.dat.visionclaw.ui.components.ToolCallStatusView
import com.meta.wearable.dat.visionclaw.ui.components.TranscriptView

/**
 * Main streaming UI with video display, Gemini overlay, and controls.
 *
 * Shows the live video feed from glasses or phone camera, overlaid with
 * AI connection status, transcripts, tool call status, and control buttons.
 */
@Composable
fun StreamScreen(
    streamUiState: StreamUiState,
    geminiVM: GeminiSessionViewModel,
    onStopStreaming: () -> Unit,
    onCapturePhoto: () -> Unit,
    onToggleGemini: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isGeminiActive by geminiVM.isGeminiActive.collectAsState()
    val connectionState by geminiVM.connectionState.collectAsState()
    val isModelSpeaking by geminiVM.isModelSpeaking.collectAsState()
    val userTranscript by geminiVM.userTranscript.collectAsState()
    val aiTranscript by geminiVM.aiTranscript.collectAsState()
    val toolCallStatus by geminiVM.toolCallStatus.collectAsState()
    val errorMessage by geminiVM.errorMessage.collectAsState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Video backdrop
        val videoFrame = streamUiState.videoFrame
        if (videoFrame != null && streamUiState.hasReceivedFirstFrame) {
            Image(
                bitmap = videoFrame.asImageBitmap(),
                contentDescription = "Camera feed",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            // Loading indicator while waiting for first frame
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Color.White)
            }
        }

        // Gemini overlay
        if (isGeminiActive) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
            ) {
                // Status bar at top
                GeminiStatusBar(connectionState = connectionState)

                Spacer(modifier = Modifier.weight(1f))

                // Transcripts, tool call status, speaking indicator
                Column(
                    modifier = Modifier.padding(bottom = 80.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (userTranscript.isNotEmpty() || aiTranscript.isNotEmpty()) {
                        TranscriptView(
                            userText = userTranscript,
                            aiText = aiTranscript
                        )
                    }

                    ToolCallStatusView(status = toolCallStatus)

                    if (isModelSpeaking) {
                        SpeakingBadge(
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        )
                    }
                }
            }
        }

        // Bottom controls
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Bottom
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Stop streaming button
                Box(modifier = Modifier.weight(1f)) {
                    CustomButton(
                        title = "Stop streaming",
                        style = ButtonStyle.DESTRUCTIVE,
                        onClick = onStopStreaming
                    )
                }

                // Photo button (glasses mode only)
                if (streamUiState.streamingMode == StreamingMode.GLASSES) {
                    CircleButton(
                        icon = Icons.Filled.Camera,
                        onClick = onCapturePhoto
                    )
                }

                // Gemini AI toggle button
                CircleButton(
                    icon = if (isGeminiActive) Icons.Filled.GraphicEq else Icons.Outlined.GraphicEq,
                    text = "AI",
                    onClick = onToggleGemini
                )
            }
        }
    }

    // Gemini error dialog
    if (errorMessage != null) {
        AlertDialog(
            onDismissRequest = { geminiVM.clearError() },
            title = { Text("AI Assistant") },
            text = { Text(errorMessage ?: "") },
            confirmButton = {
                TextButton(onClick = { geminiVM.clearError() }) {
                    Text("OK")
                }
            }
        )
    }
}
