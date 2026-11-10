package com.os11.app.ui.navigation

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Lets a shared component (such as the task actions sheet) open a screen without every screen passing a navigation
 * callback down. Provided once by [OS11NavHost]; the default does nothing, so previews and tests are unaffected.
 */
val LocalNavigateToRoute = staticCompositionLocalOf<(OS11Route) -> Unit> { {} }
