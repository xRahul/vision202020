package `in`.rahulja.vision202020.domain.port

/** Alert tone playback boundary; Android implementation owns ToneGenerator. */
interface SoundPlayer {
    fun playBreakStarted(soundEnabled: Boolean)
    fun playBreakEnded(soundEnabled: Boolean)
    fun release()
}
