/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

// VisionClaw Android - Main Activity
//
// Entry point for the VisionClaw Android app. Demonstrates integration of:
// - Meta Wearables DAT SDK for Ray-Ban smart glasses
// - Gemini Live API for real-time voice + vision AI
// - OpenClaw gateway for agentic tool-calling (optional)
// - Phone camera mode for testing without physical glasses

package com.meta.wearable.dat.visionclaw

import android.Manifest.permission.BLUETOOTH
import android.Manifest.permission.BLUETOOTH_CONNECT
import android.Manifest.permission.CAMERA
import android.Manifest.permission.INTERNET
import android.Manifest.permission.RECORD_AUDIO
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.viewModels
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionStatus
import com.meta.wearable.dat.visionclaw.ui.VisionClawApp
import com.meta.wearable.dat.visionclaw.wearables.WearablesViewModel
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MainActivity : ComponentActivity() {
    companion object {
        val PERMISSIONS: Array<String> = arrayOf(
            BLUETOOTH,
            BLUETOOTH_CONNECT,
            INTERNET,
            CAMERA,
            RECORD_AUDIO
        )
    }

    val viewModel: WearablesViewModel by viewModels()

    private var permissionContinuation: CancellableContinuation<PermissionStatus>? = null
    private val permissionMutex = Mutex()

    // Requesting wearable device permissions via the Meta AI app
    private val permissionsResultLauncher =
        registerForActivityResult(Wearables.RequestPermissionContract()) { result ->
            val permissionStatus = result.getOrDefault(PermissionStatus.Denied)
            permissionContinuation?.resume(permissionStatus)
            permissionContinuation = null
        }

    // Convenience method for sequential permission requests
    suspend fun requestWearablesPermission(permission: Permission): PermissionStatus {
        return permissionMutex.withLock {
            suspendCancellableCoroutine { continuation ->
                permissionContinuation = continuation
                continuation.invokeOnCancellation { permissionContinuation = null }
                permissionsResultLauncher.launch(permission)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Request Android permissions, then initialize DAT SDK
        checkPermissions {
            Wearables.initialize(this)
            viewModel.startMonitoring()
        }

        setContent {
            VisionClawApp(
                viewModel = viewModel,
                onRequestWearablesPermission = ::requestWearablesPermission,
            )
        }
    }

    private fun checkPermissions(onPermissionsGranted: () -> Unit) {
        registerForActivityResult(RequestMultiplePermissions()) { permissionsResult ->
            val granted = permissionsResult.entries.all { it.value }
            if (granted) {
                onPermissionsGranted()
            } else {
                viewModel.setRecentError(
                    "Please grant all permissions (Bluetooth, Camera, Microphone, Internet) for VisionClaw to work."
                )
            }
        }.launch(PERMISSIONS)
    }
}
