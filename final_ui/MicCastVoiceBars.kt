package com.aria.ariacast.cast

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Decorative level indicator (not a recording).
 * setLevel() receives a normalized RMS amplitude from the existing microphone
 * read loop; audio data is never stored, copied or shared with this View.
 */
class MicCastVoiceBars(context: Context) : View(context) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(38, 193, 169)
        style = Paint.Style.FILL
    }
    private val barCount = 15
    private val dp = resources.displayMetrics.density
    private var targetLevel = 0f
    private var displayedLevel = 0f
    private var showing = false

    fun setActive(active: Boolean) {
        showing = active
        if (!active) targetLevel = 0f
        postInvalidateOnAnimation()
    }

    /** Must be called on the main thread. Range: 0f..1f. */
    fun setLevel(level: Float) {
        if (!showing) return
        targetLevel = level.coerceIn(0f, 1f)
        postInvalidateOnAnimation()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wanted = (84 * dp).toInt()
        setMeasuredDimension(
            resolveSize((260 * dp).toInt(), widthMeasureSpec),
            resolveSize(wanted, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        displayedLevel += (targetLevel - displayedLevel) * 0.26f
        if (abs(displayedLevel - targetLevel) < 0.008f) displayedLevel = targetLevel
        val w = width.toFloat()
        val h = height.toFloat()
        val gap = 6.3f * dp
        val barWidth = min(8.5f * dp, max(3.2f * dp, (w - (barCount-1) * gap) / barCount))
        val realGap = min(gap, max(2f * dp, (w - barCount * barWidth) / (barCount - 1)))
        val totalW = barCount * barWidth + (barCount-1) * realGap
        val left = (w - totalW) / 2f
        val center = h / 2f
        val base = 7f * dp
        val maximum = max(base, h - 9f * dp)

        for (i in 0 until barCount) {
            val dist = abs(i - barCount / 2).toFloat() / (barCount / 2f)
            val variation = when (i % 5) {
                0 -> 0.52f
                1 -> 0.84f
                2 -> 0.62f
                3 -> 1f
                else -> 0.75f
            }
            val energy = (1f - 0.50f * dist) * variation
            val heightPx = base + (maximum - base) * displayedLevel * energy
            val x = left + i * (barWidth + realGap)
            stroke.alpha = if (showing) 255 else 95
            canvas.drawRoundRect(
                x, center - heightPx / 2f,
                x + barWidth, center + heightPx / 2f,
                barWidth / 2f, barWidth / 2f, stroke
            )
        }
        // Only animate while the displayed level is moving.
        if (abs(displayedLevel - targetLevel) >= 0.008f) postInvalidateOnAnimation()
    }
}
