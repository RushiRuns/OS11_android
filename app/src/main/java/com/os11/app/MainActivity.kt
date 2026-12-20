package com.os11.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.core.splashscreen.SplashScreen
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.os11.app.platform.biometrics.AppLockManager
import com.os11.app.platform.startup.AppScreenState
import com.os11.app.platform.startup.DeferredStartupManager
import com.os11.app.service.settings.AppearanceSettings
import com.os11.app.service.settings.SettingsService
import com.os11.app.service.undo.UndoManager
import com.os11.app.ui.features.settings.lock.AppLockScreen
import com.os11.app.ui.shell.OS11AppShell
import com.os11.app.ui.theme.OS11DefaultAccent
import com.os11.app.ui.theme.OS11Theme
import com.os11.app.ui.theme.OS11ThemeMode
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Single activity Compose host for OS11 Android.
 */
@AndroidEntryPoint
@Suppress("TooGenericExceptionCaught")
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var deferredStartupManager: DeferredStartupManager

    @Inject
    lateinit var undoManager: UndoManager

    @Inject
    lateinit var appLockManager: AppLockManager

    @Inject
    lateinit var appScreenState: AppScreenState

    @Inject
    lateinit var settingsService: SettingsService

    private val quickAddLaunchText = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    private val initialRoute = kotlinx.coroutines.flow.MutableStateFlow<com.os11.app.ui.navigation.OS11Route?>(null)

    /**
     * True once the saved Theme / accent / font settings have been read. The splash screen stays up until then,
     * so a user who picked Light on a dark phone (or a custom accent) never sees one frame in the wrong look.
     */
    private var appearanceLoaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        holdSplashUntilAppearanceLoaded(splash)

        handleIntent(intent)
        observeSecureScreen()

        setContent {
            val loadedAppearance by settingsService.observeAppearanceSettings()
                .collectAsState(initial = null)
            val appearance = loadedAppearance ?: AppearanceSettings()
            LaunchedEffect(loadedAppearance) {
                if (loadedAppearance != null) appearanceLoaded = true
            }

            val darkTheme = resolveDarkTheme(appearance.themeMode)
            SystemBarsEffect(activity = this@MainActivity, darkTheme = darkTheme)

            val accent = rememberAccent(appearance.accentColorHex)

            val isLocked by appLockManager.isLocked.collectAsState()
            val quickAddText by quickAddLaunchText.collectAsState()
            val targetRoute by initialRoute.collectAsState()
            val onboardingCompleted by settingsService.observeOnboardingCompleted()
                .collectAsState(initial = null)

            val effectiveInitialRoute = remember(targetRoute, onboardingCompleted) {
                when {
                    targetRoute != null -> targetRoute
                    onboardingCompleted == false -> com.os11.app.ui.navigation.OS11Route.Onboarding
                    else -> null
                }
            }

            OS11Theme(
                accent = accent,
                darkTheme = darkTheme,
                fontStep = appearance.fontStep,
                density = appearance.density,
                reduceMotion = appearance.reduceMotion,
            ) {
                if (isLocked) {
                    AppLockScreen(
                        onUnlockClick = {
                            appLockManager.promptBiometric(this@MainActivity)
                        },
                    )
                } else {
                    OS11AppShell(
                        undoManager = undoManager,
                        quickAddLaunchText = quickAddText,
                        initialRoute = effectiveInitialRoute,
                        onDismissQuickAdd = { quickAddLaunchText.value = null },
                    )
                }
            }

            LaunchedEffect(Unit) {
                deferredStartupManager.onFirstFrameRendered()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(incomingIntent: Intent?) {
        if (incomingIntent == null) return
        when (incomingIntent.action) {
            Intent.ACTION_SEND -> {
                val text = incomingIntent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                val subject = incomingIntent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
                val content = when {
                    subject.isNotBlank() && text.isNotBlank() && subject != text -> "$subject $text"
                    text.isNotBlank() -> text
                    else -> subject
                }
                quickAddLaunchText.value = content
            }
            com.os11.app.platform.shortcuts.AppShortcutManager.ACTION_QUICK_ADD -> {
                quickAddLaunchText.value = ""
            }
            com.os11.app.platform.shortcuts.AppShortcutManager.ACTION_MY_DAY -> {
                initialRoute.value = com.os11.app.ui.navigation.OS11Route.MyDay
            }
            com.os11.app.platform.shortcuts.AppShortcutManager.ACTION_POMODORO -> {
                initialRoute.value = com.os11.app.ui.navigation.OS11Route.Pomodoro
            }
        }
    }

    override fun onStart() {
        super.onStart()
        appLockManager.onAppForegrounded()
        appScreenState.onActivityStarted()
    }

    override fun onStop() {
        super.onStop()
        appLockManager.onAppBackgrounded()
        appScreenState.onActivityStopped()
    }

    private fun holdSplashUntilAppearanceLoaded(splash: SplashScreen) {
        splash.setKeepOnScreenCondition { !appearanceLoaded }
        lifecycleScope.launch {
            // Safety net: never hold the splash longer than this if the settings read stalls.
            delay(APPEARANCE_LOAD_TIMEOUT_MS)
            appearanceLoaded = true
        }
    }

    private fun observeSecureScreen() {
        lifecycleScope.launch {
            settingsService.observeSecuritySettings().collect { security ->
                if (security.secureScreen) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
    }
}

private const val APPEARANCE_LOAD_TIMEOUT_MS = 1_500L

// The same navigation bar scrims ComponentActivity.enableEdgeToEdge() uses by default (ARGB).
private const val NAV_SCRIM_LIGHT = 0xE6FFFFFF.toInt()
private const val NAV_SCRIM_DARK = 0x801B1B1B.toInt()

/** The saved accent, or the default marker if the stored hex cannot be parsed. */
@Composable
@Suppress("TooGenericExceptionCaught")
private fun rememberAccent(hex: String): Color = remember(hex) {
    try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        OS11DefaultAccent
    }
}

/** The app's own Light / Dark choice, or the phone's setting when the choice is System. */
@Composable
private fun resolveDarkTheme(mode: OS11ThemeMode): Boolean {
    val systemDark = isSystemInDarkTheme()
    return when (mode) {
        OS11ThemeMode.Dark -> true
        OS11ThemeMode.Light -> false
        OS11ThemeMode.System -> systemDark
    }
}

/** Status and navigation bar icons follow the app's theme, not only the phone's. */
@Composable
private fun SystemBarsEffect(activity: ComponentActivity, darkTheme: Boolean) {
    DisposableEffect(activity, darkTheme) {
        activity.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ) { darkTheme },
            navigationBarStyle = SystemBarStyle.auto(NAV_SCRIM_LIGHT, NAV_SCRIM_DARK) { darkTheme },
        )
        onDispose {}
    }
}
