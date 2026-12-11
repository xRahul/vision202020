package `in`.rahulja.vision202020.widget

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
class WidgetToggleActionCallbackTest {

    @Test
    fun notifyToggleDenied_showsWidgetToggleUnavailableToast() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        notifyToggleDenied(context)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(
            context.getString(R.string.widget_toggle_unavailable),
            ShadowToast.getTextOfLatestToast()
        )
    }
}
