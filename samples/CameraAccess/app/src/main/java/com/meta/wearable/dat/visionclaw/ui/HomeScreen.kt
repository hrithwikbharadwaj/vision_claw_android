/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meta.wearable.dat.core.types.RegistrationState
import com.meta.wearable.dat.visionclaw.ui.components.ButtonStyle
import com.meta.wearable.dat.visionclaw.ui.components.CustomButton
import com.meta.wearable.dat.visionclaw.wearables.WearablesUiState

/**
 * Welcome screen that guides users through DAT SDK registration.
 * Shown when the app is not yet registered with Meta AI.
 */
@Composable
fun HomeScreen(
    uiState: WearablesUiState,
    onConnectGlasses: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.weight(1f))

            // App icon placeholder
            Icon(
                Icons.Outlined.CameraAlt,
                contentDescription = "VisionClaw",
                modifier = Modifier.size(120.dp),
                tint = Color.Black
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Feature tips
            HomeTipItem(
                icon = Icons.Outlined.CameraAlt,
                title = "Video Capture",
                description = "Record videos directly from your glasses, from your point of view."
            )
            Spacer(modifier = Modifier.height(12.dp))
            HomeTipItem(
                icon = Icons.Outlined.Headphones,
                title = "Open-Ear Audio",
                description = "Hear notifications while keeping your ears open to the world around you."
            )
            Spacer(modifier = Modifier.height(12.dp))
            HomeTipItem(
                icon = Icons.Outlined.DirectionsWalk,
                title = "Enjoy On-the-Go",
                description = "Stay hands-free while you move through your day. Move freely, stay connected."
            )

            Spacer(modifier = Modifier.weight(1f))

            Text(
                text = "You'll be redirected to the Meta AI app to confirm your connection.",
                fontSize = 14.sp,
                color = Color.Gray,
                modifier = Modifier.padding(horizontal = 12.dp)
            )

            Spacer(modifier = Modifier.height(20.dp))

            val isRegistering = uiState.registrationState is RegistrationState.Registering
            CustomButton(
                title = if (isRegistering) "Connecting..." else "Connect my glasses",
                style = ButtonStyle.PRIMARY,
                isDisabled = isRegistering,
                onClick = onConnectGlasses
            )
        }
    }
}

@Composable
private fun HomeTipItem(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = Color.Black
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.Black
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = description,
                fontSize = 15.sp,
                color = Color.Gray
            )
        }
    }
}
