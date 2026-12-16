package `in`.rahulja.vision202020.platform.sound

import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log
import `in`.rahulja.vision202020.domain.port.SoundPlayer

/** ToneGenerator-backed alert tones; sound preference is checked by the caller. */
class ToneSoundPlayer : SoundPlayer {

    private var toneGenerator: ToneGenerator? = null

    init {
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 80)
        } catch (e: Exception) {
            // Audio device unavailable or restricted
            Log.d("SoundPlayer", "ToneGenerator init failed", e)
        }
    }

    override fun playBreakStarted(soundEnabled: Boolean) {
        if (soundEnabled) playTone(ToneGenerator.TONE_PROP_BEEP, 250)
    }

    override fun playBreakEnded(soundEnabled: Boolean) {
        if (soundEnabled) playTone(ToneGenerator.TONE_PROP_ACK, 200)
    }

    private fun playTone(tone: Int, durationMs: Int) {
        try {
            toneGenerator?.startTone(tone, durationMs)
        } catch (e: Exception) {
            // Ignore audio failure
            Log.d("SoundPlayer", "ToneGenerator start failed", e)
        }
    }

    override fun release() {
        try {
            toneGenerator?.release()
            toneGenerator = null
        } catch (e: Exception) {
            // Ignore
            Log.d("SoundPlayer", "ToneGenerator release failed", e)
        }
    }
}
