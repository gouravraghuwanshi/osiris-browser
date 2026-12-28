package app.ember.browser

internal object OpenTabSearch {
    fun eligible(tab: Tab, current: Tab, space: String): Boolean =
        current.spaceId == space && tab.spaceId == space && tab.incognito == current.incognito &&
            tab.id != current.id && (tab.url.startsWith("https://") || tab.url.startsWith("http://"))

    fun matches(tabs: List<Tab>, current: Tab, space: String, query: String): List<Suggestion> {
        val q = query.trim()
        if (q.isEmpty() || q.startsWith('>')) return emptyList()
        return tabs.asSequence().filter { eligible(it, current, space) }.mapNotNull { tab ->
            val rank = when {
                tab.url.equals(q, true) || tab.title.equals(q, true) -> 0
                tab.title.startsWith(q, true) || tab.url.substringAfter("://").removePrefix("www.").startsWith(q, true) -> 1
                tab.title.contains(q, true) || tab.url.contains(q, true) -> 2
                else -> return@mapNotNull null
            }
            rank to tab
        }.sortedWith(compareBy<Pair<Int, Tab>> { it.first }.thenByDescending { it.second.lastUsed })
            .distinctBy { it.second.url }.take(3).map { (_, tab) ->
                Suggestion(tab.title.ifBlank { tab.url }, tab.url, tabId = tab.id)
            }.toList()
    }

    // The Island list stacks from the bottom: keep the strongest match closest to the input.
    fun merge(rows: List<Suggestion>, matches: List<Suggestion>): List<Suggestion> {
        if (matches.isEmpty()) return rows
        return rows.filterNot { row -> matches.any { it.url == row.url } } + matches.asReversed()
    }
}
