package com.congdu.downloadall

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.congdu.downloadall.data.AppPreferences
import com.congdu.downloadall.data.AppThemeMode
import com.congdu.downloadall.security.AppSecurity
import com.congdu.downloadall.ui.MainScreen
import com.congdu.downloadall.ui.theme.DownloadAllTheme

data class SharedLinkEvent(
    val url: String,
    val fromExternalShare: Boolean,
    val id: Long = System.currentTimeMillis()
)

class MainActivity : ComponentActivity() {

    private val sharedEventState = mutableStateOf<SharedLinkEvent?>(null)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* User decision handled gracefully */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!AppSecurity.verifyRuntimeIntegrity(this)) {
            finishAndRemoveTask()
            return
        }
        enableEdgeToEdge()
        requestNeededPermissions()
        handleIncomingIntent(intent)

        PipVideoBridge.onPipParamsChanged = { active, ratio ->
            updateSystemPipParams(active, ratio)
        }

        setContent {
            val themeMode by AppPreferences.themeMode.collectAsStateWithLifecycle()
            val useDarkTheme = when (themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
            }

            LaunchedEffect(useDarkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (useDarkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (useDarkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
            }

            DownloadAllTheme(darkTheme = useDarkTheme) {
                MainScreen(
                    incomingEvent = sharedEventState.value,
                    onConsumeIncomingEvent = { sharedEventState.value = null }
                )
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (PipVideoBridge.isVideoActive &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            runCatching {
                val params = buildPipParams(PipVideoBridge.aspectRatio, autoEnter = true)
                enterPictureInPictureMode(params)
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PipVideoBridge.setSystemPipActive(isInPictureInPictureMode)
        if (!isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            PipVideoBridge.notifyPipDismissed()
        }
    }

    override fun onResume() {
        super.onResume()
        PipVideoBridge.notifyActivityResumed()
    }

    override fun onStop() {
        super.onStop()
        PipVideoBridge.notifyActivityStopped()
    }

    private fun updateSystemPipParams(active: Boolean, ratio: Rational) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            runCatching {
                setPictureInPictureParams(buildPipParams(ratio, autoEnter = active))
            }
        }
    }

    private fun buildPipParams(ratio: Rational, autoEnter: Boolean): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(ratio)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onDestroy() {
        PipVideoBridge.onPipParamsChanged = null
        super.onDestroy()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val extracted = extractFirstUrl(sharedText)
            if (AppSecurity.isSafeWebUrl(extracted)) {
                sharedEventState.value = SharedLinkEvent(
                    url = extracted,
                    fromExternalShare = true
                )
            }
        }
    }

    private fun requestNeededPermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    companion object {
        private val URL_REGEX = Regex("""https?://[^\s<>"']+""")

        fun extractFirstUrl(text: String): String {
            return URL_REGEX.find(text)?.value?.trimEnd('.', ',', ')', ']', '"', '\'') ?: text.trim()
        }
    }
}
