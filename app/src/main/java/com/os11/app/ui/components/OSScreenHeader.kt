package com.os11.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.os11.app.ui.theme.OS11Theme

private const val SHORT_SCREEN_DP = 480
private val ActionsRowHeight = 48.dp
private val ActionWidth = 48.dp

/**
 * The strip above a screen's large title on the design boards: search and the profile menu, right-aligned, under the
 * status bar. The bell is not here; Notification Center is in the profile menu. A pushed screen passes [onBack] for a
 * back chevron at the start, and [extra] for one more control (a "more" menu) just before search.
 */
@Composable
fun OSScreenActions(
    onSearch: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .height(ActionsRowHeight)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) BackButton(onBack) else Spacer(modifier = Modifier)
        Row(verticalAlignment = Alignment.CenterVertically) {
            extra?.invoke()
            ActionButton(icon = OSIcons.Search, description = "Search", onClick = onSearch)
            ActionButton(icon = OSIcons.Person, description = "Profile Menu", onClick = onProfile)
        }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = ActionWidth, height = ActionsRowHeight)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onBack),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = OSIcons.ChevronLeft,
            contentDescription = "Back",
            tint = OS11Theme.colors.accentText,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun ActionButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = ActionWidth, height = ActionsRowHeight)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = OS11Theme.colors.textSecondary,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * A large screen title in the display face with one quiet line under it (the date, how many are left), and an
 * optional [trailing] control at the end of that line.
 */
@Composable
fun OSLargeTitle(
    title: String,
    subtitle: AnnotatedString?,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 12.dp),
    ) {
        // On a wide, short screen (landscape) the title would take a third of the height, so it is set smaller.
        val short = LocalConfiguration.current.screenHeightDp < SHORT_SCREEN_DP
        val titleStyle = if (short) type.largeTitle.copy(fontSize = 28.sp, lineHeight = 30.sp) else type.largeTitle
        Text(text = title, style = titleStyle.copy(color = colors.textPrimary))
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = subtitle, style = type.rowMeta.copy(color = colors.textSecondary))
                trailing?.invoke()
            }
        }
    }
}

/**
 * The strip above a pushed screen's header card (the Project board): a back chevron in the accent colour on the left
 * and a "more" button on the right, both under the status bar. [more] draws the button and its menu.
 */
@Composable
fun OSBackBar(onBack: () -> Unit, more: @Composable () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .height(ActionsRowHeight)
            .padding(start = 10.dp, end = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackButton(onBack)
        more()
    }
}

/** A round icon button for [OSBackBar] and similar strips (edit, share, and so on). */
@Composable
fun OSActionButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    ActionButton(icon = icon, description = description, onClick = onClick)
}

/** The round "more" button for [OSBackBar] and similar strips. */
@Composable
fun OSMoreButton(description: String, onClick: () -> Unit) {
    ActionButton(icon = OSIcons.More, description = description, onClick = onClick)
}
