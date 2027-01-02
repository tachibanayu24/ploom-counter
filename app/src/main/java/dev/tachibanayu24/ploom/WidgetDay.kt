package dev.tachibanayu24.ploom

import java.time.*

internal data class WidgetDay(val hours: List<Int>, val last: LocalTime?) {
    val total = hours.sum()

    fun description(limit: Int): String {
        val labels = mutableListOf("$total 本")
        if (limit > 0) labels.add("上限 $limit 本")
        if (last != null) labels.add("前回 ${last.format(clockFormat)}")
        hours.forEachIndexed { hour, n -> if (n > 0) labels.add("${hour}時台 $n 本") }
        return labels.joinToString("、")
    }
}

internal fun widgetDay(events: List<Event>, day: LocalDate, zone: ZoneId): WidgetDay {
    val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
    val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val hours = IntArray(24)
    var last: Long? = null
    for (event in events) {
        if (event.state != COUNTED || event.time !in start until end) continue
        hours[Instant.ofEpochMilli(event.time).atZone(zone).hour]++
        if (last == null || event.time > last) last = event.time
    }
    return WidgetDay(
        hours.toList(),
        last?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime() },
    )
}
