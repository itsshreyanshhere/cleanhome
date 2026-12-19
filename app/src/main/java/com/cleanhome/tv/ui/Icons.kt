package com.cleanhome.tv.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Line icons (24x24, 1.8 stroke) used in the header; tinted by Icon(). */
object HomeIcons {
    private fun icon(name: String, strokes: List<String>, fills: List<String> = emptyList()): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            strokes.forEach {
                addPath(addPathNodes(it), stroke = SolidColor(Color.White), strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
            fills.forEach { addPath(addPathNodes(it), fill = SolidColor(Color.White)) }
        }.build()

    val Mic = icon("mic", listOf(
        "M12 2.5a3 3 0 0 1 3 3v5.5a3 3 0 0 1 -6 0v-5.5a3 3 0 0 1 3 -3z",
        "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21",
    ))

    val Wifi = icon("wifi", listOf("M2.5 9a14 14 0 0 1 19 0M5.5 12.5a9.5 9.5 0 0 1 13 0M8.6 16a5 5 0 0 1 6.8 0"),
        listOf("M12 18.3a1.1 1.1 0 1 1 0 2.2a1.1 1.1 0 1 1 0 -2.2z"))

    val WifiOff = icon("wifi_off", listOf(
        "M2.5 9a14 14 0 0 1 19 0M5.5 12.5a9.5 9.5 0 0 1 13 0M8.6 16a5 5 0 0 1 6.8 0", "M3 3l18 18",
    ), listOf("M12 18.3a1.1 1.1 0 1 1 0 2.2a1.1 1.1 0 1 1 0 -2.2z"))

    val Ethernet = icon("ethernet", listOf(
        "M8 3h8v6h-8z", "M12 9v4M5 13h14M5 13v4M12 13v4M19 13v4", "M3 17h4v4h-4zM10 17h4v4h-4zM17 17h4v4h-4z",
    ))

    val Gear = icon("gear", listOf(
        "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z",
        "M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1 0 2.83 2 2 0 0 1-2.83 0l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-2 2 2 2 0 0 1-2-2v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83 0 2 2 0 0 1 0-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1-2-2 2 2 0 0 1 2-2h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 0-2.83 2 2 0 0 1 2.83 0l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 2-2 2 2 0 0 1 2 2v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 0 2 2 0 0 1 0 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 2 2 2 2 0 0 1-2 2h-.09a1.65 1.65 0 0 0-1.51 1z",
    ))

    val Sliders = icon("sliders", listOf("M4 7h16M4 12h16M4 17h16"), listOf(
        "M9 4.8a2.2 2.2 0 1 1 0 4.4a2.2 2.2 0 1 1 0 -4.4z",
        "M15 9.8a2.2 2.2 0 1 1 0 4.4a2.2 2.2 0 1 1 0 -4.4z",
        "M7 14.8a2.2 2.2 0 1 1 0 4.4a2.2 2.2 0 1 1 0 -4.4z",
    ))
}
