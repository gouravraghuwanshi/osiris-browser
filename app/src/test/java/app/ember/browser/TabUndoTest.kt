package app.ember.browser

import org.junit.Assert.*
import org.junit.Test

class TabUndoTest {
    private fun tab(space: String = "work") = Tab(TabIds.next(), "https://example.org", spaceId = space)
    private val a = tab()
    private val b = tab()
    private val c = tab()
    private val deck = listOf(a, b, c)

    @Test fun capturesIdentityWithoutReusingClosedTab() {
        b.title = "Example"; b.desktop = true; b.lastUsed = 42L
        val copy = TabUndo.capture(deck, b, b)!!.tab
        assertNotEquals(b.id, copy.id)
        assertEquals(b.key, copy.key)
        assertEquals("work", copy.spaceId)
        assertEquals("Example", copy.title)
        assertTrue(copy.desktop)
        assertEquals(42L, copy.lastUsed)
        assertNull(copy.webView)
    }

    @Test fun restoresOriginalOrderAtEveryPosition() {
        deck.forEachIndexed { index, closed ->
            val undo = TabUndo.capture(deck, closed, a)!!
            assertEquals(index, undo.insertionIndex(deck - closed))
        }
    }

    @Test fun followsSurvivingNeighbourAcrossInsertionsAndRemovals() {
        val undo = TabUndo.capture(deck, b, a)!!
        assertEquals(2, undo.insertionIndex(listOf(tab("personal"), a, c)))
        assertEquals(1, undo.insertionIndex(listOf(a, tab())))
        assertEquals(0, undo.insertionIndex(emptyList()))
    }

    @Test fun neverInsertsBeforeNewlyPinnedCards() {
        val undo = TabUndo.capture(deck, a, a)!!
        b.pinned = true
        assertEquals(1, undo.insertionIndex(listOf(b, c)))
    }

    @Test fun respectsSpaceAndSelectionChanges() {
        val undo = TabUndo.capture(deck, b, b)!!
        assertTrue(undo.shouldSelect("work", a, a))
        assertFalse(undo.shouldSelect("personal", a, a))
        assertFalse(undo.shouldSelect("work", c, a))
        assertFalse(TabUndo.capture(deck, b, a)!!.shouldSelect("work", a, a))
    }

    @Test fun lastTabRestoresToEmptySpace() {
        val undo = TabUndo.capture(listOf(a), a, a)!!
        assertEquals(0, undo.insertionIndex(emptyList()))
        assertEquals("work", undo.tab.spaceId)
    }

    @Test fun excludesPrivatePinnedAndTemporaryDocuments() {
        val privateTab = Tab(TabIds.next(), "https://example.org", incognito = true)
        a.pinned = true; b.pdfFile = java.io.File("temporary.pdf"); c.url = "content://example/document"
        for (t in deck + privateTab) assertNull(TabUndo.capture(listOf(t), t, t))
    }
}
