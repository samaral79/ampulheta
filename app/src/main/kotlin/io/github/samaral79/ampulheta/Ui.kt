package io.github.samaral79.ampulheta

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Grey surfaces and text, and one sand accent kept for what matters right now: the current hour
 * or day, and the most used app.
 */
object Palette {
    const val BG = 0xFF141415.toInt()
    const val DEEP = 0xFF0F0F10.toInt()
    const val CARD = 0xFF19191B.toInt()
    const val RAISED = 0xFF232325.toInt()
    const val TEXT = 0xFFEDEDED.toInt()
    const val DIM = 0xFFA1A1A6.toInt()
    const val FAINT = 0xFF85858B.toInt()
    const val LINE = 0x14EDEDED
    const val BAR = 0xFF3A3A3E.toInt()
    const val SAND = 0xFFFFB547.toInt()
    const val UP = 0xFFE5484D.toInt()
    const val DOWN = 0xFF4CC38A.toInt()

    /** The ring and the app list: the first app in sand, the next ones in steps of grey. */
    val APPS = intArrayOf(SAND, 0xFF9A9AA0.toInt(), 0xFF76767C.toInt(), 0xFF5A5A5F.toInt(), 0xFF46464A.toInt())
    const val OTHER = 0xFF2C2C2F.toInt()
}

/** The one easing curve for every animation. */
val EASE = PathInterpolator(0.22f, 1f, 0.36f, 1f)

fun Context.dp(v: Number): Float = v.toFloat() * resources.displayMetrics.density
fun Context.px(v: Number): Int = dp(v).roundToInt()

/** "4h 12m", "35m", "<1m". */
fun duration(ms: Long): String {
    val m = ms / 60_000
    val h = m / 60
    return when {
        h > 0 && m % 60 == 0L -> "${h}h"
        h > 0 -> "${h}h ${m % 60}m"
        m > 0 -> "${m}m"
        ms > 0 -> "<1m"
        else -> "0m"
    }
}

fun Context.label(size: Float, color: Int = Palette.TEXT, weight: Int = 400): TextView = TextView(this).apply {
    setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
    setTextColor(color)
    typeface = Typeface.create(Typeface.DEFAULT, weight, false)
    fontFeatureSettings = "tnum"
    includeFontPadding = false
}

fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
}

fun Context.card(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = rounded(Palette.CARD, dp(16))
    setPadding(px(20), px(20), px(20), px(20))
    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(12) }
}

fun Context.cardTitle(text: String) = label(14f, Palette.DIM, 500).apply {
    this.text = text
    setPadding(0, 0, 0, px(16))
}

fun Context.pageTitle(text: String) = label(28f, Palette.TEXT, 500).apply { this.text = text }

/** "↑ 12% vs. last week", red when it went up, green when down. */
fun Context.changeLabel(change: Double?, against: String): TextView = label(13f, Palette.DIM).apply {
    if (change == null) {
        visibility = View.GONE
        return@apply
    }
    val pct = (abs(change) * 100).roundToInt()
    val arrow = if (change >= 0) "↑" else "↓"
    text = "$arrow $pct% $against"
    setTextColor(if (pct == 0) Palette.DIM else if (change > 0) Palette.UP else Palette.DOWN)
}

/** A small "value over caption" block for a row of stats. */
fun Context.stat(value: String, caption: String): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    gravity = Gravity.CENTER_HORIZONTAL
    layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
    addView(label(20f, Palette.TEXT, 500).apply { text = value; gravity = Gravity.CENTER })
    addView(label(12f, Palette.FAINT).apply {
        text = caption
        gravity = Gravity.CENTER
        setPadding(0, px(4), 0, 0)
    })
}

/** Stats two to a row, with space between the rows. */
fun Context.statGrid(stats: List<Pair<String, String>>): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    stats.chunked(2).forEachIndexed { i, pair ->
        addView(row().apply {
            gravity = Gravity.TOP
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (i > 0) topMargin = px(20) }
            pair.forEach { (value, caption) -> addView(stat(value, caption)) }
            if (pair.size == 1) addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
        })
    }
}

fun Context.row(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

/** Names and icons of apps, and which ones to leave out of the lists (home screen, system bars). */
class Apps(private val context: Context) {
    private val pm = context.packageManager
    private val labels = HashMap<String, String>()
    private val icons = HashMap<String, Drawable?>()
    private val hidden: Set<String> by lazy {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        pm.queryIntentActivities(home, 0).map { it.activityInfo.packageName }.toSet() +
            setOf("com.android.systemui", "android")
    }

    fun label(pkg: String): String = labels.getOrPut(pkg) {
        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg.substringAfterLast('.'))
    }

    fun icon(pkg: String): Drawable? = icons.getOrPut(pkg) {
        runCatching { pm.getApplicationIcon(pkg) }.getOrNull()
    }

    /** Apps sorted by time, most used first, without the hidden ones. */
    fun top(times: Map<String, Long>): List<Pair<String, Long>> =
        times.filter { it.key !in hidden && it.value >= 60_000 }.toList().sortedByDescending { it.second }

    fun installed(pkg: String) = runCatching { pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0)) }.isSuccess
}

/** One line of the app list: icon, name, time, and a bar as long as its share of the first one. */
fun Context.appRow(apps: Apps, pkg: String, ms: Long, max: Long, color: Int, opens: Int = 0): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    setPadding(0, px(8), 0, px(8))
    addView(View(context).apply {
        background = apps.icon(pkg) ?: rounded(Palette.RAISED, dp(8))
        layoutParams = LinearLayout.LayoutParams(px(36), px(36)).apply { marginEnd = px(12) }
    })
    addView(LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        addView(row().apply {
            addView(label(15f, Palette.TEXT).apply {
                text = apps.label(pkg)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            })
            if (opens > 0) addView(label(13f, Palette.FAINT).apply {
                text = getString(R.string.opens_times, opens)
                setPadding(0, 0, px(12), 0)
            })
            addView(label(14f, Palette.DIM).apply { text = duration(ms) })
        })
        addView(ShareBar(context, ms.toFloat() / max.coerceAtLeast(1), color).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, px(4)).apply { topMargin = px(8) }
        })
    })
}

/** A thin rounded bar filled to [fraction]. */
class ShareBar(context: Context, private val fraction: Float, color: Int) : View(context) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Palette.LINE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    override fun onDraw(canvas: Canvas) {
        val r = height / 2f
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, track)
        val w = (width * fraction).coerceAtLeast(if (fraction > 0) height.toFloat() else 0f)
        canvas.drawRoundRect(0f, 0f, w, height.toFloat(), r, r, fill)
    }
}

fun withAlpha(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
