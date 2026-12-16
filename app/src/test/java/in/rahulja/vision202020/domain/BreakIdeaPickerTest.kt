package `in`.rahulja.vision202020.domain
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaCatalog
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaPicker
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BreakIdeaPickerTest {

    @Test
    fun catalogHasBalancedShortPoolAndSeparateLongPool() {
        assertEquals(36, BreakIdeaCatalog.shortIdeas.size)
        assertEquals(12, BreakIdeaCatalog.longIdeas.size)
        assertEquals(36, BreakIdeaCatalog.shortIdeas.map { it.id }.toSet().size)
        assertEquals(12, BreakIdeaCatalog.longIdeas.map { it.id }.toSet().size)
        val byCategory = BreakIdeaCatalog.shortIdeas.groupingBy { it.category }.eachCount()
        assertEquals(6, byCategory.size)
        assertTrue(byCategory.values.all { it == 6 })
        assertTrue(BreakIdeaCatalog.shortIdeas.all { it.id.wireId.matches(Regex("[a-z0-9_]{1,40}")) })
        assertTrue(BreakIdeaCatalog.longIdeas.all { it.id.wireId.matches(Regex("[a-z0-9_]{1,40}")) })
    }

    @Test
    fun pickerNeverRepeatsImmediateShortIdeaAndShufflesWholePoolBeforeRefill() {
        val picker = BreakIdeaPicker(Random(42))
        val picks = List(36) { picker.nextShort() }
        assertEquals(BreakIdeaCatalog.shortIdeas.map { it.id }.toSet(), picks.toSet())
        val all = List(80) { picker.nextShort() }
        for ((previous, current) in all.zipWithNext()) {
            assertNotEquals(previous, current)
        }
    }

    @Test
    fun pickerRestoresLastIdsAvoidsRepeatAndAvoidsSameCategoryWhenAvailable() {
        val picker = BreakIdeaPicker(Random(7))
        val restoredShort = BreakIdeaCatalog.shortIdeas.first().id
        val restoredLong = BreakIdeaCatalog.longIdeas.first().id
        picker.restoreLastShortIdeaId(restoredShort.wireId)
        picker.restoreLastLongIdeaId(restoredLong.wireId)
        val nextShort = picker.nextShort()
        assertNotEquals(restoredShort, nextShort)
        assertTrue(BreakIdeaCatalog.shortIdea(nextShort)!!.category != BreakIdeaCatalog.shortIdea(restoredShort)!!.category)
        assertNotEquals(restoredLong, picker.nextLong())
    }
}
