package `in`.rahulja.vision202020.domain.ideas

enum class BreakIdeaCategory {
    DISTANCE,
    BLINK,
    BREATH,
    POSTURE,
    HANDS,
    ATTENTION,
    LONG_ACTIVITY
}

/**
 * Typed, stable idea identifiers. The [wireId] is the persisted form (snapshot v3);
 * user-visible copy is resolved by the UI layer, so persisted IDs survive locale changes.
 * Adding an idea means adding an entry here, its string resources, and the exhaustive
 * UI mapping — the compiler catches a missing mapping.
 */
enum class BreakIdeaId(val wireId: String, val category: BreakIdeaCategory) {
    DISTANCE_FARTHEST("distance_farthest", BreakIdeaCategory.DISTANCE),
    DISTANCE_ACROSS_ROOM("distance_across_room", BreakIdeaCategory.DISTANCE),
    DISTANCE_WINDOW("distance_window", BreakIdeaCategory.DISTANCE),
    DISTANCE_FAR_WALL("distance_far_wall", BreakIdeaCategory.DISTANCE),
    DISTANCE_TWENTY_FEET("distance_twenty_feet", BreakIdeaCategory.DISTANCE),
    DISTANCE_FARTHEST_VIEW("distance_farthest_view", BreakIdeaCategory.DISTANCE),
    BLINK_SLOW_FULL("blink_slow_full", BreakIdeaCategory.BLINK),
    BLINK_CLOSE_BREATHS("blink_close_breaths", BreakIdeaCategory.BLINK),
    BLINK_THREE_SLOW("blink_three_slow", BreakIdeaCategory.BLINK),
    BLINK_NATURAL_REFRESH("blink_natural_refresh", BreakIdeaCategory.BLINK),
    BLINK_CLOSE_PAUSE_OPEN("blink_close_pause_open", BreakIdeaCategory.BLINK),
    BLINK_UNHURRIED("blink_unhurried", BreakIdeaCategory.BLINK),
    BREATH_JAW("breath_jaw", BreakIdeaCategory.BREATH),
    BREATH_FOREHEAD("breath_forehead", BreakIdeaCategory.BREATH),
    BREATH_NOSE_LONGER_EXHALE("breath_nose_longer_exhale", BreakIdeaCategory.BREATH),
    BREATH_SHOULDERS_EXHALE("breath_shoulders_exhale", BreakIdeaCategory.BREATH),
    BREATH_FACE_RELAX("breath_face_relax", BreakIdeaCategory.BREATH),
    BREATH_FOUR_SIX("breath_four_six", BreakIdeaCategory.BREATH),
    POSTURE_TALL("posture_tall", BreakIdeaCategory.POSTURE),
    POSTURE_SHOULDERS_ROLL("posture_shoulders_roll", BreakIdeaCategory.POSTURE),
    POSTURE_BACK_REST("posture_back_rest", BreakIdeaCategory.POSTURE),
    POSTURE_FACE_SCREEN("posture_face_screen", BreakIdeaCategory.POSTURE),
    POSTURE_SCREEN_FARTHER("posture_screen_farther", BreakIdeaCategory.POSTURE),
    POSTURE_FEET_FLAT("posture_feet_flat", BreakIdeaCategory.POSTURE),
    HANDS_OPEN_CLOSE("hands_open_close", BreakIdeaCategory.HANDS),
    HANDS_FINGERS_WIDE("hands_fingers_wide", BreakIdeaCategory.HANDS),
    HANDS_SHAKE("hands_shake", BreakIdeaCategory.HANDS),
    HANDS_WRISTS_REST("hands_wrists_rest", BreakIdeaCategory.HANDS),
    HANDS_ARMS_HANG("hands_arms_hang", BreakIdeaCategory.HANDS),
    HANDS_FLEX_WRISTS("hands_flex_wrists", BreakIdeaCategory.HANDS),
    ATTENTION_FARTHEST_SOUND("attention_farthest_sound", BreakIdeaCategory.ATTENTION),
    ATTENTION_FIVE_NON_SCREENS("attention_five_non_screens", BreakIdeaCategory.ATTENTION),
    ATTENTION_QUIET_BREAK("attention_quiet_break", BreakIdeaCategory.ATTENTION),
    ATTENTION_SOFTEN_FOCUS("attention_soften_focus", BreakIdeaCategory.ATTENTION),
    ATTENTION_BREATH_ROOM("attention_breath_room", BreakIdeaCategory.ATTENTION),
    ATTENTION_REST_READING("attention_rest_reading", BreakIdeaCategory.ATTENTION),
    LONG_LOOK_FAR("long_look_far", BreakIdeaCategory.LONG_ACTIVITY),
    LONG_CLOSE_EYES("long_close_eyes", BreakIdeaCategory.LONG_ACTIVITY),
    LONG_WALK_LOOP("long_walk_loop", BreakIdeaCategory.LONG_ACTIVITY),
    LONG_STEP_OUTSIDE("long_step_outside", BreakIdeaCategory.LONG_ACTIVITY),
    LONG_OPEN_CHEST("long_open_chest", BreakIdeaCategory.LONG_ACTIVITY),
    LONG_REACH_OVERHEAD("long_reach_overhead", BreakIdeaCategory.LONG_ACTIVITY),
    LONG_HANDS_WRISTS("long_hands_wrists", BreakIdeaCategory.LONG_ACTIVITY),
    LONG_REFILL_GLASS("long_refill_glass", BreakIdeaCategory.LONG_ACTIVITY),
    LONG_SCREEN_DISTANCE("long_screen_distance", BreakIdeaCategory.LONG_ACTIVITY),
    LONG_BREATHE_FOUR_SIX("long_breathe_four_six", BreakIdeaCategory.LONG_ACTIVITY),
    LONG_LISTEN_OUTWARD("long_listen_outward", BreakIdeaCategory.LONG_ACTIVITY),
    LONG_EMPTY_MINUTE("long_empty_minute", BreakIdeaCategory.LONG_ACTIVITY) ;

    val isLong: Boolean get() = category == BreakIdeaCategory.LONG_ACTIVITY

    companion object {
        private val byWireId = entries.associateBy { it.wireId }

        fun fromWireId(wireId: String?): BreakIdeaId? = wireId?.let { byWireId[it] }
    }
}

data class BreakIdea(val id: BreakIdeaId, val category: BreakIdeaCategory)

/** The catalog derived from [BreakIdeaId]; short and long pools partition the enum. */
object BreakIdeaCatalog {

    val shortIdeas: List<BreakIdea> =
        BreakIdeaId.entries.filter { !it.isLong }.map { BreakIdea(it, it.category) }

    val longIdeas: List<BreakIdea> =
        BreakIdeaId.entries.filter { it.isLong }.map { BreakIdea(it, it.category) }

    fun shortIdea(id: BreakIdeaId?): BreakIdea? = id?.takeIf { !it.isLong }?.let { BreakIdea(it, it.category) }

    fun longIdea(id: BreakIdeaId?): BreakIdea? = id?.takeIf { it.isLong }?.let { BreakIdea(it, it.category) }
}
