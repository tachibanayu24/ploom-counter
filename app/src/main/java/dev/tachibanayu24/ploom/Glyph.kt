package dev.tachibanayu24.ploom

import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.unit.dp

internal object Glyph {
    private fun icon(data: String) =
        ImageVector.Builder(
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            )
            .addPath(
                pathData = PathParser().parsePathString(data).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()

    val ChevronLeft = icon("M14.5 6 L8.5 12 L14.5 18")
    val ChevronRight = icon("M9.5 6 L15.5 12 L9.5 18")
    val ExpandMore = icon("M6 9.5 L12 15.5 L18 9.5")
    val Add = icon("M4 12 H20 M12 4 V20")
    val Remove = icon("M4 12 H20")
    val Flag = icon("M5 21 V4 Q8 2 12 4 T20 4 V14 Q16 16 12 14 T5 14")
    val Edit =
        icon(
            "M4 16 L16.5 3.5 Q17.5 2.5 18.5 3.5 L20.5 5.5 Q21.5 6.5 20.5 7.5 L8 20 L3 21 Z M14 6 L18 10"
        )
    val Settings =
        icon(
            "M10 2 H14 L14.8 4.6 L17 5.8 L19.5 5.2 L21.5 8.7 L19.6 10.7 V13.3 L21.5 15.3 L19.5 18.8 L17 18.2 L14.8 19.4 L14 22 H10 L9.2 19.4 L7 18.2 L4.5 18.8 L2.5 15.3 L4.4 13.3 V10.7 L2.5 8.7 L4.5 5.2 L7 5.8 L9.2 4.6 Z M15.6 12 A3.6 3.6 0 1 1 8.4 12 A3.6 3.6 0 1 1 15.6 12"
        )
    private const val bt = "M5 6 L17 17 L11.5 22 V2 L17 7 L5 18"
    val Bluetooth = icon(bt)
    val BluetoothConnected = icon("$bt M3 12 H4 M19 12 H20")
    val BluetoothSearching = icon("$bt M20 9 Q22 12 20 15")
    val Sensors =
        icon(
            "M5 5 Q-2 12 5 19 M19 5 Q26 12 19 19 M8 8 Q4 12 8 16 M16 8 Q20 12 16 16 M13 12 A1 1 0 1 1 11 12 A1 1 0 1 1 13 12"
        )
    val FileDownload = icon("M12 3 V15 M6 9 L12 15 L18 9 M3 16 V19 Q3 21 5 21 H19 Q21 21 21 19 V16")
    val OpenInNew =
        icon("M19 13 V19 Q19 21 17 21 H5 Q3 21 3 19 V7 Q3 5 5 5 H11 M14 3 H21 V10 M21 3 L10 14")
    val Sync = icon("M20.5 9 A9 9 0 0 0 4 8 M4 3 V8 H9 M3.5 15 A9 9 0 0 0 20 16 M20 21 V16 H15")
    private const val circle = "M21.5 12 A9.5 9.5 0 1 1 2.5 12 A9.5 9.5 0 1 1 21.5 12 "
    val Schedule = icon(circle + "M12 6 V12 L16 14")
    val CheckCircle = icon(circle + "M7 12 L10 15 L17 8")
    val RemoveCircleOutline = icon(circle + "M8 12 H16")
    val DeleteOutline =
        icon(
            "M3 6 H21 M9 6 V3 H15 V6 M5 6 L6 20 Q6 21 8 21 H16 Q18 21 18 20 L19 6 M10 10 V17 M14 10 V17"
        )
}
