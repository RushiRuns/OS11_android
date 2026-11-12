package com.os11.app.ui.features.quickadd

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSMicIcon
import com.os11.app.ui.components.OSPriority
import com.os11.app.ui.components.OSProjectGlyph
import com.os11.app.ui.components.OSTagDot
import com.os11.app.ui.components.OSTagDotVariant
import com.os11.app.ui.components.OSTagShape
import com.os11.app.ui.components.osPriorityMark
import com.os11.app.ui.components.osPriorityMarkColor
import com.os11.app.ui.theme.OS11Colors
import com.os11.app.ui.theme.OS11Theme
import com.os11.domain.nlp.NlpParseResult
import com.os11.domain.nlp.NlpTokenMatch
import com.os11.domain.nlp.NlpTokenType
import java.time.LocalDate

private val ChipHeight = 40.dp
private val TargetSize = 48.dp
private val PillHeight = 28.dp
private const val TOKEN_TINT = 0.16f

/**
 * Colours the words the parser understood while the person types (the board's "tomorrow 5pm", "/launch", "#billing"):
 * a date in the accent, a project in its area's colour, a tag on a quiet chip. The offsets are checked against the
 * text, so a stale parse (the parser runs a moment behind the typing) never colours the wrong letters.
 */
class TokenHighlight(
    private val tokens: List<NlpTokenMatch>,
    private val colors: OS11Colors,
    private val projectAreaIndex: Int?,
    private val tagColors: Map<String, String?>,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val styled = buildAnnotatedString {
            append(text)
            for (token in tokens) {
                val start = token.startIndex.coerceIn(0, text.length)
                val end = token.endIndex.coerceIn(start, text.length)
                if (end > start && text.text.substring(start, end).trim() == token.rawText.trim()) {
                    addStyle(styleFor(token), start, end)
                }
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }

    private fun styleFor(token: NlpTokenMatch): SpanStyle {
        val palette = colors.areaColors
        return when (token.type) {
            NlpTokenType.DATE, NlpTokenType.TIME, NlpTokenType.RECURRENCE, NlpTokenType.POMODORO ->
                SpanStyle(color = colors.accentText, background = colors.accent.copy(alpha = TOKEN_TINT))
            NlpTokenType.PROJECT, NlpTokenType.AREA -> {
                val color = projectAreaIndex?.let { palette[it % palette.size] } ?: colors.accentText
                SpanStyle(color = color, background = color.copy(alpha = TOKEN_TINT))
            }
            NlpTokenType.TAG -> {
                val name = token.rawText.trim().trimStart('#').lowercase()
                SpanStyle(
                    color = colors.tags.fromNameOrHex(tagColors[name] ?: "blue"),
                    background = colors.surfaceChip,
                )
            }
            NlpTokenType.PRIORITY -> SpanStyle(color = colors.priorityMarkHigh, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** The empty circle in the accent colour at the start of the new row. */
@Composable
fun NewTaskRing(modifier: Modifier = Modifier) {
    val accent = OS11Theme.colors.accent
    Canvas(modifier = modifier.size(24.dp)) {
        val stroke = 1.5.dp.toPx()
        drawCircle(
            color = accent,
            radius = size.minDimension / 2f - stroke / 2f,
            center = Offset(size.width / 2f, size.height / 2f),
            style = Stroke(width = stroke),
        )
    }
}

/** What the parser found, as small pills under the new row: the date, the project and area, the tags, and so on. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreviewPills(state: QuickAddUiState, onRemoveToken: (NlpTokenMatch) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        DateAndPlacePills(state, onRemoveToken)
        TagAndExtraPills(state, onRemoveToken)
    }
}

private fun removeAction(
    parsed: NlpParseResult,
    type: NlpTokenType,
    onRemoveToken: (NlpTokenMatch) -> Unit,
): (() -> Unit)? = parsed.matchedTokens.firstOrNull { it.type == type }?.let { token -> { onRemoveToken(token) } }

@Composable
private fun DateAndPlacePills(state: QuickAddUiState, onRemoveToken: (NlpTokenMatch) -> Unit) {
    val colors = OS11Theme.colors
    val parsed = state.parseResult
    val dateLabel = QuickAddFormat.dateTimeLabel(parsed.dueDate, parsed.dueTime, LocalDate.now())

    if (dateLabel != null) {
        val remove =
            removeAction(parsed, NlpTokenType.DATE, onRemoveToken)
                ?: removeAction(parsed, NlpTokenType.TIME, onRemoveToken)
        Pill(label = dateLabel, accent = true, onRemove = remove) {
            Icon(OSIcons.Calendar, contentDescription = null, tint = colors.accentText, modifier = Modifier.size(14.dp))
        }
    }
    parsed.projectName?.let { project ->
        Pill(
            label = project,
            secondary = state.projectAreaName,
            onRemove = removeAction(parsed, NlpTokenType.PROJECT, onRemoveToken),
        ) {
            val palette = colors.areaColors
            OSProjectGlyph(
                progress = 0f,
                color = state.projectAreaIndex?.let { palette[it % palette.size] } ?: colors.accent,
                size = 12.dp,
                strokeWidth = 2.dp,
                cornerRadius = 4.dp,
            )
        }
    }
    parsed.areaName?.let { area ->
        Pill(label = "@$area", onRemove = removeAction(parsed, NlpTokenType.AREA, onRemoveToken)) {
            Icon(OSIcons.Layers, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun TagAndExtraPills(state: QuickAddUiState, onRemoveToken: (NlpTokenMatch) -> Unit) {
    val colors = OS11Theme.colors
    val parsed = state.parseResult
    val priority = OSPriority.fromInt(parsed.priority)
    val mark = osPriorityMark(priority)

    parsed.tags.forEach { tag ->
        val token = parsed.matchedTokens.firstOrNull {
            it.type == NlpTokenType.TAG && it.rawText.trim().trimStart('#').equals(tag, ignoreCase = true)
        }
        Pill(label = tag, onRemove = token?.let { { onRemoveToken(it) } }) {
            OSTagDot(
                color = colors.tags.fromNameOrHex(state.tagColors[tag.lowercase()] ?: "blue"),
                shape = OSTagShape.fromTag(tag),
                variant = OSTagDotVariant.PillDot,
                contentDescriptionText = "Tag $tag",
            )
        }
    }
    if (mark != null) {
        Pill(
            label = "$mark ${priority.label}",
            onRemove = removeAction(parsed, NlpTokenType.PRIORITY, onRemoveToken),
            contentColor = osPriorityMarkColor(priority),
        ) {}
    }
    parsed.recurrenceRule?.let { rule ->
        val label = rule.replace("FREQ=", "").lowercase().replaceFirstChar { it.uppercase() }
        Pill(label = label, onRemove = removeAction(parsed, NlpTokenType.RECURRENCE, onRemoveToken)) {
            Icon(OSIcons.Clock, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(14.dp))
        }
    }
    parsed.estimatedPomodoros?.let { count ->
        Pill(label = "\uD83C\uDF45 $count", onRemove = removeAction(parsed, NlpTokenType.POMODORO, onRemoveToken)) {}
    }
}

@Composable
private fun Pill(
    label: String,
    modifier: Modifier = Modifier,
    secondary: String? = null,
    accent: Boolean = false,
    contentColor: Color? = null,
    onRemove: (() -> Unit)?,
    leading: @Composable () -> Unit,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val foreground = contentColor ?: if (accent) colors.accentText else colors.textPrimary

    Row(
        modifier = modifier
            .heightIn(min = PillHeight)
            .clip(RoundedCornerShape(PillHeight / 2))
            .background(if (accent) colors.accentMuted else colors.surfaceChip)
            .padding(start = 10.dp, end = if (onRemove != null) 4.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        leading()
        Text(text = label, style = type.label.copy(color = foreground, fontWeight = FontWeight.Medium), maxLines = 1)
        if (secondary != null) {
            Text(text = secondary, style = type.label.copy(color = colors.textSecondary), maxLines = 1)
        }
        if (onRemove != null) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onRemove)
                    .semantics { contentDescription = "Remove $label" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = OSIcons.Close,
                    contentDescription = null,
                    tint = foreground,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    }
}

/**
 * The bar above the keyboard: @ Area, / Project and # Tag (they type the sign and open the suggestions), the date and
 * the priority, and the microphone. While a sign is being typed the bar shows the matching names instead.
 */
@Composable
fun AddTaskChipBar(
    suggestions: List<AutocompleteSuggestion>,
    onSuggestion: (AutocompleteSuggestion) -> Unit,
    onSign: (String) -> Unit,
    onDate: () -> Unit,
    onPriority: (String) -> Unit,
    onVoice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OS11Theme.colors
    val line = colors.hairline

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(colors.surfaceBase)
            .drawTopLine(line)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (suggestions.isNotEmpty()) {
            suggestions.forEach { suggestion ->
                BarChip(prefix = suggestion.trigger.toString(), label = suggestion.name, onClick = {
                    onSuggestion(suggestion)
                })
            }
        } else {
            BarChip(prefix = "@", label = "Area", onClick = { onSign("@") })
            BarChip(prefix = "/", label = "Project", onClick = { onSign("/") })
            BarChip(prefix = "#", label = "Tag", onClick = { onSign("#") })
            BarChip(icon = OSIcons.Calendar, description = "Date", onClick = onDate)
            PriorityChip(onPriority = onPriority)
            BarChip(icon = OSMicIcon, description = "Voice input", onClick = onVoice)
        }
    }
}

/** A hairline along the top edge of a bar. */
private fun Modifier.drawTopLine(color: Color): Modifier = this.drawBehind {
    drawLine(color, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx())
}

@Composable
private fun PriorityChip(onPriority: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        BarChip(prefix = "!", description = "Priority", onClick = { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            listOf(
                "low" to "Low",
                "medium" to "! Medium",
                "high" to "!! High",
                "critical" to "!!! Critical",
            ).forEach { (word, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        expanded = false
                        onPriority("!$word")
                    },
                )
            }
        }
    }
}

@Composable
private fun BarChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    prefix: String? = null,
    label: String? = null,
    icon: ImageVector? = null,
    description: String? = null,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    // The pill looks 40dp tall; the box around it is the 48dp target (and 48dp wide for an icon-only chip).
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = TargetSize, minHeight = TargetSize)
            .clip(RoundedCornerShape(TargetSize / 2))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description ?: label.orEmpty() },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(ChipHeight)
                .clip(RoundedCornerShape(ChipHeight / 2))
                .background(colors.surfaceChip)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (prefix != null) {
                Text(
                    text = prefix,
                    style = type.bodyLarge.copy(color = colors.accentText, fontWeight = FontWeight.Bold),
                )
            }
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (label != null) {
                Text(
                    text = label,
                    style = type.rowMeta.copy(color = colors.textPrimary, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
    }
}
