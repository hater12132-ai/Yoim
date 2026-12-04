package com.yoim.launcher

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.min
import kotlin.random.Random

/**
 * ASCII-style boot splash inspired by the Kivy loading_screen.
 * Percent jumps 1% → 45% → 99% → 100%, then opens MainActivity.
 */
class LoadingActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private var t0 = 0L
    private var done = false

    private lateinit var asciiLogo: TextView
    private lateinit var bar: TextView
    private lateinit var msg: TextView
    private lateinit var pct: TextView
    private lateinit var tr: TextView

    // 10x8 pixel X (same pattern as loading_screen.py)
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
    private val ramp = charArrayOf('+', '*', '#', '%', '@')
    private val scramble = "01<>/[]{}#@\$%&*+=-_"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_loading)
        supportActionBar?.hide()

        asciiLogo = findViewById(R.id.asciiLogo)
        bar = findViewById(R.id.bar)
        msg = findViewById(R.id.msg)
        pct = findViewById(R.id.pct)
        tr = findViewById(R.id.tr)

        t0 = System.currentTimeMillis()
        tick()
    }

    private fun shownPercent(t: Float): Int {
        if (t >= READY_AT) return 100
        var p = 1
        for ((ts, pv) in STEPS) {
            if (t >= ts) p = pv
        }
        return p
    }

    private fun buildAscii(f: Float): String {
        val rows = mutableListOf<String>()
        val scan = ((System.currentTimeMillis() - t0) / 55) % (logoMask.size + 4)
        for (y in logoMask.indices) {
            val sb = StringBuilder()
            for (x in logoMask[y].indices) {
                if (logoMask[y][x] != '#') {
                    sb.append("   ")
                    continue
                }
                val order = (y / logoMask.size.toFloat()) * 0.82f + (x * 0.03f)
                when {
                    order <= f -> {
                        val hit = kotlin.math.abs(y - scan) < 2
                        val ch = if (Random.nextFloat() < 0.004f)
                            scramble[Random.nextInt(scramble.length)]
                        else
                            ramp[min(4, ((0.6 + 0.4 * kotlin.math.sin(x * 0.45 + y * 0.3) - 0.6) / 0.4 * 5).toInt().coerceIn(0, 4))]
                        sb.append(if (hit) " $ch " else " $ch ")
                    }
                    order <= f + 0.07f -> {
                        sb.append(" ${scramble[Random.nextInt(scramble.length)]} ")
                    }
                    else -> sb.append("   ")
                }
            }
            rows.add(sb.toString())
        }
        return rows.joinToString("\n")
    }

    private fun tick() {
        if (done) return
        val t = (System.currentTimeMillis() - t0) / 1000f
        val f = min(1f, t / BUILD_TIME)
        val shown = shownPercent(t)

        asciiLogo.text = buildAscii(f)

        val n = (BAR_W * shown / 100f).toInt()
        bar.text = "[" + "#".repeat(n) + "-".repeat(BAR_W - n) + "]"

        val label = when {
            shown >= 100 -> "READY"
            shown >= 99 -> "RENDERING UI"
            shown >= 45 -> "DECODING ASSETS"
            else -> "BOOTING KERNEL"
        }
        val blink = if (((t * 2).toInt() % 2) == 0) "_" else " "
        msg.text = label + blink
        pct.text = "%03d%%".format(shown)

        val sec = t.toInt()
        tr.text = "%02d:%02d".format(sec / 60, sec % 60)

        if (t >= FINISH_AT) {
            done = true
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            return
        }
        handler.postDelayed({ tick() }, (1000 / FPS).toLong())
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private const val BUILD_TIME = 3.4f
        private val STEPS = listOf(0.0f to 1, 0.9f to 45, 2.3f to 99)
        private const val READY_AT = 3.5f
        private const val FINISH_AT = 4.0f
        private const val FPS = 30
        private const val BAR_W = 28
    }
}
