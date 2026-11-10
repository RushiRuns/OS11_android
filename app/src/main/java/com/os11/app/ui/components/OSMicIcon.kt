package com.os11.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private const val MIC_PATH =
    "M12,14c1.66,0 2.99,-1.34 2.99,-3L15,5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3z" +
        "M17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11L5,11c0,3.41 2.72,6.23 6,6.72L11,21h2v-3.28" +
        "c3.28,-0.48 6,-3.3 6,-6.72h-1.7z"

/**
 * A microphone. The core Material icon set has none and the extended set is a large dependency, so the one shape the
 * app needs is drawn here. Tinted by the caller, like any icon.
 */
val OSMicIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "OSMic",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = PathParser().parsePathString(MIC_PATH).toNodes(),
        fill = SolidColor(Color.Black),
    ).build()
}
