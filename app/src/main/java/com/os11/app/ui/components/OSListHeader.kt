package com.os11.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import com.os11.app.ui.navigation.LocalNavigateToRoute
import com.os11.app.ui.navigation.LocalOpenProfileMenu
import com.os11.app.ui.navigation.OS11Route

/**
 * The header of a list screen that is not a tab (Someday, Important, All Tasks, Completed, an area, a tag, Trash),
 * drawn as on My Day, Inbox and Planned: search and the profile menu on top, then the large title with one quiet line
 * under it. [onBack] adds a back chevron at the start; [extra] adds a control (a "more" menu) before search; [trailing]
 * sits at the end of the quiet line (a "+ New tag" button).
 */
@Composable
fun OSListHeader(
    title: String,
    subtitle: AnnotatedString?,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val navigate = LocalNavigateToRoute.current
    val openProfileMenu = LocalOpenProfileMenu.current

    Column(modifier = modifier) {
        OSScreenActions(
            onSearch = { navigate(OS11Route.Search) },
            onProfile = openProfileMenu,
            onBack = onBack,
            extra = extra,
        )
        OSLargeTitle(title = title, subtitle = subtitle, trailing = trailing)
    }
}

/** [OSListHeader] with a plain quiet line. */
@Composable
fun OSListHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    OSListHeader(
        title = title,
        subtitle = subtitle?.let { AnnotatedString(it) },
        modifier = modifier,
        onBack = onBack,
        extra = extra,
        trailing = trailing,
    )
}

/** "No tasks", "1 task", "12 tasks": the quiet line under a list screen's title. */
fun countText(count: Int, singular: String, plural: String = "${singular}s"): String = when (count) {
    0 -> "No $plural"
    1 -> "1 $singular"
    else -> "$count $plural"
}
