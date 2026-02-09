/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.wearables

import android.app.Activity
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.selectors.AutoDeviceSelector
import com.meta.wearable.dat.core.selectors.DeviceSelector
import com.meta.wearable.dat.core.types.DeviceIdentifier
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionStatus
import com.meta.wearable.dat.core.types.RegistrationState
import com.meta.wearable.dat.mockdevice.MockDeviceKit
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Primary ViewModel for DAT SDK integration.
 *
 * Manages device registration, permission flows, device discovery,
 * and navigation between registration and streaming states.
 */
class WearablesViewModel(application: Application) : AndroidViewModel(application) {
    companion object {
        private const val TAG = "WearablesVM"
    }

    private val _uiState = MutableStateFlow(WearablesUiState())
    val uiState: StateFlow<WearablesUiState> = _uiState.asStateFlow()

    // AutoDeviceSelector automatically selects the first available wearable device
    val deviceSelector: DeviceSelector = AutoDeviceSelector()
    private var deviceSelectorJob: Job? = null

    private var monitoringStarted = false
    private val deviceMonitoringJobs = mutableMapOf<DeviceIdentifier, Job>()

    fun startMonitoring() {
        if (monitoringStarted) return
        monitoringStarted = true

        // Monitor device selector for active device
        deviceSelectorJob = viewModelScope.launch {
            deviceSelector.activeDevice(Wearables.devices).collect { device ->
                _uiState.update { it.copy(hasActiveDevice = device != null) }
            }
        }

        // Monitor registration state changes
        viewModelScope.launch {
            Wearables.registrationState.collect { value ->
                val previousState = _uiState.value.registrationState
                val showGettingStartedSheet =
                    value is RegistrationState.Registered && previousState is RegistrationState.Registering
                _uiState.update {
                    it.copy(
                        registrationState = value,
                        isGettingStartedSheetVisible = showGettingStartedSheet
                    )
                }
            }
        }

        // Monitor device discovery/connection
        viewModelScope.launch {
            Wearables.devices.collect { value ->
                val hasMockDevices = MockDeviceKit.getInstance(getApplication()).pairedDevices.isNotEmpty()
                _uiState.update {
                    it.copy(
                        devices = value.toList().toImmutableList(),
                        hasMockDevices = hasMockDevices
                    )
                }
                monitorDeviceCompatibility(value)
            }
        }
    }

    private fun monitorDeviceCompatibility(devices: Set<DeviceIdentifier>) {
        // Cancel monitoring jobs for devices that are no longer present
        val removedDevices = deviceMonitoringJobs.keys - devices
        removedDevices.forEach { deviceId ->
            deviceMonitoringJobs[deviceId]?.cancel()
            deviceMonitoringJobs.remove(deviceId)
        }

        // Start monitoring jobs for new devices
        val newDevices = devices - deviceMonitoringJobs.keys
        newDevices.forEach { deviceId ->
            val job = viewModelScope.launch {
                Wearables.devicesMetadata[deviceId]?.collect { metadata ->
                    if (metadata.compatibility ==
                        com.meta.wearable.dat.core.types.DeviceCompatibility.DEVICE_UPDATE_REQUIRED
                    ) {
                        val deviceName = metadata.name.ifEmpty { deviceId }
                        setRecentError("Device '$deviceName' requires an update to work with this app")
                    }
                }
            }
            deviceMonitoringJobs[deviceId] = job
        }
    }

    fun startRegistration(activity: Activity) {
        Wearables.startRegistration(activity)
    }

    fun startUnregistration(activity: Activity) {
        Wearables.startUnregistration(activity)
    }

    fun navigateToStreaming(onRequestWearablesPermission: suspend (Permission) -> PermissionStatus) {
        viewModelScope.launch {
            val permission = Permission.CAMERA
            val result = Wearables.checkPermissionStatus(permission)

            result.onFailure { error, _ ->
                setRecentError("Permission check error: ${error.description}")
                return@launch
            }

            val permissionStatus = result.getOrNull()
            if (permissionStatus == PermissionStatus.Granted) {
                _uiState.update { it.copy(isStreaming = true) }
                return@launch
            }

            // Request permission
            val requestedPermissionStatus = onRequestWearablesPermission(permission)
            when (requestedPermissionStatus) {
                PermissionStatus.Denied -> setRecentError("Permission denied")
                PermissionStatus.Granted -> _uiState.update { it.copy(isStreaming = true) }
            }
        }
    }

    fun navigateToDeviceSelection() {
        _uiState.update { it.copy(isStreaming = false) }
    }

    fun showDebugMenu() {
        _uiState.update { it.copy(isDebugMenuVisible = true) }
    }

    fun hideDebugMenu() {
        _uiState.update { it.copy(isDebugMenuVisible = false) }
    }

    fun clearError() {
        _uiState.update { it.copy(recentError = null) }
    }

    fun setRecentError(error: String) {
        _uiState.update { it.copy(recentError = error) }
    }

    fun showGettingStartedSheet() {
        _uiState.update { it.copy(isGettingStartedSheetVisible = true) }
    }

    fun hideGettingStartedSheet() {
        _uiState.update { it.copy(isGettingStartedSheetVisible = false) }
    }

    override fun onCleared() {
        super.onCleared()
        deviceMonitoringJobs.values.forEach { it.cancel() }
        deviceMonitoringJobs.clear()
        deviceSelectorJob?.cancel()
    }
}
