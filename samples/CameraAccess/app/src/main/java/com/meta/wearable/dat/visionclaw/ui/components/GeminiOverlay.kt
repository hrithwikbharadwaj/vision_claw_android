/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meta.wearable.dat.visionclaw.gemini.GeminiConnectionState
import com.meta.wearable.dat.visionclaw.openclaw.ToolCallStatus

@Composable
fun GeminiStatusBar(
    connectionState: GeminiConnectionState,
    modifier: Modifier = Modifier
) {
    val statusColor = when (connectionState) {
        is GeminiConnectionState.Ready -> Color.Green
        is GeminiConnectionState.Connecting, is GeminiConnectionState.SettingUp -> Color.Yellow
        is GeminiConnectionState.Error -> Color.Red
        is GeminiConnectionState.Disconnected -> Color.Gray
    }

    val statusText = when (connectionState) {
        is GeminiConnectionState.Ready -> "AI Active"
        is GeminiConnectionState.Connecting, is GeminiConnectionState.SettingUp -> "Connecting..."
        is GeminiConnectionState.Error -> "Error"
        is GeminiConnectionState.Disconnected -> "Disconnected"
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(statusColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = statusText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White
        )
    }
}

@Composable
fun TranscriptView(
    userText: String,
    aiText: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        if (userText.isNotEmpty()) {
            Text(
                text = userText,
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.7f)
            )
        }
        if (aiText.isNotEmpty()) {
            Text(
                text = aiText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White
            )
        }
    }
}

@Composable
fun ToolCallStatusView(
    status: ToolCallStatus,
    modifier: Modifier = Modifier
) {
    if (status is ToolCallStatus.Idle) return

    val bgColor = when (status) {
        is ToolCallStatus.Executing -> Color.Black.copy(alpha = 0.7f)
        is ToolCallStatus.Completed -> Color.Black.copy(alpha = 0.6f)
        is ToolCallStatus.Failed -> Color.Red.copy(alpha = 0.3f)
        is ToolCallStatus.Cancelled -> Color.Black.copy(alpha = 0.6f)
        is ToolCallStatus.Idle -> Color.Transparent
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(bgColor, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        when (status) {
            is ToolCallStatus.Executing -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
            }
            is ToolCallStatus.Completed -> {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = Color.Green,
                    modifier = Modifier.size(14.dp)
                )
            }
            is ToolCallStatus.Failed -> {
                Icon(
                    Icons.Filled.Error,
                    contentDescription = null,
                    tint = Color.Red,
                    modifier = Modifier.size(14.dp)
                )
            }
            is ToolCallStatus.Cancelled -> {
                Icon(
                    Icons.Filled.Cancel,
                    contentDescription = null,
                    tint = Color.Yellow,
                    modifier = Modifier.size(14.dp)
                )
            }
            is ToolCallStatus.Idle -> { /* handled above */ }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = status.displayText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 1
        )
    }
}

@Composable
fun SpeakingIndicator(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "speaking")

    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        repeat(4) { index ->
            val height by transition.animateFloat(
                initialValue = 6f,
                targetValue = 20f,
                animationSpec = infiniteRepeatable(
                    animation = tween(300, delayMillis = index * 100),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "bar_$index"
            )
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(height.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(Color.White)
            )
        }
    }
}

@Composable
fun SpeakingBadge(modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Icon(
            Icons.Filled.VolumeUp,
            contentDescription = "Speaking",
            tint = Color.White,
            modifier = Modifier.size(14.dp)
        )
        SpeakingIndicator()
    }
}
