package com.congdu.downloadall

import android.util.Rational
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates active video playback state with MainActivity for native Android System PiP:
 * - Passes exact portrait/landscape aspect ratio to Android PiP
 * - Signals immediate pause/close when user taps X on the System PiP window (onStop while !inPip)
 */
object PipVideoBridge {
    @Volatile
    var isVideoActive: Boolean = false
        private set

    @Volatile
    var wasInSystemPip: Boolean = false
        private set

    @Volatile
    var aspectRatio: Rational = Rational(16, 9)
        private set

    @Volatile
    var onPipParamsChanged: ((Boolean, Rational) -> Unit)? = null

    /**
     * Direct synchronous callbacks invoked from MainActivity lifecycle (onStop / PiP dismiss).
     * We MUST NOT rely solely on Compose collectAsStateWithLifecycle() because Compose stops
     * collecting when the Activity transitions to STOPPED after the user taps X on System PiP!
     */
    @Volatile
    var onStopAndCloseVideo: (() -> Unit)? = null

    @Volatile
    var onPauseVideo: (() -> Unit)? = null

    private val _isInSystemPip = MutableStateFlow(false)
    val isInSystemPip: StateFlow<Boolean> = _isInSystemPip.asStateFlow()

    fun updateVideoState(active: Boolean, widthRatio: Float = 16f / 9f) {
        isVideoActive = active
        if (!active) {
            wasInSystemPip = false
        }
        // Android requires PiP aspect ratio strictly within [0.4184, 2.39]
        val clamped = widthRatio.coerceIn(0.45f, 2.35f)
        val num = (clamped * 1000f).toInt().coerceAtLeast(450)
        val den = 1000
        val rational = Rational(num, den)
        aspectRatio = rational
        onPipParamsChanged?.invoke(active, rational)
    }

    fun setSystemPipActive(inPip: Boolean) {
        if (inPip) {
            wasInSystemPip = true
        }
        _isInSystemPip.value = inPip
    }

    fun notifyPipDismissed() {
        wasInSystemPip = false
        isVideoActive = false
        _isInSystemPip.value = false
        onStopAndCloseVideo?.invoke()
    }

    fun notifyActivityStopped() {
        // NOTE: While a PiP window is visible on screen, Android keeps the Activity in PAUSED/STARTED,
        // NEVER STOPPED. Reaching onStop() while wasInSystemPip is true means the user dismissed PiP
        // (tapped X or dragged to trash) or turned off the screen — stop audio & close video IMMEDIATELY!
        if (wasInSystemPip) {
            notifyPipDismissed()
        } else if (isVideoActive) {
            // User locked screen or backgrounded app without PiP -> pause video cleanly
            onPauseVideo?.invoke()
        }
    }

    fun notifyActivityResumed() {
        if (!_isInSystemPip.value) {
            wasInSystemPip = false
        }
    }
}
