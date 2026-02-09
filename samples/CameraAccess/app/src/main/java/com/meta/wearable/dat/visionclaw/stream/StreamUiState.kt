/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.stream

import android.graphics.Bitmap
import com.meta.wearable.dat.camera.types.StreamSessionState

/**
 * Streaming status visible to the UI layer.
 */
enum class StreamingStatus {
    STREAMING,
    WAITING,
    STOPPED
}

/**
 * Whether streaming from glasses or the phone camera.
 */
enum class StreamingMode {
    GLASSES,
    PHONE
}

/**
 * UI state for the streaming session.
 */
data class StreamUiState(
    val streamSessionState: StreamSessionState = StreamSessionState.STOPPED,
    val streamingStatus: StreamingStatus = StreamingStatus.STOPPED,
    val streamingMode: StreamingMode = StreamingMode.GLASSES,
    val videoFrame: Bitmap? = null,
    val hasReceivedFirstFrame: Boolean = false,
    val capturedPhoto: Bitmap? = null,
    val isShareDialogVisible: Boolean = false,
    val isCapturing: Boolean = false,
    val showError: Boolean = false,
    val errorMessage: String = "",
) {
    val isStreaming: Boolean
        get() = streamingStatus != StreamingStatus.STOPPED
}
