package dev.tachibanayu24.ploom

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.*
import androidx.glance.*
import androidx.glance.appwidget.*
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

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
        val initial = stream.first()
        provideContent {
            val events by stream.collectAsState(initial)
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
            val today = LocalDate.now()
            val zone = ZoneId.systemDefault()
            val totals =
                remember(events, today, zone) { week(today, today).map { count(events, it, zone) } }
            Tile(totals, max, square)
        }
    }
}
