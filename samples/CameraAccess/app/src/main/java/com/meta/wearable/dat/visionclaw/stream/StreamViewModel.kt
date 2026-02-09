/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.stream

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.util.Log
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.meta.wearable.dat.camera.StreamSession
import com.meta.wearable.dat.camera.startStreamSession
import com.meta.wearable.dat.camera.types.PhotoData
import com.meta.wearable.dat.camera.types.StreamConfiguration
import com.meta.wearable.dat.camera.types.StreamSessionState
import com.meta.wearable.dat.camera.types.VideoFrame
import com.meta.wearable.dat.camera.types.VideoQuality
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.selectors.DeviceSelector
import com.meta.wearable.dat.visionclaw.gemini.GeminiSessionViewModel
import com.meta.wearable.dat.visionclaw.phone.PhoneCameraManager
import com.meta.wearable.dat.visionclaw.wearables.WearablesViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * ViewModel for managing DAT camera streaming and phone camera mode.
 *
 * Handles video frame processing, photo capture, and integration with
 * the Gemini session for forwarding video frames to the AI.
 */
class StreamViewModel(
    application: Application,
    private val wearablesViewModel: WearablesViewModel,
) : AndroidViewModel(application) {
    companion object {
        private const val TAG = "StreamViewModel"
    }

    private val deviceSelector: DeviceSelector = wearablesViewModel.deviceSelector
    private var streamSession: StreamSession? = null

    private val _uiState = MutableStateFlow(StreamUiState())
    val uiState: StateFlow<StreamUiState> = _uiState.asStateFlow()

    var geminiSessionVM: GeminiSessionViewModel? = null

    private var videoJob: Job? = null
    private var stateJob: Job? = null
    private var phoneCameraManager: PhoneCameraManager? = null

    // -- Glasses Streaming --

    fun startStream() {
        videoJob?.cancel()
        stateJob?.cancel()
        _uiState.update { it.copy(streamingMode = StreamingMode.GLASSES) }

        val session = Wearables.startStreamSession(
            getApplication(),
            deviceSelector,
            StreamConfiguration(videoQuality = VideoQuality.MEDIUM, 24),
        ).also { streamSession = it }

        videoJob = viewModelScope.launch {
            session.videoStream.collect { handleVideoFrame(it) }
        }

        stateJob = viewModelScope.launch {
            session.state.collect { currentState ->
                val prevState = _uiState.value.streamSessionState
                _uiState.update {
                    it.copy(
                        streamSessionState = currentState,
                        streamingStatus = mapSessionState(currentState)
                    )
                }

                // Navigate back when state transitions to STOPPED
                if (currentState != prevState && currentState == StreamSessionState.STOPPED) {
                    stopStream()
                    wearablesViewModel.navigateToDeviceSelection()
                }
            }
        }
    }

    fun stopStream() {
        if (_uiState.value.streamingMode == StreamingMode.PHONE) {
            stopPhoneSession()
            return
        }
        videoJob?.cancel()
        videoJob = null
        stateJob?.cancel()
        stateJob = null
        streamSession?.close()
        streamSession = null
        _uiState.update { StreamUiState() }
    }

    // -- Phone Camera Mode --

    fun startPhoneSession(lifecycleOwner: LifecycleOwner) {
        _uiState.update {
            it.copy(
                streamingMode = StreamingMode.PHONE,
                streamingStatus = StreamingStatus.STREAMING
            )
        }

        val manager = PhoneCameraManager(getApplication())
        manager.onFrameCaptured = { bitmap ->
            _uiState.update {
                it.copy(
                    videoFrame = bitmap,
                    hasReceivedFirstFrame = true
                )
            }
            geminiSessionVM?.sendVideoFrameIfThrottled(bitmap)
        }
        manager.start(lifecycleOwner)
        phoneCameraManager = manager
        Log.i(TAG, "Phone camera mode started")
    }

    private fun stopPhoneSession() {
        phoneCameraManager?.stop()
        phoneCameraManager = null
        _uiState.update { StreamUiState() }
        Log.i(TAG, "Phone camera mode stopped")
    }

    // -- Photo Capture --

    fun capturePhoto() {
        if (_uiState.value.isCapturing) {
            Log.d(TAG, "Photo capture already in progress")
            return
        }

        if (_uiState.value.streamSessionState == StreamSessionState.STREAMING) {
            _uiState.update { it.copy(isCapturing = true) }

            viewModelScope.launch {
                streamSession
                    ?.capturePhoto()
                    ?.onSuccess { photoData ->
                        Log.d(TAG, "Photo capture successful")
                        handlePhotoData(photoData)
                        _uiState.update { it.copy(isCapturing = false) }
                    }
                    ?.onFailure {
                        Log.e(TAG, "Photo capture failed")
                        _uiState.update { it.copy(isCapturing = false) }
                    }
            }
        }
    }

    fun showShareDialog() {
        _uiState.update { it.copy(isShareDialogVisible = true) }
    }

    fun hideShareDialog() {
        _uiState.update { it.copy(isShareDialogVisible = false) }
    }

    fun dismissPhotoPreview() {
        _uiState.update { it.copy(isShareDialogVisible = false, capturedPhoto = null) }
    }

    fun sharePhoto(bitmap: Bitmap) {
        val context = getApplication<Application>()
        val imagesFolder = File(context.cacheDir, "images")
        try {
            imagesFolder.mkdirs()
            val file = File(imagesFolder, "shared_image.png")
            FileOutputStream(file).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, stream)
            }

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(Intent.EXTRA_STREAM, uri)
                type = "image/png"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share Image").apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(chooser)
        } catch (e: IOException) {
            Log.e(TAG, "Failed to share photo", e)
        }
    }

    fun showError(message: String) {
        _uiState.update { it.copy(showError = true, errorMessage = message) }
    }

    fun dismissError() {
        _uiState.update { it.copy(showError = false, errorMessage = "") }
    }

    // -- Private Helpers --

    private fun mapSessionState(state: StreamSessionState): StreamingStatus {
        return when (state) {
            StreamSessionState.STOPPED -> StreamingStatus.STOPPED
            StreamSessionState.STREAMING -> StreamingStatus.STREAMING
            else -> StreamingStatus.WAITING
        }
    }

    private fun handleVideoFrame(videoFrame: VideoFrame) {
        val buffer = videoFrame.buffer
        val dataSize = buffer.remaining()
        val byteArray = ByteArray(dataSize)
        val originalPosition = buffer.position()
        buffer.get(byteArray)
        buffer.position(originalPosition)

        // Convert I420 to NV21
        val nv21 = convertI420toNV21(byteArray, videoFrame.width, videoFrame.height)
        val image = YuvImage(nv21, ImageFormat.NV21, videoFrame.width, videoFrame.height, null)
        val out = ByteArrayOutputStream().use { stream ->
            image.compressToJpeg(Rect(0, 0, videoFrame.width, videoFrame.height), 50, stream)
            stream.toByteArray()
        }

        val bitmap = BitmapFactory.decodeByteArray(out, 0, out.size)
        _uiState.update {
            it.copy(
                videoFrame = bitmap,
                hasReceivedFirstFrame = true
            )
        }

        // Forward to Gemini Live
        geminiSessionVM?.sendVideoFrameIfThrottled(bitmap)
    }

    private fun convertI420toNV21(input: ByteArray, width: Int, height: Int): ByteArray {
        val output = ByteArray(input.size)
        val size = width * height
        val quarter = size / 4
        input.copyInto(output, 0, 0, size) // Y plane
        for (n in 0 until quarter) {
            output[size + n * 2] = input[size + quarter + n] // V first
            output[size + n * 2 + 1] = input[size + n] // U second
        }
        return output
    }

    private fun handlePhotoData(photo: PhotoData) {
        val capturedPhoto = when (photo) {
            is PhotoData.Bitmap -> photo.bitmap
            is PhotoData.HEIC -> {
                val byteArray = ByteArray(photo.data.remaining())
                photo.data.get(byteArray)
                val exifInfo = getExifInfo(byteArray)
                val transform = getTransform(exifInfo)
                decodeHeic(byteArray, transform)
            }
        }
        _uiState.update { it.copy(capturedPhoto = capturedPhoto, isShareDialogVisible = true) }
    }

    private fun decodeHeic(heicBytes: ByteArray, transform: Matrix): Bitmap {
        val bitmap = BitmapFactory.decodeByteArray(heicBytes, 0, heicBytes.size)
        return applyTransform(bitmap, transform)
    }

    private fun getExifInfo(heicBytes: ByteArray): ExifInterface? {
        return try {
            ByteArrayInputStream(heicBytes).use { inputStream -> ExifInterface(inputStream) }
        } catch (e: IOException) {
            Log.w(TAG, "Failed to read EXIF from HEIC", e)
            null
        }
    }

    private fun getTransform(exifInfo: ExifInterface?): Matrix {
        val matrix = Matrix()
        if (exifInfo == null) return matrix
        when (exifInfo.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        }
        return matrix
    }

    private fun applyTransform(bitmap: Bitmap, matrix: Matrix): Bitmap {
        if (matrix.isIdentity) return bitmap
        return try {
            val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (transformed != bitmap) bitmap.recycle()
            transformed
        } catch (e: OutOfMemoryError) {
            Log.e(TAG, "Failed to apply transformation due to memory", e)
            bitmap
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopStream()
        phoneCameraManager?.release()
    }

    class Factory(
        private val application: Application,
        private val wearablesViewModel: WearablesViewModel,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(StreamViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return StreamViewModel(application, wearablesViewModel) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
