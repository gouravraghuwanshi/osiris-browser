package app.ember.browser.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationLayoutTest {
    @Test fun compactDockLeavesSpaceForMedia() {
        assertEquals(280f, NavigationLayout.dockWidth(320f, 0f), 0f)
        assertEquals(234f, NavigationLayout.dockWidth(320f, 46f), 0f)
    }
    @Test fun wideWindowsKeepControlsTogether() {
        assertEquals(400f, NavigationLayout.dockWidth(920f, 0f), 0f)
    }
    @Test fun bothDocksKeepSamePagePadding() {
        assertEquals(22, NavigationLayout.clearance(true) - 54)
        assertEquals(22, NavigationLayout.clearance(false) - 38)
    }
    @Test fun hostTakesPrecedenceOverPageTitle() {
        assertEquals("example.org", NavigationLayout.addressLabel("www.example.org", "Another site"))
        assertEquals("Search", NavigationLayout.addressLabel(null, "Search"))
    }
}
