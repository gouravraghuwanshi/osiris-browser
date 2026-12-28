package app.ember.browser.ui

import org.junit.Assert.*
import org.junit.Test

class SettingsSearchTest {
    @Test fun aliases() {
        assertTrue(SettingsSearch.matches("Wallet", "Restore tabs", null))
        assertTrue(SettingsSearch.matches("user client", "User agent", null))
        assertTrue(SettingsSearch.matches("video popup", "Background playback", null))
    }
    @Test fun combinesValueAndTitle() {
        assertTrue(SettingsSearch.matches("  GOOGLE   engine ", "Search engine", "Google"))
        assertFalse(SettingsSearch.matches("Google engine", "Search engine", "Bing"))
    }
    @Test fun noFalseNullValue() = assertFalse(SettingsSearch.matches("null", "Updates", null))
    @Test fun blankMatchesAll() = assertTrue(SettingsSearch.matches("  ", "Updates", null))
}
