package com.shadow.spout.data

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.random.Random

/**
 * Seeded 1080x1920 poster art, drawn at render time instead of bundled bitmaps.
 *
 * Ten palettes, water geometry and one hand-built whale sticker. There is no
 * baked-in lettering and no fixed crop, so a panel never inherits text from an
 * unrelated comic and the same variant always renders identically.
 */
object PosterArt {
    private const val W = 1080f
    private const val H = 1920f

    private data class Palette(
        val top: Int,
        val bottom: Int,
        val ink: Int,
        val glow: Int,
    )

    private val palettes = listOf(
        Palette(0xFF0B1B3A.toInt(), 0xFF1B4B8F.toInt(), 0xFFEAF6FF.toInt(), 0xFF58C7F3.toInt()),
        Palette(0xFF141026.toInt(), 0xFF4A2C7A.toInt(), 0xFFF3EEFF.toInt(), 0xFFB49CFF.toInt()),
        Palette(0xFF04211E.toInt(), 0xFF0E5A4E.toInt(), 0xFFEAFFF8.toInt(), 0xFF6FE7C4.toInt()),
        Palette(0xFF2A0E1A.toInt(), 0xFF7A2C3F.toInt(), 0xFFFFF0EA.toInt(), 0xFFFF9E7D.toInt()),
        Palette(0xFF231503.toInt(), 0xFF5A3A0C.toInt(), 0xFFFFF6E4.toInt(), 0xFFFFC96B.toInt()),
        Palette(0xFF061C24.toInt(), 0xFF0C4A5A.toInt(), 0xFFEAFDFF.toInt(), 0xFF7BE8FF.toInt()),
        Palette(0xFF1A0718.toInt(), 0xFF5C1450.toInt(), 0xFFFFEDFA.toInt(), 0xFFFF8ADB.toInt()),
        Palette(0xFF0A0A1E.toInt(), 0xFF2A2A6A.toInt(), 0xFFF0F1FF.toInt(), 0xFF9AA7FF.toInt()),
        Palette(0xFF081A12.toInt(), 0xFF165C38.toInt(), 0xFFEBFFF1.toInt(), 0xFF8BF0A6.toInt()),
        Palette(0xFF101317.toInt(), 0xFF35404E.toInt(), 0xFFF4F7FA.toInt(), 0xFFC7D3E0.toInt()),
    )

    fun isPoster(key: String): Boolean = key.startsWith("poster:")

    fun variantOf(key: String): Int =
        key.substringAfter("poster:", "").toIntOrNull()?.coerceIn(0, palettes.lastIndex) ?: 0

    /** Draws a full-bleed poster; 1080x1920, no text. */
    fun draw(canvas: Canvas, key: String) {
        val variant = variantOf(key)
        val p = palettes[variant]
        val r = Random(variant * 7919 + 17)

        backdrop(canvas, p)
        glow(canvas, p, r)
        waves(canvas, p, r, variant)
        bubbles(canvas, p, r)
        whale(canvas, p, r, variant)
        vignette(canvas)
    }

    private fun backdrop(canvas: Canvas, p: Palette) {
        val paint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, W * 0.35f, H,
                intArrayOf(p.top, p.bottom, darken(p.bottom)),
                floatArrayOf(0f, 0.62f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, W, H, paint)

        val band = Paint().apply {
            shader = LinearGradient(
                0f, H * 0.42f, W, H * 0.72f,
                intArrayOf(Color.TRANSPARENT, Color.argb(56, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, H * 0.42f, W, H * 0.72f, band)
    }

    private fun glow(canvas: Canvas, p: Palette, r: Random) {
        val cx = W * (0.38f + r.nextFloat() * 0.24f)
        val cy = H * (0.34f + r.nextFloat() * 0.08f)
        val paint = Paint().apply {
            shader = RadialGradient(
                cx, cy, W * 0.72f,
                intArrayOf(
                    withAlpha(p.glow, 120),
                    withAlpha(p.glow, 42),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, W * 0.72f, paint)
    }

    private fun waves(canvas: Canvas, p: Palette, r: Random, variant: Int) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        repeat(4) { i ->
            val y = H * 0.56f + i * H * 0.055f
            val amp = 22f + i * 9f + r.nextFloat() * 16f
            val phase = variant * 0.8f + i * 0.9f + r.nextFloat()
            val path = Path()
            var x = -40f
            path.moveTo(x, y + waveY(x, y, amp, phase))
            while (x <= W + 40f) {
                x += 24f
                path.lineTo(x, y + waveY(x, y, amp, phase))
            }
            stroke.color = withAlpha(p.ink, 26 + i * 14)
            stroke.strokeWidth = 4f + i * 1.4f
            canvas.drawPath(path, stroke)
        }

        // soft filled sea at the bottom (behind the scrim, adds depth)
        val fill = Paint().apply {
            shader = LinearGradient(
                0f, H * 0.82f, 0f, H,
                withAlpha(p.glow, 34), Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, H * 0.82f, W, H, fill)
    }

    private fun waveY(x: Float, y: Float, amp: Float, phase: Float): Float =
        (kotlin.math.sin(x / 190.0 + phase) * amp + kotlin.math.sin(x / 74.0 + phase * 1.7) * amp * 0.33).toFloat()

    private fun bubbles(canvas: Canvas, p: Palette, r: Random) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        repeat(26) {
            val x = r.nextFloat() * W
            val y = H * (0.08f + r.nextFloat() * 0.48f)
            val radius = 6f + r.nextFloat() * 26f
            paint.color = withAlpha(p.ink, 18 + r.nextInt(40))
            paint.strokeWidth = 2f + r.nextFloat() * 2.5f
            canvas.drawCircle(x, y, radius, paint)
            if (r.nextFloat() > 0.6f) {
                paint.color = withAlpha(p.ink, 60)
                canvas.drawCircle(x - radius * 0.3f, y - radius * 0.3f, radius * 0.18f, paint)
            }
        }
    }

    private fun whale(canvas: Canvas, p: Palette, r: Random, variant: Int) {
        val scale = 0.86f + r.nextFloat() * 0.28f
        val cx = W * (0.4f + r.nextFloat() * 0.2f)
        val cy = H * (0.37f + r.nextFloat() * 0.06f)
        val tilt = (r.nextFloat() - 0.5f) * 12f

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(tilt)
        canvas.scale(scale, scale)

        // sticker shadow
        canvas.drawOval(
            RectF(-300f, -180f, 330f, 220f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(60, 0, 0, 0) }
        )

        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(p.ink, 235)
            style = Paint.Style.FILL
        }
        val detail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(p.ink, 90)
            style = Paint.Style.FILL
        }

        // tail flukes
        val tail = Path().apply {
            moveTo(-200f, -4f)
            cubicTo(-268f, -72f, -336f, -78f, -376f, -34f)
            cubicTo(-330f, -2f, -292f, 4f, -252f, 14f)
            close()
            moveTo(-200f, 22f)
            cubicTo(-272f, 62f, -330f, 78f, -372f, 50f)
            cubicTo(-330f, 18f, -292f, 12f, -252f, 6f)
            close()
        }
        canvas.drawPath(tail, outline)

        // body
        val body = Path().apply {
            moveTo(-222f, 8f)
            cubicTo(-212f, -106f, -82f, -146f, 62f, -126f)
            cubicTo(172f, -110f, 228f, -42f, 218f, 26f)
            cubicTo(208f, 102f, 92f, 138f, -30f, 122f)
            cubicTo(-140f, 108f, -228f, 72f, -222f, 8f)
            close()
        }
        canvas.drawPath(body, outline)

        // belly + fin
        val belly = Path().apply {
            moveTo(-176f, 46f)
            cubicTo(-116f, 118f, 62f, 132f, 192f, 66f)
            cubicTo(150f, 118f, 20f, 148f, -72f, 124f)
            cubicTo(-132f, 112f, -168f, 88f, -176f, 46f)
            close()
        }
        canvas.drawPath(belly, detail)

        val fin = Path().apply {
            moveTo(-20f, 84f)
            cubicTo(-6f, 140f, 40f, 158f, 72f, 146f)
            cubicTo(48f, 116f, 26f, 96f, 20f, 76f)
            close()
        }
        canvas.drawPath(fin, detail)

        // eye
        canvas.drawCircle(132f, -52f, 15f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(235, 12, 16, 24) })
        canvas.drawCircle(137f, -57f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(p.ink, 240) })

        // spout, shape varies per variant
        val spout = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 10f
            strokeCap = Paint.Cap.ROUND
            color = withAlpha(p.ink, 210)
        }
        val spoutPath = Path().apply {
            moveTo(52f, -120f)
            when (variant % 3) {
                0 -> {
                    cubicTo(46f, -186f, 76f, -226f, 110f, -248f)
                    moveTo(52f, -120f)
                    cubicTo(18f, -178f, 6f, -218f, 10f, -256f)
                }
                1 -> {
                    cubicTo(44f, -192f, 62f, -240f, 52f, -278f)
                    moveTo(52f, -120f)
                    cubicTo(96f, -178f, 132f, -196f, 158f, -232f)
                }
                else -> {
                    cubicTo(36f, -188f, 40f, -236f, 66f, -272f)
                    moveTo(58f, -124f)
                    cubicTo(84f, -172f, 96f, -214f, 128f, -240f)
                }
            }
        }
        canvas.drawPath(spoutPath, spout)

        val drop = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(p.ink, 190) }
        repeat(5) { i ->
            val dx = 6f + i * 34f + r.nextFloat() * 8f
            val dy = -262f - r.nextFloat() * 34f
            canvas.drawCircle(dx, dy, 5f + r.nextFloat() * 5f, drop)
        }

        canvas.restore()
    }

    private fun vignette(canvas: Canvas) {
        val paint = Paint().apply {
            shader = RadialGradient(
                W / 2f, H * 0.42f, W * 0.92f,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(110, 4, 6, 10)),
                floatArrayOf(0f, 0.72f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, W, H, paint)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun darken(color: Int): Int = Color.rgb(
        (Color.red(color) * 0.55f).toInt(),
        (Color.green(color) * 0.55f).toInt(),
        (Color.blue(color) * 0.55f).toInt(),
    )
}
