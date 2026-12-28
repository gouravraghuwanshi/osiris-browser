package app.ember.browser

import org.junit.Assert.*
import org.junit.Test

class SuggestionScopeTest {
    @Test fun normalAndIsolatedHistoryRequireSpaceForBothFields() {
        for (id in listOf("work", "personal", "isolated")) {
            val scope = SuggestionScope(id, false)
            assertTrue(scope.allowHistory)
            assertEquals(id, scope.historyFilter)
            assertEquals("space_id=?2 AND (url LIKE ?1 ESCAPE '\\' OR title LIKE ?1 ESCAPE '\\')", scope.historyMatch())
        }
    }

    @Test fun crossSpaceIsExplicit() {
        assertNull(SuggestionScope("work", false, true).historyFilter)
        assertEquals("work", SuggestionScope("work", false).historyFilter)
    }

    @Test fun privateModeOverridesCrossSpaceAndEngineSettings() {
        for (all in listOf(false, true)) {
            val scope = SuggestionScope("work", true, all)
            assertFalse(scope.allowHistory)
            assertFalse(scope.allowRemote(true))
            assertTrue(runCatching { scope.historyMatch() }.isFailure)
        }
    }

    @Test fun normalRemoteRequiresPreference() {
        val scope = SuggestionScope("personal", false)
        assertTrue(scope.allowRemote(true))
        assertFalse(scope.allowRemote(false))
    }
}
