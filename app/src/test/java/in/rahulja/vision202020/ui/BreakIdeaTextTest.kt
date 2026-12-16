package `in`.rahulja.vision202020.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaCatalog
import `in`.rahulja.vision202020.ui.breakui.BreakIdeaText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BreakIdeaTextTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun everyShortCatalogIdHasCopyWithinBoundsAndUniqueText() {
        val texts = BreakIdeaCatalog.shortIdeas.map { idea ->
            val res = BreakIdeaText.shortResourceId(idea.id)
            assertNotNull("missing short copy for ${idea.id}", res)
            context.getString(res!!)
        }
        assertEquals(36, texts.size)
        assertEquals(36, texts.toSet().size)
        assertTrue(texts.all { it.length <= 90 })
        assertTrue(texts.all { it.isNotBlank() })
    }

    @Test
    fun everyLongCatalogIdHasTitleAndBodyWithinBoundsAndUniqueText() {
        val titles = mutableListOf<String>()
        val bodies = mutableListOf<String>()
        for (idea in BreakIdeaCatalog.longIdeas) {
            val titleRes = BreakIdeaText.longTitleResourceId(idea.id)
            val bodyRes = BreakIdeaText.longBodyResourceId(idea.id)
            assertNotNull("missing long title for ${idea.id}", titleRes)
            assertNotNull("missing long body for ${idea.id}", bodyRes)
            val title = context.getString(titleRes!!)
            val body = context.getString(bodyRes!!)
            assertTrue("$title too long", title.length <= 32)
            assertTrue("$body too long", body.length <= 180)
            titles.add(title)
            bodies.add(body)
        }
        assertEquals(12, titles.toSet().size)
        assertEquals(12, bodies.toSet().size)
    }

    @Test
    fun nullIdsResolveToNullForFallback() {
        // Unknown persisted IDs decode to a null idea (see codec tests), so the
        // typed mapping only ever has to resolve the null fallback case.
        assertNull(BreakIdeaText.shortResourceId(null))
        assertNull(BreakIdeaText.longTitleResourceId(null))
        assertNull(BreakIdeaText.longBodyResourceId(null))
    }
}
