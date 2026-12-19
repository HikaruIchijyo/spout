package com.shadow.blockshorts.data

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * Free, no-key online TTS. Uses the public Google Translate TTS endpoint
 * (returns MP3), then decodes to 16-bit PCM WAV for the existing muxer.
 * Returns null on any failure so the caller can fall back to device TTS / silent.
 */
object OnlineNarrator {

    suspend fun synthesize(
        context: Context,
        episode: Episode,
        settings: AppSettings,
    ): Narrator.WavPcm? = withContext(Dispatchers.IO) {
        val text = buildString {
            append(episode.hook.trim()).append(". ")
            episode.beats.forEach { append(it.trim()).append(". ") }
            append(episode.punchline.trim())
        }.trim().take(1200)

        val dir = File(context.cacheDir, "video").apply { mkdirs() }
        val mp3 = File(dir, "${episode.id}.tts.mp3")
        val wav = File(dir, "${episode.id}.tts.wav")
        try {
            val chunks = chunkText(text, 180)
            if (chunks.isEmpty()) return@withContext null
            FileOutputStream(mp3).use { out ->
                for (chunk in chunks) {
                    val bytes = fetchMp3(chunk, settings.language) ?: return@withContext null
                    out.write(bytes)
                }
            }
            if (!mp3.exists() || mp3.length() < 256L) return@withContext null
            if (!decodeMp3ToWav(mp3, wav)) return@withContext null
            parseWav(wav)
        } catch (_: Throwable) {
            runCatching { wav.delete() }
            null
        } finally {
            runCatching { mp3.delete() }
            // wav is kept on success (Narrator.WavPcm owns it); deleted on parse failure above.
        }
    }

    private fun chunkText(text: String, limit: Int): List<String> {
        val words = text.replace(Regex("\\s+"), " ").trim().split(" ")
        if (words.isEmpty() || text.isBlank()) return emptyList()
        val out = mutableListOf<String>()
        var cur = StringBuilder()
        for (w in words) {
            val next = if (cur.isEmpty()) w else "$cur $w"
            if (next.length > limit && cur.isNotEmpty()) {
                out += cur.toString()
                cur = StringBuilder(w)
            } else {
                cur = StringBuilder(next)
            }
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    private fun fetchMp3(text: String, language: String): ByteArray? {
        val tl = when (language) {
            "zh" -> "zh-CN"
            "es" -> "es"
            "fr" -> "fr"
            "de" -> "de"
            "ja" -> "ja"
            "ko" -> "ko"
            "pt" -> "pt"
            "hi" -> "hi"
            else -> "en"
        }
        val q = URLEncoder.encode(text, "UTF-8")
        val url = URL("https://translate.google.com/translate_tts?ie=UTF-8&client=tw-ob&tl=$tl&q=$q")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "Mozilla/5.0")
            setRequestProperty("Accept", "*/*")
        }
        return try {
            conn.connect()
            if (conn.responseCode != 200) return null
            conn.inputStream.use { it.readBytes() }.takeIf { it.size > 256 }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun decodeMp3ToWav(mp3: File, wav: File): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(mp3.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull { i ->
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                mime.startsWith("audio/")
            } ?: return false
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return false
            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val pcmChunks = ArrayList<ByteArray>()
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val info = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false

            while (!sawOutputEos) {
                if (!sawInputEos) {
                    val inIndex = codec.dequeueInputBuffer(10_000L)
                    if (inIndex >= 0) {
                        val input = codec.getInputBuffer(inIndex)
                        val size = if (input == null) -1 else extractor.readSampleData(input, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEos = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                when (val outIndex = codec.dequeueOutputBuffer(info, 10_000L)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val out = codec.outputFormat
                        sampleRate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER, MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                    else -> if (outIndex >= 0) {
                        val out = codec.getOutputBuffer(outIndex)
                        if (out != null && info.size > 0) {
                            val bytes = ByteArray(info.size)
                            out.position(info.offset)
                            out.limit(info.offset + info.size)
                            out.get(bytes)
                            pcmChunks += bytes
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) sawOutputEos = true
                    }
                }
            }
            runCatching { codec.stop() }
            runCatching { codec.release() }

            val total = pcmChunks.sumOf { it.size }
            if (total <= 0 || sampleRate <= 0 || channels <= 0) return false
            writeWav(wav, pcmChunks, total, sampleRate, channels)
            wav.exists() && wav.length() > 44L
        } catch (_: Throwable) {
            runCatching { wav.delete() }
            false
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun writeWav(wav: File, chunks: List<ByteArray>, dataSize: Int, sampleRate: Int, channels: Int) {
        FileOutputStream(wav).use { out ->
            val byteRate = sampleRate * channels * 2
            val blockAlign = channels * 2
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII))
            header.putInt(36 + dataSize)
            header.put("WAVE".toByteArray(Charsets.US_ASCII))
            header.put("fmt ".toByteArray(Charsets.US_ASCII))
            header.putInt(16) // PCM chunk size
            header.putShort(1) // PCM format
            header.putShort(channels.toShort())
            header.putInt(sampleRate)
            header.putInt(byteRate)
            header.putShort(blockAlign.toShort())
            header.putShort(16) // bits per sample
            header.put("data".toByteArray(Charsets.US_ASCII))
            header.putInt(dataSize)
            out.write(header.array())
            for (chunk in chunks) out.write(chunk)
        }
    }

    private fun parseWav(file: File): Narrator.WavPcm? {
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
                        val fmt = raf.readLe16()
                        channels = raf.readLe16()
                        sampleRate = raf.readLe32().toInt()
                        raf.readLe32(); raf.readLe16()
                        val bits = raf.readLe16()
                        if (fmt != 1 || bits != 16) return null
                    }
                    "data" -> {
                        dataOffset = start
                        dataSize = size
                    }
                }
                raf.seek(start + size + (size and 1L))
            }
            if (channels <= 0 || sampleRate <= 0 || dataOffset < 0 || dataSize <= 0L) return null
            return Narrator.WavPcm(file, sampleRate, channels, dataOffset, dataSize)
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
