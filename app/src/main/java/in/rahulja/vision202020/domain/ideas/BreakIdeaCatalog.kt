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

data class BreakIdea(val id: String, val category: BreakIdeaCategory)

/**
 * Stable, locale-independent idea identifiers. User-visible copy lives in string resources and is
 * resolved by the UI layer, so persisted IDs survive locale changes.
 */
object BreakIdeaCatalog {

    val shortIdeas: List<BreakIdea> = listOf(
        BreakIdea("distance_farthest", BreakIdeaCategory.DISTANCE),
        BreakIdea("distance_across_room", BreakIdeaCategory.DISTANCE),
        BreakIdea("distance_window", BreakIdeaCategory.DISTANCE),
        BreakIdea("distance_far_wall", BreakIdeaCategory.DISTANCE),
        BreakIdea("distance_twenty_feet", BreakIdeaCategory.DISTANCE),
        BreakIdea("distance_farthest_view", BreakIdeaCategory.DISTANCE),

        BreakIdea("blink_slow_full", BreakIdeaCategory.BLINK),
        BreakIdea("blink_close_breaths", BreakIdeaCategory.BLINK),
        BreakIdea("blink_three_slow", BreakIdeaCategory.BLINK),
        BreakIdea("blink_natural_refresh", BreakIdeaCategory.BLINK),
        BreakIdea("blink_close_pause_open", BreakIdeaCategory.BLINK),
        BreakIdea("blink_unhurried", BreakIdeaCategory.BLINK),

        BreakIdea("breath_jaw", BreakIdeaCategory.BREATH),
        BreakIdea("breath_forehead", BreakIdeaCategory.BREATH),
        BreakIdea("breath_nose_longer_exhale", BreakIdeaCategory.BREATH),
        BreakIdea("breath_shoulders_exhale", BreakIdeaCategory.BREATH),
        BreakIdea("breath_face_relax", BreakIdeaCategory.BREATH),
        BreakIdea("breath_four_six", BreakIdeaCategory.BREATH),

        BreakIdea("posture_tall", BreakIdeaCategory.POSTURE),
        BreakIdea("posture_shoulders_roll", BreakIdeaCategory.POSTURE),
        BreakIdea("posture_back_rest", BreakIdeaCategory.POSTURE),
        BreakIdea("posture_face_screen", BreakIdeaCategory.POSTURE),
        BreakIdea("posture_screen_farther", BreakIdeaCategory.POSTURE),
        BreakIdea("posture_feet_flat", BreakIdeaCategory.POSTURE),

        BreakIdea("hands_open_close", BreakIdeaCategory.HANDS),
        BreakIdea("hands_fingers_wide", BreakIdeaCategory.HANDS),
        BreakIdea("hands_shake", BreakIdeaCategory.HANDS),
        BreakIdea("hands_wrists_rest", BreakIdeaCategory.HANDS),
        BreakIdea("hands_arms_hang", BreakIdeaCategory.HANDS),
        BreakIdea("hands_flex_wrists", BreakIdeaCategory.HANDS),

        BreakIdea("attention_farthest_sound", BreakIdeaCategory.ATTENTION),
        BreakIdea("attention_five_non_screens", BreakIdeaCategory.ATTENTION),
        BreakIdea("attention_quiet_break", BreakIdeaCategory.ATTENTION),
        BreakIdea("attention_soften_focus", BreakIdeaCategory.ATTENTION),
        BreakIdea("attention_breath_room", BreakIdeaCategory.ATTENTION),
        BreakIdea("attention_rest_reading", BreakIdeaCategory.ATTENTION)
    )

    val longIdeas: List<BreakIdea> = listOf(
        BreakIdea("long_look_far", BreakIdeaCategory.LONG_ACTIVITY),
        BreakIdea("long_close_eyes", BreakIdeaCategory.LONG_ACTIVITY),
        BreakIdea("long_walk_loop", BreakIdeaCategory.LONG_ACTIVITY),
        BreakIdea("long_step_outside", BreakIdeaCategory.LONG_ACTIVITY),
        BreakIdea("long_open_chest", BreakIdeaCategory.LONG_ACTIVITY),
        BreakIdea("long_reach_overhead", BreakIdeaCategory.LONG_ACTIVITY),
        BreakIdea("long_hands_wrists", BreakIdeaCategory.LONG_ACTIVITY),
        BreakIdea("long_refill_glass", BreakIdeaCategory.LONG_ACTIVITY),
        BreakIdea("long_screen_distance", BreakIdeaCategory.LONG_ACTIVITY),
        BreakIdea("long_breathe_four_six", BreakIdeaCategory.LONG_ACTIVITY),
        BreakIdea("long_listen_outward", BreakIdeaCategory.LONG_ACTIVITY),
        BreakIdea("long_empty_minute", BreakIdeaCategory.LONG_ACTIVITY)
    )

    private val shortById = shortIdeas.associateBy { it.id }
    private val longById = longIdeas.associateBy { it.id }

    fun shortIdea(id: String?): BreakIdea? = id?.let { shortById[it] }

    fun longIdea(id: String?): BreakIdea? = id?.let { longById[it] }
}
