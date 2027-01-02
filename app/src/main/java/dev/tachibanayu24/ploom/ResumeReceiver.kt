package dev.tachibanayu24.ploom

import android.Manifest.permission.BLUETOOTH_CONNECT
import android.content.*
import android.content.pm.PackageManager

class ResumeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED))
            context.resumeRecording()
    }
}

fun Context.resumeRecording() {
    if (
        settings().getBoolean("recording", false) &&
            checkSelfPermission(BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    ) {
        // バックグラウンド起動が制限された場合は次の画面表示時に再試行します。
        try {
            startForegroundService(Intent(this, LiveService::class.java))
        } catch (_: IllegalStateException) {} catch (_: SecurityException) {}
    }
}
