package app.ember.browser.ui

internal object SettingsSearch {
    private val aliases = mapOf(
        "Restore tabs" to "wallet session reopen startup",
        "Auto-close tabs" to "wallet inactive old tabs",
        "User agent" to "user client ua desktop mobile",
        "Background playback" to "media music audio video popup screen off",
        "Block ads & trackers" to "adblock ad blocker privacy",
        "Filter lists" to "adblock filters",
        "Clear browsing data" to "delete cache history cookies",
        "Extensions" to "userscripts userstyles addons",
        "Web apps" to "pwa installed shortcuts",
        "Theme" to "appearance light dark mode",
        "Lift page above pill" to "island bottom bars settle",
        "Pill swipe gestures" to "island floating navigation",
        "Passwords" to "autofill credentials",
        "Search suggestions" to "address bar autocomplete",
    )
    fun matches(query: String, title: String, value: String?): Boolean {
        val text = "$title ${value.orEmpty()} ${aliases[title].orEmpty()}".lowercase()
        return query.trim().lowercase().split(Regex("\\s+")).all { it in text }
    }
}
