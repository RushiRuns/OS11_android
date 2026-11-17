package com.os11.app.ui.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSListHeader
import com.os11.app.ui.navigation.OS11Route
import com.os11.app.ui.theme.OS11Theme

private val CardRadius = 18.dp

/** One row of Settings: where it goes, what it is called, the quiet line under it and its icon. */
private class SettingsEntry(val title: String, val subtitle: String, val icon: ImageVector, val route: OS11Route)

private val ConfigurationEntries = listOf(
    SettingsEntry(
        "Appearance",
        "Accent color, font size, density, motion",
        OSIcons.Palette,
        OS11Route.SettingsAppearance,
    ),
    SettingsEntry(
        "Notifications & Alarms",
        "Follow-up time, stale days",
        OSIcons.Bell,
        OS11Route.SettingsNotifications,
    ),
    SettingsEntry(
        "Modules & Presets",
        "Profile presets and device-local feature toggles",
        OSIcons.Grid,
        OS11Route.SettingsModules,
    ),
    SettingsEntry(
        "Sync (preview)",
        "Pair this phone with your computer; it then syncs on Wi-Fi",
        OSIcons.Link,
        OS11Route.SettingsSync,
    ),
)

private val StorageEntries = listOf(
    SettingsEntry(
        "Data & Storage",
        "Local SQLite metrics, synced settings allowlist",
        OSIcons.Database,
        OS11Route.SettingsData,
    ),
    SettingsEntry(
        "Privacy & App Lock",
        "Biometric lock, PIN fallback, secure screen",
        OSIcons.Lock,
        OS11Route.SettingsPrivacy,
    ),
    SettingsEntry(
        "About OS11",
        "Version 1.0.0, architecture pillars",
        OSIcons.Info,
        OS11Route.SettingsAbout,
    ),
)

private val ToolEntries = listOf(
    SettingsEntry("Tag Manager", "Rename, recolor, and merge tags", OSIcons.Tag, OS11Route.TagManager),
    SettingsEntry(
        "Notification Center",
        "View in-app notification history and alerts",
        OSIcons.Bell,
        OS11Route.NotificationCenter,
    ),
    SettingsEntry(
        "Reminder Reliability",
        "Battery optimization & exact alarm settings",
        OSIcons.Battery,
        OS11Route.BatteryGuidance,
    ),
)

/**
 * Settings, as drawn on the "Settings with OS11 character" board (ADR-A16, D5): the My Day header, then three groups of
 * rows on the grouped background, each row with an accent icon, its name, a quiet line and a chevron.
 */
@Composable
fun SettingsScreen(onNavigate: (OS11Route) -> Unit = {}, modifier: Modifier = Modifier) {
    val colors = OS11Theme.colors

    Column(modifier = modifier.fillMaxSize().background(colors.surfaceGroup)) {
        OSListHeader(title = "Settings")
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        ) {
            group("configuration", "Configuration & Modules", ConfigurationEntries, onNavigate)
            group("storage", "Storage & Security", StorageEntries, onNavigate)
            group("tools", "Productivity Tools", ToolEntries, onNavigate)
        }
    }
}

private fun LazyListScope.group(
    key: String,
    label: String,
    entries: List<SettingsEntry>,
    onNavigate: (OS11Route) -> Unit,
) {
    item(key = "label_$key") { GroupLabel(label) }
    item(key = "card_$key") {
        val colors = OS11Theme.colors
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(CardRadius))
                .background(colors.surfaceCard),
        ) {
            entries.forEachIndexed { index, entry ->
                if (index > 0) {
                    Box(
                        modifier = Modifier
                            .padding(start = 66.dp)
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.hairline),
                    )
                }
                SettingsNavRow(entry = entry, onClick = { onNavigate(entry.route) })
            }
        }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text = text,
        style = OS11Theme.type.label.copy(color = OS11Theme.colors.textSecondary, fontWeight = FontWeight.Medium),
        modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsNavRow(entry: SettingsEntry, onClick: () -> Unit) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(colors.accentMuted),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                tint = colors.accentText,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(entry.title, style = type.bodyLarge.copy(color = colors.textPrimary, fontWeight = FontWeight.Medium))
            Text(entry.subtitle, style = type.label.copy(color = colors.textSecondary))
        }
        Icon(
            imageVector = OSIcons.ChevronRight,
            contentDescription = null,
            tint = colors.textTertiary,
            modifier = Modifier.size(20.dp),
        )
    }
}
