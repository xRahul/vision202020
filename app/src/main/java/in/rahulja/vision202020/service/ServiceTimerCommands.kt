package `in`.rahulja.vision202020.service

import android.content.Context
import `in`.rahulja.vision202020.domain.port.TimerCommands

/**
 * Platform [TimerCommands]: builds foreground-service intents for [VisionTimerService].
 * The single intent-construction owner; surfaces depend on the port, not this class.
 */
class ServiceTimerCommands(private val context: Context) : TimerCommands {

    override fun start(): Boolean = VisionTimerService.start(context)
    override fun pause(): Boolean = VisionTimerService.pause(context)
    override fun resume(): Boolean = VisionTimerService.resume(context)
    override fun reset(): Boolean = VisionTimerService.reset(context)
    override fun stop(): Boolean = VisionTimerService.stop(context)
    override fun triggerBreak(): Boolean = VisionTimerService.triggerBreak(context)
    override fun completeBreak(fromBreakUi: Boolean): Boolean = VisionTimerService.completeBreak(context, fromBreakUi)
    override fun snooze(): Boolean = VisionTimerService.snooze(context)
    override fun toggle(): Boolean = VisionTimerService.toggle(context)
}
