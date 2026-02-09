/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.ui

import android.app.Activity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionStatus
import com.meta.wearable.dat.visionclaw.gemini.GeminiSessionViewModel
import com.meta.wearable.dat.visionclaw.stream.StreamViewModel
import com.meta.wearable.dat.visionclaw.wearables.WearablesViewModel

/**
 * Root composable that wires together all VisionClaw screens.
 *
 * Manages navigation between:
 * - HomeScreen (registration)
 * - NonStreamScreen (pre-streaming setup)
 * - StreamScreen (active streaming with Gemini AI)
 */
@Composable
fun VisionClawApp(
    viewModel: WearablesViewModel,
    onRequestWearablesPermission: suspend (Permission) -> PermissionStatus,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = context as? Activity

    val wearablesUiState by viewModel.uiState.collectAsState()
    val geminiVM: GeminiSessionViewModel = viewModel()

    VisionClawTheme {
        if (wearablesUiState.isRegistered) {
            // Registered -- show streaming flow
            val streamVM: StreamViewModel = viewModel(
                factory = StreamViewModel.Factory(
                    application = (context.applicationContext as android.app.Application),
                    wearablesViewModel = viewModel,
                )
            )
            val streamUiState by streamVM.uiState.collectAsState()

            // Wire Gemini VM to stream VM
            LaunchedEffect(Unit) {
                streamVM.geminiSessionVM = geminiVM
                geminiVM.streamingMode = streamUiState.streamingMode
            }

            LaunchedEffect(streamUiState.streamingMode) {
                geminiVM.streamingMode = streamUiState.streamingMode
            }

            if (streamUiState.isStreaming) {
                // Active streaming
                StreamScreen(
                    streamUiState = streamUiState,
                    geminiVM = geminiVM,
                    onStopStreaming = {
                        geminiVM.stopSession()
                        streamVM.stopStream()
                    },
                    onCapturePhoto = { streamVM.capturePhoto() },
                    onToggleGemini = {
                        if (geminiVM.isGeminiActive.value) {
                            geminiVM.stopSession()
                        } else {
                            geminiVM.startSession()
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Photo preview dialog
                val capturedPhoto = streamUiState.capturedPhoto
                if (capturedPhoto != null && streamUiState.isShareDialogVisible) {
                    PhotoPreviewScreen(
                        photo = capturedPhoto,
                        onShare = { streamVM.sharePhoto(capturedPhoto) },
                        onDismiss = { streamVM.dismissPhotoPreview() }
                    )
                }
            } else {
                // Pre-streaming setup
                NonStreamScreen(
                    streamUiState = streamUiState,
                    wearablesUiState = wearablesUiState,
                    onStartStreaming = {
                        viewModel.navigateToStreaming(onRequestWearablesPermission)
                    },
                    onStartPhone = {
                        streamVM.startPhoneSession(lifecycleOwner)
                    },
                    onDisconnect = {
                        activity?.let { viewModel.startUnregistration(it) }
                    },
                    showGettingStartedSheet = wearablesUiState.isGettingStartedSheetVisible,
                    onDismissGettingStartedSheet = { viewModel.hideGettingStartedSheet() }
                )

                // Listen for streaming navigation from WearablesVM
                LaunchedEffect(wearablesUiState.isStreaming) {
                    if (wearablesUiState.isStreaming) {
                        streamVM.startStream()
                    }
                }
            }

            // Stream error dialog
            if (streamUiState.showError) {
                AlertDialog(
                    onDismissRequest = { streamVM.dismissError() },
                    title = { Text("Error") },
                    text = { Text(streamUiState.errorMessage) },
                    confirmButton = {
                        TextButton(onClick = { streamVM.dismissError() }) {
                            Text("OK")
                        }
                    }
                )
            }
        } else {
            // Not registered -- show home/registration screen
            HomeScreen(
                uiState = wearablesUiState,
                onConnectGlasses = {
                    activity?.let { viewModel.startRegistration(it) }
                }
            )
        }

        // Global error dialog
        val error = wearablesUiState.recentError
        if (error != null) {
            AlertDialog(
                onDismissRequest = { viewModel.clearError() },
                title = { Text("Error") },
                text = { Text(error) },
                confirmButton = {
                    TextButton(onClick = { viewModel.clearError() }) {
                        Text("OK")
                    }
                }
            )
        }
    }
}
