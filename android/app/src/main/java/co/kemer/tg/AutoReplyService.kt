package co.kemer.tg

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat

class AutoReplyService : Service() {
    @Volatile
    private var running = false
    private var thread: Thread? = null
    private var extendThread: Thread? = null
    private var api: TelegramApi? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopPoller(removeNotification = true)
            return START_NOT_STICKY
        }
        startForeground(NOTIF, notification(getString(R.string.notif_text)))
        val restart = intent?.action == RESTART || !running
        if (!restart && running) {
            return START_STICKY
        }
        beginPoll()
        return START_STICKY
    }

    private fun beginPoll() {
        val previous = thread
        val previousExtend = extendThread
        api?.cancel()
        previous?.interrupt()
        previousExtend?.interrupt()
        running = true
        isRunning = true
        if (wakeLock == null) {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kemer:poll").also { it.acquire() }
        } else if (wakeLock?.isHeld == false) {
            wakeLock?.acquire()
        }
        thread = Thread({
            try {
                previous?.join(5000)
            } catch (_: InterruptedException) {
            }
            if (running) loop()
        }, "kemer-poll").also { it.start() }
        extendThread = Thread({
            try {
                previousExtend?.join(2000)
            } catch (_: InterruptedException) {
            }
            if (running) extendLoop()
        }, "kemer-extend").also { it.start() }
    }

    private fun loop() {
        val token = Prefs.token(this)
        if (token.isBlank()) {
            publish("Bot token is missing.")
            stopPoller(removeNotification = true)
            return
        }
        val client = TelegramApi(token)
        api = client
        publish("Please wait until startup completes...")
        var botName = ""
        while (running) {
            try {
                val me = client.getMe()
                botName = me.username.ifBlank { me.firstName }
                publish("Bot @$botName. Connecting…")
                client.deleteWebhook()
                break
            } catch (e: Exception) {
                if (!running || client.cancelled || e.message == "cancelled") return
                val wait = (e as? ApiException)?.retryAfter?.takeIf { it > 0 }?.times(1000L) ?: 5000L
                publish(describeError(e))
                sleepQuiet(wait.coerceAtMost(120_000L))
            }
        }
        if (!running || client.cancelled) return
        val st = Store.loadState(this)
        val names = st.connections.values.joinToString { Handler.summarize(it) }
        val ready =
            if (names.isEmpty()) "Ready @$botName. Add this bot in Telegram Desktop → Chat Automation."
            else "Ready @$botName. $names"
        publish(ready)
        var offset = 0L
        while (running) {
            try {
                val updates = client.getUpdates(offset)
                for (u in updates) {
                    offset = u.updateId + 1
                    Handler.handle(this, client, st, u) { publish(it) }
                }
            } catch (e: Exception) {
                if (!running || client.cancelled || e.message == "cancelled") break
                val wait = (e as? ApiException)?.retryAfter?.takeIf { it > 0 }?.times(1000L) ?: 3000L
                publish(describeError(e))
                sleepQuiet(wait.coerceAtMost(120_000L))
            }
        }
    }

    private fun describeError(e: Exception): String {
        val msg = e.message ?: "Telegram error"
        val wait = (e as? ApiException)?.retryAfter ?: 0
        val low = msg.lowercase()
        return when {
            "unauthorized" in low -> "Bad token. Copy BOT_TOKEN from @BotFather again."
            "conflict" in low || "terminated by other" in low ->
                "This token is already in use by another Kemer Bet, kemer_tg.exe, or a getUpdates tab. Stop those. Only one poller per bot."
            "too many" in low || wait > 0 && "retry after" in low ->
                "Telegram paused this bot for ${wait.coerceAtLeast(1)}s. This token was called too often (old app still running, or Start tapped repeatedly). Stop everywhere and wait that long. Other bots are not this token."
            "webhook" in low -> "This bot had a webhook. Clearing it…"
            else -> msg
        }
    }

    private fun extendLoop() {
        sleepQuiet(FIRST_EXTEND_DELAY_MS)
        var lastAttemptMs = Prefs.sessionExtendLastAt(this)
        while (running) {
            if (shouldExtendSession()) {
                val force = Prefs.consumeSessionExtendOnStart(this)
                val now = System.currentTimeMillis()
                if (force || lastAttemptMs == 0L || now - lastAttemptMs >= EXTEND_INTERVAL_MS) {
                    lastAttemptMs = runSessionExtend()
                }
            }
            sleepQuiet(EXTEND_CHECK_MS)
        }
    }

    private fun shouldExtendSession(): Boolean = Prefs.sessionExtendActive(this)

    private fun runSessionExtend(): Long {
        if (!shouldExtendSession()) return System.currentTimeMillis()
        publish("Extend: checking session…")
        val url = Prefs.sessionExtendUrl(this)
        val msg = SessionExtender.runBlocking(this, url)
        val at = System.currentTimeMillis()
        Prefs.setSessionExtendResult(this, at, msg)
        publish(msg)
        return at
    }

    private fun sleepQuiet(ms: Long) {
        val until = System.currentTimeMillis() + ms
        while (running && System.currentTimeMillis() < until) {
            try {
                Thread.sleep(200)
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    private fun publish(msg: String) {
        lastStatus = msg
        sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra(EXTRA_STATUS, msg))
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF, notification(msg))
    }

    private fun notification(text: String): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Auto-reply", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    private fun stopPoller(removeNotification: Boolean) {
        running = false
        isRunning = false
        api?.cancel()
        thread?.interrupt()
        extendThread?.interrupt()
        if (wakeLock?.isHeld == true) wakeLock?.release()
        wakeLock = null
        lastStatus = "Stopped."
        sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra(EXTRA_STATUS, "Stopped."))
        if (removeNotification) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        stopPoller(removeNotification = false)
        super.onDestroy()
    }

    companion object {
        private const val EXTEND_INTERVAL_MS = 30 * 60 * 1000L
        private const val FIRST_EXTEND_DELAY_MS = 30_000L
        private const val EXTEND_CHECK_MS = 30_000L

        const val STOP = "co.kemer.tg.STOP"
        const val RESTART = "co.kemer.tg.RESTART"
        const val ACTION_STATUS = "co.kemer.tg.STATUS"
        const val EXTRA_STATUS = "status"
        const val CHANNEL = "kemer_reply"
        const val NOTIF = 7
        @Volatile
        var isRunning = false
        @Volatile
        var lastStatus = ""
    }
}
