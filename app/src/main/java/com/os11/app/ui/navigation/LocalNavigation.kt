package com.os11.app.ui.navigation

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Lets a shared component (such as the task actions sheet) open a screen without every screen passing a navigation
 * callback down. Provided once by [OS11NavHost]; the default does nothing, so previews and tests are unaffected.
 */
val LocalNavigateToRoute = staticCompositionLocalOf<(OS11Route) -> Unit> { {} }

/** Opens the profile menu (Settings, Goals, Trash and the rest) from a screen that draws its own header. */
val LocalOpenProfileMenu = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * Lets a screen hide the round add button while something else needs that corner (the bulk action bar). The shell
 * provides one flag; a screen sets it and clears it when it leaves.
 */
val LocalAddButtonHidden = staticCompositionLocalOf<MutableState<Boolean>> { mutableStateOf(false) }
