package com.shadow.spout.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import com.shadow.spout.R
import kotlin.math.max
import kotlin.math.min

/**
 * Draws the exact 9:16 (1080x1920) TikTok card that gets saved/shared,
 * so the in-app full screen carousel is a true preview of the exported image.
 */
object PanelRenderer {
    const val WIDTH = 1080
    const val HEIGHT = 1920

    private const val PAD = 84
    private const val BOTTOM = 196f
    private const val BRAND = "SPOUT"
    private const val FOOTER = "@spout · daily dev humor"

    private val ink = Color.argb(255, 245, 241, 232)
    private val inkMuted = Color.argb(140, 245, 241, 232)
    private val bg = Color.argb(255, 11, 12, 15)

    fun render(context: Context, episode: Episode, panels: List<Panel>, index: Int, accent: Int): Bitmap {
        val panel = panels.getOrElse(index) { panels.first() }
        val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(bg)

        drawArt(canvas, context, panel.artKey)
        drawScrim(canvas, accent)

        val display = runCatching { ResourcesCompat.getFont(context, R.font.bricolage_bold) }.getOrNull() ?: Typeface.DEFAULT_BOLD
        val ui = runCatching { ResourcesCompat.getFont(context, R.font.figtree_semibold) }.getOrNull() ?: Typeface.DEFAULT_BOLD

        // top brand
        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = ui
            textSize = 30f
            color = inkMuted
            letterSpacing = 0.18f
        }
        canvas.drawText(BRAND, PAD.toFloat(), 128f, brandPaint)

        // counter chip (top right)
        val counter = "${index + 1} / ${panels.size}"
        val counterPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = ui
            textSize = 32f
            color = ink
        }
        val chipTextWidth = counterPaint.measureText(counter)
        val chip = RectF(WIDTH - PAD - chipTextWidth - 48f, 88f, WIDTH - PAD.toFloat(), 150f)
        canvas.drawRoundRect(chip, 31f, 31f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 11, 12, 15) })
        canvas.drawText(counter, chip.left + 24f, 128f, counterPaint)

        // main text, bottom aligned
        val size = if (panel.kind == PanelKind.BEAT) 62f else 78f
        val mainPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = display
            textSize = size
            color = ink
        }
        val textWidth = WIDTH - PAD * 2
        val layout = StaticLayout.Builder
            .obtain(panel.text, 0, panel.text.length, mainPaint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.12f)
            .setIncludePad(false)
            .setMaxLines(if (panel.kind == PanelKind.BEAT) 7 else 6)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = ui
            textSize = 34f
            color = accent
            letterSpacing = 0.2f
        }
        val layoutTop = HEIGHT - BOTTOM - layout.height
        val labelY = layoutTop - 42f

        if (panel.kind == PanelKind.PUNCHLINE) {
            val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
            canvas.drawRoundRect(RectF(PAD.toFloat(), labelY - 76f, PAD + 96f, labelY - 66f), 5f, 5f, bar)
        }

        canvas.drawText(panel.label, PAD.toFloat(), labelY, labelPaint)
        canvas.save()
        canvas.translate(PAD.toFloat(), layoutTop)
        layout.draw(canvas)
        canvas.restore()

        // footer
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 245, 241, 232) }
        canvas.drawRect(PAD.toFloat(), HEIGHT - 148f, WIDTH - PAD.toFloat(), HEIGHT - 146f, linePaint)
        val footPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = ui
            textSize = 26f
            color = inkMuted
        }
        canvas.drawText(FOOTER, PAD.toFloat(), HEIGHT - 100f, footPaint)
        val right = episode.date
        val rightWidth = footPaint.measureText(right)
        canvas.drawText(right, WIDTH - PAD - rightWidth, HEIGHT - 100f, footPaint)

        return bmp
    }

    private fun drawArt(canvas: Canvas, context: Context, key: String) {
        if (PosterArt.isPoster(key)) {
            PosterArt.draw(canvas, key)
            return
        }
        drawLegacyArt(canvas, context, key)
    }

    /**
     * Older episodes stored square `.webp` keys. Cover-cropping those cut off
     * ~44% of the width, so instead: a heavily downsampled copy fills the
     * frame as a soft backdrop, then the whole image is fitted on top.
     */
    private fun drawLegacyArt(canvas: Canvas, context: Context, key: String) {
        val bmp = decode(context, key) ?: return
        try {
            val tinyW = max(1, bmp.width / 28)
            val tinyH = max(1, bmp.height / 28)
            val tiny = Bitmap.createScaledBitmap(bmp, tinyW, tinyH, true)
            try {
                val scale = max(WIDTH.toFloat() / tiny.width, HEIGHT.toFloat() / tiny.height)
                val dw = tiny.width * scale
                val dh = tiny.height * scale
                val dx = (WIDTH - dw) / 2f
                val dy = (HEIGHT - dh) / 2f
                canvas.drawBitmap(
                    tiny, null, RectF(dx, dy, dx + dw, dy + dh),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                )
            } finally {
                tiny.recycle()
            }
            canvas.drawColor(Color.argb(150, 8, 10, 14))

            val fit = min(WIDTH.toFloat() / bmp.width, HEIGHT * 0.66f / bmp.height)
            val fw = bmp.width * fit
            val fh = bmp.height * fit
            val fx = (WIDTH - fw) / 2f
            val fy = 130f + (HEIGHT * 0.66f - fh) / 2f
            canvas.drawBitmap(
                bmp, null, RectF(fx, fy, fx + fw, fy + fh),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
        } finally {
            bmp.recycle()
        }
    }

    private fun decode(context: Context, key: String): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.assets.open("art/$key").use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outHeight / sample > 2400) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.assets.open("art/$key").use { BitmapFactory.decodeStream(it, null, opts) }
    }.getOrNull()

    private fun drawScrim(canvas: Canvas, accent: Int) {
        val bottom = Paint().apply {
            shader = LinearGradient(
                0f, HEIGHT * 0.20f, 0f, HEIGHT.toFloat(),
                intArrayOf(
                    Color.argb(0, 11, 12, 15),
                    Color.argb(140, 11, 12, 15),
                    Color.argb(224, 11, 12, 15),
                    Color.argb(255, 11, 12, 15)
                ),
                floatArrayOf(0f, 0.45f, 0.76f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bottom)

        val top = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, HEIGHT * 0.22f,
                Color.argb(160, 11, 12, 15), Color.argb(0, 11, 12, 15),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT * 0.22f, top)

        val glow = Paint().apply {
            shader = LinearGradient(
                0f, HEIGHT * 0.62f, 0f, HEIGHT.toFloat(),
                Color.argb(0, Color.red(accent), Color.green(accent), Color.blue(accent)),
                Color.argb(38, Color.red(accent), Color.green(accent), Color.blue(accent)),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, HEIGHT * 0.62f, WIDTH.toFloat(), HEIGHT.toFloat(), glow)
    }
}
