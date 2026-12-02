package com.chessrpc.android

import androidx.appcompat.app.AppCompatDelegate
import java.util.Locale

data class PresencePayload(
    val site: String,
    val siteName: String? = null,
    val activity: String,
    val mode: String? = null,
    val opponent: String? = null,
    val opponentRating: String? = null,
    val playerColor: String? = null,
    val playerRating: String? = null,
    val whitePlayer: String? = null,
    val blackPlayer: String? = null,
    val perspective: String? = null,
    val materialDiff: Int? = null,
    val result: String? = null,
    val rating: String? = null,
    val score: String? = null,
    val url: String? = null,
    val startedAt: Long? = null,
)

data class FormattedActivity(
    val name: String,
    val details: String,
    val state: String,
    val largeImageKey: String,
    val largeImageText: String,
    val smallImageKey: String? = null,
    val smallImageText: String? = null,
    val startTimestamp: Long? = null,
)

object ChessFormatter {
    const val DEFAULT_CLIENT_ID = "1577430814134894652"

    const val ICON_LICHESS = "https://raw.githubusercontent.com/lichess-org/lila/master/public/apple-touch-icon.png"
    const val ICON_CHESSCOM = "https://www.chess.com/bundles/web/favicons/android-chrome-512x512.png"
    const val ICON_WHITE_KING = "https://images.chesscomfiles.com/chess-themes/pieces/neo/150/wk.png"
    const val ICON_BLACK_KING = "https://images.chesscomfiles.com/chess-themes/pieces/neo/150/bk.png"
    const val ICON_CHESS_FALLBACK = "https://images.chesscomfiles.com/chess-themes/pieces/neo/150/wq.png"

    private fun siteLabel(site: String, fallback: String?): String = when (site) {
        "lichess" -> "Lichess.org"
        "chesscom" -> "Chess.com"
        else -> fallback ?: "Chess"
    }

    private fun siteIcon(site: String): String = when (site) {
        "lichess" -> ICON_LICHESS
        "chesscom" -> ICON_CHESSCOM
        else -> ICON_CHESS_FALLBACK
    }

    private fun activeLang(): String {
        val appLocale = AppCompatDelegate.getApplicationLocales()
        val lang = if (!appLocale.isEmpty) {
            appLocale[0]?.language
        } else {
            Locale.getDefault().language
        }
        return if (lang == "it") "it" else "en"
    }

    private fun modeLabel(mode: String?, lang: String): String? = when (mode?.lowercase()) {
        "bullet", "ultrabullet" -> "Bullet"
        "blitz" -> "Blitz"
        "rapid" -> "Rapid"
        "classical" -> if (lang == "it") "Classica" else "Classical"
        "daily", "correspondence" -> if (lang == "it") "Giornaliera" else "Daily"
        "puzzle" -> if (lang == "it") "Puzzle" else "Puzzles"
        "analysis" -> if (lang == "it") "Analisi" else "Analysis"
        "game" -> if (lang == "it") "Partita" else "Game"
        null -> null
        else -> mode
    }

    fun formatMaterialStatus(diff: Int?, lang: String = activeLang()): String? {
        if (diff == null) return null
        return if (lang == "it") {
            when {
                diff > 0 -> "In vantaggio (+$diff)"
                diff < 0 -> "In svantaggio ($diff)"
                else -> "Pari (0)"
            }
        } else {
            when {
                diff > 0 -> "Winning (+$diff)"
                diff < 0 -> "Losing ($diff)"
                else -> "Equal (0)"
            }
        }
    }

    private fun clamp(text: String, max: Int = 128): String {
        val trimmed = text.trim()
        return if (trimmed.length <= max) trimmed else trimmed.take(max - 3) + "..."
    }

    fun buildActivity(payload: PresencePayload): FormattedActivity {
        val lang = activeLang()
        val isIt = lang == "it"
        val siteName = siteLabel(payload.site, payload.siteName)
        val mode = modeLabel(payload.mode, lang)

        var details = ""
        val stateParts = mutableListOf<String>()

        when (payload.activity) {
            "playing" -> {
                val opp = payload.opponent?.takeIf { it.isNotBlank() }?.let { name ->
                    if (!payload.opponentRating.isNullOrBlank()) "$name (${payload.opponentRating})" else name
                }
                details = if (opp != null) {
                    if (isIt) "In partita vs $opp" else "Playing vs $opp"
                } else {
                    if (isIt) "In partita" else "In a game"
                }
                if (!mode.isNullOrBlank()) {
                    details = "$mode • $details"
                }

                when (payload.result) {
                    "win" -> stateParts.add(if (isIt) "Partita Vinta" else "Game Won")
                    "loss" -> stateParts.add(if (isIt) "Partita Persa" else "Game Lost")
                    "draw" -> stateParts.add(if (isIt) "Patta" else "Draw")
                }

                formatMaterialStatus(payload.materialDiff, lang)?.let { stateParts.add(it) }

                when (payload.playerColor) {
                    "white" -> stateParts.add(if (isIt) "Bianco" else "White")
                    "black" -> stateParts.add(if (isIt) "Nero" else "Black")
                }
            }

            "spectating" -> {
                details = if (!payload.whitePlayer.isNullOrBlank() && !payload.blackPlayer.isNullOrBlank()) {
                    if (isIt) "Spectate: ${payload.whitePlayer} vs ${payload.blackPlayer}"
                    else "Spectating: ${payload.whitePlayer} vs ${payload.blackPlayer}"
                } else {
                    if (isIt) "Sta guardando (Spectate)" else "Spectating a game"
                }
                if (!mode.isNullOrBlank()) {
                    details = "$mode • $details"
                }

                val mat = formatMaterialStatus(payload.materialDiff, lang)
                if (mat != null) {
                    val pov = if (payload.perspective == "black") {
                        if (isIt) "Nero" else "Black"
                    } else {
                        if (isIt) "Bianco" else "White"
                    }
                    stateParts.add("$pov: $mat")
                } else {
                    stateParts.add(siteName)
                }
            }

            "puzzle_rush" -> {
                details = "Puzzle Rush"
                when {
                    !payload.score.isNullOrBlank() -> stateParts.add("Score: ${payload.score}")
                    !payload.rating.isNullOrBlank() -> stateParts.add("Rating: ${payload.rating}")
                }
            }

            "puzzles" -> {
                details = if (isIt) "Risolvendo Puzzle" else "Solving Puzzles"
                if (!payload.rating.isNullOrBlank()) {
                    stateParts.add("Rating: ${payload.rating}")
                }
            }

            "analysis" -> {
                details = if (isIt) "Analizzando una partita" else "Analyzing a game"
                formatMaterialStatus(payload.materialDiff, lang)?.let { stateParts.add(it) }
            }

            else -> {
                details = if (isIt) "Navigando su $siteName" else "Browsing $siteName"
            }
        }

        val (smallKey, smallText) = when (payload.activity) {
            "playing" -> when (payload.playerColor) {
                "white" -> ICON_WHITE_KING to (if (isIt) "Bianco" else "White")
                "black" -> ICON_BLACK_KING to (if (isIt) "Nero" else "Black")
                else -> null to null
            }
            "spectating" -> ICON_CHESS_FALLBACK to (if (isIt) "Spectate" else "Spectating")
            else -> null to null
        }

        val largeText = buildString {
            append(siteName)
            if (!payload.playerRating.isNullOrBlank()) {
                append(" (${payload.playerRating})")
            }
        }

        val startTs = if (payload.activity == "playing" || payload.activity == "spectating") {
            payload.startedAt
        } else {
            null
        }

        return FormattedActivity(
            name = siteName,
            details = clamp(details),
            state = clamp(if (stateParts.isEmpty()) siteName else stateParts.joinToString(" | ")),
            largeImageKey = siteIcon(payload.site),
            largeImageText = clamp(largeText),
            smallImageKey = smallKey,
            smallImageText = smallText,
            startTimestamp = startTs,
        )
    }
}
