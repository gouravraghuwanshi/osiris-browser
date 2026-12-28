package app.ember.browser.ui

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import app.ember.browser.BrowserActivity
import app.ember.browser.data.Prefs

/** Settings-only editor. The first-run picker stays short. */
internal fun navigationSettings(a: BrowserActivity, done: () -> Unit) {
    val colors = Kit.Colors(a)
    val sheet = Sheet(a, "Navigation", "Changes apply immediately. Swipe on the bar, not the page.")
    val options = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    val sample = EasyNavigation(a, a) {}.apply {
        showAddress("osiris", false)
        background = rounded(Palette.SOLID, dp(16f))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    val preview = object : LinearLayout(a) {
        override fun onInterceptTouchEvent(ev: android.view.MotionEvent) = true
    }.apply {
        gravity = Gravity.CENTER
        background = rounded(colors.raised, dp(20f))
        addView(sample, LinearLayout.LayoutParams(-1, -2))
    }
    val refreshers = mutableListOf<() -> Unit>()
    fun refresh() {
        options.visibility = if (Prefs.easyNavigation) View.VISIBLE else View.GONE
        sample.refresh()
        sample.layoutParams = sample.layoutParams.apply { height = a.dp(Prefs.dockHeight.toFloat()).toInt() }
        preview.setPadding(preview.dpi(8f), preview.dpi(12f), preview.dpi(8f), preview.dpi(Prefs.dockGap.toFloat()))
        refreshers.forEach { it() }
    }
    fun changed() {
        refresh()
        a.refreshNavigation()
    }
    fun group(parent: LinearLayout, title: String, labels: List<String>, selected: () -> Int, pick: (Int) -> Unit) {
        parent.addView(Kit.text(a, title, 14f, colors.soft, Kit.MEDIUM, lines = 3).apply {
            setPadding(dpi(8f), dpi(12f), dpi(8f), dpi(6f))
        })
        val row = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        labels.forEachIndexed { i, label ->
            val button = Kit.text(a, label, 14f, colors.ink, Kit.MEDIUM, lines = 3).apply {
                gravity = Gravity.CENTER; minimumHeight = dpi(46f)
                setPadding(dpi(4f), dpi(6f), dpi(4f), dpi(6f))
                setOnClickListener { Haptics.tap(it); pick(i); changed() }
            }
            refreshers.add {
                button.isSelected = selected() == i
                button.setTextColor(if (button.isSelected) colors.bg else colors.ink)
                button.background = rounded(if (button.isSelected) colors.ink else colors.raised, a.dp(14f))
            }
            row.addView(button, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(row.dpi(2f), 0, row.dpi(2f), 0) })
        }
        parent.addView(row)
    }
    val modes = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    group(modes, "Style", listOf("Default pill", "Easy navigation"), { if (Prefs.easyNavigation) 1 else 0 }) { Prefs.easyNavigation = it == 1 }
    sheet.add(modes)
    options.addView(preview, LinearLayout.LayoutParams(-1, -2).apply { topMargin = options.dpi(14f) })
    val heights = listOf(38, 42, 48, 54)
    val gaps = listOf(2, 6, 12)
    val distances = listOf(32, 48, 72)
    val swipes = NavigationLayout.Swipe.values()
    group(options, "Bar height (dp)", heights.map { "$it" }, { heights.indexOf(Prefs.dockHeight) }) { Prefs.dockHeight = heights[it] }
    group(options, "Bottom spacing", listOf("Low", "Normal", "Raised"), { gaps.indexOf(Prefs.dockGap) }) { Prefs.dockGap = gaps[it] }
    group(options, "Swipe left or right", listOf("Switch tabs", "Page history", "Off"), { swipes.indexOfFirst { it.name == Prefs.dockSwipe } }) { Prefs.dockSwipe = swipes[it].name }
    group(options, "Swipe up", listOf("Open Wallet", "Off"), { if (Prefs.dockUp) 0 else 1 }) { Prefs.dockUp = it == 0 }
    group(options, "Swipe distance", listOf("Short", "Normal", "Long"), { distances.indexOf(Prefs.dockThreshold) }) { Prefs.dockThreshold = distances[it] }
    options.addView(Kit.text(a, "Reset Easy navigation", 15f, colors.ink, Kit.BOLD).apply {
        minimumHeight = dpi(52f); gravity = Gravity.CENTER
        setOnClickListener {
            Prefs.dockHeight = 42; Prefs.dockGap = 6; Prefs.dockThreshold = 48
            Prefs.dockSwipe = "TABS"; Prefs.dockUp = true
            changed()
        }
    })
    refresh()
    sheet.add(options).buttons(null, "Done") {}.onDismiss(done).show()
}
