package app.ember.browser.ui

internal object NavigationLayout {
    // Reserve both bracket slots and an 8dp outer gutter on each side, even on narrow windows.
    fun dockWidth(windowDp: Float, mediaDp: Float) = ((windowDp - 40f).coerceAtMost(400f) - mediaDp).coerceAtLeast(0f)
    fun clearance(easy: Boolean, height: Int = 42, gap: Int = 6) = if (easy) height + gap + 6 else 60

    enum class Swipe { TABS, HISTORY, OFF }
    enum class Action { NEXT, PREVIOUS, BACK, FORWARD, WALLET }
    fun gesture(dx: Float, dy: Float, swipe: Swipe, up: Boolean, threshold: Int): Action? = when {
        up && -dy >= threshold && -dy > kotlin.math.abs(dx) * 1.5f -> Action.WALLET
        kotlin.math.abs(dx) < threshold || kotlin.math.abs(dx) <= kotlin.math.abs(dy) * 1.5f -> null
        swipe == Swipe.TABS -> if (dx < 0) Action.NEXT else Action.PREVIOUS
        swipe == Swipe.HISTORY -> if (dx < 0) Action.FORWARD else Action.BACK
        else -> null
    }
    fun addressLabel(host: String?, fallback: CharSequence): CharSequence =
        host?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: fallback
}
