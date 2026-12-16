package `in`.rahulja.vision202020.domain.timer

import java.util.Locale

/** The one `mm:ss` formatter for every surface (notification, tile, widget, screens). */
object TimeFormatter {

    fun format(totalSeconds: Int): String {
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}
