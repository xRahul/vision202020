package `in`.rahulja.vision202020.tile

import android.content.Context
import android.service.quicksettings.Tile
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.domain.timer.StatusPresentation
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.domain.timer.toStatusPresentation

/** Maps shared status presentation to QS tile state + subtitle text; single owner for tile presentation. */
object TileStatusMapper {

    fun map(context: Context, status: TimerStatus): Pair<Int, String> = when (val presentation = status.toStatusPresentation()) {
        StatusPresentation.Idle -> Pair(
            Tile.STATE_INACTIVE,
            context.getString(R.string.tile_tap_to_start)
        )

        is StatusPresentation.Working -> if (presentation.isScreenPaused) {
            Pair(Tile.STATE_INACTIVE, context.getString(R.string.tile_paused, presentation.formattedTime))
        } else {
            Pair(Tile.STATE_ACTIVE, context.getString(R.string.tile_left, presentation.formattedTime))
        }

        is StatusPresentation.RestBreak -> Pair(
            Tile.STATE_ACTIVE,
            if (presentation.kind.isLong) {
                context.getString(R.string.tile_long_rest, presentation.formattedTime)
            } else {
                context.getString(R.string.tile_rest, presentation.remainingSeconds)
            }
        )

        is StatusPresentation.Snoozed -> Pair(
            Tile.STATE_ACTIVE,
            context.getString(R.string.tile_snoozed, presentation.formattedTime)
        )
    }
}
