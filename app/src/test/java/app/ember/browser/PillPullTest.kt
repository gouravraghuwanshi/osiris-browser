package app.ember.browser

import org.junit.Assert.*
import org.junit.Test

class PillPullTest {
    @Test fun previewTracksPullAndClamps() {
        assertEquals(0f, PillPull.progress(-80f), 0f)
        assertEquals(0.5f, PillPull.progress(41f), 0.001f)
        assertEquals(1f, PillPull.progress(300f), 0f)
    }
    @Test fun fastFlickStaysInWallet() {
        assertTrue(PillPull.wallet(80f, 1100f))
        assertFalse(PillPull.detent(80f, 1100f))
        assertTrue(PillPull.wallet(18f, 950f))
        assertFalse(PillPull.wallet(16f, 950f))
    }
    @Test fun slowPullCrossesDetentAfterWallet() {
        assertFalse(PillPull.wallet(40f, 0f))
        assertTrue(PillPull.wallet(42f, 0f))
        assertFalse(PillPull.detent(72f, 0f))
        assertFalse(PillPull.detent(96f, 100f))
        assertTrue(PillPull.detent(97f, 100f))
        assertFalse(PillPull.detent(97f, 360f))
        assertTrue(PillPull.wallet(PillPull.HOLD_DP, 0f))
    }
    @Test fun retreatCancelsEvenBelowStart() {
        assertFalse(PillPull.retreat(30f))
        assertTrue(PillPull.retreat(20f))
        assertTrue(PillPull.retreat(-40f))
    }
}
