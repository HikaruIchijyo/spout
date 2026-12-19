package com.shadow.blockshorts.data

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.Image
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMetadataRetriever
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.SystemClock
import android.util.TypedValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Renders a real, animated 9:16 MP4 on the phone.
 *
 * Frames are drawn cheaply with Canvas 2D (no 3D engine, no network) and fed
 * straight into the hardware H.264 encoder, so generating a short works
 * offline and stays cool. No AI key, no download, no Roblox assets.
 */
object VideoRenderer {
    private const val WIDTH = 540
    private const val HEIGHT = 960
    private const val FPS = 24
    private const val BEAT_SECONDS = 3
    private const val I_FRAME_INTERVAL = 2
    private const val BIT_RATE = 2_400_000
    private const val PAD = 64f

    /** Theme primary, resolved without Compose so the worker can use it too. */
    fun resolveAccent(context: Context): Int {
        val tv = TypedValue()
        return if (context.theme.resolveAttribute(android.R.attr.colorPrimary, tv, true)) tv.data
        else Color.rgb(199, 242, 74)
    }

    suspend fun render(
        context: Context,
        episode: Episode,
        accent: Int? = null,
        narration: Narrator.WavPcm? = null,
        onProgress: (Float) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        renderBlocking(context, episode, accent, narration, onProgress)
    }

    /** Blocking version so callers can serialize renders of the same episode. */
    fun renderBlocking(
        context: Context,
        episode: Episode,
        accent: Int? = null,
        narration: Narrator.WavPcm? = null,
        onProgress: (Float) -> Unit = {},
    ): File {
        val color = accent?.takeIf { it != 0 } ?: resolveAccent(context)
        val panels = Panels.build(episode)
        val out = File(context.cacheDir, "video/${episode.id}.mp4")
        out.parentFile?.mkdirs()
        if (out.exists() && !out.delete()) throw IOException("Couldn't replace the old video")

        val totalFrames = panels.size * BEAT_SECONDS * FPS
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val colorFormat = chooseColorFormat(codec)
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL)
        }

        val audio = narration?.let { setupAudio(it) }
        val pcm = narration?.let {
            RandomAccessFile(it.file, "r").apply { seek(it.dataOffset) }
        }
        val totalAudioBytes = narration?.let {
            minOf(it.dataSize, (totalFrames.toLong() * it.sampleRate / FPS) * it.channels * 2L)
        } ?: 0L

        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val videoInfo = MediaCodec.BufferInfo()
        val audioInfo = MediaCodec.BufferInfo()
        var videoTrack = -1
        var audioTrack = -1
        var videoHasCsd = false
        var audioHasCsd = false
        var muxerStarted = false
        var videoInDone = false
        var videoOutDone = false
        var audioInDone = audio == null
        var audioOutDone = audio == null
        var audioBytesFed = 0L
        var frame = 0
        var lastPts = 0L
        var finalizeError: Throwable? = null
        val pendingVideo = mutableListOf<PendingBuffer>()
        val pendingAudio = mutableListOf<PendingBuffer>()
        var audioAbandoned = false
        var videoDoneAt = 0L

        fun writePending(c: MediaCodec, pending: MutableList<PendingBuffer>, isAudio: Boolean) {
            if (!muxerStarted) return
            while (pending.isNotEmpty()) {
                val p = pending.removeAt(0)
                val info = p.info
                if (info.size > 0) {
                    c.getOutputBuffer(p.index)?.let { buf ->
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        muxer.writeSampleData(if (isAudio) audioTrack else videoTrack, buf, info)
                    }
                }
                val reachedEnd = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                c.releaseOutputBuffer(p.index, false)
                if (reachedEnd) {
                    if (isAudio) audioOutDone = true else videoOutDone = true
                }
            }
        }

        fun startMuxerIfReady() {
            if (!muxerStarted && videoTrack >= 0 && (audio == null || audioTrack >= 0 || audioAbandoned)) {
                muxer.start()
                muxerStarted = true
                writePending(codec, pendingVideo, false)
                if (audio != null) writePending(audio.codec, pendingAudio, true)
            }
        }

        fun drain(c: MediaCodec, bi: MediaCodec.BufferInfo, isAudio: Boolean) {
            when (val index = c.dequeueOutputBuffer(bi, 10_000L)) {
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val outFormat = c.outputFormat
                    if (isAudio) {
                        if (audioTrack >= 0) throw IOException("Audio output format changed twice")
                        audioHasCsd = outFormat.getByteBuffer("csd-0") != null
                        audioTrack = muxer.addTrack(outFormat)
                    } else {
                        if (videoTrack >= 0) throw IOException("Video output format changed twice")
                        videoHasCsd = outFormat.getByteBuffer("csd-0") != null
                        videoTrack = muxer.addTrack(outFormat)
                    }
                    startMuxerIfReady()
                }
                MediaCodec.INFO_TRY_AGAIN_LATER, MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                else -> if (index >= 0) {
                    val hasCsd = if (isAudio) audioHasCsd else videoHasCsd
                    if (bi.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0 && hasCsd) bi.size = 0
                    // MediaMuxer needs every track before start(). Hold encoded
                    // frames until then instead of dropping them: a slow or silent
                    // narration used to leave an MP4 with zero video samples.
                    if (!muxerStarted) {
                        (if (isAudio) pendingAudio else pendingVideo) += PendingBuffer(index, copyInfo(bi))
                        return
                    }
                    writePending(c, mutableListOf(PendingBuffer(index, copyInfo(bi))), isAudio)
                }
            }
        }

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            audio?.codec?.start()

            while (!videoOutDone || !audioOutDone) {
                if (!videoInDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000L)
                    if (inIndex >= 0) {
                        if (frame >= totalFrames) {
                            codec.queueInputBuffer(
                                inIndex, 0, 0, lastPts + 1_000_000L / FPS,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            videoInDone = true
                        } else {
                            drawFrame(bitmap, episode, panels, frame, totalFrames, color)
                            val pts = frame.toLong() * 1_000_000L / FPS
                            var wroteViaImage = false
                            if (colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible) {
                                val image = codec.getInputImage(inIndex)
                                if (image != null && image.planes.size >= 3) {
                                    try {
                                        writeImage(bitmap, image)
                                        wroteViaImage = true
                                    } finally {
                                        image.close()
                                    }
                                }
                            }
                            if (wroteViaImage) {
                                codec.queueInputBuffer(inIndex, 0, 0, pts, 0)
                            } else {
                                writeYuv(codec, inIndex, bitmap, pts, colorFormat)
                            }
                            lastPts = pts
                            frame++
                            if (frame % 6 == 0 || frame == totalFrames) {
                                onProgress(frame.toFloat() / totalFrames)
                            }
                        }
                    }
                }

                if (audio != null && !audioInDone) {
                    val ac = audio.codec
                    val inIndex = ac.dequeueInputBuffer(10_000L)
                    if (inIndex >= 0) {
                        val buffer = ac.getInputBuffer(inIndex)
                        if (buffer == null) {
                            ac.queueInputBuffer(inIndex, 0, 0, lastPts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            audioInDone = true
                        } else {
                            buffer.clear()
                            val wanted = minOf(buffer.remaining(), (totalAudioBytes - audioBytesFed).toInt())
                            var read = -1
                            if (wanted > 0 && pcm != null) {
                                val bytes = ByteArray(wanted)
                                val n = pcm.read(bytes)
                                if (n > 0) {
                                    buffer.put(bytes, 0, n)
                                    read = n
                                }
                            }
                            if (read < 0) {
                                ac.queueInputBuffer(inIndex, 0, 0, lastPts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                audioInDone = true
                            } else {
                                val pts = (audioBytesFed / (audio.channels * 2L)) * 1_000_000L / audio.sampleRate
                                ac.queueInputBuffer(inIndex, 0, read, pts, 0)
                                audioBytesFed += read.toLong()
                            }
                        }
                    }
                }

                drain(codec, videoInfo, false)
                if (audio != null && !audioAbandoned) drain(audio.codec, audioInfo, true)

                if (videoInDone && videoDoneAt == 0L) videoDoneAt = SystemClock.elapsedRealtime()
                if (audio != null && !audioAbandoned && audioTrack < 0 && videoDoneAt > 0L &&
                    SystemClock.elapsedRealtime() - videoDoneAt > 2_000L
                ) {
                    // A silent/short narration may never emit an AAC output
                    // format. Don't let that stall the muxer forever.
                    audioAbandoned = true
                    audioInDone = true
                    audioOutDone = true
                    pendingAudio.forEach { runCatching { audio.codec.releaseOutputBuffer(it.index, false) } }
                    pendingAudio.clear()
                    startMuxerIfReady()
                }
            }
        } finally {
            bitmap.recycle()
            runCatching { pcm?.close() }
            finalizeError = runCatching { if (muxerStarted) muxer.stop() }.exceptionOrNull()
            runCatching { muxer.release() }
            runCatching { codec.stop() }
            runCatching { codec.release() }
            audio?.let { a ->
                runCatching { a.codec.stop() }
                runCatching { a.codec.release() }
            }
            runCatching { narration?.file?.delete() }
        }

        finalizeError?.let { throw IOException("Couldn't finish the MP4", it) }
        if (!out.exists() || out.length() < 1024L) throw IOException("The encoder produced no video")
        requirePlayable(out)
        onProgress(1f)
        return out
    }

    private data class AudioSetup(val codec: MediaCodec, val sampleRate: Int, val channels: Int)

    private data class PendingBuffer(val index: Int, val info: MediaCodec.BufferInfo)

    private fun copyInfo(src: MediaCodec.BufferInfo): MediaCodec.BufferInfo = MediaCodec.BufferInfo().apply {
        set(src.offset, src.size, src.presentationTimeUs, src.flags)
    }

    private fun setupAudio(n: Narrator.WavPcm): AudioSetup? = try {
        val ac = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, n.sampleRate, n.channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, if (n.channels > 1) 96_000 else 64_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        ac.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        AudioSetup(ac, n.sampleRate, n.channels)
    } catch (_: Throwable) {
        null
    }

    private fun chooseColorFormat(codec: MediaCodec): Int {
        val formats = codec.codecInfo
            .getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
            .colorFormats
            .toSet()
        // Prefer the flexible format: getInputImage() then reports the exact
        // plane strides/pixel strides, so we never guess NV12 vs NV21 order.
        return when {
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible in formats ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar in formats ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar in formats ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
            else -> MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
        }
    }

    /** True only when a player can actually read a positive duration from the file. */
    fun isPlayable(file: File): Boolean {
        if (!file.exists() || file.length() < 1024L) return false
        val retriever = MediaMetadataRetriever()
        val duration = try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
        if (duration > 0L) return true
        // Some devices report 0 for freshly muxed MP4s even when the video
        // samples are intact. Confirm with the extractor before failing.
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            val scratch = ByteBuffer.allocateDirect(64 * 1024)
            var hasVideo = false
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (!mime.startsWith("video/")) continue
                extractor.selectTrack(i)
                extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                if (extractor.sampleTime >= 0L && extractor.readSampleData(scratch, 0) > 0) {
                    hasVideo = true
                    break
                }
            }
            hasVideo
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun requirePlayable(file: File) {
        if (!isPlayable(file)) throw IOException("The MP4 has no playable duration")
    }

    private fun drawFrame(
        bmp: Bitmap,
        episode: Episode,
        panels: List<Panel>,
        frame: Int,
        totalFrames: Int,
        accent: Int,
    ) {
        val canvas = Canvas(bmp)
        val beatFrames = BEAT_SECONDS * FPS
        val beat = (frame / beatFrames).coerceIn(0, panels.lastIndex.coerceAtLeast(0))
        val local = (frame % beatFrames).toFloat() / beatFrames
        val global = frame.toFloat() / totalFrames.coerceAtLeast(1)
        val panel = panels[beat]

        val sky = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, HEIGHT.toFloat(),
                Color.rgb(72, 158, 250), Color.rgb(190, 232, 255), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), sky)

        val pulse = 1f + 0.12f * sin(global * 14.0 * PI).toFloat()
        canvas.drawCircle(WIDTH * 0.8f, 210f, 76f * pulse, Paint().apply { color = Color.argb(55, 255, 246, 190) })
        canvas.drawCircle(WIDTH * 0.8f, 210f, 44f, Paint().apply { color = Color.rgb(255, 240, 170) })

        val groundY = HEIGHT * 0.62f
        val r = Random((episode.id + panel.index).hashCode())
        val buildingColors = listOf(
            Color.rgb(120, 130, 210), Color.rgb(230, 180, 120),
            Color.rgb(150, 210, 200), Color.rgb(210, 140, 160)
        )
        val shift = (global * 200f) % 170f
        for (i in -1..6) {
            val bw = 120f + r.nextInt(100)
            val bh = 130f + r.nextInt(240)
            val bx = 30f + i * 170f - shift
            val by = groundY - bh
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = buildingColors[(i + 6) % buildingColors.size] }.also {
                canvas.drawRoundRect(RectF(bx, by, bx + bw, groundY), 12f, 12f, it)
            }
            val windows = Paint().apply { color = Color.argb(40, 255, 255, 255) }
            for (wy in 0..(bh / 80).toInt()) {
                for (wx in 0..(bw / 70).toInt()) {
                    canvas.drawRect(bx + 18 + wx * 60, by + 18 + wy * 60, bx + 46 + wx * 60, by + 46 + wy * 60, windows)
                }
            }
        }

        canvas.drawRect(0f, groundY, WIDTH.toFloat(), HEIGHT.toFloat(), Paint().apply { color = Color.rgb(84, 168, 88) })
        canvas.drawRect(0f, groundY, WIDTH.toFloat(), groundY + 34f, Paint().apply { color = Color.rgb(112, 204, 112) })
        val grid = Paint().apply { color = Color.argb(35, 0, 0, 0); strokeWidth = 2f; style = Paint.Style.STROKE }
        val gridShift = (global * 160f) % 90f
        var gx = -90f - gridShift
        while (gx < WIDTH) {
            canvas.drawLine(gx, groundY, gx, HEIGHT.toFloat(), grid)
            gx += 90f
        }
        var gy = groundY
        while (gy < HEIGHT) {
            canvas.drawLine(0f, gy, WIDTH.toFloat(), gy, grid)
            gy += 90f
        }

        val t = global * 12.0 * PI
        drawChar(canvas, WIDTH * 0.5f, groundY, 1.05f, Color.rgb(255, 210, 70), Color.rgb(60, 120, 220), 0, sin(t).toFloat() * 18f, sin(t).toFloat() * 12f)
        drawChar(canvas, WIDTH * 0.22f, groundY, 0.78f, Color.rgb(120, 220, 255), Color.rgb(80, 180, 120), 1, sin(t + 1.3).toFloat() * 14f, sin(t + 1.3).toFloat() * 9f)
        drawChar(canvas, WIDTH * 0.78f, groundY, 0.74f, Color.rgb(255, 160, 160), Color.rgb(150, 90, 200), 2, sin(t + 2.6).toFloat() * 22f, sin(t + 2.6).toFloat() * 14f)

        drawProp(canvas, panel.index, groundY, local)

        drawScrim(canvas)

        val pip = Paint().apply { color = Color.argb(130, 255, 255, 255) }
        val activePip = Paint().apply { color = accent }
        repeat(panels.size) { i ->
            val x = WIDTH / 2f - (panels.size * 36f) / 2f + i * 36f
            canvas.drawRoundRect(RectF(x, 66f, x + 20f, 74f), 4f, 4f, if (i == beat) activePip else pip)
        }

        val slide = (1f - local).coerceIn(0f, 1f) * 44f
        drawCaptionBubble(
            canvas = canvas,
            label = panel.label,
            text = panel.text,
            accent = accent,
            alignRight = beat % 2 == 1,
            reveal = (local * 2.6f).coerceAtMost(1f),
            slide = slide,
            kind = panel.kind,
        )

        // part label badge (thumbnail/visible on first frames)
        if (episode.isPart) {
            val badge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
            val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(30, 30, 30); textSize = 34f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) letterSpacing = 0.08f
            }
            val label = episode.partLabel
            val tw = badgeText.measureText(label)
            val bx = WIDTH - PAD - tw - 36f
            val by = 52f
            canvas.drawRoundRect(RectF(bx, by, bx + tw + 36f, by + 54f), 14f, 14f, badge)
            canvas.drawText(label, bx + 18f, by + 38f, badgeText)
        }

        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 230, 230, 230); textSize = 34f }
        val bottomLeft = if (episode.isPart) "BlockShorts • ${episode.partLabel}" else "BlockShorts • ${episode.date}"
        canvas.drawText(bottomLeft, PAD, HEIGHT - 90f, small)
        val right = "${beat + 1}/${panels.size}"
        canvas.drawText(right, WIDTH - PAD - small.measureText(right), HEIGHT - 90f, small)

        canvas.drawRect(0f, HEIGHT - 8f, WIDTH * global, HEIGHT.toFloat(), Paint().apply { color = accent })
    }

    private fun drawChar(
        canvas: Canvas, cx: Float, groundY: Float, scale: Float,
        shirt: Int, pants: Int, mood: Int, bob: Float, swing: Float,
    ) {
        canvas.save()
        canvas.translate(0f, -bob)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun box(l: Float, t: Float, r: Float, b: Float) =
            RectF(cx + l * scale, groundY + t * scale, cx + r * scale, groundY + b * scale)

        p.color = pants
        canvas.drawRoundRect(box(-55f, -170f, -10f, -10f), 10f, 10f, p)
        canvas.drawRoundRect(box(10f, -170f, 55f, -10f), 10f, 10f, p)
        p.color = shirt
        canvas.drawRoundRect(box(-70f, -340f, 70f, -160f), 14f, 14f, p)
        canvas.drawRoundRect(box(-120f, -330f + swing, -70f, -190f + swing), 12f, 12f, p)
        canvas.drawRoundRect(box(70f, -330f - swing, 120f, -190f - swing), 12f, 12f, p)
        p.color = Color.rgb(255, 224, 189)
        canvas.drawRoundRect(box(-75f, -470f, 75f, -330f), 16f, 16f, p)
        p.color = Color.BLACK
        val eyeY = groundY - 410f * scale
        canvas.drawRect(cx - 38f * scale, eyeY - 10f * scale, cx - 18f * scale, eyeY + 10f * scale, p)
        canvas.drawRect(cx + 18f * scale, eyeY - 10f * scale, cx + 38f * scale, eyeY + 10f * scale, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6f * scale
        p.strokeCap = Paint.Cap.ROUND
        val mouthY = groundY - 365f * scale
        if (mood % 2 == 0) {
            canvas.drawArc(RectF(cx - 25f * scale, mouthY - 18f * scale, cx + 25f * scale, mouthY + 18f * scale), 0f, 180f, false, p)
        } else {
            canvas.drawArc(RectF(cx - 25f * scale, mouthY - 10f * scale, cx + 25f * scale, mouthY + 26f * scale), 180f, 180f, false, p)
        }
        p.style = Paint.Style.FILL
        p.color = Color.rgb(90, 60, 40)
        canvas.drawRoundRect(box(-78f, -500f, 78f, -450f), 10f, 10f, p)
        canvas.restore()
    }

    private fun drawProp(canvas: Canvas, index: Int, groundY: Float, local: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val bounce = (sin(local * 4.0 * PI).toFloat() * 26f).coerceAtLeast(0f)
        when (index % 5) {
            0 -> {
                p.color = Color.rgb(255, 230, 80)
                canvas.drawRoundRect(RectF(WIDTH - 260f, groundY - 240f - bounce, WIDTH - 120f, groundY - 100f - bounce), 16f, 16f, p)
                p.color = Color.BLACK
                p.textSize = 72f
                canvas.drawText("!", WIDTH - 210f, groundY - 150f - bounce, p)
            }
            1 -> {
                p.color = Color.rgb(255, 120, 120)
                canvas.drawCircle(WIDTH * 0.5f, groundY - 400f - bounce, 46f, p)
            }
            2 -> {
                p.color = Color.rgb(255, 255, 255)
                canvas.save()
                canvas.rotate(12f * sin(local * 6.0 * PI).toFloat(), 220f, groundY - 290f)
                canvas.drawRoundRect(RectF(120f, groundY - 360f, 320f, groundY - 220f), 20f, 20f, p)
                canvas.restore()
            }
            3 -> {
                p.color = Color.rgb(180, 120, 255)
                canvas.drawRoundRect(RectF(WIDTH - 340f - bounce, groundY - 340f, WIDTH - 140f - bounce, groundY - 140f), 20f, 20f, p)
            }
            else -> {
                p.color = Color.rgb(255, 215, 0)
                for (i in 0..4) {
                    canvas.drawCircle(200f + i * 160f, 260f + i * 40f + bounce, 18f, p)
                }
            }
        }
    }

    /** Chat-style caption: alternating blocky speech bubbles with a reveal animation. */
    private fun drawCaptionBubble(
        canvas: Canvas,
        label: String,
        text: String,
        accent: Int,
        alignRight: Boolean,
        reveal: Float,
        slide: Float,
        kind: PanelKind,
    ) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val words = text.split(" ")
        val shown = words.take(max(1, (words.size * reveal).toInt())).joinToString(" ")
        val maxTextWidth = WIDTH - PAD * 2 - 72f
        val lines = wrapText(shown, textPaint, maxTextWidth).take(4)
        val lineH = 56f
        val bubbleW = (lines.maxOfOrNull { textPaint.measureText(it) } ?: 0f)
            .let { (it + 56f).coerceIn(220f, maxTextWidth + 56f) }
        val bubbleH = lines.size * lineH + 54f
        val baseX = if (alignRight) WIDTH - PAD - bubbleW else PAD
        val x = baseX + if (alignRight) slide else -slide
        val top = HEIGHT - 250f - bubbleH + slide * 0.25f

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) letterSpacing = 0.1f
        }
        val lw = labelPaint.measureText(label.uppercase())
        canvas.drawRoundRect(
            RectF(x, top - 46f, x + lw + 28f, top - 6f), 12f, 12f,
            Paint().apply { color = if (kind == PanelKind.PUNCHLINE) accent else Color.argb(220, 46, 54, 74) }
        )
        canvas.drawText(label.uppercase(), x + 14f, top - 14f, labelPaint)

        canvas.drawRoundRect(
            RectF(x, top, x + bubbleW, top + bubbleH), 26f, 26f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(230, 20, 26, 42) }
        )
        canvas.drawRoundRect(
            RectF(x + 2f, top + 2f, x + bubbleW - 2f, top + bubbleH - 2f), 24f, 24f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (alignRight) accent else Color.argb(210, 120, 220, 255)
                style = Paint.Style.STROKE
                strokeWidth = 3f
            }
        )

        val avX = if (alignRight) x + bubbleW - 4f else x - 30f
        canvas.drawRoundRect(
            RectF(avX, top + bubbleH - 48f, avX + 34f, top + bubbleH - 14f), 8f, 8f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (alignRight) accent else Color.rgb(120, 220, 255)
            }
        )
        lines.forEachIndexed { i, line ->
            canvas.drawText(line, x + 28f, top + 52f + i * lineH, textPaint)
        }
    }

    private fun drawScrim(canvas: Canvas) {
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), Paint().apply {
            shader = LinearGradient(
                0f, HEIGHT * 0.42f, 0f, HEIGHT.toFloat(),
                intArrayOf(Color.TRANSPARENT, Color.argb(120, 0, 0, 0), Color.argb(225, 0, 0, 0)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
        })
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), 240f, Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, 240f, Color.argb(140, 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        })
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val lines = mutableListOf<String>()
        var current = ""
        for (word in text.split(" ")) {
            val test = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(test) <= maxWidth) current = test
            else {
                if (current.isNotEmpty()) lines.add(current)
                current = word
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines.ifEmpty { listOf(text) }
    }

    private fun writeImage(bitmap: Bitmap, image: Image) {
        val w = image.width
        val h = image.height
        val src = if (w == bitmap.width && h == bitmap.height) bitmap
        else Bitmap.createScaledBitmap(bitmap, w, h, true)
        try {
            val pixels = IntArray(w * h)
            src.getPixels(pixels, 0, w, 0, 0, w, h)

            val yPlane = image.planes[0]
            val uPlane = image.planes[1]
            val vPlane = image.planes[2]
            val yBuf = yPlane.buffer
            val uBuf = uPlane.buffer
            val vBuf = vPlane.buffer
            val yRow = yPlane.rowStride
            val yPix = yPlane.pixelStride
            val uRow = uPlane.rowStride
            val uPix = uPlane.pixelStride
            val vRow = vPlane.rowStride
            val vPix = vPlane.pixelStride

            for (row in 0 until h) {
                for (col in 0 until w) {
                    yBuf.put(row * yRow + col * yPix, luma(pixels[row * w + col]))
                }
            }
            for (by in 0 until h / 2) {
                for (bx in 0 until w / 2) {
                    uBuf.put(by * uRow + bx * uPix, chroma(pixels, w, by, bx, u = true))
                    vBuf.put(by * vRow + bx * vPix, chroma(pixels, w, by, bx, u = false))
                }
            }
        } finally {
            if (src !== bitmap) src.recycle()
        }
    }

    /** Queue a frame as the exact planar/semi-planar layout the encoder asked for. */
    private fun writeYuv(
        codec: MediaCodec,
        inIndex: Int,
        bmp: Bitmap,
        pts: Long,
        colorFormat: Int,
    ) {
        val buffer = codec.getInputBuffer(inIndex)
            ?: throw IOException("No input ByteBuffer for colour format $colorFormat")
        buffer.clear()
        val w = bmp.width
        val h = bmp.height
        if (buffer.remaining() < w * h * 3 / 2) {
            throw IOException("Encoder input buffer is too small for a frame")
        }
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) buffer.put(luma(pixels[i]))
        if (colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar) {
            for (by in 0 until h / 2) {
                for (bx in 0 until w / 2) buffer.put(chroma(pixels, w, by, bx, u = true))
            }
            for (by in 0 until h / 2) {
                for (bx in 0 until w / 2) buffer.put(chroma(pixels, w, by, bx, u = false))
            }
        } else {
            for (by in 0 until h / 2) {
                for (bx in 0 until w / 2) {
                    buffer.put(chroma(pixels, w, by, bx, u = false))
                    buffer.put(chroma(pixels, w, by, bx, u = true))
                }
            }
        }
        codec.queueInputBuffer(inIndex, 0, buffer.position(), pts, 0)
    }

    private fun luma(c: Int): Byte {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return (((77 * r + 150 * g + 29 * b + 128) shr 8) + 16).coerceIn(16, 235).toByte()
    }

    private fun chroma(pixels: IntArray, w: Int, by: Int, bx: Int, u: Boolean): Byte {
        var total = 0
        for (dy in 0..1) {
            for (dx in 0..1) {
                val c = pixels[(by * 2 + dy) * w + (bx * 2 + dx)]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                total += if (u) {
                    ((128 * b - 43 * r - 85 * g + 128) shr 8) + 128
                } else {
                    ((128 * r - 107 * g - 21 * b + 128) shr 8) + 128
                }
            }
        }
        return (total / 4).coerceIn(16, 240).toByte()
    }
}
