/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.gemini

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager as SystemAudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Manages audio capture (microphone) and playback (speaker) for Gemini Live.
 *
 * - Input: PCM Int16, 16kHz mono, ~100ms chunks sent to Gemini
 * - Output: PCM Int16, 24kHz mono from Gemini, played through speaker
 */
class AudioManager {
    companion object {
        private const val TAG = "AudioManager"
        // 100ms at 16kHz mono Int16 = 1600 frames * 2 bytes
        private const val MIN_SEND_BYTES = 3200
    }

    var onAudioCaptured: ((ByteArray) -> Unit)? = null

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var captureJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO)
    private var isCapturing = false

    @SuppressLint("MissingPermission")
    fun startCapture(usePhoneMode: Boolean = false) {
        if (isCapturing) return

        try {
            // Set up AudioRecord for microphone capture (PCM 16kHz mono)
            val inputSampleRate = GeminiConfig.INPUT_AUDIO_SAMPLE_RATE
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val audioFormat = AudioFormat.ENCODING_PCM_16BIT
            val minBufferSize = AudioRecord.getMinBufferSize(inputSampleRate, channelConfig, audioFormat)
            val bufferSize = maxOf(minBufferSize, MIN_SEND_BYTES * 4)

            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                inputSampleRate,
                channelConfig,
                audioFormat,
                bufferSize
            )

            // Enable acoustic echo cancellation if available
            if (AcousticEchoCanceler.isAvailable()) {
                audioRecord?.audioSessionId?.let { sessionId ->
                    echoCanceler = AcousticEchoCanceler.create(sessionId)
                    echoCanceler?.enabled = true
                    Log.i(TAG, "AEC enabled (phone mode: $usePhoneMode)")
                }
            }

            // Set up AudioTrack for playback (PCM 24kHz mono)
            val outputSampleRate = GeminiConfig.OUTPUT_AUDIO_SAMPLE_RATE
            val outputChannelConfig = AudioFormat.CHANNEL_OUT_MONO
            val outputMinBuffer = AudioTrack.getMinBufferSize(outputSampleRate, outputChannelConfig, audioFormat)

            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(outputSampleRate)
                        .setChannelMask(outputChannelConfig)
                        .setEncoding(audioFormat)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(outputMinBuffer, outputSampleRate * 2)) // ~1s buffer
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            audioRecord?.startRecording()
            audioTrack?.play()
            isCapturing = true

            Log.i(TAG, "Audio session started: input=${inputSampleRate}Hz, output=${outputSampleRate}Hz, phone=$usePhoneMode")

            // Start capture loop
            captureJob = scope.launch {
                val readBuffer = ByteArray(MIN_SEND_BYTES)
                var accumulated = ByteArray(0)

                while (isActive && isCapturing) {
                    val bytesRead = audioRecord?.read(readBuffer, 0, readBuffer.size) ?: -1
                    if (bytesRead > 0) {
                        accumulated += readBuffer.copyOf(bytesRead)
                        if (accumulated.size >= MIN_SEND_BYTES) {
                            val chunk = accumulated.copyOf()
                            accumulated = ByteArray(0)
                            onAudioCaptured?.invoke(chunk)
                        }
                    }
                }

                // Flush remaining data
                if (accumulated.isNotEmpty()) {
                    onAudioCaptured?.invoke(accumulated)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start audio capture", e)
            throw e
        }
    }

    /**
     * Play PCM Int16 24kHz mono audio data received from Gemini.
     */
    fun playAudio(data: ByteArray) {
        if (!isCapturing || data.isEmpty()) return
        audioTrack?.write(data, 0, data.size)
    }

    /**
     * Stop playback and flush the audio track buffer (used on interruption).
     */
    fun stopPlayback() {
        audioTrack?.let { track ->
            track.pause()
            track.flush()
            track.play()
        }
    }

    /**
     * Stop all audio capture and playback.
     */
    fun stopCapture() {
        if (!isCapturing) return
        isCapturing = false

        captureJob?.cancel()
        captureJob = null

        audioRecord?.let {
            try {
                it.stop()
                it.release()
            } catch (e: Exception) {
                Log.w(TAG, "Error stopping AudioRecord", e)
            }
        }
        audioRecord = null

        echoCanceler?.let {
            it.enabled = false
            it.release()
        }
        echoCanceler = null

        audioTrack?.let {
            try {
                it.stop()
                it.release()
            } catch (e: Exception) {
                Log.w(TAG, "Error stopping AudioTrack", e)
            }
        }
        audioTrack = null

        Log.i(TAG, "Audio session stopped")
    }
}
