package com.chessrpc.android

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object LichessApiClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    fun fetchActiveGame(username: String): PresencePayload? {
        val clean = username.trim()
        if (clean.isEmpty()) return null

        val statusReq = Request.Builder()
            .url("https://lichess.org/api/users/status?ids=$clean&withGameIds=true")
            .header("Accept", "application/json")
            .build()

        val gameId = http.newCall(statusReq).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val arr = JSONArray(resp.body?.string() ?: "[]")
            val obj = arr.optJSONObject(0) ?: return null
            if (!obj.optBoolean("playing", false)) return null
            obj.optString("playingId", "").takeIf { it.isNotEmpty() } ?: return null
        }

        val gameReq = Request.Builder()
            .url("https://lichess.org/game/export/$gameId?moves=true&pgnInJson=false&clocks=false&evals=false&opening=false")
            .header("Accept", "application/json")
            .build()

        return http.newCall(gameReq).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val g = JSONObject(resp.body?.string() ?: "{}")
            val players = g.optJSONObject("players") ?: return null
            val white = players.optJSONObject("white")
            val black = players.optJSONObject("black")

            val whiteName = white?.optJSONObject("user")?.optString("name") ?: "Anonimo"
            val blackName = black?.optJSONObject("user")?.optString("name") ?: "Anonimo"
            val whiteRating = white?.optInt("rating", 0)?.takeIf { it > 0 }?.toString()
            val blackRating = black?.optInt("rating", 0)?.takeIf { it > 0 }?.toString()

            val isWhite = whiteName.equals(clean, ignoreCase = true)
            val isBlack = blackName.equals(clean, ignoreCase = true)
            if (!isWhite && !isBlack) return null

            val playerColor = if (isWhite) "white" else "black"
            val opponent = if (isWhite) blackName else whiteName
            val opponentRating = if (isWhite) blackRating else whiteRating
            val playerRating = if (isWhite) whiteRating else blackRating
            val speed = g.optString("speed", "game")
            val createdAt = g.optLong("createdAt", System.currentTimeMillis())

            PresencePayload(
                site = "lichess",
                activity = "playing",
                mode = speed,
                opponent = opponent,
                opponentRating = opponentRating,
                playerColor = playerColor,
                playerRating = playerRating,
                startedAt = createdAt,
                url = "https://lichess.org/$gameId",
            )
        }
    }
}
