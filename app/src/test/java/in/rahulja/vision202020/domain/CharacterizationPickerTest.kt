package `in`.rahulja.vision202020.domain
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaCatalog
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaId
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaPicker
import kotlin.random.Random
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Characterization of the shuffle-bag rotation: no immediate repeats, ever. */
class CharacterizationPickerTest {

    @Test
    fun `short picker never repeats the previous idea`() {
        val picker = BreakIdeaPicker(Random(42))
        var previous: BreakIdeaId? = null
        repeat(500) {
            val next = picker.nextShort()
            assertFalse("immediate repeat of $next", next == previous)
            assertTrue(BreakIdeaCatalog.shortIdea(next) != null)
            previous = next
        }
    }

    @Test
    fun `long picker never repeats the previous idea`() {
        val picker = BreakIdeaPicker(Random(7))
        var previous: BreakIdeaId? = null
        repeat(200) {
            val next = picker.nextLong()
            assertFalse("immediate repeat of $next", next == previous)
            assertTrue(BreakIdeaCatalog.longIdea(next) != null)
            previous = next
        }
    }

    @Test
    fun `restored unknown idea ids are dropped instead of resurfacing`() {
        val picker = BreakIdeaPicker(Random(1))
        picker.restoreLastShortIdeaId("not_a_real_idea")
        assertTrue(picker.lastShortIdeaId == null)
        assertTrue(picker.nextShort() != null)
    }
}
