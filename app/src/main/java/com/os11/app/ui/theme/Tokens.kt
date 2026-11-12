package com.os11.app.ui.theme

/**
 * OS11 Android - Design Tokens
 *
 * Two palettes, light and dark (ADR-A16). Same names in both, so feature code never knows which is active.
 * Warm paper-and-ink neutrals, and Sky blue as the default accent.
 *
 * Rules:
 *  1. No hardcoded color, dp, sp, radius, elevation, or duration in any composable.
 *  2. Every value comes from here, read through OS11Theme.* inside a composable.
 *  3. If a token does not exist for something, add it here first.
 *  4. This is the ONLY file allowed to touch MaterialTheme (see OS11Theme below).
 *     Feature code never reads MaterialTheme.colorScheme or MaterialTheme.typography.
 *  5. Light and dark, chosen in Settings > Appearance (System by default). No dynamic color.
 *  6. Contrast is part of the palette: ThemeContrastTest fails when a text or control color drops below
 *     WCAG AA (4.5:1 for text, 3:1 for icons and control outlines) in either palette, for the default accent
 *     and for the preset accents. A user accent that is too light or too dark for the page is moved toward
 *     black or white until it passes, so any accent stays usable.
 */

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// ============================================================
// THEME MODE
// ============================================================

/** Which palette the app uses. System follows the phone. Stored device-locally as `appearance_mode`. */
enum class OS11ThemeMode(val dbValue: String) {
    System("system"),
    Light("light"),
    Dark("dark"),
    ;

    companion object {
        fun fromDbValue(value: String?): OS11ThemeMode =
            entries.firstOrNull { it.dbValue == value?.trim()?.lowercase() } ?: System
    }
}

// ============================================================
// COLORS (contrast helpers live in Contrast.kt)
// ============================================================

/**
 * The accent stored by every install (and by the desktop) is #4DA3FF. It means "use the theme's default accent",
 * so no migration is needed: Sky blue in light and in dark, picked by [os11ResolveAccent].
 */
val OS11DefaultAccent = Color(0xFF4DA3FF)

/** Default accent in the light theme. */
val OS11SkyLight = Color(0xFF0A66D8)

/** Default accent in the dark theme. */
val OS11SkyDark = Color(0xFF5AAEFF)

fun os11ResolveAccent(accent: Color, dark: Boolean): Color =
    if (accent == OS11DefaultAccent) (if (dark) OS11SkyDark else OS11SkyLight) else accent

@Immutable
data class OS11Colors(
    val isDark: Boolean,

    // Surfaces. surfaceSidebar is the Browse screen, bottom bar and sheets (there is no sidebar on phone).
    val surfaceBase: Color,
    val surfaceSidebar: Color,
    val surfaceRaised: Color,
    val surfaceOverlay: Color,
    val surfaceChip: Color, // chips, secondary buttons: a quiet pill on the page or on a sheet
    val surfaceGroup: Color, // the page behind grouped cards (Browse)
    val surfaceCard: Color, // a grouped card on that page
    val surfaceField: Color, // a search field
    val hairline: Color, // separators between rows and under bars
    val progressTrack: Color, // the empty part of a progress bar
    val areaColors: List<Color>, // area "rooms", used in order when an area has no colour of its own
    val surfaceHover: Color, // pressed / ripple tint
    val surfaceSelected: Color,
    val surfaceActive: Color,
    val surfaceMain: Color,
    val surfaceMainGlow: Color, // transparent in both palettes; kept so the main pane can show a glow again
    val surfaceMainVignette: Color,

    // Glass (translucent surface + border; no backdrop blur assumed, see ADR-A07)
    val surfaceGlass: Color,
    val borderGlass: Color,
    val surfaceProfileHover: Color,
    val borderAvatar: Color,
    val surfaceProfileMenuHover: Color,

    // Pomodoro pill
    val pomodoroPillBorder: Color,
    val pomodoroPillBg: Color,
    val pomodoroPillText: Color,

    // Text
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color, // 3:1 only: completed titles, hints, large or decorative text. Never body copy.
    val textPlaceholder: Color,
    val textOnAccent: Color,
    val textLink: Color,
    val textDisabled: Color,

    // Accent
    val accent: Color, // fills and icons: 3:1 against the page
    val accentHover: Color,
    val accentActive: Color,
    val accentMuted: Color,
    val accentBorder: Color,
    val accentText: Color, // accent used as text or a small icon: 4.5:1 on the page and on accentMuted

    // Status
    val success: Color,
    val successMuted: Color,
    val warning: Color,
    val warningMuted: Color,
    val danger: Color,
    val dangerMuted: Color,
    val info: Color,
    val infoMuted: Color,
    val star: Color, // never accent, never danger
    val sun: Color, // the small sun dot of the Fresh start sheet; decorative, carries no meaning

    // Priority (left border only)
    val priorityNone: Color,
    val priorityLow: Color,
    val priorityMedium: Color,
    val priorityHigh: Color,
    val priorityCritical: Color,
    val priorityMarkHigh: Color, // the `!!` mark: the boards' orange, between amber (medium) and red (critical)
    val textOverdue: Color, // an overdue date on a row; 4.5:1 on the page and on a selected row

    // Borders
    val borderSubtle: Color,
    val borderDefault: Color,
    val borderStrong: Color,
    val borderAccent: Color,
    val borderDanger: Color,
    val checkboxBorder: Color,

    // Focus ring (keyboard / switch access / TalkBack focus)
    val focusRing: Color,

    // Scrim behind sheets
    val scrim: Color,

    val tags: OS11TagPalette,
)

@Immutable
data class OS11TagPalette(
    val blue: Color,
    val cyan: Color,
    val teal: Color,
    val green: Color,
    val lime: Color,
    val yellow: Color,
    val orange: Color,
    val red: Color,
    val pink: Color,
    val purple: Color,
    val lavender: Color,
    val gray: Color,
) {
    /** Palette order matches desktop's 12-color picker. */
    val all: List<Color> = listOf(blue, cyan, teal, green, lime, yellow, orange, red, pink, purple, lavender, gray)

    val allNames: List<String> = listOf(
        "blue", "cyan", "teal", "green", "lime", "yellow",
        "orange", "red", "pink", "purple", "lavender", "gray",
    )

    private val byName: Map<String, Color>
        get() = mapOf(
            "blue" to blue, "cyan" to cyan, "teal" to teal, "green" to green,
            "lime" to lime, "yellow" to yellow, "orange" to orange, "red" to red,
            "pink" to pink, "purple" to purple, "lavender" to lavender, "gray" to gray,
        )

    fun fromNameOrHex(value: String?): Color {
        if (value.isNullOrBlank()) return blue
        val key = value.lowercase().trim()
        val idx = (value.hashCode().let { if (it < 0) -it else it }) % all.size
        return byName[key] ?: all[idx]
    }
}

/** Everything derived from the accent, computed once per palette. */
private class AccentSet(
    val accent: Color,
    val hover: Color,
    val active: Color,
    val muted: Color,
    val border: Color,
    val text: Color,
    val onAccent: Color,
)

private fun accentSet(requested: Color, dark: Boolean, surfaces: List<Color>): AccentSet {
    // Away from the page: toward white on dark, toward black on light.
    val away = if (dark) Color.White else Color.Black
    val accent = fillAccent(os11ResolveAccent(requested, dark), surfaces, away)
    val muted = accent.copy(alpha = if (dark) 0.16f else 0.12f)
    // As text, the accent must read on every surface and on its own tint over each of them.
    val text = ensureContrast(accent, surfaces + surfaces.map { muted.compositeOver(it) }, 4.5f, away)
    return AccentSet(
        accent = accent,
        hover = if (dark) lerp(accent, Color.White, 0.15f) else lerp(accent, Color.Black, 0.12f),
        active = if (dark) lerp(accent, Color.Black, 0.15f) else lerp(accent, Color.Black, 0.22f),
        muted = muted,
        border = accent.copy(alpha = 0.30f),
        text = text,
        onAccent = os11ReadableOn(accent),
    )
}

/** Dark palette: warm ink. Pass a custom accent to recolor interactive elements. */
fun os11DarkColors(accent: Color = OS11DefaultAccent): OS11Colors {
    val base = Color(0xFF151413)
    val sidebar = Color(0xFF1E1D1B)
    val raised = Color(0xFF262422)
    val overlay = Color(0xFF2D2B28)
    val a = accentSet(accent, dark = true, surfaces = listOf(base, sidebar, raised, overlay))
    val white = Color.White

    return OS11Colors(
        isDark = true,
        surfaceBase = base,
        surfaceSidebar = sidebar,
        surfaceRaised = raised,
        surfaceOverlay = overlay,
        surfaceChip = Color(0xFF292724),
        surfaceGroup = Color(0xFF0E0D0C),
        surfaceCard = Color(0xFF1E1D1B),
        surfaceField = Color(0xFF1E1D1B),
        hairline = Color(0xFF2D2B28),
        progressTrack = Color.White.copy(alpha = 0.14f),
        areaColors = listOf(
            Color(0xFF3DD6C1),
            Color(0xFFFFA05C),
            Color(0xFF6FD39A),
            Color(0xFF6CB4FF),
            Color(0xFFB794F6),
            Color(0xFFF2A0C4),
        ),
        surfaceHover = white.copy(alpha = 0.06f),
        surfaceSelected = a.muted,
        surfaceActive = a.accent.copy(alpha = 0.10f),
        surfaceMain = base,
        surfaceMainGlow = Color.Transparent,
        surfaceMainVignette = Color.Transparent,

        surfaceGlass = Color(0xC71E1D1B),
        borderGlass = white.copy(alpha = 0.10f),
        surfaceProfileHover = white.copy(alpha = 0.07f),
        borderAvatar = white.copy(alpha = 0.09f),
        surfaceProfileMenuHover = white.copy(alpha = 0.08f),

        pomodoroPillBorder = a.accent.copy(alpha = 0.32f),
        pomodoroPillBg = a.accent.copy(alpha = 0.13f),
        pomodoroPillText = lerp(a.accent, white, 0.35f),

        textPrimary = Color(0xFFF4F1EA),
        textSecondary = Color(0xFFA6A097),
        textTertiary = Color(0xFF7F7A71),
        textPlaceholder = Color(0xFF8F8A81),
        textOnAccent = a.onAccent,
        textLink = a.text,
        textDisabled = Color(0xFF5A564F),

        accent = a.accent,
        accentHover = a.hover,
        accentActive = a.active,
        accentMuted = a.muted,
        accentBorder = a.border,
        accentText = a.text,

        success = Color(0xFF36CC6A),
        successMuted = Color(0xFF36CC6A).copy(alpha = 0.12f),
        warning = Color(0xFFFFCA28),
        warningMuted = Color(0xFFFFCA28).copy(alpha = 0.12f),
        danger = Color(0xFFFF6159),
        dangerMuted = Color(0xFFFF6159).copy(alpha = 0.12f),
        info = Color(0xFF3498DB),
        infoMuted = Color(0xFF3498DB).copy(alpha = 0.12f),
        star = Color(0xFFF4B942),
        sun = Color(0xFFFFC247),

        priorityNone = Color.Transparent,
        priorityLow = Color(0xFF36CC6A),
        priorityMedium = Color(0xFFFFCA28),
        priorityHigh = Color(0xFFFF6159),
        priorityCritical = Color(0xFFFF5C7A),
        priorityMarkHigh = Color(0xFFFFA94D),
        textOverdue = Color(0xFFFF8A73),

        borderSubtle = white.copy(alpha = 0.05f),
        borderDefault = white.copy(alpha = 0.08f),
        borderStrong = white.copy(alpha = 0.14f),
        borderAccent = a.accent,
        borderDanger = Color(0xFFFF6159),
        checkboxBorder = Color(0xFF7F7A71),

        focusRing = a.accent.copy(alpha = 0.60f),
        scrim = Color.Black.copy(alpha = 0.60f),

        tags = OS11TagPalette(
            blue = Color(0xFF4DA3FF),
            cyan = Color(0xFF26C6DA),
            teal = Color(0xFF26D0A3),
            green = Color(0xFF36CC6A),
            lime = Color(0xFF9CCC65),
            yellow = Color(0xFFFFCA28),
            orange = Color(0xFFFFA040),
            red = Color(0xFFFF5252),
            pink = Color(0xFFF06292),
            purple = Color(0xFFBA68C8),
            lavender = Color(0xFF9FA8DA),
            gray = Color(0xFFB0BEC5),
        ),
    )
}

/** Light palette: warm paper. Status and tag colors are deeper than in dark so they pass 3:1 and 4.5:1 on paper. */
fun os11LightColors(accent: Color = OS11DefaultAccent): OS11Colors {
    val base = Color(0xFFFBFAF7)
    val sidebar = Color(0xFFF3F0E9)
    val raised = Color(0xFFFFFFFF)
    val overlay = Color(0xFFFFFFFF)
    val a = accentSet(accent, dark = false, surfaces = listOf(base, sidebar, raised, overlay))
    val black = Color.Black

    return OS11Colors(
        isDark = false,
        surfaceBase = base,
        surfaceSidebar = sidebar,
        surfaceRaised = raised,
        surfaceOverlay = overlay,
        surfaceChip = Color(0xFFF1EEE7),
        surfaceGroup = Color(0xFFF3F0E9),
        surfaceCard = Color(0xFFFFFDF9),
        surfaceField = Color(0xFFE8E4DB),
        hairline = Color(0xFFE9E6DF),
        progressTrack = Color.Black.copy(alpha = 0.09f),
        areaColors = listOf(
            Color(0xFF0F766E),
            Color(0xFFC2570C),
            Color(0xFF2F855A),
            Color(0xFF2B6CB0),
            Color(0xFF7C3AED),
            Color(0xFFB83280),
        ),
        surfaceHover = black.copy(alpha = 0.05f),
        surfaceSelected = a.muted,
        surfaceActive = a.accent.copy(alpha = 0.10f),
        surfaceMain = base,
        surfaceMainGlow = Color.Transparent,
        surfaceMainVignette = Color.Transparent,

        surfaceGlass = Color(0xCCFFFFFF),
        borderGlass = black.copy(alpha = 0.10f),
        surfaceProfileHover = black.copy(alpha = 0.05f),
        borderAvatar = black.copy(alpha = 0.09f),
        surfaceProfileMenuHover = black.copy(alpha = 0.06f),

        pomodoroPillBorder = a.accent.copy(alpha = 0.32f),
        pomodoroPillBg = a.accent.copy(alpha = 0.13f),
        pomodoroPillText = a.text,

        textPrimary = Color(0xFF1F1D1A),
        textSecondary = Color(0xFF69645C),
        textTertiary = Color(0xFF8A857C),
        textPlaceholder = Color(0xFF77726A),
        textOnAccent = a.onAccent,
        textLink = a.text,
        textDisabled = Color(0xFFB8B3AA),

        accent = a.accent,
        accentHover = a.hover,
        accentActive = a.active,
        accentMuted = a.muted,
        accentBorder = a.border,
        accentText = a.text,

        success = Color(0xFF1E7A3E),
        successMuted = Color(0xFF1E7A3E).copy(alpha = 0.12f),
        warning = Color(0xFF8A5A00),
        warningMuted = Color(0xFF8A5A00).copy(alpha = 0.12f),
        danger = Color(0xFFB3301A),
        dangerMuted = Color(0xFFB3301A).copy(alpha = 0.10f),
        info = Color(0xFF1A6FB3),
        infoMuted = Color(0xFF1A6FB3).copy(alpha = 0.12f),
        star = Color(0xFFBF7F00),
        sun = Color(0xFFE8960C),

        priorityNone = Color.Transparent,
        priorityLow = Color(0xFF1E7A3E),
        priorityMedium = Color(0xFFBF7F00),
        priorityHigh = Color(0xFFBE2417),
        priorityCritical = Color(0xFFC4163C),
        priorityMarkHigh = Color(0xFFA3500A),
        textOverdue = Color(0xFFBC361E),

        borderSubtle = black.copy(alpha = 0.05f),
        borderDefault = black.copy(alpha = 0.08f),
        borderStrong = black.copy(alpha = 0.14f),
        borderAccent = a.accent,
        borderDanger = Color(0xFFB3301A),
        checkboxBorder = Color(0xFF8A857C),

        focusRing = a.accent.copy(alpha = 0.60f),
        scrim = Color.Black.copy(alpha = 0.40f),

        tags = OS11TagPalette(
            blue = Color(0xFF2B6CB0),
            cyan = Color(0xFF0E7490),
            teal = Color(0xFF0F766E),
            green = Color(0xFF2F855A),
            lime = Color(0xFF5B7F1A),
            yellow = Color(0xFF8A5A00),
            orange = Color(0xFFC2570C),
            red = Color(0xFFC53030),
            pink = Color(0xFFC2185B),
            purple = Color(0xFF7C3AED),
            lavender = Color(0xFF5A67D8),
            gray = Color(0xFF6B7280),
        ),
    )
}

fun os11Colors(dark: Boolean, accent: Color = OS11DefaultAccent): OS11Colors =
    if (dark) os11DarkColors(accent) else os11LightColors(accent)

// ============================================================
// SPACING (4dp base, names match --space-*)
// ============================================================

@Immutable
data class OS11Spacing(
    val px: Dp = 1.dp,
    val s0_5: Dp = 2.dp,
    val s1: Dp = 4.dp,
    val s2: Dp = 8.dp,
    val s3: Dp = 12.dp,
    val s4: Dp = 16.dp,
    val s5: Dp = 20.dp,
    val s6: Dp = 24.dp,
    val s7: Dp = 28.dp,
    val s8: Dp = 32.dp,
    val s10: Dp = 40.dp,
    val s12: Dp = 48.dp,
    val s16: Dp = 64.dp,
    val s20: Dp = 80.dp,
    val s24: Dp = 96.dp,
)

// ============================================================
// RADIUS
// ============================================================

@Immutable
data class OS11Radius(
    val xs: Dp = 3.dp, // tags, small chips
    val sm: Dp = 5.dp, // buttons
    val md: Dp = 8.dp, // inputs, popovers
    val lg: Dp = 12.dp, // sheets, panels
    val xl: Dp = 16.dp, // quick-add, onboarding cards
    val sheet: Dp = 28.dp, // top corners of bottom sheets, corners of dialogs
    val full: Dp = 9999.dp, // checkboxes, dots, pills
    val avatarTile: Dp = 10.dp,
    val profileRow: Dp = 12.dp,
    val profileMenuItem: Dp = 7.dp,
)

// ============================================================
// ELEVATION (shadow tokens become elevation on Android)
// ============================================================

@Immutable
data class OS11Elevation(
    val xs: Dp = 1.dp,
    val sm: Dp = 2.dp,
    val md: Dp = 4.dp,
    val lg: Dp = 8.dp,
    val xl: Dp = 16.dp,
)

// ============================================================
// LAYOUT
// ============================================================

enum class OS11Density { Compact, Comfortable, Cozy }

@Immutable
data class OS11Layout(
    /** Hard minimum for anything tappable, regardless of visual size. */
    val minTouchTarget: Dp = 48.dp,
    val screenGutter: Dp = 16.dp,

    // Desktop --toolbar-height and --quick-add-height carried over
    val topBarHeight: Dp = 52.dp,
    val quickAddHeight: Dp = 52.dp,
    // Android-only
    val bottomBarHeight: Dp = 56.dp,
    val fabSize: Dp = 56.dp,

    // Task row heights. ANDROID-ADAPTED: desktop is 34 / 44 / 56 px for a mouse.
    // Touch needs a 48dp hit area, so rows are 44 / 52 / 60dp.
    val taskHeightCompact: Dp = 44.dp,
    val taskHeightComfortable: Dp = 52.dp,
    val taskHeightCozy: Dp = 60.dp,

    val checkboxSize: Dp = 24.dp,
    val checkboxBorderWidth: Dp = 1.5.dp,
    val priorityBorderWidth: Dp = 2.5.dp,
    val tagDot: Dp = 18.dp,
    val projectDot: Dp = 10.dp,
    val pillDot: Dp = 6.dp,

    // Day Plan page (Android-specific)
    val dayPlanHourHeight: Dp = 80.dp, // 15 minutes = 20dp
    val dayPlanSnapMinutes: Int = 15,
    val dayPlanMinBlockMinutes: Int = 15,
    val dayPlanMaxBlockMinutes: Int = 480,
    val dayPlanGutterWidth: Dp = 56.dp,
) {
    fun taskHeight(density: OS11Density): Dp = when (density) {
        OS11Density.Compact -> taskHeightCompact
        OS11Density.Comfortable -> taskHeightComfortable
        OS11Density.Cozy -> taskHeightCozy
    }
}

// ============================================================
// TYPOGRAPHY (sizes match --text-*, in sp so system font scale applies)
// ============================================================

@Immutable
data class OS11TextSizes(
    val xs: Float = 11f, // section labels (ALL CAPS), badge counts
    val sm: Float = 12f, // metadata, dates, tag chips
    val base: Float = 13f, // body copy, browse rows
    val md: Float = 16f, // task titles (ADR-A16: as large as in Reminders)
    val lg: Float = 15f, // panel titles, project names
    val xl: Float = 20f, // sub-view headers
    val x2l: Float = 24f, // view titles
    val x3l: Float = 30f, // dashboard stat numbers
    val hero: Float = 40f, // large screen title (My Day, Inbox, Planned)
    val sheetTitle: Float = 26f, // task title at the top of the task sheet
    val card: Float = 17f, // card headers (an area's name)
    val row: Float = 14f, // counts at the end of a row
)

/**
 * App font-size setting (sm / md / lg / xl) as a multiplier on top of the system font scale.
 * PARITY: desktop's px values for these four steps are not in the docs I had; confirm.
 */
enum class OS11FontStep(val multiplier: Float) { Sm(0.9f), Md(1.0f), Lg(1.1f), Xl(1.25f) }

@Immutable
data class OS11Type(
    val viewTitle: TextStyle,
    val subViewTitle: TextStyle,
    val panelTitle: TextStyle,
    val taskTitle: TextStyle,
    val body: TextStyle,
    val meta: TextStyle,
    val chip: TextStyle,
    val sectionLabel: TextStyle,
    val statNumber: TextStyle,
    val mono: TextStyle,
    // Screen layout styles from the design boards (ADR-A16, D5).
    val largeTitle: TextStyle,
    val sheetTitle: TextStyle,
    val sectionTitle: TextStyle,
    val tileNumber: TextStyle,
    val cardTitle: TextStyle,
    val bodyLarge: TextStyle,
    val label: TextStyle,
    val rowMeta: TextStyle,
    val tab: TextStyle,
    val description: TextStyle,
) {
    val sectionHeader: TextStyle get() = panelTitle
}

private fun style(
    family: FontFamily,
    size: Float,
    weight: FontWeight,
    leading: Float,
    tracking: Float = 0f,
    color: Color = Color.Unspecified,
) = TextStyle(
    fontFamily = family,
    fontSize = size.sp,
    fontWeight = weight,
    lineHeight = (size * leading).sp,
    letterSpacing = tracking.em,
    color = color,
)

private const val LeadingTight = 1.2f
private const val LeadingSnug = 1.35f
private const val LeadingNormal = 1.5f
private const val LeadingHero = 1.05f
private const val LeadingSheet = 1.15f
private const val LeadingNumber = 1f
private const val TrackingTight = -0.015f
private const val TrackingTitle = -0.02f
private const val TrackingSection = -0.01f
private const val TrackingWide = 0.03f
private const val TrackingWidest = 0.08f

/**
 * [family] is the text face; [displayFamily] is used for screen titles and big numbers only (ADR-A16).
 */
fun os11Type(
    family: FontFamily,
    displayFamily: FontFamily = family,
    mono: FontFamily = FontFamily.Monospace,
    step: OS11FontStep = OS11FontStep.Md,
    sizes: OS11TextSizes = OS11TextSizes(),
): OS11Type {
    val m = step.multiplier
    return OS11Type(
        viewTitle = style(displayFamily, sizes.x2l * m, FontWeight.Bold, LeadingTight, TrackingTight),
        subViewTitle = style(displayFamily, sizes.xl * m, FontWeight.Bold, LeadingTight, TrackingTight),
        panelTitle = style(family, sizes.lg * m, FontWeight.SemiBold, LeadingSnug),
        taskTitle = style(family, sizes.md * m, FontWeight.Normal, LeadingSnug),
        body = style(family, sizes.base * m, FontWeight.Normal, LeadingNormal),
        meta = style(family, sizes.sm * m, FontWeight.Normal, LeadingSnug),
        chip = style(family, sizes.sm * m, FontWeight.Medium, LeadingTight, TrackingWide),
        sectionLabel = style(family, sizes.xs * m, FontWeight.Medium, LeadingTight, TrackingWidest),
        statNumber = style(displayFamily, sizes.x3l * m, FontWeight.Bold, LeadingTight, TrackingTight),
        mono = style(mono, sizes.sm * m, FontWeight.Normal, LeadingNormal),
        largeTitle = style(displayFamily, sizes.hero * m, FontWeight.Bold, LeadingHero, TrackingTitle),
        sheetTitle = style(displayFamily, sizes.sheetTitle * m, FontWeight.Bold, LeadingSheet, TrackingTitle),
        sectionTitle = style(displayFamily, sizes.x2l * m, FontWeight.Bold, LeadingTight, TrackingSection),
        tileNumber = style(displayFamily, sizes.x2l * m, FontWeight.Bold, LeadingNumber),
        cardTitle = style(family, sizes.card * m, FontWeight.SemiBold, LeadingSnug),
        bodyLarge = style(family, sizes.md * m, FontWeight.Normal, LeadingSnug),
        label = style(family, sizes.base * m, FontWeight.Normal, LeadingSnug),
        rowMeta = style(family, sizes.row * m, FontWeight.Normal, LeadingSnug),
        tab = style(family, sizes.sm * m, FontWeight.Medium, LeadingSnug),
        description = style(family, sizes.lg * m, FontWeight.Normal, LeadingSnug),
    )
}

/** Section labels are rendered uppercase by the component, not by the token. */
val OS11SectionLabelOverflow = TextOverflow.Ellipsis

// ============================================================
// MOTION
// ============================================================

object OS11Motion {
    const val Fast = 120
    const val Default = 180
    const val Slow = 280

    const val Popover = 150
    const val MenuHover = 120
    const val PillPulse = 2000
    const val CriticalPulse = 1500

    val EaseOut = CubicBezierEasing(0f, 0f, 0.2f, 1f)
    val EaseIn = CubicBezierEasing(0.4f, 0f, 1f, 1f)
    val EaseInOut = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

    /** Slight overshoot. Permitted only at the four spring sites in ARCHITECTURE.md. */
    val EaseSpring = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

    // Spring parameters for the four permitted sites. Tuned in Phase 1.
    const val SpringDamping = 0.6f
    const val SpringStiffness = 400f
}

// ============================================================
// HAPTICS (event names only; wrapper in platform/haptics maps them)
// ============================================================

enum class OS11Haptic { Complete, DragStart, DragDrop, TimerEnd, Error }

// ============================================================
// MAIN PANE BACKGROUND (flat; draws a glow only if a palette sets one)
// ============================================================

fun Modifier.os11MainPaneBackground(colors: OS11Colors): Modifier {
    val flat = this.drawBehind { drawRect(colors.surfaceMain) }
    if (colors.surfaceMainGlow.alpha == 0f) return flat
    return flat.drawBehind {
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(colors.surfaceMainGlow, Color.Transparent),
                center = Offset(size.width / 2f, 0f),
                radius = size.width * 0.9f,
            ),
        )
    }
}

// ============================================================
// COMPOSITION LOCALS AND THEME ENTRY
// ============================================================

val LocalOS11Colors = staticCompositionLocalOf { os11DarkColors() }
val LocalOS11Spacing = staticCompositionLocalOf { OS11Spacing() }
val LocalOS11Radius = staticCompositionLocalOf { OS11Radius() }
val LocalOS11Elevation = staticCompositionLocalOf { OS11Elevation() }
val LocalOS11Layout = staticCompositionLocalOf { OS11Layout() }
val LocalOS11Density = staticCompositionLocalOf { OS11Density.Comfortable }
val LocalOS11Type = staticCompositionLocalOf<OS11Type> {
    error("OS11Theme is not provided. Wrap content in OS11Theme { }.")
}

/** True when the system animator scale is 0 or the app setting reduce_motion is on. */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** Read tokens through this object. Never through MaterialTheme. */
object OS11Theme {
    val colors: OS11Colors
        @Composable @ReadOnlyComposable
        get() = LocalOS11Colors.current
    val spacing: OS11Spacing
        @Composable @ReadOnlyComposable
        get() = LocalOS11Spacing.current
    val radius: OS11Radius
        @Composable @ReadOnlyComposable
        get() = LocalOS11Radius.current
    val elevation: OS11Elevation
        @Composable @ReadOnlyComposable
        get() = LocalOS11Elevation.current
    val layout: OS11Layout
        @Composable @ReadOnlyComposable
        get() = LocalOS11Layout.current
    val density: OS11Density
        @Composable @ReadOnlyComposable
        get() = LocalOS11Density.current
    val type: OS11Type
        @Composable @ReadOnlyComposable
        get() = LocalOS11Type.current
    val reduceMotion: Boolean
        @Composable @ReadOnlyComposable
        get() = LocalReduceMotion.current
}

/** Material3 primitives (sheets, text fields, pickers) read their colors from here, so they match the tokens. */
private fun os11MaterialScheme(c: OS11Colors): ColorScheme {
    val starting = if (c.isDark) darkColorScheme() else lightColorScheme()
    return starting.copy(
        primary = c.accent,
        onPrimary = c.textOnAccent,
        primaryContainer = c.accentMuted.compositeOver(c.surfaceBase),
        onPrimaryContainer = c.accentText,
        secondary = c.accent,
        onSecondary = c.textOnAccent,
        secondaryContainer = c.accentMuted.compositeOver(c.surfaceBase),
        onSecondaryContainer = c.accentText,
        tertiary = c.accent,
        onTertiary = c.textOnAccent,
        background = c.surfaceBase,
        onBackground = c.textPrimary,
        surface = c.surfaceBase,
        onSurface = c.textPrimary,
        surfaceVariant = c.surfaceRaised,
        onSurfaceVariant = c.textSecondary,
        surfaceTint = Color.Transparent,
        surfaceContainerLowest = c.surfaceBase,
        surfaceContainerLow = c.surfaceBase,
        surfaceContainer = c.surfaceOverlay,
        surfaceContainerHigh = c.surfaceOverlay,
        surfaceContainerHighest = c.surfaceRaised,
        outline = c.borderDefault,
        outlineVariant = c.borderSubtle,
        error = c.danger,
        onError = c.textOnAccent,
        scrim = c.scrim,
    )
}

/**
 * Theme entry point. Also the one place MaterialTheme is configured, so Material3
 * primitives pick up token colors. Feature code never touches MaterialTheme.
 *
 * [darkTheme] is decided by the caller (MainActivity) from Settings > Appearance and the phone's setting.
 */
@Composable
fun OS11Theme(
    accent: Color = OS11DefaultAccent,
    darkTheme: Boolean = true,
    fontFamily: FontFamily = InterFontFamily,
    displayFontFamily: FontFamily = DisplayFontFamily,
    fontStep: OS11FontStep = OS11FontStep.Md,
    density: OS11Density = OS11Density.Comfortable,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = remember(accent, darkTheme) { os11Colors(darkTheme, accent) }
    val type = remember(fontFamily, displayFontFamily, fontStep) {
        os11Type(fontFamily, displayFamily = displayFontFamily, step = fontStep)
    }
    val materialScheme = remember(colors) { os11MaterialScheme(colors) }

    CompositionLocalProvider(
        LocalOS11Colors provides colors,
        LocalOS11Spacing provides OS11Spacing(),
        LocalOS11Radius provides OS11Radius(),
        LocalOS11Elevation provides OS11Elevation(),
        LocalOS11Layout provides OS11Layout(),
        LocalOS11Density provides density,
        LocalOS11Type provides type,
        LocalReduceMotion provides reduceMotion,
    ) {
        MaterialTheme(colorScheme = materialScheme, content = content)
    }
}
