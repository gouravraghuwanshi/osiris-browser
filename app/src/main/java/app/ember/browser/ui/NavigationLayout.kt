package app.ember.browser.ui

internal object NavigationLayout {
    // Reserve both bracket slots and an 8dp outer gutter on each side, even on narrow windows.
    fun dockWidth(windowDp: Float, mediaDp: Float) = ((windowDp - 40f).coerceAtMost(400f) - mediaDp).coerceAtLeast(0f)
    fun clearance(easy: Boolean) = if (easy) 76 else 60
    fun addressLabel(host: String?, fallback: CharSequence): CharSequence =
        host?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: fallback
}
