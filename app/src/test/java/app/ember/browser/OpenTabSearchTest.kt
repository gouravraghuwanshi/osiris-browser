package app.ember.browser

import org.junit.Assert.*
import org.junit.Test

class OpenTabSearchTest {
    private fun tab(name: String, private: Boolean = false, space: String = "work") =
        Tab(TabIds.next(), "https://example.org/$name", name, private, spaceId = space)
    private val current = tab("current")
    private fun find(q: String, vararg tabs: Tab) = OpenTabSearch.matches(tabs.toList(), current, "work", q)

    @Test fun isolatesSpaceAndMode() {
        val secret = tab("secret", true)
        val other = tab("other", space = "home")
        assertTrue(find("example", current, secret, other).isEmpty())
        assertFalse(OpenTabSearch.eligible(current, secret, "work"))
        assertTrue(OpenTabSearch.eligible(tab("private", true), secret, "work"))
        assertFalse(OpenTabSearch.eligible(other, current, "home"))
    }
    @Test fun skipsEmptyCommandsAndInternalPages() {
        val page = tab("news")
        assertTrue(find(" ", page).isEmpty())
        assertTrue(find(">news", page).isEmpty())
        page.url = HOME_URL
        assertTrue(find("news", page).isEmpty())
    }
    @Test fun ranksExactPrefixAndSubstring() {
        val a = tab("my news"); val b = tab("news today"); val c = tab("News")
        assertEquals(listOf(c.id, b.id, a.id), find(" NEWS ", a, b, c).map { it.tabId })
    }
    @Test fun duplicatesPreferRecentAndResultsAreBounded() {
        val recent = tab("news").apply { lastUsed = 10 }
        val rows = find("example", tab("news"), recent, tab("b"), tab("c"), tab("d"))
        assertEquals(3, rows.size)
        assertEquals(recent.id, rows.first().tabId)
        assertEquals(3, rows.distinctBy { it.url }.size)
    }
    @Test fun combinesWithoutDuplicateNavigation() {
        val news = tab("news")
        val matches = find("news", news, tab("news daily"))
        val remote = Suggestion("news search", null)
        val rows = OpenTabSearch.merge(listOf(remote, Suggestion("saved", news.url)), matches)
        assertEquals(3, rows.size)
        assertEquals(remote, rows.first())
        assertEquals(news.id, rows.last().tabId)
    }
}
