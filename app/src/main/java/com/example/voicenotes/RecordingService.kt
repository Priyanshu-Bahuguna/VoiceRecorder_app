package com.example.voicenotes

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.*
import android.os.*
import android.util.Log
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

class RecordingService : Service() {

    private var isRecording = false
    private var micRecorder: AudioRecord? = null
    private var outputFile: File? = null
    private var tempPcmFile: File? = null

    private val sampleRate = 44100
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT

    private val CHANNEL_ID = "recorder_channel"
    private val NOTIFICATION_ID = 1001

    companion object {
        var isServiceRunning = false
            private set
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.d("RecordingService", "onStartCommand: Action = $action")
        
        when (action) {
            "STOP_RECORDING" -> {
                stopRecording()
                return START_NOT_STICKY
            }
            else -> {
                if (!isRecording) {
                    isServiceRunning = true
                    startForegroundNotification()
                    startRecording()
                }
            }
        }

        return START_STICKY
    }

    private fun startForegroundNotification() {
        val notification = createNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startRecording() {
        if (isRecording) {
            Log.w("RecordingService", "startRecording: Already recording")
            return
        }
        
        val timestamp = System.currentTimeMillis()
        val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date(timestamp))
        outputFile = File(filesDir, "REC_$dateStr.wav")
        tempPcmFile = File(filesDir, "temp_recording.pcm")
        
        val bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)

        micRecorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            channelConfig,
            audioFormat,
            bufferSize
        )

        Log.d("RecordingService", "startRecording: Starting Mic Recorder")
        micRecorder?.startRecording()

        isRecording = true
        // Background thread to read PCM stream
        thread {
            Log.d("RecordingService", "Recording Thread: Started")
            val micBuffer = ShortArray(bufferSize / 2)
            val fos = FileOutputStream(tempPcmFile)

            try {
                while (isRecording) {
                    val micRead = micRecorder?.read(micBuffer, 0, micBuffer.size) ?: 0
                    if (micRead > 0) {
                        val byteBuffer = ByteBuffer.allocate(micRead * 2).order(ByteOrder.LITTLE_ENDIAN)
                        for (i in 0 until micRead) {
                            byteBuffer.putShort(micBuffer[i])
                        }
                        fos.write(byteBuffer.array())
                    }
                }
            } catch (e: IOException) {
                Log.e("RecordingService", "Recording Thread: Error writing PCM", e)
            } finally {
                Log.d("RecordingService", "Recording Thread: Finalizing files")
                fos.flush()
                fos.close()
                
                // Convert PCM to WAV
                tempPcmFile?.let { pcm ->
                    outputFile?.let { wav ->
                        Log.d("RecordingService", "Recording Thread: Converting PCM to WAV")
                        convertPcmToWav(pcm, wav)
                        pcm.delete()
                        
                        Log.d("RecordingService", "Recording Thread: Sending RECORDING_SAVED broadcast")
                        val intent = Intent("RECORDING_SAVED")
                        intent.putExtra("FILE_PATH", wav.absolutePath)
                        intent.putExtra("TITLE", SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date()))
                        sendBroadcast(intent)
                    }
                }
            }
        }
    }

    private fun convertPcmToWav(pcmFile: File, wavFile: File) {
        val pcmData = pcmFile.readBytes()
        val totalAudioLen = pcmData.size.toLong()
        val totalDataLen = totalAudioLen + 36
        val channels = 1
        val byteRate = (sampleRate * channels * 16 / 8).toLong()

        val fos = FileOutputStream(wavFile)
        writeWavHeader(fos, totalAudioLen, totalDataLen, sampleRate.toLong(), channels, byteRate)
        fos.write(pcmData)
        fos.close()
    }

    private fun writeWavHeader(out: FileOutputStream, totalAudioLen: Long, totalDataLen: Long, longSampleRate: Long, channels: Int, byteRate: Long) {
        val header = ByteArray(44)
        header[0] = 'R'.toByte() // RIFF/WAVE header
        header[1] = 'I'.toByte()
        header[2] = 'F'.toByte()
        header[3] = 'F'.toByte()
        header[4] = (totalDataLen and 0xff).toByte()
        header[5] = (totalDataLen shr 8 and 0xff).toByte()
        header[6] = (totalDataLen shr 16 and 0xff).toByte()
        header[7] = (totalDataLen shr 24 and 0xff).toByte()
        header[8] = 'W'.toByte()
        header[9] = 'A'.toByte()
        header[10] = 'V'.toByte()
        header[11] = 'E'.toByte()
        header[12] = 'f'.toByte() // 'fmt ' chunk
        header[13] = 'm'.toByte()
        header[14] = 't'.toByte()
        header[15] = ' '.toByte()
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
        header[32] = (channels * 16 / 8).toByte() // block align
        header[33] = 0
        header[34] = 16 // bits per sample
        header[35] = 0
        header[36] = 'd'.toByte()
        header[37] = 'a'.toByte()
        header[38] = 't'.toByte()
        header[39] = 'a'.toByte()
        header[40] = (totalAudioLen and 0xff).toByte()
        header[41] = (totalAudioLen shr 8 and 0xff).toByte()
        header[42] = (totalAudioLen shr 16 and 0xff).toByte()
        header[43] = (totalAudioLen shr 24 and 0xff).toByte()
        out.write(header, 0, 44)
    }

    private fun stopRecording() {
        if (!isRecording) return
        isRecording = false
        isServiceRunning = false
        micRecorder?.apply { 
            try { stop() } catch(e: Exception) {}
            release() 
        }
        
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotification(): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Audio Recorder", NotificationManager.IMPORTANCE_LOW)
            manager.createNotificationChannel(channel)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Recording Audio")
            .setContentText("Capturing microphone audio...")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
