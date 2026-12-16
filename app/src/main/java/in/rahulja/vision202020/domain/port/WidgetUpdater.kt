package `in`.rahulja.vision202020.domain.port

/** Glance widget refresh boundary. */
fun interface WidgetUpdater {
    suspend fun update()

    companion object {
        const val UPDATE_INTERVAL_MS = 5_000L
    }
}
