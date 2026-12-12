package io.github.samaral79.ampulheta

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.view.animation.DecelerateInterpolator

/** The day's time as a ring split by app, with the total in the middle. */
class RingView(context: Context) : View(context) {
    private var segments: List<Pair<Float, Int>> = emptyList()
    private var big = ""
    private var small = ""
    private var sweep = 0f

    private val stroke = context.dp(22)
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        color = Palette.LINE
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.BUTT
    }
    private val bigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.TEXT
        textAlign = Paint.Align.CENTER
        textSize = context.dp(40)
        typeface = Typeface.create(Typeface.DEFAULT, 600, false)
    }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.DIM
        textAlign = Paint.Align.CENTER
        textSize = context.dp(13)
    }
    private val oval = RectF()

    /** [segments]: share of the ring (0..1) and colour, in order. */
    fun set(segments: List<Pair<Float, Int>>, big: String, small: String) {
        this.segments = segments
        this.big = big
        this.small = small
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1100
            interpolator = DecelerateInterpolator(2.5f)
            addUpdateListener { sweep = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = minOf(MeasureSpec.getSize(widthMeasureSpec), context.px(230))
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        val pad = stroke / 2 + context.dp(2)
        oval.set(pad, pad, width - pad, height - pad)
        canvas.drawArc(oval, 0f, 360f, false, track)

        val gap = if (segments.size > 1) 2.5f else 0f
        var start = -90f
        for ((share, color) in segments) {
            val full = share * 360f * sweep
            val s = full - gap
            if (s > 0.3f) {
                arc.color = color
                canvas.drawArc(oval, start + gap / 2, s, false, arc)
            }
            start += full
        }

        val cy = height / 2f
        canvas.drawText(big, width / 2f, cy + context.dp(8), bigPaint)
        canvas.drawText(small, width / 2f, cy + context.dp(32), smallPaint)
    }
}
