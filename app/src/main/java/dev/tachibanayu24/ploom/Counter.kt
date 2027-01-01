package dev.tachibanayu24.ploom

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.*
import androidx.glance.appwidget.*
import androidx.glance.appwidget.components.*
import androidx.glance.layout.*
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider
import java.time.*
import kotlinx.coroutines.*

fun Context.settings() = getSharedPreferences("settings", Context.MODE_PRIVATE)

fun Context.limit() = settings().getInt("limit", 0)

open class CounterReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = Counter()

    override fun onReceive(context: Context, intent: Intent) {
        if (
            intent.action !in
                setOf(
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_DATE_CHANGED,
                )
        ) {
            super.onReceive(context, intent)
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                glanceAppWidget.updateAll(context)
            } finally {
                pending.finish()
            }
        }
    }
}

open class Counter(private val square: Boolean = false) : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val stream = DatabaseFile.open(context).history()
        provideContent {
            val events by stream.collectAsState(emptyList())
            val prefs = context.settings()
            var max by remember { mutableIntStateOf(context.limit()) }
            DisposableEffect(prefs) {
                val listener =
                    android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                        max = context.limit()
                    }
                prefs.registerOnSharedPreferenceChangeListener(listener)
                onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
            }
            val num = count(events, LocalDate.now(), ZoneId.systemDefault())
            val value =
                if (events.none { it.date(ZoneId.systemDefault()) == LocalDate.now() }) "–"
                else num.toString()
            if (square) {
                Tile(value, num, max)
                return@provideContent
            }
            val wide = LocalSize.current.width >= 100.dp
            val tint =
                when {
                    max == 0 ->
                        ColorProvider(Color(context.getColor(android.R.color.system_accent1_200)))
                    num >= max -> ColorProvider(Color(0xffff9988))
                    num >= max * .8 -> ColorProvider(Color(0xffffca87))
                    else ->
                        ColorProvider(Color(context.getColor(android.R.color.system_accent1_200)))
                }
            Column(
                GlanceModifier.fillMaxSize()
                    .background(
                        ColorProvider(Color(context.getColor(android.R.color.system_neutral1_900)))
                    )
                    .cornerRadius(22.dp)
                    .clickable(actionStartActivity<MainActivity>())
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (wide && max > 0) "$value / $max" else value,
                    style =
                        TextStyle(
                            color = tint,
                            fontSize = if (wide) 22.sp else 19.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    maxLines = 1,
                )
                if (max > 0) {
                    Spacer(GlanceModifier.height(3.dp))
                    LinearProgressIndicator(
                        (num.toFloat() / max).coerceAtMost(1f),
                        GlanceModifier.fillMaxWidth().height(4.dp),
                        color = tint,
                        backgroundColor = ColorProvider(Color(0xff59605e)),
                    )
                }
            }
        }
    }
}
