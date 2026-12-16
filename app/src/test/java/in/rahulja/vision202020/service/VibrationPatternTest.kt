package `in`.rahulja.vision202020.service
import android.os.VibrationEffect
import `in`.rahulja.vision202020.domain.settings.VibrationIntensity
import `in`.rahulja.vision202020.platform.sound.HapticTier
import `in`.rahulja.vision202020.platform.sound.VibrationEvent
import `in`.rahulja.vision202020.platform.sound.VibrationSpecs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VibrationPatternTest {

    private fun onTime(timings: LongArray): Long = timings.filterIndexed { index, _ -> index % 2 == 1 }.sum()

    @Test
    fun selectTierPrefersCompositionOnlyFromSdk31WithSupport() {
        assertEquals(
            HapticTier.COMPOSITION,
            VibrationSpecs.selectTier(sdkInt = 31, primitiveSupported = true, amplitudeControl = true, hasVibrator = true)
        )
        assertEquals(
            HapticTier.COMPOSITION,
            VibrationSpecs.selectTier(sdkInt = 35, primitiveSupported = true, amplitudeControl = false, hasVibrator = true)
        )
        // Per-primitive support checks are unreliable on API 30, so compositions start at 31.
        assertEquals(
            HapticTier.WAVEFORM_AMPLITUDE,
            VibrationSpecs.selectTier(sdkInt = 30, primitiveSupported = true, amplitudeControl = true, hasVibrator = true)
        )
        assertEquals(
            HapticTier.WAVEFORM_AMPLITUDE,
            VibrationSpecs.selectTier(sdkInt = 31, primitiveSupported = false, amplitudeControl = true, hasVibrator = true)
        )
        assertEquals(
            HapticTier.WAVEFORM_TIMING,
            VibrationSpecs.selectTier(sdkInt = 26, primitiveSupported = false, amplitudeControl = false, hasVibrator = true)
        )
        assertNull(
            VibrationSpecs.selectTier(sdkInt = 31, primitiveSupported = true, amplitudeControl = true, hasVibrator = false)
        )
    }

    @Test
    fun compositionSpecMapsIntensityAndEventShape() {
        assertNull(VibrationSpecs.compositionSpec(VibrationIntensity.OFF, VibrationEvent.BREAK_STARTED))
        assertNull(VibrationSpecs.compositionSpec(VibrationIntensity.OFF, VibrationEvent.BREAK_ENDED))

        val low = VibrationSpecs.compositionSpec(VibrationIntensity.LOW, VibrationEvent.BREAK_STARTED)
        assertEquals(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, low?.primitiveId)
        assertEquals(0.5f, low?.scale)
        assertEquals(2, low?.pulses)
        assertEquals(140, low?.pulseDelayMs)

        val medium = VibrationSpecs.compositionSpec(VibrationIntensity.MEDIUM, VibrationEvent.BREAK_STARTED)
        assertEquals(VibrationEffect.Composition.PRIMITIVE_TICK, medium?.primitiveId)
        assertEquals(0.75f, medium?.scale)

        val high = VibrationSpecs.compositionSpec(VibrationIntensity.HIGH, VibrationEvent.BREAK_ENDED)
        assertEquals(VibrationEffect.Composition.PRIMITIVE_CLICK, high?.primitiveId)
        assertEquals(1.0f, high?.scale)
        assertEquals(1, high?.pulses)

        assertTrue((low?.scale ?: -1f) < (medium?.scale ?: -1f))
        assertTrue((medium?.scale ?: -1f) < (high?.scale ?: -1f))
    }

    @Test
    fun amplitudeWaveformMatchesPlannedTable() {
        val lowStarted = VibrationSpecs.waveformSpec(VibrationIntensity.LOW, VibrationEvent.BREAK_STARTED, amplitudeControl = true)
        assertArrayEquals(longArrayOf(0, 70, 140, 70), lowStarted?.timings)
        assertArrayEquals(intArrayOf(0, 80, 0, 80), lowStarted?.amplitudes)

        val mediumStarted =
            VibrationSpecs.waveformSpec(VibrationIntensity.MEDIUM, VibrationEvent.BREAK_STARTED, amplitudeControl = true)
        assertArrayEquals(longArrayOf(0, 110, 140, 110), mediumStarted?.timings)
        assertArrayEquals(intArrayOf(0, 160, 0, 160), mediumStarted?.amplitudes)

        val highStarted = VibrationSpecs.waveformSpec(VibrationIntensity.HIGH, VibrationEvent.BREAK_STARTED, amplitudeControl = true)
        assertArrayEquals(longArrayOf(0, 160, 140, 160), highStarted?.timings)
        assertArrayEquals(intArrayOf(0, 255, 0, 255), highStarted?.amplitudes)

        val mediumEnded =
            VibrationSpecs.waveformSpec(VibrationIntensity.MEDIUM, VibrationEvent.BREAK_ENDED, amplitudeControl = true)
        assertArrayEquals(longArrayOf(0, 90), mediumEnded?.timings)
        assertArrayEquals(intArrayOf(0, 160), mediumEnded?.amplitudes)

        assertNull(VibrationSpecs.waveformSpec(VibrationIntensity.OFF, VibrationEvent.BREAK_STARTED, amplitudeControl = true))
    }

    @Test
    fun amplitudeWaveformIsMonotonicInStrengthAndDuration() {
        for (event in VibrationEvent.entries) {
            val specs = listOf(VibrationIntensity.LOW, VibrationIntensity.MEDIUM, VibrationIntensity.HIGH).map {
                VibrationSpecs.waveformSpec(it, event, amplitudeControl = true)!!
            }
            assertTrue(specs[0].amplitudes.max() < specs[1].amplitudes.max())
            assertTrue(specs[1].amplitudes.max() < specs[2].amplitudes.max())
            assertTrue(onTime(specs[0].timings) < onTime(specs[1].timings))
            assertTrue(onTime(specs[1].timings) < onTime(specs[2].timings))
        }
    }

    @Test
    fun timingOnlyWaveformScalesDurationsWithFullAmplitudes() {
        val lowStarted = VibrationSpecs.waveformSpec(VibrationIntensity.LOW, VibrationEvent.BREAK_STARTED, amplitudeControl = false)
        assertArrayEquals(longArrayOf(0, 66, 140, 66), lowStarted?.timings)
        assertArrayEquals(intArrayOf(0, 255, 0, 255), lowStarted?.amplitudes)

        val highStarted = VibrationSpecs.waveformSpec(VibrationIntensity.HIGH, VibrationEvent.BREAK_STARTED, amplitudeControl = false)
        assertArrayEquals(longArrayOf(0, 165, 140, 165), highStarted?.timings)

        val lowEnded = VibrationSpecs.waveformSpec(VibrationIntensity.LOW, VibrationEvent.BREAK_ENDED, amplitudeControl = false)
        assertArrayEquals(longArrayOf(0, 54), lowEnded?.timings)

        val highEnded = VibrationSpecs.waveformSpec(VibrationIntensity.HIGH, VibrationEvent.BREAK_ENDED, amplitudeControl = false)
        assertArrayEquals(longArrayOf(0, 135), highEnded?.timings)

        assertNull(VibrationSpecs.waveformSpec(VibrationIntensity.OFF, VibrationEvent.BREAK_ENDED, amplitudeControl = false))
    }
}
