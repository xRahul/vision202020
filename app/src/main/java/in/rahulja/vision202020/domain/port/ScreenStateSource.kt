package `in`.rahulja.vision202020.domain.port

/** Screen/user-present broadcast events; Android implementation registers the receiver. */
interface ScreenStateSource {
    fun register(onScreenOn: () -> Unit, onScreenOff: () -> Unit, onUserPresent: () -> Unit)

    fun unregister()
}
