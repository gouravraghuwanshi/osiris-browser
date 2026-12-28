package app.ember.browser

import android.os.Handler

/** Main-thread deadline independent of page timers, which may freeze with the screen off. */
internal class BufferingWindow(private val main: Handler, onTimeout: () -> Unit) {
    var active = false
        private set
    private val timeout = Runnable {
        active = false
        onTimeout()
    }

    fun set(buffering: Boolean) {
        if (active == buffering) return // duplicate stalls cannot extend the deadline
        active = buffering
        if (active) main.postDelayed(timeout, 60_000L) else main.removeCallbacks(timeout)
    }
}
