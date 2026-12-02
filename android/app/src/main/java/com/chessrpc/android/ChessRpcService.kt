package com.chessrpc.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class ChessRpcService : Service() {

    companion object {
        const val CHANNEL_ID = "chess_rpc_channel"
        const val NOTIF_ID = 48291
        const val PREFS_NAME = "chess_rpc_prefs"
        const val KEY_TOKEN = "discord_token"
        const val KEY_CLIENT_ID = "client_id"
        const val KEY_LICHESS_USER = "lichess_username"
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_LAST_USERNAME = "discord_username"

        const val ACTION_START = "com.chessrpc.android.START"
        const val ACTION_STOP = "com.chessrpc.android.STOP"

        fun isOnboardingDone(context: Context): Boolean =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ONBOARDING_DONE, false)

        fun setOnboardingDone(context: Context, done: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ONBOARDING_DONE, done)
                .apply()
        }

        fun getSavedToken(context: Context): String =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_TOKEN, "")
                .orEmpty()
                .trim()

        fun getSavedUsername(context: Context): String? =
            gatewayUser ?: context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LAST_USERNAME, null)
                ?.takeIf { it.isNotBlank() }

        fun startService(context: Context) {
            val intent = Intent(context, ChessRpcService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopService(context: Context) {
            if (isRunning) {
                context.startService(Intent(context, ChessRpcService::class.java).apply {
                    action = ACTION_STOP
                })
            }
        }

        fun clearSession(context: Context) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_TOKEN, "")
                .remove(KEY_LAST_USERNAME)
                .apply()
            gatewayUser = null
            gatewayError = null
            stopService(context)
            notifyListeners()
        }

        @Volatile var isRunning: Boolean = false
            private set

        @Volatile var gatewayStatus: String = "disconnected"
            private set

        @Volatile var gatewayUser: String? = null
            private set

        @Volatile var gatewayError: String? = null
            private set

        @Volatile var currentActivity: FormattedActivity? = null
            private set

        private val logs = CopyOnWriteArrayList<String>()
        private val listeners = CopyOnWriteArrayList<() -> Unit>()

        @Volatile private var instance: ChessRpcService? = null

        fun addListener(listener: () -> Unit) {
            listeners.add(listener)
        }

        fun removeListener(listener: () -> Unit) {
            listeners.remove(listener)
        }

        fun getLogsText(): String = logs.takeLast(30).joinToString("\n")

        private fun notifyListeners() {
            listeners.forEach { runCatching { it() } }
        }

        private fun appendLog(msg: String) {
            val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            logs.add("[$ts] $msg")
            while (logs.size > 60) {
                logs.removeAt(0)
            }
            notifyListeners()
        }

        fun updateFromAccessibility(payload: PresencePayload) {
            instance?.handlePresencePayload(payload)
        }

        fun clearFromAccessibility() {
            instance?.handleClearPresence("Uscito dall'app di scacchi")
        }

        fun logInfo(msg: String) {
            appendLog(msg)
        }

        fun onTokenReceivedFromAuth(context: Context, token: String) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString(KEY_TOKEN, token).apply()
            val clientId = prefs.getString(KEY_CLIENT_ID, ChessFormatter.DEFAULT_CLIENT_ID)
                ?: ChessFormatter.DEFAULT_CLIENT_ID
            appendLog("Token Discord acquisito e salvato! Connessione al Gateway...")
            instance?.gateway?.configure(token, clientId)
            instance?.gateway?.connect()
            notifyListeners()
        }

        fun sendTestPresence(context: Context) {
            val svc = instance
            if (svc == null) {
                appendLog("Avvia prima il servizio per testare.")
                return
            }
            svc.handlePresencePayload(
                PresencePayload(
                    site = "chesscom",
                    activity = "playing",
                    mode = "blitz",
                    opponent = "TestOpponent",
                    opponentRating = "1500",
                    playerColor = "white",
                    materialDiff = 2,
                    startedAt = System.currentTimeMillis(),
                )
            )
        }
    }

    private lateinit var gateway: DiscordGatewayClient
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private var staleFuture: ScheduledFuture<*>? = null
    private var lichessPollFuture: ScheduledFuture<*>? = null

    @Volatile private var lastPayload: PresencePayload? = null
    @Volatile private var lastSeenMs: Long = 0L
    @Volatile private var activeSite: String? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        isRunning = true
        createNotificationChannel()

        gateway = DiscordGatewayClient(
            onStatusChange = { status, user, err ->
                gatewayStatus = status
                if (user != null) {
                    gatewayUser = user
                    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_LAST_USERNAME, user)
                        .apply()
                } else if (status == "disconnected" || status == "error") {
                    gatewayUser = null
                }
                gatewayError = err
                updateNotification()
                notifyListeners()
            },
            onLog = { msg -> appendLog(msg) },
        )

        staleFuture = scheduler.scheduleAtFixedRate(
            { checkStaleTimeout() },
            5,
            5,
            TimeUnit.SECONDS,
        )

        lichessPollFuture = scheduler.scheduleAtFixedRate(
            { pollLichessIfActive() },
            3,
            5,
            TimeUnit.SECONDS,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIF_ID, buildNotification(getString(R.string.notif_active)))

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val token = prefs.getString(KEY_TOKEN, "") ?: ""
        val clientId = prefs.getString(KEY_CLIENT_ID, ChessFormatter.DEFAULT_CLIENT_ID)
            ?: ChessFormatter.DEFAULT_CLIENT_ID

        gateway.configure(token, clientId)
        if (token.isNotBlank()) {
            gateway.connect()
        } else {
            appendLog("Inserisci il Discord Token per connettere il Gateway.")
        }
        notifyListeners()
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        instance = null
        staleFuture?.cancel(false)
        lichessPollFuture?.cancel(false)
        scheduler.shutdownNow()
        gateway.clearActivity()
        gateway.shutdown()
        gatewayStatus = "disconnected"
        gatewayUser = null
        currentActivity = null
        notifyListeners()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun handlePresencePayload(payload: PresencePayload) {
        lastSeenMs = System.currentTimeMillis()
        activeSite = payload.site
        lastPayload = payload

        val formatted = ChessFormatter.buildActivity(payload)
        val changed = formatted != currentActivity
        currentActivity = formatted
        if (changed) {
            appendLog("[${payload.site}] ${formatted.details} — ${formatted.state}")
            gateway.setActivity(formatted)
            updateNotification()
            notifyListeners()
        }
    }

    private fun handleClearPresence(reason: String) {
        if (currentActivity != null) {
            appendLog("Rich Presence rimosso ($reason).")
        }
        lastPayload = null
        activeSite = null
        lastSeenMs = 0L
        currentActivity = null
        gateway.clearActivity()
        updateNotification()
        notifyListeners()
    }

    private fun checkStaleTimeout() {
        if (lastSeenMs > 0 && System.currentTimeMillis() - lastSeenMs > 25_000L) {
            handleClearPresence("timeout inattività")
        }
    }

    private fun pollLichessIfActive() {
        if (activeSite != "lichess") return
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val username = prefs.getString(KEY_LICHESS_USER, "")?.trim().orEmpty()
        if (username.isEmpty()) return

        runCatching {
            val apiPayload = LichessApiClient.fetchActiveGame(username)
            if (apiPayload != null && activeSite == "lichess") {
                handlePresencePayload(apiPayload)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Chess Discord RPC",
                NotificationManager.IMPORTANCE_LOW,
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Chess Discord RPC")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification() {
        val text = currentActivity?.let { "${it.details} • ${it.state}" }
            ?: when (gatewayStatus) {
                "connected" -> getString(R.string.notif_waiting, gatewayUser ?: "Discord")
                "connecting" -> getString(R.string.notif_connecting)
                else -> getString(R.string.notif_disconnected)
            }
        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(NOTIF_ID, buildNotification(text))
    }
}
