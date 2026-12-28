package app.ember.browser.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import app.ember.browser.ui.NavigationLayout.Action
import app.ember.browser.data.Prefs
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.ember.browser.R

/** Tappable previews, not live browser controls. */
internal fun navigationChoice(ctx: Context, easy: Boolean, choose: () -> Unit) = LinearLayout(ctx).apply {
    val colors = Kit.Colors(ctx)
    orientation = LinearLayout.VERTICAL
    gravity = Gravity.CENTER_HORIZONTAL
    setPadding(dpi(12f), dpi(12f), dpi(12f), dpi(12f))
    foreground = rippleRounded(ctx, colors)
    val title = if (easy) "Easy navigation" else "Default pill"
    val hint = if (easy) "Tap buttons for new tabs, tabs and the menu." else "Swipe up for tabs. Hold for Quick Actions."
    val selected = Prefs.navigationChosen && Prefs.easyNavigation == easy
    contentDescription = "$title. $hint"
    isSelected = selected
    val sample = LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = GradientDrawable().apply { setColor(Palette.SOLID); cornerRadius = dp(if (easy) 14f else 24f) }
        setPadding(dpi(10f), 0, dpi(10f), 0)
        addView(Kit.text(ctx, "osiris", 14f, Palette.INK, Kit.FUNKY).apply {
            gravity = Gravity.CENTER
            if (easy) background = GradientDrawable().apply { cornerRadius = dp(9f); setColor(Palette.RAISED) }
        }, LinearLayout.LayoutParams(0, dpi(30f), 1f))
        val icons = if (easy) listOf(R.drawable.ic_plus, R.drawable.ic_copy, R.drawable.ic_more) else listOf(R.drawable.ic_plus)
        icons.forEach { addView(Kit.icon(ctx, it, Palette.INK), LinearLayout.LayoutParams(dpi(19f), dpi(19f)).apply { marginStart = dpi(12f) }) }
    }
    addView(sample, LinearLayout.LayoutParams(dpi(if (easy) 226f else 134f), dpi(42f)))
    addView(Kit.text(ctx, title + if (selected) " ✓" else "", 17f, colors.ink, Kit.BOLD, lines = 2).apply {
        gravity = Gravity.CENTER; setPadding(0, dpi(8f), 0, dpi(3f))
    })
    addView(Kit.text(ctx, hint, 14f, colors.soft, lines = 4).apply { gravity = Gravity.CENTER })
    setOnClickListener { Haptics.tap(it); choose() }
}

/** Shared touch targets for the browser and Wallet docks. */
internal fun Context.dockButton(res: Int, label: String, ink: Int, action: () -> Unit) = FrameLayout(this).apply {
    contentDescription = label
    foreground = rippleRounded(context, Kit.Colors(context))
    addView(Kit.icon(context, res, ink), FrameLayout.LayoutParams(dpi(22f), dpi(22f), Gravity.CENTER))
    setOnClickListener { Haptics.tap(it); action() }
}

internal class EasyNavigation(ctx: Context, private val host: IslandHost, address: () -> Unit) : LinearLayout(ctx) {
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private var startX = 0f
    private var startY = 0f
    private var dragging = false
    private var blocked = false
    private var swipe = NavigationLayout.Swipe.TABS
    private var up = true
    private var threshold = 48

    // Cancel the original button as soon as a drag starts, even if it ends over that button.
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (swipe == NavigationLayout.Swipe.OFF && !up) return super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            startX = event.rawX; startY = event.rawY
            dragging = false; blocked = false
            super.dispatchTouchEvent(event)
            return true
        }
        val dx = event.rawX - startX
        val dy = event.rawY - startY
        if (event.pointerCount > 1 || event.actionMasked == MotionEvent.ACTION_CANCEL) blocked = true
        if (!dragging && (blocked || dx * dx + dy * dy > slop * slop)) {
            dragging = true
            val cancel = MotionEvent.obtain(event)
            cancel.action = MotionEvent.ACTION_CANCEL
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
        }
        if (!dragging) return super.dispatchTouchEvent(event)
        if (!blocked && event.actionMasked == MotionEvent.ACTION_UP) {
            val action = NavigationLayout.gesture(dx / dp(1f), dy / dp(1f), swipe, up, threshold) ?: return true
            Haptics.tick(this)
            when (action) {
                Action.NEXT -> host.islandSwipeTab(1)
                Action.PREVIOUS -> host.islandSwipeTab(-1)
                Action.BACK -> host.islandPageHistory(-1)
                Action.FORWARD -> host.islandPageHistory(1)
                Action.WALLET -> host.islandOpenTabs()
            }
        }
        return true
    }

    fun refresh() {
        swipe = NavigationLayout.Swipe.values().firstOrNull { it.name == Prefs.dockSwipe } ?: NavigationLayout.Swipe.TABS
        up = Prefs.dockUp
        threshold = Prefs.dockThreshold
        field.layoutParams = field.layoutParams.apply { height = dpi(Prefs.dockHeight - 8f) }
    }
    private val field = Kit.text(ctx, "Search", 15f, Palette.INK, Kit.MEDIUM).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpi(11f), 0, dpi(8f), 0)
        background = GradientDrawable().apply { cornerRadius = dp(12f); setColor(Palette.RAISED) }
        foreground = rippleRounded(ctx, Kit.Colors(ctx))
        setOnClickListener { Haptics.tap(it); address() }
        setOnLongClickListener { blocked = true; host.islandSwipeDown(); true }
    }
    val plus = ctx.dockButton(R.drawable.ic_plus, "New tab", Palette.INK) { host.islandCommand("newtab") }
    val tabs = ctx.dockButton(R.drawable.ic_copy, "Open tabs", Palette.INK) { host.islandOpenTabs() }
    init {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpi(6f), 0, dpi(4f), 0)
        addView(field, LayoutParams(0, dpi(34f), 1f).apply { marginEnd = dpi(4f) })
        plus.setOnLongClickListener { blocked = true; host.islandCommand("plusmenu"); true }
        addView(plus, LayoutParams(dpi(48f), -1))
        addView(tabs, LayoutParams(dpi(48f), -1))
        addView(ctx.dockButton(R.drawable.ic_more, "Quick Actions", Palette.INK) { host.islandOpenActions() }, LayoutParams(dpi(48f), -1))
        refresh()
    }
    fun showAddress(label: CharSequence, privateTab: Boolean) {
        field.text = label
        field.contentDescription = (if (privateTab) "Incognito address, " else "Address, ") + label
    }
}
