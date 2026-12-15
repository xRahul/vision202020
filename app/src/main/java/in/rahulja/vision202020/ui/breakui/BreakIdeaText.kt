package `in`.rahulja.vision202020.ui.breakui

import `in`.rahulja.vision202020.R

/** Maps stable catalog IDs to localized string resources. Unknown IDs resolve to null (fallback copy). */
object BreakIdeaText {

    fun shortResourceId(ideaId: String?): Int? = when (ideaId) {
        "distance_farthest" -> R.string.break_tip_distance_farthest
        "distance_across_room" -> R.string.break_tip_distance_across_room
        "distance_window" -> R.string.break_tip_distance_window
        "distance_far_wall" -> R.string.break_tip_distance_far_wall
        "distance_twenty_feet" -> R.string.break_tip_distance_twenty_feet
        "distance_farthest_view" -> R.string.break_tip_distance_farthest_view
        "blink_slow_full" -> R.string.break_tip_blink_slow_full
        "blink_close_breaths" -> R.string.break_tip_blink_close_breaths
        "blink_three_slow" -> R.string.break_tip_blink_three_slow
        "blink_natural_refresh" -> R.string.break_tip_blink_natural_refresh
        "blink_close_pause_open" -> R.string.break_tip_blink_close_pause_open
        "blink_unhurried" -> R.string.break_tip_blink_unhurried
        "breath_jaw" -> R.string.break_tip_breath_jaw
        "breath_forehead" -> R.string.break_tip_breath_forehead
        "breath_nose_longer_exhale" -> R.string.break_tip_breath_nose_longer_exhale
        "breath_shoulders_exhale" -> R.string.break_tip_breath_shoulders_exhale
        "breath_face_relax" -> R.string.break_tip_breath_face_relax
        "breath_four_six" -> R.string.break_tip_breath_four_six
        "posture_tall" -> R.string.break_tip_posture_tall
        "posture_shoulders_roll" -> R.string.break_tip_posture_shoulders_roll
        "posture_back_rest" -> R.string.break_tip_posture_back_rest
        "posture_face_screen" -> R.string.break_tip_posture_face_screen
        "posture_screen_farther" -> R.string.break_tip_posture_screen_farther
        "posture_feet_flat" -> R.string.break_tip_posture_feet_flat
        "hands_open_close" -> R.string.break_tip_hands_open_close
        "hands_fingers_wide" -> R.string.break_tip_hands_fingers_wide
        "hands_shake" -> R.string.break_tip_hands_shake
        "hands_wrists_rest" -> R.string.break_tip_hands_wrists_rest
        "hands_arms_hang" -> R.string.break_tip_hands_arms_hang
        "hands_flex_wrists" -> R.string.break_tip_hands_flex_wrists
        "attention_farthest_sound" -> R.string.break_tip_attention_farthest_sound
        "attention_five_non_screens" -> R.string.break_tip_attention_five_non_screens
        "attention_quiet_break" -> R.string.break_tip_attention_quiet_break
        "attention_soften_focus" -> R.string.break_tip_attention_soften_focus
        "attention_breath_room" -> R.string.break_tip_attention_breath_room
        "attention_rest_reading" -> R.string.break_tip_attention_rest_reading
        else -> null
    }

    fun longTitleResourceId(ideaId: String?): Int? = when (ideaId) {
        "long_look_far" -> R.string.break_long_look_far_title
        "long_close_eyes" -> R.string.break_long_close_eyes_title
        "long_walk_loop" -> R.string.break_long_walk_loop_title
        "long_step_outside" -> R.string.break_long_step_outside_title
        "long_open_chest" -> R.string.break_long_open_chest_title
        "long_reach_overhead" -> R.string.break_long_reach_overhead_title
        "long_hands_wrists" -> R.string.break_long_hands_wrists_title
        "long_refill_glass" -> R.string.break_long_refill_glass_title
        "long_screen_distance" -> R.string.break_long_screen_distance_title
        "long_breathe_four_six" -> R.string.break_long_breathe_four_six_title
        "long_listen_outward" -> R.string.break_long_listen_outward_title
        "long_empty_minute" -> R.string.break_long_empty_minute_title
        else -> null
    }

    fun longBodyResourceId(ideaId: String?): Int? = when (ideaId) {
        "long_look_far" -> R.string.break_long_look_far_body
        "long_close_eyes" -> R.string.break_long_close_eyes_body
        "long_walk_loop" -> R.string.break_long_walk_loop_body
        "long_step_outside" -> R.string.break_long_step_outside_body
        "long_open_chest" -> R.string.break_long_open_chest_body
        "long_reach_overhead" -> R.string.break_long_reach_overhead_body
        "long_hands_wrists" -> R.string.break_long_hands_wrists_body
        "long_refill_glass" -> R.string.break_long_refill_glass_body
        "long_screen_distance" -> R.string.break_long_screen_distance_body
        "long_breathe_four_six" -> R.string.break_long_breathe_four_six_body
        "long_listen_outward" -> R.string.break_long_listen_outward_body
        "long_empty_minute" -> R.string.break_long_empty_minute_body
        else -> null
    }
}
