package com.shadow.blockshorts.data

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers

/**
 * Best-effort, fully offline narration using the phone's own TTS engine.
 * A missing voice or an odd WAV format simply yields null and the video
 * renders silently instead of failing.
 */
object Narrator {
    data class WavPcm(
        val file: File,
        val sampleRate: Int,
        val channels: Int,
        val dataOffset: Long,
        val dataSize: Long,
    )

    suspend fun synthesize(
        context: Context,
        episode: Episode,
        settings: AppSettings,
    ): WavPcm? = withContext(Dispatchers.IO) {
        val text = buildString {
            append(episode.hook.trim()).append(". ")
            episode.beats.forEach { append(it.trim()).append(". ") }
            append(episode.punchline.trim())
        }.take(4000)

        val out = File(context.cacheDir, "video/${episode.id}.wav").apply { parentFile?.mkdirs() }
        val tts = init(context.applicationContext) ?: return@withContext null
        try {
            val locale = if (settings.language == "zh") Locale.SIMPLIFIED_CHINESE else Locale.US
            val lang = tts.setLanguage(locale)
            if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
                if (tts.setLanguage(Locale.getDefault()) < 0) return@withContext null
            }

            val utteranceId = "nar-${episode.id}"
            val done = CompletableDeferred<Boolean>()
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(id: String?) {
                    if (id == utteranceId) done.complete(true)
                }

                @Deprecated("Deprecated on newer Android versions")
                override fun onError(id: String?) {
                    if (id == utteranceId) done.complete(false)
                }

                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId) done.complete(false)
                }

                override fun onStop(id: String?, interrupted: Boolean) {
                    if (id == utteranceId) done.complete(false)
                }
            })

            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }
            if (tts.synthesizeToFile(text, params, out, utteranceId) != TextToSpeech.SUCCESS) {
                return@withContext null
            }
            val finished = withTimeoutOrNull(60_000L) { done.await() } == true
            if (!finished || !out.exists() || out.length() <= 44L) return@withContext null
            val pcm = parseWav(out)
            if (pcm == null) runCatching { out.delete() }
            pcm
        } catch (_: Throwable) {
            runCatching { out.delete() }
            null
        } finally {
            runCatching { tts.stop() }
            runCatching { tts.shutdown() }
        }
    }

    private suspend fun init(context: Context): TextToSpeech? = withTimeoutOrNull(10_000L) {
        suspendCancellableCoroutine { cont ->
            var engine: TextToSpeech? = null
            try {
                engine = TextToSpeech(context) { status ->
                    val e = engine
                    when {
                        cont.isActive && status == TextToSpeech.SUCCESS && e != null -> cont.resume(e)
                        cont.isActive -> {
                            runCatching { e?.shutdown() }
                            cont.resume(null)
                        }
                        else -> runCatching { e?.shutdown() }
                    }
                }
            } catch (_: Throwable) {
                if (cont.isActive) cont.resume(null)
            }
            cont.invokeOnCancellation {
                runCatching { engine?.stop() }
                runCatching { engine?.shutdown() }
            }
        }
    }

    private fun parseWav(file: File): WavPcm? {
        val raf = RandomAccessFile(file, "r")
        try {
            val head = ByteArray(4)
            raf.readFully(head)
            if (String(head, Charsets.US_ASCII) != "RIFF") return null
            raf.readLe32()
            raf.readFully(head)
            if (String(head, Charsets.US_ASCII) != "WAVE") return null

            var channels = 0
            var sampleRate = 0
            var dataOffset = -1L
            var dataSize = 0L
            while (raf.filePointer + 8 <= raf.length()) {
                raf.readFully(head)
                val id = String(head, Charsets.US_ASCII)
                val size = raf.readLe32()
                val start = raf.filePointer
                when (id) {
                    "fmt " -> {
                        if (size < 16L) return null
                        val format = raf.readLe16()
                        channels = raf.readLe16()
                        sampleRate = raf.readLe32().toInt()
                        raf.readLe32()
                        raf.readLe16()
                        val bits = raf.readLe16()
                        if (format != 1 || bits != 16) return null
                    }
                    "data" -> {
                        dataOffset = start
                        dataSize = size
                    }
                }
                raf.seek(start + size + (size and 1L))
            }
            if (channels <= 0 || sampleRate <= 0 || dataOffset < 0 || dataSize <= 0L) return null
            return WavPcm(file, sampleRate, channels, dataOffset, dataSize)
        } catch (_: Throwable) {
            return null
        } finally {
            runCatching { raf.close() }
        }
    }

    private fun RandomAccessFile.readLe32(): Long {
        val b = ByteArray(4)
        readFully(b)
        return (b[0].toLong() and 0xFF) or
            ((b[1].toLong() and 0xFF) shl 8) or
            ((b[2].toLong() and 0xFF) shl 16) or
            ((b[3].toLong() and 0xFF) shl 24)
    }

    private fun RandomAccessFile.readLe16(): Int {
        val b = ByteArray(2)
        readFully(b)
        return (b[0].toInt() and 0xFF) or ((b[1].toInt() and 0xFF) shl 8)
    }
}
