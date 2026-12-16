package `in`.rahulja.vision202020.domain.timer

import `in`.rahulja.vision202020.domain.ideas.BreakIdeaId

/** Whether a break is a short rest or a long break. Wire format stays `S`/`L` (snapshot v3). */
enum class BreakKind {
    SHORT,
    LONG;

    val wireChar: String get() = if (this == LONG) "L" else "S"

    val isLong: Boolean get() = this == LONG

    companion object {
        fun fromWireChar(value: String): BreakKind? = when (value) {
            "S" -> SHORT
            "L" -> LONG
            else -> null
        }
    }
}

/** A concrete break to deliver: kind, duration and the selected idea, decided together. */
data class BreakPlan(val kind: BreakKind, val durationSeconds: Int, val ideaId: BreakIdeaId?)
