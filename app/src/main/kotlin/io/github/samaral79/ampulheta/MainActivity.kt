package io.github.samaral79.ampulheta

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var scroll: ScrollView
    private lateinit var page: LinearLayout
    private lateinit var nav: LinearLayout
    private lateinit var statusBar: View
    private lateinit var history: HistoryScreen
    private lateinit var apps: Apps
    private val worker = Executors.newSingleThreadExecutor()
    private var tab = 0
    private var insetTop = 0
    private var insetBottom = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = savedInstanceState?.getInt("tab") ?: 0
        apps = Apps(this)
        history = HistoryScreen(this, Store.get(this), apps)

        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            addView(page, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        // A plain bar along the bottom, with a hairline on top.
        nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = android.graphics.drawable.LayerDrawable(
                arrayOf(android.graphics.drawable.ColorDrawable(Palette.LINE), android.graphics.drawable.ColorDrawable(Palette.DEEP)),
            ).apply { setLayerInset(1, 0, px(1), 0, 0) }
        }
        // Covers the status bar so the page doesn't scroll under the clock and icons.
        statusBar = View(this).apply { setBackgroundColor(Palette.BG) }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Palette.BG)
            addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(statusBar, FrameLayout.LayoutParams(MATCH_PARENT, 0, Gravity.TOP))
            addView(nav, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
            setOnApplyWindowInsetsListener { _, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                insetTop = bars.top
                insetBottom = bars.bottom
                layout()
                insets
            }
        }
        setContentView(root)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    override fun onResume() {
        super.onResume()
        render()
        if (Collector.hasAccess(this)) {
            SyncJob.schedule(this)
            worker.execute {
                runCatching { Collector.sync(this) }
                runOnUiThread { if (!isDestroyed) render(keepScroll = true) }
            }
        }
    }

    private fun layout() {
        scroll.setPadding(px(16), insetTop + px(24), px(16), insetBottom + px(56 + 24))
        nav.setPadding(0, 0, 0, insetBottom)
        statusBar.layoutParams = statusBar.layoutParams.apply { height = insetTop }
    }

    private fun render(keepScroll: Boolean = false) {
        val y = scroll.scrollY
        page.removeAllViews()
        nav.removeAllViews()
        if (!Collector.hasAccess(this)) {
            nav.visibility = View.GONE
            buildOnboarding()
            return
        }
        nav.visibility = View.VISIBLE
        listOf(R.string.tab_today, R.string.tab_history).forEachIndexed { i, name ->
            val on = i == tab
            nav.addView(label(14f, if (on) Palette.TEXT else Palette.FAINT, if (on) 500 else 400).apply {
                text = getString(name)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, px(56), 1f)
                // The grain of sand under the open tab; the other tab keeps an empty one so both line up.
                val dot = android.graphics.drawable.ShapeDrawable(android.graphics.drawable.shapes.OvalShape()).apply {
                    paint.color = if (on) Palette.SAND else 0
                    intrinsicWidth = px(4)
                    intrinsicHeight = px(4)
                }
                setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, dot)
                compoundDrawablePadding = px(6)
                setPadding(0, px(10), 0, 0)
                setOnClickListener {
                    if (tab != i) {
                        tab = i
                        render()
                        scroll.scrollTo(0, 0)
                    }
                }
            })
        }
        val store = Store.get(this)
        if (tab == 0) buildToday(page, store, apps) else history.render(page) { render(keepScroll = true) }
        if (keepScroll) scroll.post { scroll.scrollTo(0, y) }
    }

    private fun buildOnboarding() {
        page.gravity = Gravity.CENTER_HORIZONTAL
        page.addView(View(this).apply {
            background = getDrawable(R.drawable.ic_hourglass)
            layoutParams = LinearLayout.LayoutParams(px(96), px(96)).apply { topMargin = px(64) }
        })
        page.addView(label(24f, Palette.TEXT, 500).apply {
            text = getString(R.string.access_title)
            gravity = Gravity.CENTER
            setPadding(0, px(24), 0, px(12))
        })
        page.addView(label(15f, Palette.DIM).apply {
            text = getString(R.string.access_text)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.3f)
        })
        page.addView(label(15f, Palette.BG, 500).apply {
            text = getString(R.string.access_button)
            gravity = Gravity.CENTER
            background = rounded(Palette.TEXT, dp(10))
            setPadding(px(24), px(14), px(24), px(14))
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = px(32) }
            setOnClickListener { openAccessSettings() }
        })
        page.addView(label(13f, Palette.FAINT).apply {
            text = getString(R.string.access_hint)
            gravity = Gravity.CENTER
            setPadding(0, px(12), 0, 0)
        })
    }

    private fun openAccessSettings() {
        val direct = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName"))
        runCatching { startActivity(direct) }
            .onFailure { runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } }
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
