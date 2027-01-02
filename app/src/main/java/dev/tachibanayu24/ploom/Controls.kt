package dev.tachibanayu24.ploom

import android.app.TimePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import java.time.*

@Composable
fun RecordingSwitch(enabled: Boolean, toggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(Glyph.Sensors, null, Modifier.size(22.dp))
        Text("自動記録", Modifier.weight(1f), fontSize = 16.sp)
        Text("ベータ", fontSize = 12.sp, color = dim)
        Switch(enabled, { toggle() })
    }
}

@Composable
fun LimitPanel(initial: Int, close: () -> Unit, save: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf(if (initial == 0) "" else initial.toString()) }
    val n = text.toIntOrNull() ?: 0
    Panel("1日の上限", close) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Action(Glyph.Remove, "1本減らす", n > 1) { text = (n - 1).toString() }
            OutlinedTextField(
                text,
                { if (it.length <= 3 && it.all { c -> c in '0'..'9' }) text = it },
                Modifier.width(144.dp),
                suffix = { Text("本") },
                placeholder = { Text("未設定") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = LocalTextStyle.current.copy(fontSize = 26.sp),
            )
            Action(Glyph.Add, "1本増やす", n < 999) { text = (n + 1).toString() }
        }
        Text("上限に近づくと本数の色が変わります。", Modifier.padding(8.dp), color = dim, fontSize = 14.sp)
        Primary("保存", n > 0) { save(n) }
        if (initial > 0) TextButton({ save(0) }, Modifier.fillMaxWidth()) { Text("上限を解除") }
    }
}

@Composable
private fun TimeOption(time: ZonedDateTime, change: (ZonedDateTime) -> Unit) {
    val ctx = LocalContext.current
    val dark = isSystemInDarkTheme()
    Option(Glyph.Schedule, "時刻", time.format(clockFormat)) {
        TimePickerDialog(
                ctx,
                if (dark) android.R.style.Theme_Material_Dialog_Alert
                else android.R.style.Theme_Material_Light_Dialog_Alert,
                { _, h, m -> change(time.toLocalDate().atTime(h, m).atZone(time.zone)) },
                time.hour,
                time.minute,
                true,
            )
            .show()
    }
}

@Composable
fun AddPanel(
    initial: ZonedDateTime,
    selected: String,
    devices: List<Device>,
    entries: Map<LocalDate, List<Event>>,
    close: () -> Unit,
    add: (String, Long) -> Unit,
) {
    var time by rememberSaveable { mutableStateOf(initial) }
    var device by rememberSaveable { mutableStateOf(selected) }
    val future = time.toInstant() > Instant.now()
    val duplicate = hasNearbyEntry(entries, time)
    Panel("${time.toLocalDate().title()} に追加", close) {
        TimeOption(time) { time = it }
        if (devices.isNotEmpty()) {
            Rule()
            Text("デバイス", Modifier.padding(8.dp), fontSize = 14.sp, color = dim)
            (devices + Device("", "指定なし")).forEach { d ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { device = d.id }
                        .heightIn(min = 50.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(d.name, Modifier.weight(1f), fontSize = 16.sp)
                    RadioButton(device == d.id, null)
                }
            }
        }
        if (future) Text("未来の時刻は記録できません", color = palette.error)
        else if (duplicate) Text("1分以内に別の記録があります", color = warning)
        Primary(if (duplicate) "もう1本追加" else "1本追加", !future) {
            add(device, time.toInstant().toEpochMilli())
        }
    }
}

@Composable
fun EditPanel(
    event: Event,
    devices: List<Device>,
    zone: ZoneId,
    close: () -> Unit,
    remove: () -> Unit,
    change: (Event) -> Unit,
) {
    val time = Instant.ofEpochMilli(event.time).atZone(zone)
    var deleting by rememberSaveable { mutableStateOf(false) }
    var excluding by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    Panel("${time.toLocalDate().title()}　${time.format(clockFormat)}", close) {
        val source = if (event.automatic) "自動記録" else "手動記録"
        val device = devices.find { it.id == event.device }?.name
        Text(
            listOfNotNull(device, source).joinToString("  ·  "),
            Modifier.padding(start = 8.dp, bottom = 10.dp),
            fontSize = 15.sp,
            color = dim,
        )
        SessionSummary(event)
        if (event.state == REVIEW)
            Text("途中終了や重複の可能性があるため、本数に含めていません。", Modifier.padding(8.dp), color = warning)
        TimeOption(time) {
            if (it.toInstant() > Instant.now()) error = true
            else change(event.copy(time = it.toInstant().toEpochMilli()))
        }
        if (error) Text("未来の時刻は記録できません", color = palette.error)
        if (event.state != COUNTED)
            Option(Glyph.CheckCircle, "集計に含める") { change(event.copy(state = COUNTED)) }
        if (event.state != EXCLUDED)
            Option(Glyph.RemoveCircleOutline, "集計から除外") { excluding = true }
        Rule()
        Option(Glyph.DeleteOutline, "削除", tint = palette.error) { deleting = true }
    }
    if (deleting)
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("${time.format(clockFormat)}の記録を削除しますか？") },
            confirmButton = { TextButton(remove) { Text("削除", color = palette.error) } },
            dismissButton = { TextButton({ deleting = false }) { Text("キャンセル") } },
        )
    if (excluding)
        AlertDialog(
            onDismissRequest = { excluding = false },
            title = { Text("${time.format(clockFormat)}の記録を集計から除外しますか？") },
            confirmButton = {
                TextButton({ change(event.copy(state = EXCLUDED)) }) {
                    Text("除外", color = palette.error)
                }
            },
            dismissButton = { TextButton({ excluding = false }) { Text("キャンセル") } },
        )
}
