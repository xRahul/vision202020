package `in`.rahulja.vision202020.domain.policy

import `in`.rahulja.vision202020.domain.ideas.BreakIdeaId
import `in`.rahulja.vision202020.domain.settings.TimerRules
import `in`.rahulja.vision202020.domain.timer.BreakKind
import `in`.rahulja.vision202020.domain.timer.BreakPlan

/** Single owner of break duration selection: kind + rules + idea become one plan. */
object BreakPlanFactory {

    fun plan(kind: BreakKind, rules: TimerRules, ideaId: BreakIdeaId?): BreakPlan = BreakPlan(
        kind = kind,
        durationSeconds = rules.breakDurationSeconds(kind),
        ideaId = ideaId
    )
}
