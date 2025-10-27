package com.example.liveaudio.transcription

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.io.File

class TranscriptionService(private val context: Context) {

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false

    fun startLiveTranscription(languageCode: String = "en-US"): Flow<TranscriptionResult> = callbackFlow {

        Log.d("TranscriptionService", "Checking speech recognition availability...")

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Log.e("TranscriptionService", "Speech recognition not available")
            trySend(TranscriptionResult.Error("Speech recognition not available"))
            close()
            return@callbackFlow
        }

        Log.d("TranscriptionService", "Creating speech recognizer...")
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)

        if (speechRecognizer == null) {
            Log.e("TranscriptionService", "Failed to create speech recognizer")
            trySend(TranscriptionResult.Error("Failed to create speech recognizer"))
            close()
            return@callbackFlow
        }

        isListening = true

        val recognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageCode)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            // Make it more sensitive
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000)
        }

        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                Log.d("TranscriptionService", "✅ Ready for speech - MIC IS ACTIVE!")
                trySend(TranscriptionResult.Ready)
            }

            override fun onBeginningOfSpeech() {
                Log.d("TranscriptionService", "🎤 Speech detected!")
                trySend(TranscriptionResult.Speaking)
            }

            override fun onRmsChanged(rmsdB: Float) {
                // Log audio level so we know mic is working
                if (rmsdB > 0) {
                    Log.v("TranscriptionService", "Audio level: $rmsdB dB")
                }
            }

            override fun onBufferReceived(buffer: ByteArray?) {
                Log.d("TranscriptionService", "Audio buffer received: ${buffer?.size} bytes")
            }

            override fun onEndOfSpeech() {
                Log.d("TranscriptionService", "Speech ended, restarting in 1 second...")
                if (isListening) {
                    Handler(Looper.getMainLooper()).postDelayed({
                        if (isListening) {
                            Log.d("TranscriptionService", "Restarting listener...")
                            speechRecognizer?.startListening(recognizerIntent)
                        }
                    }, 1000)
                }
            }

            override fun onError(error: Int) {
                val errorMessage = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "❌ Audio recording error - Check mic permission"
                    SpeechRecognizer.ERROR_CLIENT -> "❌ Client error"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "❌ No microphone permission!"
                    SpeechRecognizer.ERROR_NETWORK -> "❌ Network error - Need internet"
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "❌ Network timeout"
                    SpeechRecognizer.ERROR_NO_MATCH -> "⚠️ No speech detected (timeout)"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "❌ Recognizer busy"
                    SpeechRecognizer.ERROR_SERVER -> "❌ Server error"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "⚠️ No speech input (silence timeout)"
                    else -> "❌ Unknown error: $error"
                }

                Log.e("TranscriptionService", errorMessage)

                // Only restart on timeout errors
                if (error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    if (isListening) {
                        Handler(Looper.getMainLooper()).postDelayed({
                            if (isListening) {
                                Log.d("TranscriptionService", "Restarting after timeout...")
                                speechRecognizer?.startListening(recognizerIntent)
                            }
                        }, 1000)
                    }
                } else {
                    // Real error - notify user
                    trySend(TranscriptionResult.Error(errorMessage))
                }
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val confidences = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)

                matches?.forEachIndexed { index, text ->
                    val confidence = confidences?.getOrNull(index) ?: 0f
                    Log.d("TranscriptionService", "Result $index: '$text' (confidence: $confidence)")
                }

                matches?.firstOrNull()?.let { text ->
                    Log.d("TranscriptionService", "✅ Final result: $text")
                    trySend(TranscriptionResult.FinalText(text))
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                matches?.firstOrNull()?.let { text ->
                    Log.d("TranscriptionService", "📝 Partial: $text")
                    trySend(TranscriptionResult.PartialText(text))
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {
                Log.d("TranscriptionService", "Event: $eventType")
            }
        })

        Log.d("TranscriptionService", "Starting listening...")
        speechRecognizer?.startListening(recognizerIntent)

        awaitClose {
            Log.d("TranscriptionService", "Closing transcription service")
            isListening = false
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
            speechRecognizer = null
        }
    }

    suspend fun transcribeFile(audioFile: File, languageCode: String = "en-US"): Result<String> {
        // Use AssemblyAI for file transcription
        val assemblyAI = com.example.liveaudio.transcription.AssemblyAIService()
        return assemblyAI.transcribeFile(audioFile)
    }

    fun stopTranscription() {
        isListening = false
        speechRecognizer?.stopListening()
        speechRecognizer?.destroy()
        speechRecognizer = null
    }
}

sealed class TranscriptionResult {
    object Ready : TranscriptionResult()
    object Speaking : TranscriptionResult()
    data class PartialText(val text: String) : TranscriptionResult()
    data class FinalText(val text: String) : TranscriptionResult()
    data class Error(val message: String) : TranscriptionResult()
}