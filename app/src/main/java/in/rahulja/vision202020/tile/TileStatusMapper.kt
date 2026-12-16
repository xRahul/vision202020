package `in`.rahulja.vision202020.tile

import android.content.Context
import android.service.quicksettings.Tile
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.domain.timer.TimeFormatter
import `in`.rahulja.vision202020.domain.timer.TimerStatus

/** Maps timer status to QS tile state + subtitle text; single owner for tile presentation. */
object TileStatusMapper {

    fun map(context: Context, status: TimerStatus): Pair<Int, String> = when (status) {
        is TimerStatus.Idle -> Pair(
            Tile.STATE_INACTIVE,
            context.getString(R.string.tile_tap_to_start)
        )

        is TimerStatus.Working -> {
            val formatted = TimeFormatter.format(status.remainingSeconds)
            if (status.isScreenPaused) {
                Pair(Tile.STATE_INACTIVE, context.getString(R.string.tile_paused, formatted))
            } else {
                Pair(Tile.STATE_ACTIVE, context.getString(R.string.tile_left, formatted))
            }
        }

        is TimerStatus.RestBreak -> Pair(
            Tile.STATE_ACTIVE,
            if (status.kind.isLong) {
                context.getString(
                    R.string.tile_long_rest,
                    TimeFormatter.format(status.remainingSeconds)
                )
            } else {
                context.getString(R.string.tile_rest, status.remainingSeconds)
            }
        )

        is TimerStatus.Snoozed -> Pair(
            Tile.STATE_ACTIVE,
            context.getString(
                R.string.tile_snoozed,
                TimeFormatter.format(status.remainingSeconds)
            )
        )
    }
}
