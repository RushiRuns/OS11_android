package com.os11.app.platform.startup

import com.os11.app.data.sync.AppOnScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** Counts the started activities; `MainActivity` reports its own starts and stops. */
@Singleton
class AppScreenState @Inject constructor() : AppOnScreen {
    private val started = MutableStateFlow(0)

    override val onScreen: Flow<Boolean> = started.map { it > 0 }

    fun onActivityStarted() = started.update { it + 1 }

    fun onActivityStopped() = started.update { (it - 1).coerceAtLeast(0) }
}
