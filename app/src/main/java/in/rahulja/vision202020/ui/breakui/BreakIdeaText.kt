package `in`.rahulja.vision202020.ui.breakui

import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaId

/**
 * Maps typed catalog IDs to localized string resources. Exhaustive over
 * [BreakIdeaId] with no `else`: adding a catalog idea without copy fails compilation.
 * Unknown persisted IDs never reach this mapping (they decode to no idea).
 */
object BreakIdeaText {

    fun shortResourceId(ideaId: BreakIdeaId?): Int? = when (ideaId) {
        null -> null
        BreakIdeaId.DISTANCE_FARTHEST -> R.string.break_tip_distance_farthest
        BreakIdeaId.DISTANCE_ACROSS_ROOM -> R.string.break_tip_distance_across_room
        BreakIdeaId.DISTANCE_WINDOW -> R.string.break_tip_distance_window
        BreakIdeaId.DISTANCE_FAR_WALL -> R.string.break_tip_distance_far_wall
        BreakIdeaId.DISTANCE_TWENTY_FEET -> R.string.break_tip_distance_twenty_feet
        BreakIdeaId.DISTANCE_FARTHEST_VIEW -> R.string.break_tip_distance_farthest_view
        BreakIdeaId.BLINK_SLOW_FULL -> R.string.break_tip_blink_slow_full
        BreakIdeaId.BLINK_CLOSE_BREATHS -> R.string.break_tip_blink_close_breaths
        BreakIdeaId.BLINK_THREE_SLOW -> R.string.break_tip_blink_three_slow
        BreakIdeaId.BLINK_NATURAL_REFRESH -> R.string.break_tip_blink_natural_refresh
        BreakIdeaId.BLINK_CLOSE_PAUSE_OPEN -> R.string.break_tip_blink_close_pause_open
        BreakIdeaId.BLINK_UNHURRIED -> R.string.break_tip_blink_unhurried
        BreakIdeaId.BREATH_JAW -> R.string.break_tip_breath_jaw
        BreakIdeaId.BREATH_FOREHEAD -> R.string.break_tip_breath_forehead
        BreakIdeaId.BREATH_NOSE_LONGER_EXHALE -> R.string.break_tip_breath_nose_longer_exhale
        BreakIdeaId.BREATH_SHOULDERS_EXHALE -> R.string.break_tip_breath_shoulders_exhale
        BreakIdeaId.BREATH_FACE_RELAX -> R.string.break_tip_breath_face_relax
        BreakIdeaId.BREATH_FOUR_SIX -> R.string.break_tip_breath_four_six
        BreakIdeaId.POSTURE_TALL -> R.string.break_tip_posture_tall
        BreakIdeaId.POSTURE_SHOULDERS_ROLL -> R.string.break_tip_posture_shoulders_roll
        BreakIdeaId.POSTURE_BACK_REST -> R.string.break_tip_posture_back_rest
        BreakIdeaId.POSTURE_FACE_SCREEN -> R.string.break_tip_posture_face_screen
        BreakIdeaId.POSTURE_SCREEN_FARTHER -> R.string.break_tip_posture_screen_farther
        BreakIdeaId.POSTURE_FEET_FLAT -> R.string.break_tip_posture_feet_flat
        BreakIdeaId.HANDS_OPEN_CLOSE -> R.string.break_tip_hands_open_close
        BreakIdeaId.HANDS_FINGERS_WIDE -> R.string.break_tip_hands_fingers_wide
        BreakIdeaId.HANDS_SHAKE -> R.string.break_tip_hands_shake
        BreakIdeaId.HANDS_WRISTS_REST -> R.string.break_tip_hands_wrists_rest
        BreakIdeaId.HANDS_ARMS_HANG -> R.string.break_tip_hands_arms_hang
        BreakIdeaId.HANDS_FLEX_WRISTS -> R.string.break_tip_hands_flex_wrists
        BreakIdeaId.ATTENTION_FARTHEST_SOUND -> R.string.break_tip_attention_farthest_sound
        BreakIdeaId.ATTENTION_FIVE_NON_SCREENS -> R.string.break_tip_attention_five_non_screens
        BreakIdeaId.ATTENTION_QUIET_BREAK -> R.string.break_tip_attention_quiet_break
        BreakIdeaId.ATTENTION_SOFTEN_FOCUS -> R.string.break_tip_attention_soften_focus
        BreakIdeaId.ATTENTION_BREATH_ROOM -> R.string.break_tip_attention_breath_room
        BreakIdeaId.ATTENTION_REST_READING -> R.string.break_tip_attention_rest_reading
        BreakIdeaId.LONG_LOOK_FAR -> null
        BreakIdeaId.LONG_CLOSE_EYES -> null
        BreakIdeaId.LONG_WALK_LOOP -> null
        BreakIdeaId.LONG_STEP_OUTSIDE -> null
        BreakIdeaId.LONG_OPEN_CHEST -> null
        BreakIdeaId.LONG_REACH_OVERHEAD -> null
        BreakIdeaId.LONG_HANDS_WRISTS -> null
        BreakIdeaId.LONG_REFILL_GLASS -> null
        BreakIdeaId.LONG_SCREEN_DISTANCE -> null
        BreakIdeaId.LONG_BREATHE_FOUR_SIX -> null
        BreakIdeaId.LONG_LISTEN_OUTWARD -> null
        BreakIdeaId.LONG_EMPTY_MINUTE -> null
    }

    fun longTitleResourceId(ideaId: BreakIdeaId?): Int? = when (ideaId) {
        null -> null
        BreakIdeaId.DISTANCE_FARTHEST -> null
        BreakIdeaId.DISTANCE_ACROSS_ROOM -> null
        BreakIdeaId.DISTANCE_WINDOW -> null
        BreakIdeaId.DISTANCE_FAR_WALL -> null
        BreakIdeaId.DISTANCE_TWENTY_FEET -> null
        BreakIdeaId.DISTANCE_FARTHEST_VIEW -> null
        BreakIdeaId.BLINK_SLOW_FULL -> null
        BreakIdeaId.BLINK_CLOSE_BREATHS -> null
        BreakIdeaId.BLINK_THREE_SLOW -> null
        BreakIdeaId.BLINK_NATURAL_REFRESH -> null
        BreakIdeaId.BLINK_CLOSE_PAUSE_OPEN -> null
        BreakIdeaId.BLINK_UNHURRIED -> null
        BreakIdeaId.BREATH_JAW -> null
        BreakIdeaId.BREATH_FOREHEAD -> null
        BreakIdeaId.BREATH_NOSE_LONGER_EXHALE -> null
        BreakIdeaId.BREATH_SHOULDERS_EXHALE -> null
        BreakIdeaId.BREATH_FACE_RELAX -> null
        BreakIdeaId.BREATH_FOUR_SIX -> null
        BreakIdeaId.POSTURE_TALL -> null
        BreakIdeaId.POSTURE_SHOULDERS_ROLL -> null
        BreakIdeaId.POSTURE_BACK_REST -> null
        BreakIdeaId.POSTURE_FACE_SCREEN -> null
        BreakIdeaId.POSTURE_SCREEN_FARTHER -> null
        BreakIdeaId.POSTURE_FEET_FLAT -> null
        BreakIdeaId.HANDS_OPEN_CLOSE -> null
        BreakIdeaId.HANDS_FINGERS_WIDE -> null
        BreakIdeaId.HANDS_SHAKE -> null
        BreakIdeaId.HANDS_WRISTS_REST -> null
        BreakIdeaId.HANDS_ARMS_HANG -> null
        BreakIdeaId.HANDS_FLEX_WRISTS -> null
        BreakIdeaId.ATTENTION_FARTHEST_SOUND -> null
        BreakIdeaId.ATTENTION_FIVE_NON_SCREENS -> null
        BreakIdeaId.ATTENTION_QUIET_BREAK -> null
        BreakIdeaId.ATTENTION_SOFTEN_FOCUS -> null
        BreakIdeaId.ATTENTION_BREATH_ROOM -> null
        BreakIdeaId.ATTENTION_REST_READING -> null
        BreakIdeaId.LONG_LOOK_FAR -> R.string.break_long_look_far_title
        BreakIdeaId.LONG_CLOSE_EYES -> R.string.break_long_close_eyes_title
        BreakIdeaId.LONG_WALK_LOOP -> R.string.break_long_walk_loop_title
        BreakIdeaId.LONG_STEP_OUTSIDE -> R.string.break_long_step_outside_title
        BreakIdeaId.LONG_OPEN_CHEST -> R.string.break_long_open_chest_title
        BreakIdeaId.LONG_REACH_OVERHEAD -> R.string.break_long_reach_overhead_title
        BreakIdeaId.LONG_HANDS_WRISTS -> R.string.break_long_hands_wrists_title
        BreakIdeaId.LONG_REFILL_GLASS -> R.string.break_long_refill_glass_title
        BreakIdeaId.LONG_SCREEN_DISTANCE -> R.string.break_long_screen_distance_title
        BreakIdeaId.LONG_BREATHE_FOUR_SIX -> R.string.break_long_breathe_four_six_title
        BreakIdeaId.LONG_LISTEN_OUTWARD -> R.string.break_long_listen_outward_title
        BreakIdeaId.LONG_EMPTY_MINUTE -> R.string.break_long_empty_minute_title
    }

    fun longBodyResourceId(ideaId: BreakIdeaId?): Int? = when (ideaId) {
        null -> null
        BreakIdeaId.DISTANCE_FARTHEST -> null
        BreakIdeaId.DISTANCE_ACROSS_ROOM -> null
        BreakIdeaId.DISTANCE_WINDOW -> null
        BreakIdeaId.DISTANCE_FAR_WALL -> null
        BreakIdeaId.DISTANCE_TWENTY_FEET -> null
        BreakIdeaId.DISTANCE_FARTHEST_VIEW -> null
        BreakIdeaId.BLINK_SLOW_FULL -> null
        BreakIdeaId.BLINK_CLOSE_BREATHS -> null
        BreakIdeaId.BLINK_THREE_SLOW -> null
        BreakIdeaId.BLINK_NATURAL_REFRESH -> null
        BreakIdeaId.BLINK_CLOSE_PAUSE_OPEN -> null
        BreakIdeaId.BLINK_UNHURRIED -> null
        BreakIdeaId.BREATH_JAW -> null
        BreakIdeaId.BREATH_FOREHEAD -> null
        BreakIdeaId.BREATH_NOSE_LONGER_EXHALE -> null
        BreakIdeaId.BREATH_SHOULDERS_EXHALE -> null
        BreakIdeaId.BREATH_FACE_RELAX -> null
        BreakIdeaId.BREATH_FOUR_SIX -> null
        BreakIdeaId.POSTURE_TALL -> null
        BreakIdeaId.POSTURE_SHOULDERS_ROLL -> null
        BreakIdeaId.POSTURE_BACK_REST -> null
        BreakIdeaId.POSTURE_FACE_SCREEN -> null
        BreakIdeaId.POSTURE_SCREEN_FARTHER -> null
        BreakIdeaId.POSTURE_FEET_FLAT -> null
        BreakIdeaId.HANDS_OPEN_CLOSE -> null
        BreakIdeaId.HANDS_FINGERS_WIDE -> null
        BreakIdeaId.HANDS_SHAKE -> null
        BreakIdeaId.HANDS_WRISTS_REST -> null
        BreakIdeaId.HANDS_ARMS_HANG -> null
        BreakIdeaId.HANDS_FLEX_WRISTS -> null
        BreakIdeaId.ATTENTION_FARTHEST_SOUND -> null
        BreakIdeaId.ATTENTION_FIVE_NON_SCREENS -> null
        BreakIdeaId.ATTENTION_QUIET_BREAK -> null
        BreakIdeaId.ATTENTION_SOFTEN_FOCUS -> null
        BreakIdeaId.ATTENTION_BREATH_ROOM -> null
        BreakIdeaId.ATTENTION_REST_READING -> null
        BreakIdeaId.LONG_LOOK_FAR -> R.string.break_long_look_far_body
        BreakIdeaId.LONG_CLOSE_EYES -> R.string.break_long_close_eyes_body
        BreakIdeaId.LONG_WALK_LOOP -> R.string.break_long_walk_loop_body
        BreakIdeaId.LONG_STEP_OUTSIDE -> R.string.break_long_step_outside_body
        BreakIdeaId.LONG_OPEN_CHEST -> R.string.break_long_open_chest_body
        BreakIdeaId.LONG_REACH_OVERHEAD -> R.string.break_long_reach_overhead_body
        BreakIdeaId.LONG_HANDS_WRISTS -> R.string.break_long_hands_wrists_body
        BreakIdeaId.LONG_REFILL_GLASS -> R.string.break_long_refill_glass_body
        BreakIdeaId.LONG_SCREEN_DISTANCE -> R.string.break_long_screen_distance_body
        BreakIdeaId.LONG_BREATHE_FOUR_SIX -> R.string.break_long_breathe_four_six_body
        BreakIdeaId.LONG_LISTEN_OUTWARD -> R.string.break_long_listen_outward_body
        BreakIdeaId.LONG_EMPTY_MINUTE -> R.string.break_long_empty_minute_body
    }
}
