package app.phoneagent.remote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import app.phoneagent.R
import app.phoneagent.agent.AgentRuntime
import app.phoneagent.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class RemoteForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        val notification = notification("Listening for tasks")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        running.set(true)
        val runtime = AgentRuntime.from(this)
        runtime.onStatus = { text -> update(text) }
        if (job?.isActive != true) {
            job = scope.launch { loop(runtime) }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running.set(false)
        runCatching { AgentRuntime.from(this).onStatus = {} }
        runCatching { getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID) }
        job?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun loop(runtime: AgentRuntime) {
        val settings = runtime.settings
        val client = MailboxClient(settings)
        while (scope.isActive) {
            if (runtime.killed) {
                stopSelf()
                return
            }
            val since = settings.lastMessageId.ifBlank {
                ((System.currentTimeMillis() / 1000) - 30).toString()
            }
            val messages = try {
                withContext(Dispatchers.IO) { client.poll(settings.inbox, since) }
            } catch (_: Exception) {
                update("Mailbox unreachable. Still trying.")
                delay(4_000)
                continue
            }
            update("Listening for tasks")
            for (message in messages) {
                if (!scope.isActive) return
                settings.lastMessageId = message.id
                when (val task = TaskMessages.parseTask(message.title, message.message, settings.taskKey)) {
                    null -> Unit
                    is IncomingTask.Invalid -> runtime.reportInvalid(task.id ?: message.id, task.message)
                    is IncomingTask.NeedsModel -> runtime.runRemoteCommand(task.id ?: message.id, task.command)
                    is IncomingTask.Ready -> runtime.runRemote(task.id ?: message.id, task.steps)
                }
            }
            delay(3_000)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL, "Tailspin", NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = "Shows when Tailspin is listening, and holds the Stop action."
        manager.createNotificationChannel(channel)
    }

    private fun update(text: String) {
        if (!running.get()) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.notify(NOTIFICATION_ID, notification(text)) }
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getBroadcast(
            this,
            1,
            Intent(this, StopReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Tailspin")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(0, "Stop", stop)
            .build()
    }

    companion object {
        private const val CHANNEL = "phone_agent"
        private const val NOTIFICATION_ID = 41
        private val running = AtomicBoolean(false)
        val isRunning: Boolean get() = running.get()
    }
}
