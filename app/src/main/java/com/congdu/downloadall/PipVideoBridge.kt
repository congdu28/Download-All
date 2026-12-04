package com.congdu.downloadall

import android.util.Rational
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates active video playback state with MainActivity for native Android System PiP
 * (when user presses Home / swipes out to the launcher while watching a video).
 */
object PipVideoBridge {
    @Volatile
    var isVideoActive: Boolean = false
        private set

    @Volatile
    var aspectRatio: Rational = Rational(16, 9)
        private set

    @Volatile
    var onPipParamsChanged: ((Boolean, Rational) -> Unit)? = null

    private val _isInSystemPip = MutableStateFlow(false)
    val isInSystemPip: StateFlow<Boolean> = _isInSystemPip.asStateFlow()

    fun updateVideoState(active: Boolean, widthRatio: Float = 16f / 9f) {
        isVideoActive = active
        // Android requires PiP aspect ratio strictly within [0.4184, 2.39]
        val clamped = widthRatio.coerceIn(0.45f, 2.35f)
        val num = (clamped * 1000f).toInt().coerceAtLeast(450)
        val den = 1000
        val rational = Rational(num, den)
        aspectRatio = rational
        onPipParamsChanged?.invoke(active, rational)
    }

    fun setSystemPipActive(inPip: Boolean) {
        _isInSystemPip.value = inPip
    }
}
