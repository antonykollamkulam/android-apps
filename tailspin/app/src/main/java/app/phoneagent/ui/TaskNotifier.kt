package app.phoneagent.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import app.phoneagent.R
import app.phoneagent.remote.StopReceiver

/** An ongoing notification with Stop, shown while a task is running. */
object TaskNotifier {
    private const val CHANNEL = "phone_agent"
    private const val ID = 42

    fun show(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "Tailspin", NotificationManager.IMPORTANCE_DEFAULT)
            channel.description = "Shows when Tailspin is acting, and holds the Stop action."
            manager.createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            context,
            2,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getBroadcast(
            context,
            3,
            Intent(context, StopReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Tailspin")
            .setContentText("Working. Stop ends it.")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(0, "Stop", stop)
            .build()
        runCatching { manager.notify(ID, notification) }
    }

    fun hide(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(ID)
    }
}
