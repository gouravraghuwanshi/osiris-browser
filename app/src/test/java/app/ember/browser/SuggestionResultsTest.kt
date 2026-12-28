package app.ember.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionResultsTest {
    private val updates = mutableListOf<List<Suggestion>>()
    private val results = SuggestionResults { updates.add(it) }
    private val site = Suggestion("Example", "https://example.org")
    private val search = Suggestion("example news", null)

    @Test fun localPublishesWithoutNetworkAndStaysNearestPill() {
        results.local(listOf(site))
        assertEquals(listOf(site), updates.single())
        results.remote(listOf("EXAMPLE", search.text))
        assertEquals(listOf(search, site), updates.last())
    }

    @Test fun earlyRemoteCannotOverwriteLocal() {
        results.remote(listOf(search.text))
        assertTrue(updates.isEmpty())
        results.local(listOf(site))
        assertEquals(listOf(search, site), updates.single())
    }

    @Test fun failedNetworkDoesNotClearLocalMatches() {
        results.local(listOf(site))
        results.remote(emptyList())
        assertEquals(listOf(site), updates.single())
    }

    @Test fun noLocalMatchesClearsOldRowsThenShowsFiveSearches() {
        results.local(emptyList())
        assertTrue(updates.single().isEmpty())
        results.remote((1..8).map { it.toString() })
        assertEquals(listOf("5", "4", "3", "2", "1"), updates.last().map { it.text })
    }
}
