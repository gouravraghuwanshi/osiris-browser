package app.ember.browser

/** Only one short-lived snapshot. Never retain a WebView, screen or private session. */
internal class TabUndo private constructor(
    val tab: Tab,
    private val index: Int,
    private val before: Long?,
    private val after: Long?,
    private val wasCurrent: Boolean,
) {
    companion object {
        fun capture(tabs: List<Tab>, closed: Tab, current: Tab?): TabUndo? {
            if (closed.incognito || closed.pinned || closed.pdfFile != null || closed.pdfUri != null) return null
            if (!closed.isHome && closed.internal == null && !closed.url.startsWith("https://") &&
                !closed.url.startsWith("http://")) return null
            val index = tabs.indexOf(closed)
            if (index < 0) return null
            val copy = Tab(TabIds.next(), closed.url, closed.title, parentId = closed.parentId, spaceId = closed.spaceId).apply {
                key = closed.key; color = closed.color; favicon = closed.favicon; thumb = closed.thumb
                lastUsed = closed.lastUsed; desktop = closed.desktop; trail = closed.trail
                saved = closed.saved
            }
            return TabUndo(copy, index, tabs.getOrNull(index - 1)?.id, tabs.getOrNull(index + 1)?.id, current === closed)
        }
    }

    // Prefer a surviving neighbour if tabs were added or removed during the undo window.
    fun insertionIndex(tabs: List<Tab>): Int {
        val next = tabs.indexOfFirst { it.id == after }
        val prev = tabs.indexOfFirst { it.id == before }
        val position = when {
            next >= 0 -> next
            prev >= 0 -> prev + 1
            else -> index.coerceAtMost(tabs.size)
        }
        val pinnedEnd = tabs.indexOfLast { it.spaceId == tab.spaceId && it.pinned } + 1
        return maxOf(position, pinnedEnd)
    }

    fun shouldSelect(activeSpace: String, current: Tab?, successor: Tab?): Boolean =
        wasCurrent && activeSpace == tab.spaceId && current === successor
}
