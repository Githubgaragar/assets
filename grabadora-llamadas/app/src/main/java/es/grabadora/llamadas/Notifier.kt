package es.grabadora.llamadas

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object Notifier {
    private const val CH_REC = "grabando"
    private const val CH_INFO = "avisos"
    const val ID_RECORDING = 1
    private const val ID_INFO = 2
    private const val ID_MODEL = 3

    fun createChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_REC, "Grabación en curso", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_INFO, "Avisos", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun can(c: Context) =
        c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(c: Context, recordingId: Long? = null): PendingIntent {
        val i = if (recordingId != null) {
            Intent(c, RecordingActivity::class.java).putExtra(RecordingActivity.EXTRA_ID, recordingId)
        } else Intent(c, MainActivity::class.java)
        i.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        return PendingIntent.getActivity(c, (recordingId ?: 0L).toInt(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun buildRecording(c: Context, label: String): android.app.Notification =
        NotificationCompat.Builder(c, CH_REC)
            .setSmallIcon(R.drawable.ic_stat_rec)
            .setContentTitle("Grabando llamada")
            .setContentText(label)
            .setOngoing(true)
            .setUsesChronometer(true)
            .setContentIntent(openApp(c))
            .build()

    fun recording(c: Context, label: String) {
        if (!can(c) || !Settings(c).showRecordingNotification) return
        NotificationManagerCompat.from(c).notify(ID_RECORDING, buildRecording(c, label))
    }

    fun cancelRecording(c: Context) = NotificationManagerCompat.from(c).cancel(ID_RECORDING)

    fun info(c: Context, title: String, text: String, recordingId: Long? = null) {
        if (!can(c)) return
        val n = NotificationCompat.Builder(c, CH_INFO)
            .setSmallIcon(R.drawable.ic_stat_rec)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(c, recordingId))
            .build()
        NotificationManagerCompat.from(c).notify(if (recordingId != null) 1000 + recordingId.toInt() else ID_INFO, n)
    }

    fun modelProgress(c: Context, percent: Int?) {
        if (!can(c)) return
        val nm = NotificationManagerCompat.from(c)
        if (percent == null) { nm.cancel(ID_MODEL); return }
        val n = NotificationCompat.Builder(c, CH_REC)
            .setSmallIcon(R.drawable.ic_stat_rec)
            .setContentTitle("Descargando modelo de transcripción")
            .setProgress(100, percent, percent < 0)
            .setOngoing(true)
            .build()
        nm.notify(ID_MODEL, n)
    }
}
