/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meta.wearable.dat.core.types.RegistrationState
import com.meta.wearable.dat.visionclaw.stream.StreamUiState
import com.meta.wearable.dat.visionclaw.ui.components.ButtonStyle
import com.meta.wearable.dat.visionclaw.ui.components.CustomButton
import com.meta.wearable.dat.visionclaw.wearables.WearablesUiState

/**
 * Pre-streaming setup screen. Always shown as the landing screen.
 * When not registered: offers phone camera mode and glasses setup.
 * When registered: offers glasses streaming and phone camera mode.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NonStreamScreen(
    streamUiState: StreamUiState,
    wearablesUiState: WearablesUiState,
    onStartStreaming: () -> Unit,
    onStartPhone: () -> Unit,
    onConnectGlasses: () -> Unit,
    onDisconnect: () -> Unit,
    showGettingStartedSheet: Boolean,
    onDismissGettingStartedSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color.Black
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
        ) {
            // Settings menu
            Box(modifier = Modifier.align(Alignment.End)) {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        Icons.Outlined.Settings,
                        contentDescription = "Settings",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    if (wearablesUiState.isRegistered) {
                        DropdownMenuItem(
                            text = { Text("Disconnect", color = Color.Red) },
                            onClick = {
                                showMenu = false
                                onDisconnect()
                            },
                            enabled = wearablesUiState.registrationState is RegistrationState.Registered
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text("Connect Glasses") },
                            onClick = {
                                showMenu = false
                                onConnectGlasses()
                            },
                            enabled = wearablesUiState.registrationState !is RegistrationState.Registering
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Center content
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Icon(
                    Icons.Outlined.CameraAlt,
                    contentDescription = "VisionClaw",
                    modifier = Modifier.size(120.dp),
                    tint = Color.White
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (wearablesUiState.isRegistered)
                        "Stream Your Glasses Camera"
                    else
                        "Welcome to VisionClaw",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (wearablesUiState.isRegistered)
                        "Tap the Start streaming button to stream video from your glasses or use the camera button to take a photo from your glasses."
                    else
                        "Try the app instantly with your phone camera, or connect your Ray-Ban Meta glasses to stream from your point of view.",
                    fontSize = 15.sp,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // Waiting for device indicator (only relevant after glasses are connected)
            if (wearablesUiState.isRegistered && !wearablesUiState.hasActiveDevice) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 12.dp)
                ) {
                    Icon(
                        Icons.Outlined.HourglassEmpty,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Waiting for an active device",
                        fontSize = 14.sp,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                }
            }

            if (wearablesUiState.isRegistered) {
                // Registered: glasses streaming is primary
                CustomButton(
                    title = "Start on Phone",
                    style = ButtonStyle.SECONDARY,
                    onClick = onStartPhone
                )

                Spacer(modifier = Modifier.height(8.dp))

                CustomButton(
                    title = "Start streaming",
                    style = ButtonStyle.PRIMARY,
                    isDisabled = !wearablesUiState.hasActiveDevice,
                    onClick = onStartStreaming
                )
            } else {
                // Not registered: phone mode is primary, offer glasses setup
                val isRegistering = wearablesUiState.registrationState is RegistrationState.Registering

                CustomButton(
                    title = if (isRegistering) "Connecting..." else "Connect Ray-Ban Glasses",
                    style = ButtonStyle.SECONDARY,
                    isDisabled = isRegistering,
                    onClick = onConnectGlasses
                )

                Spacer(modifier = Modifier.height(8.dp))

                CustomButton(
                    title = "Start on Phone",
                    style = ButtonStyle.PRIMARY,
                    onClick = onStartPhone
                )
            }
        }
    }

    // Getting started bottom sheet
    if (showGettingStartedSheet) {
        ModalBottomSheet(
            onDismissRequest = onDismissGettingStartedSheet,
            sheetState = rememberModalBottomSheetState()
        ) {
            GettingStartedContent(onContinue = onDismissGettingStartedSheet)
        }
    }
}

@Composable
private fun GettingStartedContent(
    onContinue: () -> Unit
) {
    Column(
        modifier = Modifier.padding(24.dp)
    ) {
        Text(
            text = "Getting started",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        Spacer(modifier = Modifier.height(24.dp))

        TipItem("First, VisionClaw needs permission to use your glasses camera.")
        Spacer(modifier = Modifier.height(12.dp))
        TipItem("Capture photos by tapping the camera button.")
        Spacer(modifier = Modifier.height(12.dp))
        TipItem("The capture LED lets others know when you're capturing content or going live.")

        Spacer(modifier = Modifier.height(24.dp))

        CustomButton(
            title = "Continue",
            style = ButtonStyle.PRIMARY,
            onClick = onContinue
        )
    }
}

@Composable
private fun TipItem(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            Icons.Outlined.CameraAlt,
            contentDescription = null,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = text,
            fontSize = 15.sp
        )
    }
}
