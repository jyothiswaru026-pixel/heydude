package com.example.util

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import android.os.Build
import java.io.File
import kotlin.math.min

class VoiceRecorderManager(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    val waveformSamples = mutableListOf<Float>()
    private var isPaused = false

    fun start(): File? {
        stopAndCancel()
        waveformSamples.clear()
        val dir = File(context.filesDir, "voice_notes").apply { mkdirs() }
        val file = File(dir, "voice_${System.currentTimeMillis()}.m4a")
        outputFile = file
        return runCatching {
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(64000)
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            isPaused = false
            file
        }.getOrNull()
    }

    fun sampleAmplitude(): Float {
        val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
        val norm = min(1f, (amp / 22000f).coerceAtLeast(0.08f))
        if (!isPaused) {
            waveformSamples.add(norm)
            if (waveformSamples.size > 40) waveformSamples.removeAt(0)
        }
        return norm
    }

    fun pause() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { recorder?.pause(); isPaused = true }
        }
    }

    fun resume() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { recorder?.resume(); isPaused = false }
        }
    }

    fun stopAndGetFile(): File? {
        val file = outputFile
        runCatching {
            recorder?.stop()
        }
        runCatching {
            recorder?.release()
        }
        recorder = null
        outputFile = null
        isPaused = false
        return file?.takeIf { it.exists() && it.length() > 0 }
    }

    fun stopAndCancel() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        outputFile?.delete()
        outputFile = null
        waveformSamples.clear()
        isPaused = false
    }
}

class VoicePlayerManager {
    private var player: MediaPlayer? = null
    var currentlyPlayingId: String? = null
        private set

    fun play(id: String, source: String, speed: Float = 1f, onCompletion: () -> Unit) {
        stop()
        currentlyPlayingId = id
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(source)
                setOnPreparedListener { mp ->
                    runCatching {
                        mp.playbackParams = PlaybackParams().setSpeed(speed)
                    }
                    mp.start()
                }
                setOnCompletionListener {
                    currentlyPlayingId = null
                    onCompletion()
                }
                setOnErrorListener { _, _, _ ->
                    currentlyPlayingId = null
                    onCompletion()
                    true
                }
                prepareAsync()
            }
        }.onFailure {
            currentlyPlayingId = null
            onCompletion()
        }
    }

    fun setSpeed(speed: Float) {
        runCatching {
            player?.let { mp ->
                if (mp.isPlaying) {
                    mp.playbackParams = PlaybackParams().setSpeed(speed)
                }
            }
        }
    }

    fun progress(): Float {
        val mp = player ?: return 0f
        val d = mp.duration.takeIf { it > 0 } ?: return 0f
        return (mp.currentPosition.toFloat() / d.toFloat()).coerceIn(0f, 1f)
    }

    fun stop() {
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
        currentlyPlayingId = null
    }
}
