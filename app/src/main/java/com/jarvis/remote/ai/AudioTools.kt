package com.jarvis.remote.ai

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.speech.tts.TextToSpeech
import android.util.Log
import java.io.File
import java.util.Locale

private const val AUDIO_TAG = "JarvisAudio"

/** Captures compressed M4A/AAC microphone audio for Gemini multimodal voice workflows. */
class VoiceRecorderHelper(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    fun startRecording(): File {
        stopAndRelease()
        val file = File(context.cacheDir, "jarvis_voice_${System.currentTimeMillis()}.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mr.setAudioSource(MediaRecorder.AudioSource.MIC)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        mr.setAudioEncodingBitRate(96_000)
        mr.setAudioSamplingRate(16_000)
        mr.setOutputFile(file.absolutePath)
        mr.prepare()
        mr.start()
        recorder = mr
        outputFile = file
        return file
    }

    fun currentAmplitudeNormalized(): Float {
        return try {
            val amp = recorder?.maxAmplitude ?: 0
            (amp / 18_000f).coerceIn(0.05f, 1f)
        } catch (_: Exception) {
            0.05f
        }
    }

    fun stopAndReadBytes(): ByteArray? {
        val file = outputFile
        return try {
            recorder?.stop()
            stopAndRelease()
            file?.takeIf { it.exists() && it.length() > 0L }?.readBytes()
        } catch (e: Exception) {
            Log.e(AUDIO_TAG, "Failed to stop recording", e)
            stopAndRelease()
            null
        } finally {
            file?.delete()
            outputFile = null
        }
    }

    fun stopAndRelease() {
        try {
            recorder?.reset()
            recorder?.release()
        } catch (_: Exception) {
        } finally {
            recorder = null
        }
    }
}

/** On-device low-latency speech synthesizer for spoken assistant replies and translations. */
class VoiceSpeakerHelper(context: Context) {
    private var ready = false
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready = (status == TextToSpeech.SUCCESS)
    }

    fun speak(text: String, languageName: String = "English") {
        if (!ready || text.isBlank()) return
        val locale = when (languageName.lowercase(Locale.US)) {
            "spanish" -> Locale("es", "ES")
            "french" -> Locale.FRENCH
            "german" -> Locale.GERMAN
            "japanese" -> Locale.JAPANESE
            "hindi" -> Locale("hi", "IN")
            "mandarin", "chinese" -> Locale.SIMPLIFIED_CHINESE
            "korean" -> Locale.KOREAN
            else -> Locale.US
        }
        tts.language = locale
        tts.speak(text.take(3500), TextToSpeech.QUEUE_FLUSH, null, "rio_tts_${System.currentTimeMillis()}")
    }

    fun stop() {
        if (ready) tts.stop()
    }

    fun shutdown() {
        try {
            tts.stop()
            tts.shutdown()
        } catch (_: Exception) {
        }
    }
}
