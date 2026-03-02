package com.example.liveaudio.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class SharedAudioManager {

    private var audioRecord: AudioRecord? = null
    private var recordingJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO)

    // Audio configuration
    val sampleRate = 16000
    val channelConfig = AudioFormat.CHANNEL_IN_MONO
    val audioFormat = AudioFormat.ENCODING_PCM_16BIT
    val bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)

    private val _audioFlow = MutableSharedFlow<ByteArray>(
        extraBufferCapacity = 64 // Buffer up to 64 packets to handle slow consumers
    )
    val audioFlow: SharedFlow<ByteArray> = _audioFlow

    var isRecording = false
        private set

    @SuppressLint("MissingPermission")
    fun startRecording() {
        if (isRecording) {
            Log.w("SharedAudioManager", "Already recording")
            return
        }

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                audioFormat,
                bufferSize * 2
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                throw IllegalStateException("AudioRecord not initialized properly")
            }

            audioRecord?.startRecording()
            isRecording = true
            Log.d("SharedAudioManager", "AudioRecord started successfully")

            recordingJob = scope.launch {
                val buffer = ByteArray(bufferSize)
                
                try {
                    while (isActive && isRecording && audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        val bytesRead = audioRecord?.read(buffer, 0, buffer.size) ?: 0
                        if (bytesRead > 0) {
                            // Copy the actual read bytes to avoid reusing the same array reference
                            val validData = buffer.copyOf(bytesRead)
                            _audioFlow.tryEmit(validData)
                        }
                    }
                } catch (e: Exception) {
                    Log.e("SharedAudioManager", "Audio read error", e)
                } finally {
                    Log.d("SharedAudioManager", "Audio read loop finished")
                }
            }
        } catch (e: Exception) {
            Log.e("SharedAudioManager", "Failed to start recording", e)
            isRecording = false
            audioRecord?.release()
            audioRecord = null
            throw e
        }
    }

    fun stopRecording() {
        if (!isRecording) return

        Log.d("SharedAudioManager", "Stopping recording")
        isRecording = false
        recordingJob?.cancel()
        recordingJob = null

        audioRecord?.apply {
            if (recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                stop()
            }
            release()
        }
        audioRecord = null
    }
}
