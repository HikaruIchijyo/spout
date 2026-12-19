package com.shadow.blockshorts.data

import android.content.Context
import android.graphics.*
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Renders a 9:16 panel as a simple blocky scene (original, no Roblox assets).
 * Same renderer used for preview and export.
 */
object PanelRenderer {
    const val WIDTH = 1080
    const val HEIGHT = 1920
    private const val PAD = 72f

    fun render(context: Context, episode: Episode, panels: List<Panel>, index: Int, accent: Int = 0): Bitmap {
        val panel = panels[index.coerceIn(0, panels.lastIndex)]
        val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val r = Random((episode.id + panel.index).hashCode())

        val skyTop = Color.rgb(90, 170, 255)
        val skyBottom = Color.rgb(185, 230, 255)
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, HEIGHT.toFloat(), skyTop, skyBottom, Shader.TileMode.CLAMP)
        })

        // ground
        val groundY = HEIGHT * 0.62f
        canvas.drawRect(0f, groundY, WIDTH.toFloat(), HEIGHT.toFloat(), Paint().apply { color = Color.rgb(86, 170, 90) })
        canvas.drawRect(0f, groundY, WIDTH.toFloat(), groundY + 40f, Paint().apply { color = Color.rgb(110, 200, 110) })
        // block grid
        val grid = Paint().apply { color = Color.argb(35, 0, 0, 0); strokeWidth = 2f; style = Paint.Style.STROKE }
        var x = 0f
        while (x < WIDTH) { canvas.drawLine(x, groundY, x, HEIGHT.toFloat(), grid); x += 90f }
        var y = groundY
        while (y < HEIGHT) { canvas.drawLine(0f, y, WIDTH.toFloat(), y, grid); y += 90f }

        // distant blocks/buildings
        val bPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val colors = listOf(Color.rgb(120,130,210), Color.rgb(230,180,120), Color.rgb(150,210,200), Color.rgb(210,140,160))
        for (i in 0..5) {
            val bw = 120f + r.nextInt(120)
            val bh = 120f + r.nextInt(260)
            val bx = 40f + i * 170f + r.nextInt(40)
            val by = groundY - bh
            bPaint.color = colors[i % colors.size]
            canvas.drawRoundRect(RectF(bx, by, bx + bw, groundY), 12f, 12f, bPaint)
            bPaint.color = Color.argb(40,255,255,255)
            for (wy in 0..((bh/70).toInt())) for (wx in 0..((bw/70).toInt()))
                canvas.drawRect(bx+18+wx*60, by+18+wy*60, bx+48+wx*60, by+48+wy*60, bPaint)
        }

        // main blocky character
        drawCharacter(canvas, WIDTH * 0.5f, groundY, 1.0f, Color.rgb(255, 210, 70), Color.rgb(60, 120, 220), panel.index)
        // side character
        drawCharacter(canvas, WIDTH * 0.22f, groundY, 0.78f, Color.rgb(120, 220, 255), Color.rgb(80, 180, 120), panel.index + 7)
        drawCharacter(canvas, WIDTH * 0.78f, groundY, 0.74f, Color.rgb(255, 160, 160), Color.rgb(150, 90, 200), panel.index + 13)

        // action prop per panel
        val prop = Paint(Paint.ANTI_ALIAS_FLAG)
        when (panel.index % 5) {
            0 -> { prop.color = Color.rgb(255,230,80); canvas.drawRoundRect(RectF(WIDTH-260f, groundY-260f, WIDTH-120f, groundY-120f), 16f,16f, prop)
                   prop.color = Color.BLACK; prop.textSize = 72f; canvas.drawText("!", WIDTH-210f, groundY-170f, prop) }
            1 -> { prop.color = Color.rgb(255,120,120); canvas.drawCircle(WIDTH*0.5f, groundY-420f, 46f, prop) }
            2 -> { prop.color = Color.rgb(255,255,255); canvas.drawRoundRect(RectF(120f, groundY-360f, 320f, groundY-220f), 20f,20f, prop) }
            3 -> { prop.color = Color.rgb(180,120,255); canvas.drawRoundRect(RectF(WIDTH-340f, groundY-340f, WIDTH-140f, groundY-140f), 20f,20f, prop) }
            else -> { prop.color = Color.rgb(255,215,0); for(i in 0..4) canvas.drawCircle(200f+i*160f, 260f+i*40f, 18f, prop) }
        }

        drawScrim(canvas)
        drawTextBlock(canvas, episode, panel)
        return bmp
    }

    private fun drawCharacter(canvas: Canvas, cx: Float, groundY: Float, scale: Float, shirt: Int, pants: Int, mood: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun R(l:Float,t:Float,r:Float,b:Float)=RectF(cx+l*scale, groundY+t*scale, cx+r*scale, groundY+b*scale)
        // legs
        p.color = pants
        canvas.drawRoundRect(R(-55f,-170f,-10f,-10f), 10f,10f,p)
        canvas.drawRoundRect(R(10f,-170f,55f,-10f), 10f,10f,p)
        // body
        p.color = shirt
        canvas.drawRoundRect(R(-70f,-340f,70f,-160f), 14f,14f,p)
        // arms
        p.color = shirt
        canvas.drawRoundRect(R(-120f,-330f,-70f,-190f), 12f,12f,p)
        canvas.drawRoundRect(R(70f,-330f,120f,-190f), 12f,12f,p)
        // head
        p.color = Color.rgb(255, 224, 189)
        canvas.drawRoundRect(R(-75f,-470f,75f,-330f), 16f,16f,p)
        // face
        p.color = Color.BLACK
        val eyeY = groundY - 410f*scale
        canvas.drawRect(cx-38f*scale, eyeY-10f*scale, cx-18f*scale, eyeY+10f*scale, p)
        canvas.drawRect(cx+18f*scale, eyeY-10f*scale, cx+38f*scale, eyeY+10f*scale, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 6f*scale; p.strokeCap = Paint.Cap.ROUND
        val mouthY = groundY - 365f*scale
        if (mood % 2 == 0) canvas.drawArc(RectF(cx-25f*scale, mouthY-18f*scale, cx+25f*scale, mouthY+18f*scale), 0f, 180f, false, p)
        else canvas.drawArc(RectF(cx-25f*scale, mouthY-10f*scale, cx+25f*scale, mouthY+26f*scale), 180f, 180f, false, p)
        p.style = Paint.Style.FILL
        // hair/hat block
        p.color = Color.rgb(90, 60, 40)
        canvas.drawRoundRect(R(-78f,-500f,78f,-450f), 10f,10f,p)
    }

    private fun drawScrim(canvas: Canvas) {
        val bottom = Paint().apply {
            shader = LinearGradient(
                0f, HEIGHT * 0.45f, 0f, HEIGHT.toFloat(),
                intArrayOf(Color.TRANSPARENT, Color.argb(120,0,0,0), Color.argb(220,0,0,0)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bottom)
        val top = Paint().apply {
            shader = LinearGradient(0f,0f,0f,260f, Color.argb(140,0,0,0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f,0f,WIDTH.toFloat(),260f, top)
    }

    private fun drawTextBlock(canvas: Canvas, episode: Episode, panel: Panel) {
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120,220,255); textSize = 40f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); letterSpacing = 0.12f }
        val label = panel.label.uppercase()
        canvas.drawText(label, PAD, HEIGHT - 430f, labelPaint)

        val body = panel.text
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 64f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val lines = wrapText(body, bodyPaint, WIDTH - PAD * 2)
        var y = HEIGHT - 340f
        for (line in lines.take(4)) { canvas.drawText(line, PAD, y, bodyPaint); y += 78f }

        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220,230,230,230); textSize = 36f }
        canvas.drawText("BlockShorts • ${episode.date}", PAD, HEIGHT - 90f, small)
        val right = "${panel.index + 1}/5"
        canvas.drawText(right, WIDTH - PAD - small.measureText(right), HEIGHT - 90f, small)
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var cur = ""
        for (w in words) {
            val test = if (cur.isEmpty()) w else "$cur $w"
            if (paint.measureText(test) <= maxWidth) cur = test else { if (cur.isNotEmpty()) lines.add(cur); cur = w }
        }
        if (cur.isNotEmpty()) lines.add(cur)
        return lines.ifEmpty { listOf(text) }
    }
}
