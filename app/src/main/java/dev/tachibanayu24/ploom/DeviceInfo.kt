package dev.tachibanayu24.ploom

import android.content.Context

enum class Finish(val photo: String, val label: String, val rgb: Long) {
    BLACK("12", "ジェットブラック", 0xff262727),
    GOLD("13", "ローズゴールド", 0xffcf9e8c),
    BLUE("14", "ネイビーブルー", 0xff203654),
    SILVER("15", "ルナシルバー", 0xffb0b2b6),
    WHITE("46", "グレイシャーホワイト", 0xffe3e7eb),
}

// 機器固有の番号を含むため、色だけを取り出します。
fun finishOf(hardware: String): Finish? {
    val value = hardware.trim().substringAfterLast("GEN4").removePrefix("ZZ")
    if (value.length !in listOf(15, 20)) return null
    return when (value.substring(8, 11)) {
        "L12",
        "L51" -> Finish.BLACK
        "L13",
        "L4W" -> Finish.GOLD
        "L14",
        "L4X" -> Finish.BLUE
        "L15",
        "L4Y" -> Finish.SILVER
        "L46",
        "L4U" -> Finish.WHITE
        else -> null
    }
}

fun firmwareOf(revision: String) =
    revision.trim().takeIf { it.matches(Regex("M[0-9]+[.][0-9]{4}(_G[0-9]+)?")) }

data class DeviceInfo(
    val finish: Finish?,
    val firmware: String?,
    val health: Int?,
    val level: Int?,
    val measuredAt: Long,
)

fun Context.deviceInfo(id: String): DeviceInfo =
    with(settings()) {
        DeviceInfo(
            Finish.entries.find { it.name == getString("finish:$id", null) },
            getString("firmware:$id", null),
            getInt("health:$id", -1).takeIf { it in 0..100 },
            getInt("level:$id", -1).takeIf { it in 0..100 },
            getLong("measured:$id", 0),
        )
    }

fun Context.saveInfo(id: String, state: DeviceStatus, levelChanged: Boolean) {
    with(settings().edit()) {
        state.finish?.let { putString("finish:$id", it.name) }
        state.firmware?.let { putString("firmware:$id", it) }
        state.health?.let { putInt("health:$id", it) }
        if (levelChanged && state.battery != null) {
            putInt("level:$id", state.battery)
            putLong("measured:$id", System.currentTimeMillis())
        }
        apply()
    }
}
