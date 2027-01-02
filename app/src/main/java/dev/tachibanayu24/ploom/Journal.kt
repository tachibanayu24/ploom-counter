package dev.tachibanayu24.ploom

import android.content.Context
import android.util.Log
import java.io.File
import java.io.OutputStream
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

// 日付ごとのファイルに1行ずつ追記し、保存期間を過ぎたファイルを消します。
internal class JournalFiles(
    private val dir: File,
    private val days: Long = 7,
    private val limit: Long = 8L shl 20,
) {
    private val stamp = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    private var day: LocalDate? = null

    private fun file(date: LocalDate) = File(dir, "$date.log")

    private fun dated() =
        dir.listFiles().orEmpty().mapNotNull { f ->
            runCatching { LocalDate.parse(f.name.removeSuffix(".log")) to f }.getOrNull()
        }

    private fun prune(today: LocalDate) =
        dated().forEach { (d, f) -> if (d <= today.minusDays(days)) f.delete() }

    fun append(text: String, at: ZonedDateTime) {
        val date = at.toLocalDate()
        if (date != day) {
            dir.mkdirs()
            prune(date)
            day = date
        }
        // 同じ処理が繰り返された場合でも、端末の容量を使い切らないようにします。
        val target = file(date)
        if (target.length() < limit) target.appendText("${at.format(stamp)} $text\n")
    }

    // 記録を止めていた間に期限を過ぎた分も、書き出す前に消します。
    fun export(out: OutputStream, today: LocalDate) {
        prune(today)
        for ((date, f) in dated().sortedBy { it.first }) {
            out.write("# $date\n".toByteArray())
            f.inputStream().use { it.copyTo(out) }
        }
    }
}

// 後から不具合を調べられるよう、通信と判断の経過を端末内に数日分残します。
// Bluetooth のアドレスは末尾だけを書き、機器固有の番号を含む応答は内容を書きません。
class Journal private constructor(dir: File) {
    private val files = JournalFiles(dir)
    private val writer = Executors.newSingleThreadExecutor()

    fun write(text: String) {
        val at = ZonedDateTime.now()
        Log.d("PloomLive", text)
        writer.execute { runCatching { files.append(text, at) } }
    }

    fun export(out: OutputStream) {
        // 書き込み待ちの行を出し切ってから読みます。
        writer.submit { files.export(out, LocalDate.now()) }.get()
    }

    companion object {
        @Volatile private var shared: Journal? = null

        fun of(context: Context): Journal =
            shared
                ?: synchronized(this) {
                    shared
                        ?: Journal(File(context.applicationContext.filesDir, "journal")).also {
                            shared = it
                        }
                }
    }
}
