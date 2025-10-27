package com.example.liveaudio.transcription

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import com.example.liveaudio.utils.Config

class AssemblyAIService {

    private val apiKey = Config.ASSEMBLY_AI_API_KEY

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private var webSocket: WebSocket? = null
    private var audioRecord: AudioRecord? = null
    private var isRecording = false

    // Audio configuration
    private val sampleRate = 16000
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT
    private val bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)

    init {
        Log.d("AssemblyAI-INIT", "================================")
        Log.d("AssemblyAI-INIT", "API Key loaded: ${apiKey.take(10)}... (length: ${apiKey.length})")
        Log.d("AssemblyAI-INIT", "================================")
    }

    /**
     * Real-time transcription for live recording using new Universal Streaming API
     */
    fun startRealtimeTranscription(): Flow<TranscriptionResult> = callbackFlow {
        try {
            Log.d("AssemblyAI", "Starting real-time transcription...")

            // Check API key first
            if (apiKey.isEmpty() || apiKey.contains("YOUR_") || apiKey.contains("your_actual")) {
                Log.e("AssemblyAI", "API key not set!")
                trySend(TranscriptionResult.Error("Please set your AssemblyAI API key"))
                close()
                return@callbackFlow
            }

            Log.d("AssemblyAI", "API Key validated: ${apiKey.take(10)}... (length: ${apiKey.length})")
            Log.d("AssemblyAI", "Connecting to Universal Streaming WebSocket...")

            // Get temporary token first
            val token = withContext(Dispatchers.IO) {
                getTemporaryToken()
            }

            Log.d("AssemblyAI", "Token received: ${token.take(10)}...")

            // NEW Universal Streaming WebSocket URL
            val wsUrl = "wss://api.assemblyai.com/v2/realtime/ws?sample_rate=$sampleRate&token=$token"

            val request = Request.Builder()
                .url(wsUrl)
                .build()

            webSocket = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    Log.d("AssemblyAI", "WebSocket connected successfully")
                    trySend(TranscriptionResult.Ready)

                    // Start capturing and sending audio
                    try {
                        startAudioCapture(webSocket)
                    } catch (e: Exception) {
                        Log.e("AssemblyAI", "Audio capture error: ${e.message}", e)
                        trySend(TranscriptionResult.Error("Audio capture failed: ${e.message}"))
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    try {
                        Log.d("AssemblyAI", "Received message: $text")

                        // Try to parse as JSON
                        val jsonObject = json.parseToJsonElement(text).jsonObject

                        // Check for error first
                        if (jsonObject.containsKey("error")) {
                            val error = jsonObject["error"].toString().trim('"')
                            Log.e("AssemblyAI", "Server error: $error")
                            trySend(TranscriptionResult.Error(error))
                            return
                        }

                        // Get message type
                        val messageType = jsonObject["message_type"]?.toString()?.trim('"') ?: ""

                        when (messageType) {
                            "SessionBegins" -> {
                                Log.d("AssemblyAI", "Session started successfully")
                                val sessionId = jsonObject["session_id"]?.toString()?.trim('"')
                                Log.d("AssemblyAI", "Session ID: $sessionId")
                            }
                            "PartialTranscript" -> {
                                val transcript = jsonObject["text"]?.toString()?.trim('"') ?: ""
                                if (transcript.isNotBlank()) {
                                    Log.d("AssemblyAI", "Partial: $transcript")
                                    trySend(TranscriptionResult.PartialText(transcript))
                                }
                            }
                            "FinalTranscript" -> {
                                val transcript = jsonObject["text"]?.toString()?.trim('"') ?: ""
                                if (transcript.isNotBlank()) {
                                    Log.d("AssemblyAI", "Final: $transcript")
                                    trySend(TranscriptionResult.FinalText(transcript))
                                }
                            }
                            "SessionTerminated" -> {
                                Log.d("AssemblyAI", "Session terminated")
                            }
                            else -> {
                                Log.d("AssemblyAI", "Unknown message type: $messageType")
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("AssemblyAI", "Message parse error: ${e.message}", e)
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    Log.e("AssemblyAI", "WebSocket failure: ${t.message}", t)
                    Log.e("AssemblyAI", "Response code: ${response?.code}")
                    trySend(TranscriptionResult.Error("Connection failed: ${t.message}"))
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    Log.d("AssemblyAI", "WebSocket closing: code=$code, reason=$reason")
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    Log.d("AssemblyAI", "WebSocket closed: code=$code, reason=$reason")
                }
            })

        } catch (e: Exception) {
            Log.e("AssemblyAI", "Start error: ${e.message}", e)
            e.printStackTrace()
            trySend(TranscriptionResult.Error(e.message ?: "Failed to start"))
            close()
        }

        awaitClose {
            stopRealtimeTranscription()
        }
    }

    private fun getTemporaryToken(): String {
        Log.d("AssemblyAI", "Requesting temporary token...")

        val requestBody = """{"expires_in": 3600}"""

        val request = Request.Builder()
            .url("https://api.assemblyai.com/v2/realtime/token")
            .addHeader("Authorization", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(requestBody.toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val responseBody = response.body?.string() ?: "Empty response"

            Log.d("AssemblyAI", "Token response code: ${response.code}")

            if (!response.isSuccessful) {
                throw IOException("Token request failed: ${response.code} - $responseBody")
            }

            val jsonObj = json.parseToJsonElement(responseBody).jsonObject
            val token = jsonObj["token"]?.toString()?.trim('"')
                ?: throw IOException("No token in response")

            Log.d("AssemblyAI", "Token received successfully")
            return token
        }
    }

    private fun startAudioCapture(webSocket: WebSocket) {
        isRecording = true

        try {
            Log.d("AssemblyAI", "Initializing AudioRecord...")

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
            Log.d("AssemblyAI", "AudioRecord started successfully")

            // Start thread to continuously send audio
            Thread {
                val buffer = ByteArray(bufferSize)
                Log.d("AssemblyAI", "Audio capture thread started, buffer size: $bufferSize")

                try {
                    while (isRecording && audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        val bytesRead = audioRecord?.read(buffer, 0, buffer.size) ?: 0

                        if (bytesRead > 0) {
                            // Encode audio to base64
                            val base64Audio = Base64.encodeToString(buffer, 0, bytesRead, Base64.NO_WRAP)

                            // Send to AssemblyAI
                            val audioMessage = """{"audio_data":"$base64Audio"}"""
                            val sent = webSocket.send(audioMessage)

                            if (!sent) {
                                Log.w("AssemblyAI", "Failed to send audio data")
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("AssemblyAI", "Audio thread error: ${e.message}", e)
                }

                Log.d("AssemblyAI", "Audio capture thread stopped")
            }.start()

        } catch (e: Exception) {
            Log.e("AssemblyAI", "Audio capture initialization error: ${e.message}", e)
            isRecording = false
            throw e
        }
    }

    fun stopRealtimeTranscription() {
        Log.d("AssemblyAI", "Stopping real-time transcription")
        isRecording = false

        audioRecord?.stop()
        audioRecord?.release()
        audioRecord = null

        webSocket?.send("""{"terminate_session":true}""")
        webSocket?.close(1000, "User stopped recording")
        webSocket = null
    }

    /**
     * File transcription for uploads
     */
    suspend fun transcribeFile(audioFile: File): Result<String> = withContext(Dispatchers.IO) {
        try {
            Log.d("AssemblyAI", "Transcribing file: ${audioFile.name}")

            val uploadUrl = uploadFile(audioFile)
            Log.d("AssemblyAI", "File uploaded: $uploadUrl")

            val transcriptId = requestTranscription(uploadUrl)
            Log.d("AssemblyAI", "Transcription requested: $transcriptId")

            val transcript = pollForTranscription(transcriptId)
            Log.d("AssemblyAI", "Transcription complete")

            Result.success(transcript)
        } catch (e: Exception) {
            Log.e("AssemblyAI", "File transcription error: ${e.message}")
            Result.failure(e)
        }
    }

    private fun uploadFile(file: File): String {
        val requestBody = file.asRequestBody("application/octet-stream".toMediaType())

        val request = Request.Builder()
            .url("https://api.assemblyai.com/v2/upload")
            .addHeader("Authorization", apiKey)
            .post(requestBody)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Upload failed: ${response.code}")
            }

            val responseBody = response.body?.string() ?: throw IOException("Empty response")
            val jsonObj = json.parseToJsonElement(responseBody).jsonObject
            return jsonObj["upload_url"]?.toString()?.trim('"')
                ?: throw IOException("No upload_url in response")
        }
    }

    private fun requestTranscription(audioUrl: String): String {
        val requestJson = """
            {
                "audio_url": "$audioUrl",
                "punctuate": true,
                "format_text": true
            }
        """.trimIndent()

        val requestBody = requestJson.toRequestBody("application/json".toMediaType())

        val request = Request.Builder()
            .url("https://api.assemblyai.com/v2/transcript")
            .addHeader("Authorization", apiKey)
            .post(requestBody)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Transcription request failed: ${response.code}")
            }

            val responseBody = response.body?.string() ?: throw IOException("Empty response")
            val jsonObj = json.parseToJsonElement(responseBody).jsonObject
            return jsonObj["id"]?.toString()?.trim('"')
                ?: throw IOException("No id in response")
        }
    }

    private fun pollForTranscription(transcriptId: String): String {
        val request = Request.Builder()
            .url("https://api.assemblyai.com/v2/transcript/$transcriptId")
            .addHeader("Authorization", apiKey)
            .get()
            .build()

        var completed = false
        var result = ""

        while (!completed) {
            Thread.sleep(3000)

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Polling failed: ${response.code}")
                }

                val responseBody = response.body?.string() ?: throw IOException("Empty response")
                val jsonObj = json.parseToJsonElement(responseBody).jsonObject

                val status = jsonObj["status"]?.toString()?.trim('"') ?: ""
                Log.d("AssemblyAI", "Status: $status")

                when (status) {
                    "completed" -> {
                        result = jsonObj["text"]?.toString()?.trim('"') ?: ""
                        completed = true
                    }
                    "error" -> {
                        val error = jsonObj["error"]?.toString()?.trim('"') ?: "Unknown error"
                        throw IOException("Transcription failed: $error")
                    }
                }
            }
        }

        return result
    }
}

  