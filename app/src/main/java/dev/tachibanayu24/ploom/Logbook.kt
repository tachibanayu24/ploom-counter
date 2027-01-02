package dev.tachibanayu24.ploom

import android.content.Context
import androidx.work.*
import java.io.File
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.*

internal fun Context.destination() = File(noBackupFilesDir, "logbook")

internal fun validOrigin(value: String): Boolean =
    runCatching {
            val uri = URI(value)
            uri.scheme == "https" &&
                uri.host != null &&
                uri.userInfo == null &&
                uri.rawQuery == null &&
                uri.rawFragment == null &&
                uri.path.isEmpty()
        }
        .getOrDefault(false)

internal fun schedule(context: Context) {
    if (!context.destination().isFile) return
    val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    val scheduler = WorkManager.getInstance(context)
    scheduler.enqueueUniqueWork(
        "logbook",
        ExistingWorkPolicy.APPEND_OR_REPLACE,
        OneTimeWorkRequestBuilder<Logbook>()
            .setConstraints(network)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build(),
    )
    scheduler.enqueueUniquePeriodicWork(
        "logbook-retry",
        ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<Logbook>(15, TimeUnit.MINUTES).setConstraints(network).build(),
    )
}

internal fun eventKey(id: String) =
    MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") {
        "%02x".format(it)
    }

class Logbook(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            val file = applicationContext.destination()
            val db = DatabaseFile.open(applicationContext)
            val journal = Journal.of(applicationContext)
            try {
                while (file.isFile) {
                    val batch = db.pending()
                    if (batch.isEmpty()) break
                    val credential = file.readLines()
                    if (
                        credential.size != 2 ||
                            !validOrigin(credential[0]) ||
                            credential[1].length < 32
                    )
                        return@withContext Result.failure()
                    val payload = JSONArray()
                    for (row in batch) payload.put(
                        JSONObject()
                            .put("id", eventKey(row.id))
                            .put("revision", row.revision)
                            .put("at", row.at ?: JSONObject.NULL)
                    )
                    val connection =
                        URI(credential[0] + "/api/smoking/sync").toURL().openConnection()
                            as HttpsURLConnection
                    try {
                        connection.instanceFollowRedirects = false
                        connection.connectTimeout = 12000
                        connection.readTimeout = 12000
                        connection.requestMethod = "POST"
                        connection.doOutput = true
                        connection.setRequestProperty("Content-Type", "application/json")
                        connection.setRequestProperty("Authorization", "Bearer " + credential[1])
                        connection.outputStream.use { it.write(payload.toString().toByteArray()) }
                        if (connection.responseCode != 200) {
                            journal.write("logbook sync refused, status ${connection.responseCode}")
                            return@withContext if (
                                connection.responseCode in 400..499 &&
                                    connection.responseCode != 429
                            )
                                Result.failure()
                            else Result.retry()
                        }
                        val response = connection.inputStream.bufferedReader().use { it.readText() }
                        if (JSONObject(response).optInt("accepted") != batch.size)
                            return@withContext Result.retry()
                        if (!file.exists() || file.readLines() != credential)
                            return@withContext Result.success()
                        for (row in batch) db.ack(row.id, row.revision)
                        journal.write("logbook sync sent ${batch.size}")
                    } finally {
                        connection.disconnect()
                    }
                }
                Result.success()
            } catch (e: IOException) {
                journal.write("logbook sync failed, ${e.javaClass.simpleName}")
                Result.retry()
            } catch (_: JSONException) {
                Result.failure()
            }
        }
}
