package com.example.liveaudio.audio

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

class WavFileWriter(private val outputFile: File) {

    private val scope = CoroutineScope(Dispatchers.IO)
    private var writeJob: Job? = null
    private var outputStream: FileOutputStream? = null
    private var totalAudioLen: Long = 0

    fun startWriting(audioFlow: SharedFlow<ByteArray>, sampleRate: Int, channels: Int, bitRate: Int) {
        if (writeJob?.isActive == true) return

        try {
            outputStream = FileOutputStream(outputFile)
            // Write placeholder header, we will update it when recording stops
            writeWavHeader(outputStream!!, totalAudioLen, totalAudioLen + 36, sampleRate, channels, bitRate)

            writeJob = scope.launch {
                try {
                    audioFlow.collect { audioData ->
                        outputStream?.write(audioData)
                        totalAudioLen += audioData.size
                    }
                } catch (e: Exception) {
                    Log.e("WavFileWriter", "Error writing audio data", e)
                }
            }
        } catch (e: Exception) {
            Log.e("WavFileWriter", "Failed to open output file", e)
            throw e
        }
    }

    fun stopWriting(sampleRate: Int, channels: Int, bitRate: Int): File {
        writeJob?.cancel()
        writeJob = null

        try {
            outputStream?.close()
            outputStream = null

            // Update WAV header with correct sizes
            updateWavHeader(outputFile, totalAudioLen, sampleRate, channels, bitRate)
            Log.d("WavFileWriter", "Saved WAV file to ${outputFile.absolutePath}, size: ${totalAudioLen} bytes")
        } catch (e: Exception) {
            Log.e("WavFileWriter", "Failed to close output file or write header", e)
        }
        return outputFile
    }

    private fun writeWavHeader(
        out: FileOutputStream,
        totalAudioLen: Long,
        totalDataLen: Long,
        longSampleRate: Int,
        channels: Int,
        byteRate: Int
    ) {
        val header = ByteArray(44)
        header[0] = 'R'.code.toByte() // RIFF/WAVE header
        header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte()
        header[3] = 'F'.code.toByte()
        header[4] = (totalDataLen and 0xffL).toByte()
        header[5] = (totalDataLen shr 8 and 0xffL).toByte()
        header[6] = (totalDataLen shr 16 and 0xffL).toByte()
        header[7] = (totalDataLen shr 24 and 0xffL).toByte()
        header[8] = 'W'.code.toByte()
        header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte()
        header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte() // 'fmt ' chunk
        header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte()
        header[15] = ' '.code.toByte()
        header[16] = 16 // 4 bytes: size of 'fmt ' chunk
        header[17] = 0
        header[18] = 0
        header[19] = 0
        header[20] = 1 // format = 1 (PCM)
        header[21] = 0
        header[22] = channels.toByte()
        header[23] = 0
        header[24] = (longSampleRate and 0xff).toByte()
        header[25] = (longSampleRate shr 8 and 0xff).toByte()
        header[26] = (longSampleRate shr 16 and 0xff).toByte()
        header[27] = (longSampleRate shr 24 and 0xff).toByte()
        header[28] = (byteRate and 0xff).toByte()
        header[29] = (byteRate shr 8 and 0xff).toByte()
        header[30] = (byteRate shr 16 and 0xff).toByte()
        header[31] = (byteRate shr 24 and 0xff).toByte()
        header[32] = (channels * 2).toByte() // block align
        header[33] = 0
        header[34] = 16 // bits per sample
        header[35] = 0
        header[36] = 'd'.code.toByte()
        header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte()
        header[39] = 'a'.code.toByte()
        header[40] = (totalAudioLen and 0xffL).toByte()
        header[41] = (totalAudioLen shr 8 and 0xffL).toByte()
        header[42] = (totalAudioLen shr 16 and 0xffL).toByte()
        header[43] = (totalAudioLen shr 24 and 0xffL).toByte()

        out.write(header, 0, 44)
    }

    private fun updateWavHeader(file: File, totalAudioLen: Long, sampleRate: Int, channels: Int, bitRate: Int) {
        val randomAccessFile = RandomAccessFile(file, "rw")
        randomAccessFile.seek(0)

        // Generate the correctly sized header
        val header = ByteArray(44)
        val outStream = java.io.ByteArrayOutputStream(44)
        val dummyFileOut = FileOutputStream(File.createTempFile("dummy", ".tmp"))
        // We just need the raw bytes. Since writeWavHeader writes to a FileOutputStream, we'll write to raf
        
        val totalDataLen = totalAudioLen + 36

        header[0] = 'R'.code.toByte() // RIFF/WAVE header
        header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte()
        header[3] = 'F'.code.toByte()
        header[4] = (totalDataLen and 0xffL).toByte()
        header[5] = (totalDataLen shr 8 and 0xffL).toByte()
        header[6] = (totalDataLen shr 16 and 0xffL).toByte()
        header[7] = (totalDataLen shr 24 and 0xffL).toByte()
        header[8] = 'W'.code.toByte()
        header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte()
        header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte() // 'fmt ' chunk
        header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte()
        header[15] = ' '.code.toByte()
        header[16] = 16 // 4 bytes: size of 'fmt ' chunk
        header[17] = 0
        header[18] = 0
        header[19] = 0
        header[20] = 1 // format = 1
        header[21] = 0
        header[22] = channels.toByte()
        header[23] = 0
        header[24] = (sampleRate and 0xff).toByte()
        header[25] = (sampleRate shr 8 and 0xff).toByte()
        header[26] = (sampleRate shr 16 and 0xff).toByte()
        header[27] = (sampleRate shr 24 and 0xff).toByte()
        header[28] = (bitRate and 0xff).toByte()
        header[29] = (bitRate shr 8 and 0xff).toByte()
        header[30] = (bitRate shr 16 and 0xff).toByte()
        header[31] = (bitRate shr 24 and 0xff).toByte()
        header[32] = (channels * 2).toByte() // block align
        header[33] = 0
        header[34] = 16 // bits per sample
        header[35] = 0
        header[36] = 'd'.code.toByte()
        header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte()
        header[39] = 'a'.code.toByte()
        header[40] = (totalAudioLen and 0xffL).toByte()
        header[41] = (totalAudioLen shr 8 and 0xffL).toByte()
        header[42] = (totalAudioLen shr 16 and 0xffL).toByte()
        header[43] = (totalAudioLen shr 24 and 0xffL).toByte()
        
        randomAccessFile.write(header, 0, 44)
        randomAccessFile.close()
    }
}
