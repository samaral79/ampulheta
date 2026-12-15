package io.github.samaral79.ampulheta

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View

/**
 * Grey bars on a quiet grid. The current hour or day is the one bar in sand, with a grain of sand
 * under its label. Tapping a bar shows its value.
 */
class BarChartView(context: Context) : View(context) {
    class Item(val value: Long, val label: String?, val future: Boolean = false, val estimated: Boolean = false, val tip: String? = null)

    private var items: List<Item> = emptyList()
    private var average = -1L
    private var highlight = -1
    private var selected = -1
    private var grow = 0f
    private var top = 1L

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint().apply {
        color = Palette.LINE
        strokeWidth = context.dp(1)
    }
    private val avgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = withAlpha(Palette.FAINT, 160)
        strokeWidth = context.dp(1)
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(context.dp(4), context.dp(4)), 0f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = context.dp(11)
        textAlign = Paint.Align.CENTER
        fontFeatureSettings = "tnum"
    }
    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = context.dp(11)
        color = Palette.FAINT
        textAlign = Paint.Align.RIGHT
        fontFeatureSettings = "tnum"
    }
    private val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.RAISED }
    private val tipText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = context.dp(12)
        color = Palette.TEXT
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, 500, false)
        fontFeatureSettings = "tnum"
    }
    private val regular = Typeface.create(Typeface.DEFAULT, 400, false)
    private val medium = Typeface.create(Typeface.DEFAULT, 500, false)
    private val path = Path()
    private val rect = RectF()

    var onSelect: ((Int) -> Unit)? = null

    fun set(items: List<Item>, average: Long = -1, highlight: Int = -1) {
        this.items = items
        this.average = average
        this.highlight = highlight
        selected = -1
        top = niceMax(maxOf(items.maxOfOrNull { it.value } ?: 0L, average))
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 400
            interpolator = EASE
            addUpdateListener { grow = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), context.px(184))
    }

    private val chartTop get() = context.dp(28)
    private val chartBottom get() = height - context.dp(28)
    private val chartRight get() = width - context.dp(36)
    private fun slot() = chartRight / items.size.coerceAtLeast(1)

    override fun onDraw(canvas: Canvas) {
        if (items.isEmpty()) return
        val h = chartBottom - chartTop
        val slot = slot()

        // Grid at half and full scale, with their values on the right.
        for (f in listOf(0f, 0.5f, 1f)) {
            val y = chartBottom - h * f
            canvas.drawLine(0f, y, chartRight, y, gridPaint)
            if (f > 0) canvas.drawText(duration((top * f).toLong()), width.toFloat(), y + context.dp(4), axisPaint)
        }

        val barW = minOf(slot * 0.56f, context.dp(20))
        val r = minOf(barW / 2, context.dp(3))
        items.forEachIndexed { i, item ->
            val cx = slot * i + slot / 2
            if (item.future) {
                dotPaint.color = Palette.LINE
                canvas.drawCircle(cx, chartBottom - context.dp(2), context.dp(1.5), dotPaint)
            } else if (item.value > 0) {
                val bh = maxOf(h * item.value / top * grow, context.dp(2))
                rect.set(cx - barW / 2, chartBottom - bh, cx + barW / 2, chartBottom)
                path.reset()
                path.addRoundRect(rect, floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW)
                barPaint.color = when {
                    i == highlight -> Palette.SAND
                    i == selected -> Palette.DIM
                    item.estimated -> withAlpha(Palette.BAR, 150)
                    else -> Palette.BAR
                }
                canvas.drawPath(path, barPaint)
            }
            item.label?.let {
                val strong = i == highlight || i == selected
                labelPaint.color = if (strong) Palette.TEXT else Palette.FAINT
                labelPaint.typeface = if (strong) medium else regular
                canvas.drawText(it, cx, height - context.dp(12), labelPaint)
            }
            if (i == highlight) {
                // The grain of sand: marks "now".
                dotPaint.color = Palette.SAND
                canvas.drawCircle(cx, height - context.dp(3), context.dp(2), dotPaint)
            }
        }

        if (average > 0) {
            val y = chartBottom - h * average / top * grow
            path.reset()
            path.moveTo(0f, y)
            path.lineTo(chartRight, y)
            canvas.drawPath(path, avgPaint)
        }

        if (selected in items.indices) {
            val item = items[selected]
            val text = item.tip ?: duration(item.value)
            val cx = slot * selected + slot / 2
            val tw = tipText.measureText(text) + context.dp(16)
            val left = (cx - tw / 2).coerceIn(0f, width - tw)
            val barTop = chartBottom - maxOf(h * item.value / top, context.dp(2))
            val bottom = (barTop - context.dp(8)).coerceAtLeast(context.dp(24))
            rect.set(left, bottom - context.dp(24), left + tw, bottom)
            canvas.drawRoundRect(rect, context.dp(6), context.dp(6), tipPaint)
            canvas.drawText(text, rect.centerX(), rect.centerY() + context.dp(4), tipText)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (items.isEmpty()) return false
        if (event.action == MotionEvent.ACTION_UP) {
            val i = (event.x / slot()).toInt()
            if (i in items.indices && !items[i].future) {
                selected = if (selected == i) -1 else i
                onSelect?.invoke(selected)
                invalidate()
            }
        }
        return true
    }

    companion object {
        private const val M = 60_000L
        private const val H = 60 * M
        private val STEPS = listOf(10 * M, 20 * M, 30 * M) +
            listOf(1, 2, 3, 4, 6, 8, 10, 12, 16, 20, 24, 30, 40, 50, 60, 80, 100, 120, 150, 200, 250, 300, 400, 500, 600, 800, 1000)
                .map { it * H }

        fun niceMax(v: Long): Long = STEPS.firstOrNull { it >= v * 1.08 } ?: (v * 1.1).toLong().coerceAtLeast(H)
    }
}
