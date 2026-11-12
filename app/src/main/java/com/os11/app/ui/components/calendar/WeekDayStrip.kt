package com.os11.app.ui.components.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.os11.app.ui.theme.OS11Theme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** A small mark under a day: an area's colour, red for overdue, or (no area) the accent colour. */
data class DayMarker(val areaIndex: Int?, val overdue: Boolean = false)

private val DayCircle = 36.dp
private val MarkerSize = 6.dp
private const val MAX_MARKERS = 3

/**
 * The week as the Planned board draws it (ADR-A16, D5): seven columns, each with the short weekday, the day number
 * in a circle and up to three small marks for what is due. Today is the filled circle; once a day is picked, that day
 * is filled and today keeps a ring. Moving between weeks is done by the screen, not here.
 */
@Composable
fun WeekDayStrip(
    referenceDate: LocalDate,
    selectedDate: LocalDate?,
    markers: Map<String, List<DayMarker>>,
    onDateSelected: (LocalDate?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val today = LocalDate.now()
    val days = (0L..6L).map { referenceDate.with(DayOfWeek.MONDAY).plusDays(it) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 10.dp, top = 4.dp),
    ) {
        days.forEach { date ->
            val picked = selectedDate == date
            val filled = picked || (selectedDate == null && date == today)
            val ring = !filled && date == today
            val label = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
            val dayMarkers = markers[date.toString()].orEmpty().take(MAX_MARKERS)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Button) { onDateSelected(if (picked) null else date) }
                    .semantics { contentDescription = "$label ${date.dayOfMonth}" }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(text = label, style = type.tab.copy(color = colors.textSecondary))
                Box(
                    modifier = Modifier
                        .size(DayCircle)
                        .clip(CircleShape)
                        .background(if (filled) colors.accent else Color.Transparent)
                        .then(if (ring) Modifier.border(1.5.dp, colors.accent, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = date.dayOfMonth.toString(),
                        style = type.bodyLarge.copy(
                            color = if (filled) colors.textOnAccent else colors.textPrimary,
                            fontWeight = if (filled) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                    )
                }
                Row(
                    modifier = Modifier.height(MarkerSize),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    dayMarkers.forEach { marker ->
                        val palette = colors.areaColors
                        val color = when {
                            marker.overdue -> colors.textOverdue
                            marker.areaIndex != null -> palette[marker.areaIndex % palette.size]
                            else -> colors.accent
                        }
                        Box(
                            modifier = Modifier
                                .size(MarkerSize)
                                .clip(RoundedCornerShape(2.dp))
                                .background(color),
                        )
                    }
                }
            }
        }
    }
}
