package com.shadow.blockshorts.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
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
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.TypedValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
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
        else Color.rgb(29, 111, 184)
    }

    suspend fun render(
        context: Context,
        episode: Episode,
        accent: Int? = null,
        onProgress: (Float) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        renderBlocking(context, episode, accent, onProgress)
    }

    /** Blocking version so callers can serialize renders of the same episode. */
    fun renderBlocking(
        context: Context,
        episode: Episode,
        accent: Int? = null,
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
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL)
        }

        var muxer: MediaMuxer? = null
        var track = -1
        var muxerStarted = false
        var inputDone = false
        var outputDone = false
        var frame = 0
        val info = MediaCodec.BufferInfo()

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000L)
                    if (inIndex >= 0) {
                        if (frame >= totalFrames) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            drawFrame(bitmap, episode, panels, frame, totalFrames, color)
                            val pts = frame.toLong() * 1_000_000L / FPS
                            // Some encoders expose the input as an Image; others don't.
                            // Try Image first, fall back to a raw NV21 ByteBuffer.
                            val image = runCatching { codec.getInputImage(inIndex) }.getOrNull()
                            val usable = image != null &&
                                image.format == ImageFormat.YUV420_888 &&
                                image.planes.size >= 3
                            var wroteViaImage = false
                            if (image != null && usable) {
                                try {
                                    writeImage(bitmap, image)
                                    wroteViaImage = true
                                } catch (e: Exception) {
                                    wroteViaImage = false
                                } finally {
                                    // The Image must be closed before its buffer is queued.
                                    image.close()
                                }
                            }
                            if (wroteViaImage) {
                                codec.queueInputBuffer(inIndex, 0, 0, pts, 0)
                            } else {
                                writeAsByteBuffer(codec, inIndex, bitmap, pts)
                            }
                            frame++
                            if (frame % 6 == 0 || frame == totalFrames) {
                                onProgress(frame.toFloat() / totalFrames)
                            }
                        }
                    }
                }

                when (val outIndex = codec.dequeueOutputBuffer(info, 10_000L)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (muxerStarted) throw IOException("Video output format changed twice")
                        val outFormat = codec.outputFormat
                        muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                        track = muxer!!.addTrack(outFormat)
                        muxer!!.start()
                        muxerStarted = true
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER, MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                    else -> {
                        if (outIndex >= 0) {
                            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                            if (info.size > 0 && muxerStarted) {
                                codec.getOutputBuffer(outIndex)?.let { buf ->
                                    buf.position(info.offset)
                                    buf.limit(info.offset + info.size)
                                    muxer?.writeSampleData(track, buf, info)
                                }
                            }
                            codec.releaseOutputBuffer(outIndex, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        }
                    }
                }
            }
        } finally {
            bitmap.recycle()
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }

        if (!out.exists() || out.length() < 1024L) throw IOException("The encoder produced no video")
        onProgress(1f)
        out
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
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(120, 220, 255)
            textSize = 38f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) letterSpacing = 0.12f
        }
        canvas.drawText(panel.label.uppercase(), PAD + slide, HEIGHT - 430f, labelPaint)

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 60f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val words = panel.text.split(" ")
        val reveal = (local * 2.6f).coerceAtMost(1f)
        val shown = words.take(max(1, (words.size * reveal).toInt())).joinToString(" ")
        wrapText(shown, bodyPaint, WIDTH - PAD * 2).take(4).forEachIndexed { i, line ->
            canvas.drawText(line, PAD + slide, HEIGHT - 340f + i * 74f, bodyPaint)
        }

        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 230, 230, 230); textSize = 34f }
        canvas.drawText("BlockShorts • ${episode.date}", PAD, HEIGHT - 90f, small)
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
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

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
        yBuf.rewind()
        uBuf.rewind()
        vBuf.rewind()

        for (row in 0 until h) {
            for (col in 0 until w) {
                val c = pixels[row * w + col]
                val rr = (c shr 16) and 0xFF
                val gg = (c shr 8) and 0xFF
                val bb = c and 0xFF
                val yy = ((77 * rr + 150 * gg + 29 * bb + 128) shr 8) + 16
                yBuf.put(row * yRow + col * yPix, yy.coerceIn(0, 255).toByte())
            }
        }
        for (by in 0 until h / 2) {
            for (bx in 0 until w / 2) {
                var u = 0
                var v = 0
                for (dy in 0..1) {
                    for (dx in 0..1) {
                        val c = pixels[(by * 2 + dy) * w + (bx * 2 + dx)]
                        val rr = (c shr 16) and 0xFF
                        val gg = (c shr 8) and 0xFF
                        val bb = c and 0xFF
                        u += ((128 * bb - 43 * rr - 85 * gg + 128) shr 8) + 128
                        v += ((128 * rr - 107 * gg - 21 * bb + 128) shr 8) + 128
                    }
                }
                uBuf.put(by * uRow + bx * uPix, (u / 4).coerceIn(0, 255).toByte())
                vBuf.put(by * vRow + bx * vPix, (v / 4).coerceIn(0, 255).toByte())
            }
        }
    }

    /** Queue a frame through the raw input ByteBuffer (NV21). */
    private fun writeAsByteBuffer(
        codec: MediaCodec,
        inIndex: Int,
        bitmap: Bitmap,
        pts: Long,
    ) {
        val buffer = codec.getInputBuffer(inIndex)
        if (buffer != null) {
            buffer.clear()
            writeNv21(bitmap, buffer)
            codec.queueInputBuffer(inIndex, 0, buffer.position(), pts, 0)
        } else {
            codec.queueInputBuffer(inIndex, 0, 0, pts, 0)
        }
    }

    /** Fallback for encoders that don't expose getInputImage(). */
    private fun writeNv21(bitmap: Bitmap, out: ByteBuffer) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        var i = 0
        for (row in 0 until h) {
            for (col in 0 until w) {
                val c = pixels[row * w + col]
                val rr = (c shr 16) and 0xFF
                val gg = (c shr 8) and 0xFF
                val bb = c and 0xFF
                val yy = ((77 * rr + 150 * gg + 29 * bb + 128) shr 8) + 16
                out.put(i++, yy.coerceIn(0, 255).toByte())
            }
        }
        for (by in 0 until h / 2) {
            for (bx in 0 until w / 2) {
                var u = 0
                var v = 0
                for (dy in 0..1) {
                    for (dx in 0..1) {
                        val c = pixels[(by * 2 + dy) * w + (bx * 2 + dx)]
                        val rr = (c shr 16) and 0xFF
                        val gg = (c shr 8) and 0xFF
                        val bb = c and 0xFF
                        u += ((128 * bb - 43 * rr - 85 * gg + 128) shr 8) + 128
                        v += ((128 * rr - 107 * gg - 21 * bb + 128) shr 8) + 128
                    }
                }
                out.put(i++, (v / 4).coerceIn(0, 255).toByte())
                out.put(i++, (u / 4).coerceIn(0, 255).toByte())
            }
        }
    }
}
