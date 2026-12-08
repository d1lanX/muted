package app.muted

import kotlinx.coroutines.flow.StateFlow

/** Everything the UI/onboarding needs to know about whether an engine can work right now. */
sealed interface EngineState {
    data object Unknown : EngineState
    data object ShizukuNotInstalled : EngineState
    data object ShizukuNotRunning : EngineState
    data object ShizukuTooOld : EngineState
    data object PermissionNeeded : EngineState
    data object PermissionDenied : EngineState   // "deny and don't ask again"
    data object Connecting : EngineState
    data object Ready : EngineState
}

/**
 * A backend that can change screen saturation system-wide.
 * Implementations: ShizukuColorEngine (true slider), later OverlayColorEngine (approximation).
 */
interface ColorEngine {
    val id: String
    val supportsContinuousLevel: Boolean
    val state: StateFlow<EngineState>

    /** percent: 0 = grayscale, 100 = full color. */
    suspend fun setSaturation(percent: Int): Result<Unit>

    /** Always restores full color. Must be safe to call in any state. */
    suspend fun reset(): Result<Unit> = setSaturation(100)

    fun release()
}
