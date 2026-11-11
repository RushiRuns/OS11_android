package com.os11.app.ui.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.os11.app.R

/**
 * OS11 fonts (ADR-A16). Every font in the app is sans-serif; there is no serif anywhere.
 *
 * Both fonts are bundled variable fonts (SIL Open Font Licence 1.1, see assets/licenses and DEPENDENCIES.md), so
 * there is no network download and no Google Play Services (ADR-A08). One file per font holds every weight; each
 * weight below is the same file with a different `wght` setting. Variable fonts need API 26, the app's minSdk.
 *
 * - [InterFontFamily]: all text.
 * - [DisplayFontFamily]: screen titles and big numbers only (Bricolage Grotesque).
 */

// Bricolage Grotesque has an optical-size axis (12 to 96). Titles are 20 to 30 sp, so a mid value keeps the
// display cut without the very tight spacing of the 96 cut.
private const val DISPLAY_OPTICAL_SIZE = 36f

@OptIn(ExperimentalTextApi::class)
private fun interFont(weight: FontWeight): Font = Font(
    resId = R.font.inter_variable,
    weight = weight,
    style = FontStyle.Normal,
    variationSettings = FontVariation.Settings(weight, FontStyle.Normal),
)

@OptIn(ExperimentalTextApi::class)
private fun displayFont(weight: FontWeight): Font = Font(
    resId = R.font.bricolage_grotesque_variable,
    weight = weight,
    style = FontStyle.Normal,
    variationSettings = FontVariation.Settings(
        weight,
        FontStyle.Normal,
        FontVariation.Setting("opsz", DISPLAY_OPTICAL_SIZE),
    ),
)

val InterFontFamily: FontFamily = FontFamily(
    interFont(FontWeight.Normal),
    interFont(FontWeight.Medium),
    interFont(FontWeight.SemiBold),
    interFont(FontWeight.Bold),
)

val DisplayFontFamily: FontFamily = FontFamily(
    displayFont(FontWeight.SemiBold),
    displayFont(FontWeight.Bold),
)
