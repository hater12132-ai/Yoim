package com.yoim.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import kotlin.math.*
import kotlin.random.Random

/**
 * Port of loading_screen-2.py (tablet ASCII boot splash).
 * Pixel-X builds with scramble/scanline/glitch; percent jumps; side boot log + hex on landscape.
 */
class AsciiLoadingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var version: String = "V0.6.8"
    var onFinish: (() -> Unit)? = null

    private val bg = 0xFF0A0E14.toInt()
    private val fgR = 180 / 255f
    private val fgG = 174 / 255f
    private val fgB = 154 / 255f
    private val dimR = 0.45f
    private val dimG = 0.45f
    private val dimB = 0.42f

    private val logoMask = arrayOf(
        ".##....#..",
        "####..###.",
        "..####.##.",
        "...###....",
        "....###...",
        "##..####..",
        "####..####",
        ".##....##."
    )
    private val cpbX = 4
    private val cpbY = 5
    private val bx = 10
    private val by = 8
    private val cols = bx * cpbX // 40
    private val rows = by * cpbY // 40
    private val ramp = ".:-=+*#%@"
    private val scramble = "01<>/[]{}#@\$%&*+=-_"
    private val haloChars = ".:"
    private val barW = 40

    private data class Cell(
        val x: Int, val y: Int, val ch: Char, val b: Float, val halo: Boolean,
        val k: Float, val thr: Float, val baseA: Float,
        var cx: Float = 0f, var cy: Float = 0f
    )

    private val cells = mutableListOf<Cell>()
    private val rowCells = Array(rows) { mutableListOf<Cell>() }
    private val rowDx = FloatArray(rows)

    private val logEntries = listOf(
        0.05f to "[ OK ] init runtime",
        0.30f to "[ OK ] mount /assets",
        0.60f to "[ OK ] read config",
        0.95f to "[ .. ] decode textures",
        1.40f to "[ OK ] link native libs",
        1.80f to "[ .. ] sync nodes 3/8",
        2.30f to "[ OK ] verify checksum",
        2.70f to "[ .. ] build ui tree",
        3.10f to "[ OK ] start renderer",
        3.50f to "[ OK ] ready"
    )
    private val hexLines = mutableListOf<String>()
    private var hexNext = 0f

    private var t0 = 0L
    private var done = false
    private var lastShown: Int? = null
    private var tJump = -9f
    private var nextGlitch = 0.8f
    private var glitchEnd = 0f
    private val glitch = mutableMapOf<Int, Float>()

    private var cellW = 1f
    private var cellH = 1f
    private var logoFs = 12f
    private var uiH = 16f
    private var smallFs = 11f
    private var midFs = 13f
    private var barFs = 14f
    private var bigFs = 22f
    private var wide = false
    private var fx0 = 0f
    private var fx1 = 0f
    private var fy0 = 0f
    private var fy1 = 0f
    private var pad = 8f
    private var logoBottom = 0f
    private var logoTop = 0f
    private var cx = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    init {
        buildCells()
        setBackgroundColor(bg)
    }

    private fun rectDist(px: Float, py: Float, bx: Int, by: Int): Float {
        val dx = max(bx - px, max(0f, px - (bx + 1)))
        val dy = max(by - py, max(0f, py - (by + 1)))
        return hypot(dx, dy)
    }

    private fun buildCells() {
        cells.clear()
        rowCells.forEach { it.clear() }
        val filled = mutableListOf<Pair<Int, Int>>()
        val empty = mutableListOf<Pair<Int, Int>>()
        for (y in 0 until by) for (x in 0 until bx) {
            if (logoMask[y][x] == '#') filled.add(x to y)
        }
        for (y in -1..by) for (x in -1..bx) {
            val inside = y in 0 until by && x in 0 until bx && logoMask[y][x] == '#'
            if (!inside) empty.add(x to y)
        }
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val px = (x + 0.5f) / cpbX
                val py = (y + 0.5f) / cpbY
                val inside = logoMask[y / cpbY][x / cpbX] == '#'
                if (inside) {
                    var d = Float.MAX_VALUE
                    for ((ex, ey) in empty) d = min(d, rectDist(px, py, ex, ey))
                    var e = min(1f, d / 0.75f)
                    var b = 0.34f + 0.66f * (e * e * (3 - 2 * e))
                    b += 0.08f * sin(x * 0.5f + y * 0.35f)
                    b = b.coerceIn(0.3f, 1f)
                    val ch = ramp[min(ramp.length - 1, (b * ramp.length).toInt())]
                    val dxn = (x - cols / 2f) / (cols / 2f)
                    val dyn = (y - rows / 2f) / (rows / 2f)
                    val thr = min(1f, hypot(dxn, dyn)) * 0.65f + Random.nextFloat() * 0.35f
                    val k = (y / rows.toFloat()) * 0.82f + Random.nextFloat() * 0.18f
                    val baseA = 0.45f + 0.55f * b
                    val c = Cell(x, y, ch, b, false, k, thr, baseA)
                    cells.add(c)
                    rowCells[y].add(c)
                } else {
                    var d = Float.MAX_VALUE
                    for ((fx, fy) in filled) d = min(d, rectDist(px, py, fx, fy))
                    if (d < 0.55f) {
                        val ch = haloChars[Random.nextInt(haloChars.length)]
                        val dxn = (x - cols / 2f) / (cols / 2f)
                        val dyn = (y - rows / 2f) / (rows / 2f)
                        val thr = min(1f, hypot(dxn, dyn)) * 0.65f + Random.nextFloat() * 0.35f
                        val k = (y / rows.toFloat()) * 0.82f + Random.nextFloat() * 0.18f + 0.04f
                        val c = Cell(x, y, ch, 0.3f, true, k, thr, 0.28f)
                        cells.add(c)
                        rowCells[y].add(c)
                    }
                }
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutGeom(w, h)
    }

    private fun layoutGeom(w: Int, h: Int) {
        if (w < 10 || h < 10) return
        wide = w >= h * 1.15f
        val dens = resources.displayMetrics.density
        val s = min(w, h).toFloat()
        uiH = max(12 * dens, min(26 * dens, s * 0.028f))
        smallFs = max(8f, uiH * 0.62f)
        midFs = max(8f, uiH * 0.8f)
        barFs = max(8f, uiH * 0.95f)
        bigFs = max(10f, uiH * 1.9f)

        val mSide = 20 * dens
        val mTop = 34 * dens
        val mBot = 28 * dens
        fx0 = mSide
        fx1 = w - mSide
        fy1 = h - mTop
        fy0 = mBot
        pad = uiH * 0.5f
        cx = w / 2f

        val fh = fy1 - fy0
        val maxW = w * (if (wide) 0.36f else 0.84f)
        cellH = min(fh * 0.58f / rows, maxW / (cols * 0.6f))
        cellW = cellH * 0.6f
        logoFs = max(6f, cellH * 0.95f)
        val logoCy = fy0 + fh * 0.58f
        val logoH = cellH * rows
        val left = cx - cols * cellW / 2f
        val top = logoCy + logoH / 2f
        logoBottom = top - logoH
        logoTop = top
        for (c in cells) {
            c.cx = left + (c.x + 0.5f) * cellW
            c.cy = top - (c.y + 0.5f) * cellH
        }
        for (i in rowDx.indices) rowDx[i] = 0f
    }

    private fun shownPercent(t: Float): Int {
        if (t >= READY_AT) return 100
        var p = 1
        for ((ts, pv) in STEPS) if (t >= ts) p = pv
        return p
    }

    private fun startGlitch(now: Float, count: Int) {
        val pick = (0 until rows).shuffled().take(count)
        glitch.clear()
        for (r in pick) {
            glitch[r] = listOf(-3, -2, -1, 1, 2, 3).random() * cellW
        }
        glitchEnd = now + 0.09f
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!done) {
                invalidate()
                postDelayed(this, (1000 / FPS).toLong())
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(ticker)
        post(ticker)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width < 10) return
        if (t0 == 0L) t0 = System.currentTimeMillis()
        val t = (System.currentTimeMillis() - t0) / 1000f
        val f = min(1f, t / BUILD_TIME)
        val shown = shownPercent(t)
        val ready = shown >= 100
        val now = t

        if (lastShown == null) lastShown = shown
        else if (shown != lastShown) {
            lastShown = shown
            tJump = t
            startGlitch(now, 7)
        }
        val flash = max(0f, 1f - (t - tJump) / 0.2f)

        if (now >= nextGlitch && f > 0.1f && t < READY_AT + 0.3f) {
            startGlitch(now, Random.nextInt(2, 5))
            nextGlitch = now + Random.nextFloat() * 0.9f + 0.7f
        }
        if (now > glitchEnd) glitch.clear()
        for (y in 0 until rows) {
            rowDx[y] = glitch[y] ?: 0f
        }

        val u = if (t < READY_AT) 0f else min(1f, (t - READY_AT) / (FINISH_AT - READY_AT))
        val scan = ((t * 16).toInt() % (rows + 16)) - 6
        val pulse = if (ready) 0.85f + 0.15f * sin(t * 14f) else 1f

        // ASCII frame
        paint.textSize = smallFs
        paint.textAlign = Paint.Align.LEFT
        paint.color = argb(0.55f, dimR, dimG, dimB)
        val dashW = paint.measureText("-")
        val nDash = max(4, ((fx1 - fx0) / dashW).toInt())
        val chars = CharArray(nDash) { '-' }
        chars[0] = '+'; chars[nDash - 1] = '+'
        for (i in 10 until nDash - 1 step 10) chars[i] = '+'
        val line = String(chars)
        val fm = paint.fontMetrics
        val lh = fm.descent - fm.ascent
        canvas.drawText(line, fx0, fy1 - fm.ascent, paint)
        canvas.drawText(line, fx0, fy0 - fm.ascent, paint)
        val m = max(2, ((fy1 - fy0) / lh).toInt())
        for (i in 0 until m) {
            val y = fy1 - lh - i * lh - fm.ascent
            canvas.drawText("|", fx0, y, paint)
            canvas.drawText("|", fx1 - paint.measureText("|"), y, paint)
        }

        // Logo cells
        paint.textSize = logoFs
        paint.textAlign = Paint.Align.CENTER
        for (c in cells) {
            if (u > 0 && c.thr < u) continue
            if (c.k > f + 0.07f) continue
            val ch: Char
            var r = fgR
            var g = fgG
            var b = fgB
            var a: Float
            when {
                u > 0 && c.thr < u + 0.12f -> {
                    ch = scramble[Random.nextInt(scramble.length)]
                    a = 0.5f
                }
                c.k > f -> {
                    ch = scramble[Random.nextInt(scramble.length)]
                    a = 0.4f
                }
                else -> {
                    ch = if (Random.nextFloat() < 0.003f)
                        scramble[Random.nextInt(scramble.length)] else c.ch
                    a = c.baseA
                    val d = scan - c.y
                    if (d in -1..1 && !c.halo) {
                        r = 1f; g = 1f; b = 1f; a = 1f
                    } else if (d in 2..5 && !c.halo) {
                        a = min(1f, a + 0.35f * (1 - d / 6f))
                    }
                    if (flash > 0) {
                        r += (1 - r) * flash
                        g += (1 - g) * flash
                        b += (1 - b) * flash
                        a = min(1f, a + 0.5f * flash)
                    }
                    a *= pulse
                }
            }
            paint.color = argb(a, r, g, b)
            val dx = rowDx[c.y]
            canvas.drawText(ch.toString(), c.cx + dx, c.cy - (paint.ascent() + paint.descent()) / 2f, paint)
        }

        // Progress bar
        val nFill = (barW * shown / 100f).roundToInt()
        val bar = "[" + "#".repeat(nFill) + "-".repeat(barW - nFill) + "]"
        paint.textSize = barFs
        paint.textAlign = Paint.Align.CENTER
        if (flash > 0.3f) paint.color = argb(1f, 1f, 1f, 1f)
        else paint.color = argb(1f, fgR, fgG, fgB)
        val barY = logoBottom - uiH * 1.6f
        canvas.drawText(bar, cx, barY - (paint.ascent() + paint.descent()) / 2f, paint)
        val barWidth = paint.measureText(bar)

        val label = when {
            shown >= 100 -> "READY"
            shown >= 99 -> "RENDERING UI"
            shown >= 45 -> "DECODING ASSETS"
            else -> "BOOTING KERNEL"
        } + if (((t * 2).toInt() % 2) == 0) "_" else " "
        val rowY = barY - uiH * 1.2f
        paint.textSize = midFs
        paint.textAlign = Paint.Align.LEFT
        paint.color = argb(1f, dimR, dimG, dimB)
        val barLeft = cx - barWidth / 2f
        canvas.drawText(label, barLeft, rowY - paint.ascent(), paint)
        paint.textSize = bigFs
        paint.textAlign = Paint.Align.RIGHT
        if (flash > 0.3f) paint.color = argb(1f, 1f, 1f, 1f)
        else paint.color = argb(1f, fgR, fgG, fgB)
        canvas.drawText("%03d%%".format(shown), cx + barWidth / 2f, rowY - paint.ascent(), paint)

        // Header / footer
        paint.textSize = smallFs
        paint.color = argb(1f, dimR, dimG, dimB)
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("SYS://BOOT", fx0 + pad, fy1 - pad - paint.ascent(), paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("%02d:%02d".format((t / 60).toInt(), (t % 60).toInt()), fx1 - pad, fy1 - pad - paint.ascent(), paint)
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("PLEASE WAIT", fx0 + pad, fy0 + pad - paint.ascent(), paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(version, fx1 - pad, fy0 + pad - paint.ascent(), paint)

        // Side panels (landscape)
        if (wide) {
            val topY = logoTop - uiH * 1.2f
            val lx = fx0 + pad * 3
            val rx = fx1 - pad * 3
            paint.textAlign = Paint.Align.LEFT
            paint.color = argb(1f, dimR, dimG, dimB)
            paint.textSize = smallFs
            canvas.drawText("// BOOT LOG", lx, topY + uiH * 1.1f - paint.ascent(), paint)
            val lines = mutableListOf<String>()
            for ((ts, msg) in logEntries) {
                if (t < ts) break
                val k = ((t - ts) * 70).toInt()
                lines.add(if (k < msg.length) msg.substring(0, k) else msg)
            }
            val shownLog = lines.takeLast(12).toMutableList()
            if (shownLog.isNotEmpty() && (t * 3).toInt() % 2 == 0) {
                shownLog[shownLog.lastIndex] = shownLog.last() + "_"
            }
            paint.color = argb(0.85f, fgR, fgG, fgB)
            var ly = topY
            for (line in shownLog) {
                canvas.drawText(line, lx, ly - paint.ascent(), paint)
                ly += smallFs * 1.25f
            }

            if (t >= hexNext && t < READY_AT + 0.3f) {
                hexNext = t + 0.1f
                val row = "%04X  ".format(Random.nextInt(0, 65536)) +
                    (0 until 4).joinToString(" ") { "%02X".format(Random.nextInt(0, 256)) }
                hexLines.add(row)
                while (hexLines.size > 16) hexLines.removeAt(0)
            }
            paint.textAlign = Paint.Align.RIGHT
            paint.color = argb(1f, dimR, dimG, dimB)
            canvas.drawText("// MEM DUMP", rx, topY + uiH * 1.1f - paint.ascent(), paint)
            paint.color = argb(0.55f, fgR, fgG, fgB)
            var hy = topY
            for (line in hexLines) {
                canvas.drawText(line, rx, hy - paint.ascent(), paint)
                hy += smallFs * 1.25f
            }
        }

        if (t >= FINISH_AT && !done) {
            done = true
            removeCallbacks(ticker)
            onFinish?.invoke()
        }
    }

    private fun argb(a: Float, r: Float, g: Float, b: Float): Int {
        val aa = (a.coerceIn(0f, 1f) * 255).toInt()
        val rr = (r.coerceIn(0f, 1f) * 255).toInt()
        val gg = (g.coerceIn(0f, 1f) * 255).toInt()
        val bb = (b.coerceIn(0f, 1f) * 255).toInt()
        return (aa shl 24) or (rr shl 16) or (gg shl 8) or bb
    }

    companion object {
        private const val BUILD_TIME = 3.4f
        private val STEPS = listOf(0f to 1, 0.9f to 45, 2.3f to 99)
        private const val READY_AT = 3.5f
        private const val FINISH_AT = 4.3f
        private const val FPS = 30
    }
}
