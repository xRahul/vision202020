package `in`.rahulja.vision202020.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import `in`.rahulja.vision202020.domain.port.WidgetUpdater

/** Refreshes all Glance widget instances. */
class GlanceWidgetUpdater(private val context: Context) : WidgetUpdater {
    override suspend fun update() {
        VisionGlanceWidget().updateAll(context)
    }
}
