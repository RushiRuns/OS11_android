package com.os11.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The outline icons of the design boards (ADR-A16): 24 x 24, a 1.8 stroke with round caps and joins, no fill. They
 * are drawn from the same path data as the boards so the app and the boards match. Tint them with `Icon(tint = ...)`.
 */
object OSIcons {
    val Sun: ImageVector by lazy {
        outline(
            "Sun",
            "M7.5 12a4.5 4.5 0 1 0 9 0 4.5 4.5 0 1 0 -9 0",
            "M12 2v2.5M12 19.5V22M4.9 4.9l1.8 1.8M17.3 17.3l1.8 1.8M2 12h2.5M19.5 12H22" +
                "M4.9 19.1l1.8-1.8M17.3 6.7l1.8-1.8",
        )
    }

    val Tray: ImageVector by lazy {
        outline(
            "Tray",
            "M22 12h-6l-2 3h-4l-2-3H2",
            "M5.45 5.11 2 12v6a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-6" +
                "l-3.45-6.89A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z",
        )
    }

    val Calendar: ImageVector by lazy {
        outline(
            "Calendar",
            "M5.5 4.5h13A2.5 2.5 0 0 1 21 7v12a2.5 2.5 0 0 1-2.5 2.5" +
                "h-13A2.5 2.5 0 0 1 3 19V7a2.5 2.5 0 0 1 2.5-2.5z",
            "M16 2.5v4M8 2.5v4M3 10h18",
        )
    }

    val Bullets: ImageVector by lazy {
        outline("Bullets", "M8 6h13M8 12h13M8 18h13M3.5 6h.01M3.5 12h.01M3.5 18h.01")
    }

    val Search: ImageVector by lazy {
        outline("Search", "M3.5 11a7.5 7.5 0 1 0 15 0 7.5 7.5 0 1 0 -15 0", "m21 21-4.3-4.3")
    }

    val Person: ImageVector by lazy {
        outline("Person", "M8 8a4 4 0 1 0 8 0 4 4 0 1 0 -8 0", "M4 21v-1a5 5 0 0 1 5-5h6a5 5 0 0 1 5 5v1")
    }

    val Return: ImageVector by lazy { outline("Return", "M20 5v6a3 3 0 0 1-3 3H5M9 10l-4 4 4 4") }

    val Close: ImageVector by lazy { outline("Close", "M18 6 6 18M6 6l12 12") }

    val Plus: ImageVector by lazy { outline("Plus", "M12 5v14M5 12h14") }

    val Star: ImageVector by lazy {
        outline("Star", "m12 2.5 2.9 6.1 6.6.9-4.8 4.6 1.2 6.6L12 17.5l-5.9 3.2 1.2-6.6L2.5 9.5l6.6-.9z")
    }

    val Layers: ImageVector by lazy { outline("Layers", "m12 2 10 5-10 5L2 7z", "m2 17 10 5 10-5M2 12l10 5 10-5") }

    val Archive: ImageVector by lazy { outline("Archive", "M21 8v13H3V8M1 3h22v5H1zM10 12h4") }

    val Clock: ImageVector by lazy {
        outline("Clock", "M2 12a10 10 0 1 0 20 0 10 10 0 1 0 -20 0", "M12 6v6l4 2")
    }

    val Grid: ImageVector by lazy {
        outline(
            "Grid",
            "M4 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z",
            "M15 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z",
            "M15 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1z",
            "M4 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1z",
        )
    }

    val CheckCircle: ImageVector by lazy {
        outline("CheckCircle", "M22 11.1V12a10 10 0 1 1-5.9-9.1", "m22 4-10 10-3-3")
    }

    val PlusCircle: ImageVector by lazy {
        outline("PlusCircle", "M2 12a10 10 0 1 0 20 0 10 10 0 1 0 -20 0", "M12 8v8M8 12h8")
    }

    val Folder: ImageVector by lazy {
        outline("Folder", "M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z")
    }

    val ChevronRight: ImageVector by lazy { outline("ChevronRight", "m9 6 6 6-6 6") }

    val More: ImageVector by lazy { outline("More", "M5 12h.01M12 12h.01M19 12h.01") }

    val ChevronLeft: ImageVector by lazy { outline("ChevronLeft", "m15 6-6 6 6 6") }

    val Bell: ImageVector by lazy {
        outline("Bell", "M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9", "M10.3 21a1.94 1.94 0 0 0 3.4 0")
    }

    val Palette: ImageVector by lazy {
        outline(
            "Palette",
            "M13.5 6.5h.01M17.5 10.5h.01M8.5 7.5h.01M6.5 12.5h.01",
            "M12 2a10 10 0 0 0 0 20c1.1 0 2-.9 2-2 0-.5-.2-1-.5-1.3-.3-.4-.5-.8-.5-1.3 0-1.1.9-2 2-2h2.4" +
                "a4 4 0 0 0 4-4C21 6 17 2 12 2z",
        )
    }

    val Database: ImageVector by lazy {
        outline(
            "Database",
            "M4 5a8 3 0 1 0 16 0 8 3 0 1 0 -16 0",
            "M4 5v14c0 1.7 3.6 3 8 3s8-1.3 8-3V5",
            "M4 12c0 1.7 3.6 3 8 3s8-1.3 8-3",
        )
    }

    val Lock: ImageVector by lazy {
        outline(
            "Lock",
            "M6 11h12a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2z",
            "M8 11V7a4 4 0 0 1 8 0v4",
        )
    }

    val Info: ImageVector by lazy { outline("Info", "M2 12a10 10 0 1 0 20 0 10 10 0 1 0 -20 0", "M12 16v-4M12 8h.01") }

    val Tag: ImageVector by lazy {
        outline(
            "Tag",
            "M20.6 13.4 13.4 20.6a2 2 0 0 1-2.8 0L3 13V3h10l7.6 7.6a2 2 0 0 1 0 2.8z",
            "M6.5 7.5a1 1 0 1 0 2 0 1 1 0 1 0 -2 0",
        )
    }

    val Battery: ImageVector by lazy {
        outline(
            "Battery",
            "M4 7h12a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z",
            "M22 11v2M6 12h6",
        )
    }

    val Trash: ImageVector by lazy { outline("Trash", "M3 6h18M8 6V4h8v2M6 6l1 14h10l1-14") }

    val Edit: ImageVector by lazy { outline("Edit", "M12 20h9", "M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z") }

    val Check: ImageVector by lazy { outline("Check", "m5 12.5 4.5 4.5L19 7.5") }

    val Target: ImageVector by lazy {
        outline(
            "Target",
            "M2 12a10 10 0 1 0 20 0 10 10 0 1 0 -20 0",
            "M6 12a6 6 0 1 0 12 0 6 6 0 1 0 -12 0",
            "M10 12a2 2 0 1 0 4 0 2 2 0 1 0 -4 0",
        )
    }

    val Gear: ImageVector by lazy {
        outline(
            "Gear",
            "M9 12a3 3 0 1 0 6 0 3 3 0 1 0 -6 0",
            "M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21" +
                "a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1" +
                "a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1" +
                " 1.7 1.7 0 0 0-.3-1.8" +
                "l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1" +
                "a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9" +
                "a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z",
        )
    }

    val Link: ImageVector by lazy {
        outline(
            "Link",
            "M10 13a5 5 0 0 0 7.5.5l3-3a5 5 0 0 0-7-7l-1.7 1.7",
            "M14 11a5 5 0 0 0-7.5-.5l-3 3a5 5 0 0 0 7 7l1.7-1.7",
        )
    }

    val Reset: ImageVector by lazy { outline("Reset", "M3 12a9 9 0 1 0 3-6.7L3 8", "M3 3v5h5") }

    val Skip: ImageVector by lazy { outline("Skip", "M5 5v14l10-7zM19 5v14") }

    val Pause: ImageVector by lazy { outline("Pause", "M8 5v14M16 5v14") }

    val Play: ImageVector by lazy { outline("Play", "M8 5v14l11-7z") }

    val ArrowRight: ImageVector by lazy { outline("ArrowRight", "M5 12h14M13 6l6 6-6 6") }

    private const val VIEWPORT = 24f
    private const val STROKE = 1.8f

    private fun outline(name: String, vararg paths: String): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = VIEWPORT,
            viewportHeight = VIEWPORT,
        )
        for (data in paths) {
            builder.addPath(
                pathData = addPathNodes(data),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return builder.build()
    }
}
