package `in`.rahulja.vision202020.domain.ideas

import kotlin.random.Random

/**
 * Shuffle-bag picker for break ideas.
 *
 * shortcut: the full bag order is in-memory only, so it resets after process death; when to upgrade:
 * persist the whole bag if exact cross-restart rotation ever becomes a requirement. The last picked
 * ID in each pool is persisted separately, so an immediate repeat is still prevented after restore.
 */
class BreakIdeaPicker(private val random: Random = Random.Default) {

    private val shortBag = mutableListOf<String>()
    private val longBag = mutableListOf<String>()

    var lastShortIdeaId: String? = null
        private set

    var lastLongIdeaId: String? = null
        private set

    fun restoreLastShortIdeaId(id: String?) {
        lastShortIdeaId = BreakIdeaCatalog.shortIdea(id)?.id
        shortBag.remove(lastShortIdeaId)
    }

    fun restoreLastLongIdeaId(id: String?) {
        lastLongIdeaId = BreakIdeaCatalog.longIdea(id)?.id
        longBag.remove(lastLongIdeaId)
    }

    fun nextShort(): String {
        if (shortBag.isEmpty()) refillShortBag()
        val lastCategory = BreakIdeaCatalog.shortIdea(lastShortIdeaId)?.category
        val index = shortBag.indexOfFirst { candidate ->
            candidate != lastShortIdeaId &&
                BreakIdeaCatalog.shortIdea(candidate)?.category != lastCategory
        }.takeIf { it >= 0 }
            ?: shortBag.indexOfFirst { it != lastShortIdeaId }.takeIf { it >= 0 }
            ?: 0
        return shortBag.removeAt(index).also { lastShortIdeaId = it }
    }

    fun nextLong(): String {
        if (longBag.isEmpty()) refillLongBag()
        val index = longBag.indexOfFirst { it != lastLongIdeaId }.takeIf { it >= 0 } ?: 0
        return longBag.removeAt(index).also { lastLongIdeaId = it }
    }

    private fun refillShortBag() {
        val ids = BreakIdeaCatalog.shortIdeas.map { it.id }.toMutableList()
        ids.shuffle(random)
        shortBag.addAll(ids)
    }

    private fun refillLongBag() {
        val ids = BreakIdeaCatalog.longIdeas.map { it.id }.toMutableList()
        ids.shuffle(random)
        longBag.addAll(ids)
    }
}
