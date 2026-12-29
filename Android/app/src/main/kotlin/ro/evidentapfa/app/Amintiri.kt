package ro.evidentapfa.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.*
import ro.evidentapfa.core.*
import java.time.Duration
import java.time.LocalDateTime

object Amintiri {
    private const val ETICHETA = "termene"
    fun anuleaza(c: Context) { runCatching { WorkManager.getInstance(c).cancelAllWorkByTag(ETICHETA) } }

    /** Câte o notificare cu 7 zile și cu o zi înainte, la ora 9. */
    fun programeaza(c: Context, t: List<Termen>): String {
        if (!NotificationManagerCompat.from(c).areNotificationsEnabled()) return "Notificările sunt oprite. Le pornești din Setările telefonului."
        val w = WorkManager.getInstance(c)
        w.cancelAllWorkByTag(ETICHETA)
        val acum = LocalDateTime.now()
        var n = 0
        for (x in t.take(30)) for (zile in listOf(7, 1)) {
            val la = x.data.plus(-zile).local.atTime(9, 0)
            if (la <= acum) continue
            val text = if (zile == 1) "Termenul este mâine." else "Mai sunt 7 zile, până pe ${x.data.text}."
            w.enqueue(OneTimeWorkRequestBuilder<Lucrator>().setInitialDelay(Duration.between(acum, la)).addTag(ETICHETA)
                .setInputData(workDataOf("titlu" to x.fel.titlu, "text" to text, "id" to "${x.cheie}-$zile".hashCode())).build())
            n++
        }
        return "Am programat $n notificări. Apasă din nou dacă se schimbă lista."
    }

    class Lucrator(c: Context, p: WorkerParameters) : Worker(c, p) {
        override fun doWork(): Result {
            val m = NotificationManagerCompat.from(applicationContext)
            m.createNotificationChannel(NotificationChannel(ETICHETA, "Termene", NotificationManager.IMPORTANCE_DEFAULT))
            val deschide = PendingIntent.getActivity(applicationContext, 0, Intent(applicationContext, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(applicationContext, ETICHETA).setSmallIcon(R.drawable.notificare).setColor(0xFF2337E0.toInt()).setContentTitle(inputData.getString("titlu")).setContentText(inputData.getString("text")).setContentIntent(deschide).setAutoCancel(true).build()
            try { m.notify(inputData.getInt("id", 0), n) } catch (_: SecurityException) { /* permisiunea a fost retrasă */ }
            return Result.success()
        }
    }
}
