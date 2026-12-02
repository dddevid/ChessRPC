package com.chessrpc.android

import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.spec.MGF1ParameterSpec
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

class DiscordRemoteAuth(
    private val onAuthUrlReady: (String) -> Unit,
    private val onTokenCaptured: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onLog: (String) -> Unit = {},
) {
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private var heartbeatFuture: ScheduledFuture<*>? = null
    private var webSocket: WebSocket? = null
    private val keyPair: KeyPair

    init {
        val gen = KeyPairGenerator.getInstance("RSA")
        gen.initialize(2048)
        keyPair = gen.generateKeyPair()
    }

    fun start() {
        val req = Request.Builder()
            .url("wss://remote-auth-gateway.discord.gg/?v=2")
            .header("Origin", "https://discord.com")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
            )
            .build()

        webSocket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                handleMessage(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                stop()
                onError(t.message ?: "Errore connessione Remote Auth")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                heartbeatFuture?.cancel(false)
                onLog("RemoteAuth chiuso ($code: $reason)")
            }
        })
    }

    fun stop() {
        heartbeatFuture?.cancel(false)
        heartbeatFuture = null
        webSocket?.close(1000, "Done")
        webSocket = null
        scheduler.shutdownNow()
    }

    private fun decryptOaep(base64Data: String): ByteArray {
        val cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        val spec = OAEPParameterSpec(
            "SHA-256",
            "MGF1",
            MGF1ParameterSpec.SHA256,
            PSource.PSpecified.DEFAULT,
        )
        cipher.init(Cipher.DECRYPT_MODE, keyPair.private, spec)
        return cipher.doFinal(Base64.decode(base64Data, Base64.DEFAULT))
    }

    private fun send(obj: JSONObject) {
        webSocket?.send(obj.toString())
    }

    private fun exchangeTicketForToken(ticket: String) {
        val body = JSONObject().put("ticket", ticket).toString()
        val req = Request.Builder()
            .url("https://discord.com/api/v9/users/@me/remote-auth/login")
            .header("Origin", "https://discord.com")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
            )
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            val respBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}: $respBody")
            }
            val encToken = JSONObject(respBody).optString("encrypted_token")
            if (encToken.isEmpty()) {
                throw IllegalStateException("encrypted_token mancante")
            }
            val token = String(decryptOaep(encToken), Charsets.UTF_8).trim()
            stop()
            if (token.isNotEmpty()) {
                onTokenCaptured(token)
            } else {
                onError("Token vuoto ricevuto da Discord")
            }
        }
    }

    private fun handleMessage(raw: String) {
        try {
            val msg = JSONObject(raw)
            val op = msg.optString("op")
            onLog("RemoteAuth op: $op")
            when (op) {
                "hello" -> {
                    val interval = msg.optLong("heartbeat_interval", 41250L)
                    heartbeatFuture = scheduler.scheduleAtFixedRate(
                        { send(JSONObject().put("op", "heartbeat")) },
                        interval,
                        interval,
                        TimeUnit.MILLISECONDS,
                    )
                    val pubB64 = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
                    send(JSONObject().put("op", "init").put("encoded_public_key", pubB64))
                }

                "nonce_proof" -> {
                    val encNonce = msg.optString("encrypted_nonce")
                    val decrypted = decryptOaep(encNonce)
                    val hash = MessageDigest.getInstance("SHA-256").digest(decrypted)
                    val proof = Base64.encodeToString(
                        hash,
                        Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
                    )
                    send(JSONObject().put("op", "nonce_proof").put("proof", proof))
                }

                "pending_remote_init" -> {
                    val fp = msg.optString("fingerprint")
                    if (fp.isNotEmpty()) {
                        onAuthUrlReady("https://discord.com/ra/$fp")
                    }
                }

                "pending_ticket" -> {
                    onLog("In attesa di conferma finale su Discord...")
                }

                "pending_login" -> {
                    val ticket = msg.optString("ticket")
                    if (ticket.isNotEmpty()) {
                        onLog("Scambio ticket per token...")
                        exchangeTicketForToken(ticket)
                    } else {
                        onError("Ticket vuoto ricevuto da Discord")
                    }
                }

                "finish" -> {
                    val encToken = msg.optString("encrypted_token")
                    val tokenBytes = decryptOaep(encToken)
                    val token = String(tokenBytes, Charsets.UTF_8).trim()
                    stop()
                    if (token.isNotEmpty()) {
                        onTokenCaptured(token)
                    } else {
                        onError("Token vuoto ricevuto da Discord")
                    }
                }

                "cancel" -> {
                    stop()
                    onError("Accesso annullato")
                }
            }
        } catch (e: Exception) {
            onLog("Errore RemoteAuth: ${e.message}")
            stop()
            onError(e.message ?: "Errore Remote Auth")
        }
    }
}
