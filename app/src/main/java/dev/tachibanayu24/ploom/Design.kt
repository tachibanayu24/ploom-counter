package dev.tachibanayu24.ploom

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

val palette
    @Composable get() = MaterialTheme.colorScheme
val dim
    @Composable get() = palette.onSurfaceVariant
val accent
    @Composable get() = palette.primary
val warning
    @Composable get() = palette.tertiary

@Composable
fun CounterTheme(content: @Composable () -> Unit) {
    val scheme =
        if (isSystemInDarkTheme())
            darkColorScheme(
                surface = Color(0xff0c0f0e),
                onSurface = Color(0xfff4f6f5),
                onSurfaceVariant = Color(0xffa8afac),
                surfaceContainer = Color(0xff191d1b),
                surfaceContainerHigh = Color(0xff222725),
                primary = Color(0xff83edbe),
                onPrimary = Color(0xff053b2a),
                primaryContainer = Color(0xff173d30),
                tertiary = Color(0xffffbb80),
                error = Color(0xffff9687),
                outlineVariant = Color(0xff2f3532),
            )
        else
            lightColorScheme(
                surface = Color(0xfffafbf9),
                onSurface = Color(0xff131b18),
                onSurfaceVariant = Color(0xff5c6561),
                surfaceContainer = Color(0xffedf1ee),
                surfaceContainerHigh = Color(0xffe6ebe8),
                primary = Color(0xff007557),
                onPrimary = Color.White,
                primaryContainer = Color(0xffc8f6e3),
                tertiary = Color(0xffa34b00),
                error = Color(0xffb43220),
                outlineVariant = Color(0xffdfe5e1),
            )
    MaterialTheme(colorScheme = scheme, content = content)
}

val clockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.JAPAN)

fun LocalDate.title() = format(DateTimeFormatter.ofPattern("M月d日 (E)", Locale.JAPAN))

fun elapsed(duration: Duration): String {
    val minutes = duration.toMinutes()
    return when {
        minutes <= 0 -> "1分未満"
        minutes < 60 -> "${minutes}分"
        minutes >= 1440 -> "${minutes/1440}日${minutes/60%24}時間"
        minutes % 60 == 0L -> "${minutes/60}時間"
        else -> "${minutes/60}時間${minutes%60}分"
    }
}

@Composable
fun Action(icon: ImageVector, label: String, enabled: Boolean = true, tap: () -> Unit) {
    IconButton(tap, enabled = enabled) { Icon(icon, label) }
}

@Composable
fun Option(
    icon: ImageVector,
    label: String,
    detail: String = "",
    tint: Color = palette.onSurface,
    tap: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = tap)
            .heightIn(min = 58.dp)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, Modifier.weight(1f), color = tint, fontSize = 16.sp)
        if (detail.isNotEmpty())
            Text(
                detail,
                Modifier.widthIn(max = 140.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = dim,
                fontSize = 14.sp,
            )
        Icon(Glyph.ChevronRight, null, tint = dim, modifier = Modifier.size(18.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Panel(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.surface,
        contentColor = palette.onSurface,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
        ) {
            Text(
                title,
                Modifier.padding(start = 6.dp, bottom = 14.dp),
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
            )
            content()
        }
    }
}

@Composable
fun Rule() {
    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = palette.outlineVariant)
}

@Composable
fun Primary(label: String, enabled: Boolean = true, tap: () -> Unit) {
    Button(
        tap,
        Modifier.padding(top = 14.dp).fillMaxWidth().heightIn(min = 54.dp),
        enabled = enabled,
    ) {
        Text(label, fontSize = 16.sp)
    }
}
