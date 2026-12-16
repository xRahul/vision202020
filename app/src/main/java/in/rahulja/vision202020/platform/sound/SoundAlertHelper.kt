package `in`.rahulja.vision202020.platform.sound

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.annotation.RequiresApi
import `in`.rahulja.vision202020.domain.settings.VibrationIntensity
import kotlin.math.roundToLong

internal enum class VibrationEvent {
    BREAK_STARTED,
    BREAK_ENDED
}

internal enum class HapticTier {
    COMPOSITION,
    WAVEFORM_AMPLITUDE,
    WAVEFORM_TIMING
}

internal data class CompositionSpec(val primitiveId: Int, val scale: Float, val pulses: Int, val pulseDelayMs: Int)

internal class WaveformSpec(val timings: LongArray, val amplitudes: IntArray)

/** Pure playback decisions, kept free of Android effect construction so they unit-test on the JVM. */
internal object VibrationSpecs {

    private const val PULSE_DELAY_MS = 140

    fun selectTier(sdkInt: Int, primitiveSupported: Boolean, amplitudeControl: Boolean, hasVibrator: Boolean): HapticTier? = when {
        !hasVibrator -> null

        // Per-primitive support checks are unreliable before API 31 (they report everything
        // supported), so compositions are only trusted from API 31 up.
        sdkInt >= 31 && primitiveSupported -> HapticTier.COMPOSITION

        amplitudeControl -> HapticTier.WAVEFORM_AMPLITUDE

        else -> HapticTier.WAVEFORM_TIMING
    }

    @RequiresApi(Build.VERSION_CODES.S)
    fun compositionSpec(intensity: VibrationIntensity, event: VibrationEvent): CompositionSpec? {
        val (primitiveId, scale) =
            when (intensity) {
                VibrationIntensity.OFF -> return null
                VibrationIntensity.LOW -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK to 0.5f
                VibrationIntensity.MEDIUM -> VibrationEffect.Composition.PRIMITIVE_TICK to 0.75f
                VibrationIntensity.HIGH -> VibrationEffect.Composition.PRIMITIVE_CLICK to 1.0f
            }
        return CompositionSpec(
            primitiveId = primitiveId,
            scale = scale,
            pulses = if (event == VibrationEvent.BREAK_STARTED) 2 else 1,
            pulseDelayMs = PULSE_DELAY_MS
        )
    }

    fun waveformSpec(intensity: VibrationIntensity, event: VibrationEvent, amplitudeControl: Boolean): WaveformSpec? {
        if (intensity == VibrationIntensity.OFF) return null
        val pulseMs =
            when (intensity) {
                VibrationIntensity.LOW -> if (event == VibrationEvent.BREAK_STARTED) 70L else 60L
                VibrationIntensity.MEDIUM -> if (event == VibrationEvent.BREAK_STARTED) 110L else 90L
                VibrationIntensity.HIGH -> if (event == VibrationEvent.BREAK_STARTED) 160L else 140L
                VibrationIntensity.OFF -> return null
            }
        val targetAmplitude =
            when (intensity) {
                VibrationIntensity.LOW -> 80
                VibrationIntensity.MEDIUM -> 160
                else -> 255
            }
        val baseTimings =
            if (event == VibrationEvent.BREAK_STARTED) {
                longArrayOf(0, pulseMs, PULSE_DELAY_MS.toLong(), pulseMs)
            } else {
                longArrayOf(0, pulseMs)
            }
        if (amplitudeControl) {
            return WaveformSpec(
                timings = baseTimings,
                amplitudes = IntArray(baseTimings.size) { index -> if (index % 2 == 0) 0 else targetAmplitude }
            )
        }
        // Without amplitude control every non-zero amplitude plays at full strength, so
        // strength is carried by pulse duration scaled from the medium base instead.
        val factor =
            when (intensity) {
                VibrationIntensity.LOW -> 0.6
                VibrationIntensity.MEDIUM -> 1.0
                else -> 1.5
            }
        val mediumPulse = if (event == VibrationEvent.BREAK_STARTED) 110L else 90L
        val scaledPulse = (mediumPulse * factor).roundToLong()
        val timings =
            if (event == VibrationEvent.BREAK_STARTED) {
                longArrayOf(0, scaledPulse, PULSE_DELAY_MS.toLong(), scaledPulse)
            } else {
                longArrayOf(0, scaledPulse)
            }
        return WaveformSpec(
            timings = timings,
            amplitudes = IntArray(timings.size) { index -> if (index % 2 == 0) 0 else 255 }
        )
    }
}

private enum class VibrationUsage {
    ALARM,
    TOUCH
}

class SoundAlertHelper(private val context: Context) {

    private var toneGenerator: ToneGenerator? = null

    init {
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 80)
        } catch (e: Exception) {
            // Audio device unavailable or restricted
            Log.d("SoundAlertHelper", "ToneGenerator init failed", e)
        }
    }

    fun playBreakStarted(soundEnabled: Boolean, intensity: VibrationIntensity) {
        if (soundEnabled) {
            playTone(ToneGenerator.TONE_PROP_BEEP, 250)
        }
        playVibration(context, intensity, VibrationEvent.BREAK_STARTED, VibrationUsage.ALARM)
    }

    fun playBreakEnded(soundEnabled: Boolean, intensity: VibrationIntensity) {
        if (soundEnabled) {
            playTone(ToneGenerator.TONE_PROP_ACK, 200)
        }
        playVibration(context, intensity, VibrationEvent.BREAK_ENDED, VibrationUsage.ALARM)
    }

    private fun playTone(tone: Int, durationMs: Int) {
        try {
            toneGenerator?.startTone(tone, durationMs)
        } catch (e: Exception) {
            // Ignore audio failure
            Log.d("SoundAlertHelper", "ToneGenerator start failed", e)
        }
    }

    fun release() {
        try {
            toneGenerator?.release()
            toneGenerator = null
        } catch (e: Exception) {
            // Ignore
            Log.d("SoundAlertHelper", "ToneGenerator release failed", e)
        }
    }

    companion object {

        /** Settings preview: same tier selection as a real alert, touch-feedback usage. */
        fun previewVibration(context: Context, intensity: VibrationIntensity) {
            playVibration(context, intensity, VibrationEvent.BREAK_STARTED, VibrationUsage.TOUCH)
        }

        private fun resolveVibrator(context: Context): Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager =
                context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

        private fun playVibration(context: Context, intensity: VibrationIntensity, event: VibrationEvent, usage: VibrationUsage) {
            try {
                val vibrator = resolveVibrator(context) ?: return
                if (intensity == VibrationIntensity.OFF) {
                    vibrator.cancel()
                    return
                }
                if (!vibrator.hasVibrator()) return
                val composition =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        VibrationSpecs.compositionSpec(intensity, event)
                    } else {
                        null
                    }
                val primitiveSupported =
                    composition != null &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        vibrator.areAllPrimitivesSupported(composition.primitiveId)
                val tier =
                    VibrationSpecs.selectTier(
                        sdkInt = Build.VERSION.SDK_INT,
                        primitiveSupported = primitiveSupported,
                        amplitudeControl = vibrator.hasAmplitudeControl(),
                        hasVibrator = true
                    ) ?: return
                val effect =
                    when {
                        tier == HapticTier.COMPOSITION && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && composition != null ->
                            VibrationEffect.startComposition()
                                .apply {
                                    repeat(composition.pulses) { index ->
                                        addPrimitive(
                                            composition.primitiveId,
                                            composition.scale,
                                            if (index == 0) 0 else composition.pulseDelayMs
                                        )
                                    }
                                }.compose()

                        tier == HapticTier.WAVEFORM_AMPLITUDE -> {
                            val spec = VibrationSpecs.waveformSpec(intensity, event, amplitudeControl = true) ?: return
                            VibrationEffect.createWaveform(spec.timings, spec.amplitudes, -1)
                        }

                        else -> {
                            val spec = VibrationSpecs.waveformSpec(intensity, event, amplitudeControl = false) ?: return
                            VibrationEffect.createWaveform(spec.timings, -1)
                        }
                    }
                // Replace any in-flight vibration (e.g. rapid preview taps) instead of queueing.
                vibrator.cancel()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    vibrator.vibrate(
                        effect,
                        VibrationAttributes.createForUsage(
                            when (usage) {
                                VibrationUsage.ALARM -> VibrationAttributes.USAGE_ALARM
                                VibrationUsage.TOUCH -> VibrationAttributes.USAGE_TOUCH
                            }
                        )
                    )
                } else {
                    vibrator.vibrate(effect)
                }
            } catch (e: Exception) {
                // Ignore vibration failure
                Log.d("SoundAlertHelper", "Vibration failed", e)
            }
        }
    }
}
