package com.chessrpc.android

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class DiscordGatewayClient(
    private val onStatusChange: (status: String, username: String?, error: String?) -> Unit,
    private val onLog: (String) -> Unit,
) {
    private val httpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val assetCache = ConcurrentHashMap<String, String>()

    @Volatile private var token: String = ""
    @Volatile private var clientId: String = ChessFormatter.DEFAULT_CLIENT_ID
    @Volatile private var webSocket: WebSocket? = null
    @Volatile private var seq: Long? = null
    @Volatile private var status: String = "disconnected"
    @Volatile private var username: String? = null
    @Volatile private var manualClose = false
    @Volatile private var pendingActivity: FormattedActivity? = null

    private var heartbeatFuture: ScheduledFuture<*>? = null
    private var reconnectFuture: ScheduledFuture<*>? = null

    fun configure(newToken: String, newClientId: String) {
        val cleanToken = newToken.trim()
        val cleanClientId = newClientId.trim().ifEmpty { ChessFormatter.DEFAULT_CLIENT_ID }
        val tokenChanged = cleanToken != token
        token = cleanToken
        clientId = cleanClientId
        if (tokenChanged) {
            assetCache.clear()
            disconnect()
            if (token.isNotEmpty()) {
                connect()
            }
        }
    }

    fun connect() {
        if (token.isEmpty()) {
            updateStatus("disconnected", null, "Token Discord mancante")
            return
        }
        if (status == "connecting" || status == "connected") return

        manualClose = false
        clearTimers()
        updateStatus("connecting", null, null)

        val request = Request.Builder()
            .url("wss://gateway.discord.gg/?v=10&encoding=json")
            .build()

        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                onLog("Connesso al Gateway Discord...")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleMessage(text)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                handleClose(code)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onLog("Errore WebSocket: ${t.message ?: "sconosciuto"}")
                handleClose(1006)
            }
        })
    }

    fun disconnect() {
        manualClose = true
        clearTimers()
        webSocket?.close(1000, "Client disconnect")
        webSocket = null
        updateStatus("disconnected", null, null)
    }

    fun shutdown() {
        disconnect()
        scheduler.shutdownNow()
    }

    fun setActivity(activity: FormattedActivity) {
        pendingActivity = activity
        if (status == "connected") {
            scheduler.execute { sendPresence(activity) }
        } else if (token.isNotEmpty() && status == "disconnected") {
            connect()
        }
    }

    fun clearActivity() {
        pendingActivity = null
        if (status == "connected") {
            scheduler.execute { sendPresence(null) }
        }
    }

    private fun handleClose(code: Int) {
        clearTimers()
        webSocket = null
        if (manualClose) {
            updateStatus("disconnected", null, null)
            return
        }
        if (code == 4004) {
            onLog("Token Discord non valido (4004).")
            updateStatus("error", null, "Token non valido")
            return
        }
        onLog("Gateway chiuso ($code). Riconnessione tra 5s...")
        updateStatus("connecting", null, "Riconnessione ($code)...")
        reconnectFuture = scheduler.schedule({ connect() }, 5, TimeUnit.SECONDS)
    }

    private fun clearTimers() {
        heartbeatFuture?.cancel(false)
        heartbeatFuture = null
        reconnectFuture?.cancel(false)
        reconnectFuture = null
    }

    private fun updateStatus(newStatus: String, newUser: String?, error: String?) {
        status = newStatus
        username = newUser
        onStatusChange(newStatus, newUser, error)
    }

    private fun sendJson(obj: JSONObject) {
        webSocket?.send(obj.toString())
    }

    private fun handleMessage(raw: String) {
        val msg = runCatching { JSONObject(raw) }.getOrNull() ?: return
        if (!msg.isNull("s")) {
            seq = msg.optLong("s")
        }

        when (msg.optInt("op", -1)) {
            10 -> {
                val interval = msg.optJSONObject("d")?.optLong("heartbeat_interval", 41250L) ?: 41250L
                startHeartbeat(interval)
                sendIdentify()
            }
            1 -> sendHeartbeat()
            7 -> {
                onLog("Gateway ha richiesto riconnessione (op 7).")
                webSocket?.close(4000, "Reconnect requested")
            }
            9 -> {
                onLog("Sessione non valida (op 9).")
                scheduler.schedule({ sendIdentify() }, 2, TimeUnit.SECONDS)
            }
            0 -> {
                if (msg.optString("t") == "READY") {
                    val user = msg.optJSONObject("d")?.optJSONObject("user")?.optString("username") ?: "Utente"
                    onLog("Gateway pronto come $user")
                    updateStatus("connected", user, null)
                    pendingActivity?.let { act ->
                        scheduler.execute { sendPresence(act) }
                    }
                }
            }
        }
    }

    private fun startHeartbeat(intervalMs: Long) {
        heartbeatFuture?.cancel(false)
        heartbeatFuture = scheduler.scheduleAtFixedRate(
            { sendHeartbeat() },
            intervalMs,
            intervalMs,
            TimeUnit.MILLISECONDS,
        )
    }

    private fun sendHeartbeat() {
        val payload = JSONObject().put("op", 1)
        if (seq != null) payload.put("d", seq) else payload.put("d", JSONObject.NULL)
        sendJson(payload)
    }

    private fun sendIdentify() {
        val props = JSONObject()
            .put("os", "android")
            .put("browser", "Discord Android")
            .put("device", "Discord Android")

        val presence = JSONObject()
            .put("status", "online")
            .put("afk", false)
            .put("activities", JSONArray())

        val d = JSONObject()
            .put("token", token)
            .put("intents", 0)
            .put("properties", props)
            .put("presence", presence)

        sendJson(JSONObject().put("op", 2).put("d", d))
    }

    private fun resolveExternalAsset(url: String): String {
        if (!url.startsWith("http")) return url
        assetCache[url]?.let { return it }

        return try {
            val bodyJson = JSONObject().put("urls", JSONArray().put(url)).toString()
            val req = Request.Builder()
                .url("https://discord.com/api/v9/applications/$clientId/external-assets")
                .header("Authorization", token)
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = JSONArray(resp.body?.string() ?: "[]")
                    val path = arr.optJSONObject(0)?.optString("external_asset_path").orEmpty()
                    if (path.isNotEmpty()) {
                        val resolved = if (path.startsWith("mp:")) path else "mp:$path"
                        assetCache[url] = resolved
                        return resolved
                    }
                }
            }
            url
        } catch (_: Exception) {
            url
        }
    }

    private fun sendPresence(activity: FormattedActivity?) {
        val activities = JSONArray()
        if (activity != null) {
            val actJson = JSONObject()
                .put("name", activity.name)
                .put("type", 0)
                .put("application_id", clientId)
                .put("details", activity.details)
                .put("state", activity.state)

            if (activity.startTimestamp != null) {
                actJson.put("timestamps", JSONObject().put("start", activity.startTimestamp))
            }

            val assets = JSONObject()
                .put("large_image", resolveExternalAsset(activity.largeImageKey))
                .put("large_text", activity.largeImageText)

            if (!activity.smallImageKey.isNullOrBlank()) {
                assets.put("small_image", resolveExternalAsset(activity.smallImageKey))
            }
            if (!activity.smallImageText.isNullOrBlank()) {
                assets.put("small_text", activity.smallImageText)
            }
            actJson.put("assets", assets)
            activities.put(actJson)
        }

        val d = JSONObject()
            .put("since", if (activity != null) System.currentTimeMillis() else JSONObject.NULL)
            .put("activities", activities)
            .put("status", "online")
            .put("afk", false)

        sendJson(JSONObject().put("op", 3).put("d", d))
    }
}
