package app.ember.browser

/** Distances in dp, upward positive. The fan's dwell and flick timers live in Island. */
internal object PillPull {
    const val HOLD_DP = 60f
    const val FAN_DP = 96f
    fun progress(up: Float) = ((up - 10f) / 62f).coerceIn(0f, 1f)
    fun wallet(up: Float, speed: Float) = up > 40f || (up > 16f && speed > 900f)
    fun detent(up: Float, speed: Float) = up > FAN_DP && speed < 360f
    fun retreat(up: Float) = up <= 20f
}
