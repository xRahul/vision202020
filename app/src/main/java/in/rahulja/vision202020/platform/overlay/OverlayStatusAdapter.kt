package `in`.rahulja.vision202020.platform.overlay

import `in`.rahulja.vision202020.domain.port.OverlayPresentation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Owns overlay presentation state; no WindowManager or UI code. */
internal class OverlayStatusAdapter {

    private val _presentation = MutableStateFlow(OverlayPresentation())
    val presentation: StateFlow<OverlayPresentation> = _presentation.asStateFlow()

    fun update(value: OverlayPresentation) {
        _presentation.value = value
    }

    fun updateCountdown(remainingSeconds: Int) {
        _presentation.value = _presentation.value.copy(remainingSeconds = remainingSeconds)
    }
}
