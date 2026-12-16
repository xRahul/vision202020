package `in`.rahulja.vision202020.domain.port

import `in`.rahulja.vision202020.domain.settings.VibrationIntensity

/** Haptic playback boundary; Android implementation owns Vibrator/VibrationEffect. */
interface VibrationPlayer {
    fun playBreakStarted(intensity: VibrationIntensity)
    fun playBreakEnded(intensity: VibrationIntensity)
    fun preview(intensity: VibrationIntensity)
    fun release()
}
