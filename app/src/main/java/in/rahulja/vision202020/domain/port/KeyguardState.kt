package `in`.rahulja.vision202020.domain.port

/** Keyguard visibility boundary; Android implementation reads KeyguardManager. */
interface KeyguardState {
    val isKeyguardLocked: Boolean
}
