package com.example.liveaudio.ui.viewmodels

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.liveaudio.audio.SharedAudioManager
import com.example.liveaudio.audio.WavFileWriter
import com.example.liveaudio.data.AppDatabase
import com.example.liveaudio.data.TranscriptionEntity
import com.example.liveaudio.data.TranscriptionRepository
import com.example.liveaudio.data.TranscriptionSource
import com.example.liveaudio.keywords.KeywordTracker
import com.example.liveaudio.transcription.AssemblyAIService
import com.example.liveaudio.transcription.TranscriptionResult
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

class LiveAudioViewModel(application: Application) : AndroidViewModel(application) {

    private val sharedAudioManager = SharedAudioManager()
    private val assemblyAIService = AssemblyAIService()
    private var wavFileWriter: WavFileWriter? = null
    private val repository: TranscriptionRepository

    private val defaultKeywords = listOf("design", "theme", "refactor", "tailwind")
    private val keywordTracker = KeywordTracker(defaultKeywords, caseSensitive = false)

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _transcribedText = MutableStateFlow("")
    val transcribedText: StateFlow<String> = _transcribedText.asStateFlow()

    private val _keywordStats = MutableStateFlow<Map<String, Int>>(
        mapOf(
            "design" to 0,
            "theme" to 0,
            "refactor" to 0,
            "tailwind" to 0
        )
    )
    val keywordStats: StateFlow<Map<String, Int>> = _keywordStats.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var currentRecordingFile: File? = null
    private val transcriptBuilder = StringBuilder()

    init {
        val database = AppDatabase.getDatabase(application)
        repository = TranscriptionRepository(database.transcriptionDao())
        Log.d("LiveAudioViewModel", "ViewModel initialized with AssemblyAI")
    }

    fun toggleRecording() {
        if (_isRecording.value) {
            stopRecording()
        } else {
            startRecording()
        }
    }

    private fun startRecording() {
        viewModelScope.launch {
            Log.d("LiveAudioViewModel", "Starting recording...")

            transcriptBuilder.clear()
            keywordTracker.reset()
            _transcribedText.value = ""
            _keywordStats.value = mapOf(
                "design" to 0,
                "theme" to 0,
                "refactor" to 0,
                "tailwind" to 0
            )

            // Start transcription and audio recording simultaneously
            startTranscription()

            try {
                // Determine output file
                val timestamp = System.currentTimeMillis()
                val cacheDir = getApplication<Application>().cacheDir
                currentRecordingFile = File(cacheDir, "recording_$timestamp.wav")

                wavFileWriter = WavFileWriter(currentRecordingFile!!)
                
                // Start tracking audio via flow to save
                wavFileWriter?.startWriting(
                    audioFlow = sharedAudioManager.audioFlow,
                    sampleRate = sharedAudioManager.sampleRate,
                    channels = 1, // Mono
                    bitRate = sharedAudioManager.sampleRate * 16 / 8
                )

                sharedAudioManager.startRecording()
                _isRecording.value = true
                Log.d("LiveAudioViewModel", "Recording started (WAV + Stream)")
            } catch (error: Exception) {
                _errorMessage.value = "Failed to start recording: ${error.message}"
                Log.e("LiveAudioViewModel", "Recording failed: ${error.message}")
            }
        }
    }

    private fun stopRecording() {
        viewModelScope.launch {
            Log.d("LiveAudioViewModel", "Stopping recording...")

            assemblyAIService.stopRealtimeTranscription()
            sharedAudioManager.stopRecording()

            val recordedFile = wavFileWriter?.stopWriting(
                sampleRate = sharedAudioManager.sampleRate,
                channels = 1, // Mono
                bitRate = sharedAudioManager.sampleRate * 16 / 8
            )
            wavFileWriter = null

            _isRecording.value = false

            if (transcriptBuilder.isNotEmpty() && recordedFile != null) {
                saveTranscription(
                    title = "Recording ${System.currentTimeMillis()}",
                    text = transcriptBuilder.toString(),
                    audioFile = recordedFile,
                    source = TranscriptionSource.LIVE_RECORDING
                )
            }
        }
    }

    private fun startTranscription() {
        viewModelScope.launch {
            Log.d("LiveAudioViewModel", "Starting AssemblyAI transcription...")

            assemblyAIService.startRealtimeTranscription(sharedAudioManager.audioFlow)
                .catch { error ->
                    _errorMessage.value = "Transcription error: ${error.message}"
                    Log.e("LiveAudioViewModel", "Transcription error: ${error.message}")
                }
                .collect { result ->
                    when (result) {
                        is TranscriptionResult.Ready -> {
                            Log.d("LiveAudioViewModel", "Ready for speech")
                        }
                        is TranscriptionResult.Speaking -> {
                            Log.d("LiveAudioViewModel", "User speaking...")
                        }
                        is TranscriptionResult.PartialText -> {
                            Log.d("LiveAudioViewModel", "Partial: ${result.text}")
                            _transcribedText.value = transcriptBuilder.toString() + " " + result.text
                        }
                        is TranscriptionResult.FinalText -> {
                            Log.d("LiveAudioViewModel", "Final: ${result.text}")

                            transcriptBuilder.append(result.text).append(" ")
                            _transcribedText.value = transcriptBuilder.toString()

                            keywordTracker.processText(result.text)
                            updateKeywordStats()

                            Log.d("LiveAudioViewModel", "Updated stats: ${_keywordStats.value}")
                        }
                        is TranscriptionResult.Error -> {
                            Log.e("LiveAudioViewModel", "Error: ${result.message}")
                            _errorMessage.value = result.message
                        }
                    }
                }
        }
    }

    private fun updateKeywordStats() {
        val stats = keywordTracker.keywordStats.value
        val newStats = mutableMapOf<String, Int>()

        defaultKeywords.forEach { keyword ->
            newStats[keyword] = stats.matches[keyword]?.count ?: 0
        }

        _keywordStats.value = newStats
        Log.d("LiveAudioViewModel", "Keyword stats: $newStats")
    }

    private suspend fun saveTranscription(
        title: String,
        text: String,
        audioFile: File?,
        source: TranscriptionSource
    ) {
        try {
            val keywordStatsJson = com.google.gson.Gson().toJson(_keywordStats.value)

            val transcription = TranscriptionEntity(
                title = title,
                transcribedText = text,
                timestamp = System.currentTimeMillis(),
                duration = 0,
                source = source,
                audioFilePath = audioFile?.absolutePath,
                keywords = keywordStatsJson
            )

            repository.insertTranscription(transcription)
            Log.d("LiveAudioViewModel", "Transcription saved")
        } catch (e: Exception) {
            Log.e("LiveAudioViewModel", "Save failed: ${e.message}")
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        sharedAudioManager.stopRecording()
        assemblyAIService.stopRealtimeTranscription()
        Log.d("LiveAudioViewModel", "ViewModel cleared")
    }
}