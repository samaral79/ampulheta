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
        nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(Palette.RAISED, dp(26))
            setPadding(px(5), px(5), px(5), px(5))
            elevation = dp(8)
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Palette.BG)
            addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(nav, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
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
        scroll.setPadding(px(18), insetTop + px(20), px(18), insetBottom + px(96))
        (nav.layoutParams as FrameLayout.LayoutParams).bottomMargin = insetBottom + px(14)
        nav.requestLayout()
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
            nav.addView(label(15f, if (on) Palette.BG else Palette.DIM, if (on) 700 else 500).apply {
                text = getString(name)
                gravity = Gravity.CENTER
                minWidth = px(112)
                setPadding(px(20), px(12), px(20), px(12))
                if (on) background = rounded(Palette.SAND, dp(21))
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
            layoutParams = LinearLayout.LayoutParams(px(120), px(120)).apply { topMargin = px(60) }
        })
        page.addView(label(26f, Palette.TEXT, 700).apply {
            text = getString(R.string.access_title)
            gravity = Gravity.CENTER
            setPadding(0, px(24), 0, px(12))
        })
        page.addView(label(16f, Palette.DIM).apply {
            text = getString(R.string.access_text)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.25f)
        })
        page.addView(label(16f, Palette.BG, 700).apply {
            text = getString(R.string.access_button)
            gravity = Gravity.CENTER
            background = rounded(Palette.SAND, dp(26))
            setPadding(px(28), px(15), px(28), px(15))
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = px(28) }
            setOnClickListener { openAccessSettings() }
        })
        page.addView(label(13f, Palette.FAINT).apply {
            text = getString(R.string.access_hint)
            gravity = Gravity.CENTER
            setPadding(0, px(14), 0, 0)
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
