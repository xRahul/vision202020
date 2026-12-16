package `in`.rahulja.vision202020.domain.ideas

import kotlin.random.Random

/**
 * Shuffle-bag deck for break ideas: draws without replacement until the bag is
 * empty, never repeating the previous idea, and (for short ideas) avoiding the
 * previous idea's category when the remaining bag offers an alternative.
 *
 * shortcut: the full bag order is in-memory only, so it resets after process death; when to upgrade:
 * persist the whole bag if exact cross-restart rotation ever becomes a requirement. The last picked
 * ID in each pool is persisted separately, so an immediate repeat is still prevented after restore.
 */
class BreakIdeaDeck(private val random: Random = Random.Default) {

    private val shortBag = mutableListOf<BreakIdeaId>()
    private val longBag = mutableListOf<BreakIdeaId>()

    var lastShortIdeaId: BreakIdeaId? = null
        private set

    var lastLongIdeaId: BreakIdeaId? = null
        private set

    /** Restores the last picked short idea from its persisted wire ID; unknown IDs are dropped. */
    fun restoreLastShortIdeaId(wireId: String?) {
        lastShortIdeaId = BreakIdeaId.fromWireId(wireId)?.takeIf { !it.isLong }
        shortBag.remove(lastShortIdeaId)
    }

    fun restoreLastLongIdeaId(wireId: String?) {
        lastLongIdeaId = BreakIdeaId.fromWireId(wireId)?.takeIf { it.isLong }
        longBag.remove(lastLongIdeaId)
    }

    fun nextShort(): BreakIdeaId {
        if (shortBag.isEmpty()) refillShortBag()
        val lastCategory = lastShortIdeaId?.category
        val index = shortBag.indexOfFirst { candidate ->
            candidate != lastShortIdeaId && candidate.category != lastCategory
        }.takeIf { it >= 0 }
            ?: shortBag.indexOfFirst { it != lastShortIdeaId }.takeIf { it >= 0 }
            ?: 0
        return shortBag.removeAt(index).also { lastShortIdeaId = it }
    }

    fun nextLong(): BreakIdeaId {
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

/** Legacy name kept as an alias so existing call sites and tests keep compiling. */
typealias BreakIdeaPicker = BreakIdeaDeck
