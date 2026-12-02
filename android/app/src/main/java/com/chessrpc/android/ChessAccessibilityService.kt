package com.chessrpc.android

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class ChessAccessibilityService : AccessibilityService() {

    companion object {
        private val CHESS_PACKAGES = setOf(
            "com.chess",
            "org.lichess.mobileapp",
            "org.lichess.mobileV2",
        )

        private val IGNORED_PACKAGES = setOf(
            "com.android.systemui",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard",
        )
    }

    @Volatile private var gameStartedAt: Long? = null
    @Volatile private var lastSite: String? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg in IGNORED_PACKAGES) return

        if (pkg !in CHESS_PACKAGES) {
            if (lastSite != null) {
                lastSite = null
                gameStartedAt = null
                ChessRpcService.clearFromAccessibility()
            }
            return
        }

        val site = if (pkg == "com.chess") "chesscom" else "lichess"
        lastSite = site

        val root = rootInActiveWindow
        val texts = mutableListOf<String>()
        if (root != null) {
            collectTexts(root, texts, 0)
        }

        val payload = parseScreen(site, texts)
        ChessRpcService.updateFromAccessibility(payload)
    }

    override fun onInterrupt() {

    }

    private fun collectTexts(node: AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (depth > 18 || out.size >= 80) return
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectTexts(child, out, depth + 1)
        }
    }

    private fun detectMode(joined: String): String? {
        val lower = joined.lowercase()
        return when {
            "bullet" in lower || Regex("""\b[12]\s*[|+]\s*[01]\b""").containsMatchIn(lower) -> "bullet"
            "blitz" in lower || Regex("""\b[35]\s*[|+]\s*[0-5]\b""").containsMatchIn(lower) -> "blitz"
            "rapid" in lower || Regex("""\b(10|15|30)\s*[|+]\s*\d+\b""").containsMatchIn(lower) -> "rapid"
            "classical" in lower || "classica" in lower -> "classical"
            "daily" in lower || "giornaliera" in lower || "correspondence" in lower -> "daily"
            else -> null
        }
    }

    private fun detectMaterialDiff(texts: List<String>): Int? {
        for (t in texts) {
            val m = Regex("""^([+-]\d{1,2})$""").find(t.trim())
            if (m != null) {
                return m.groupValues[1].toIntOrNull()
            }
        }
        return null
    }

    private fun detectOpponentAndRating(texts: List<String>): Pair<String?, String?> {

        for (i in texts.indices) {
            val t = texts[i]
            val combined = Regex("""^([A-Za-z0-9_.-]{2,24})\s*\((\d{3,4})\)$""").find(t)
            if (combined != null) {
                return combined.groupValues[1] to combined.groupValues[2]
            }
            if (i + 1 < texts.size) {
                val ratingOnly = Regex("""^\(?(\d{3,4})\)?$""").find(texts[i + 1])
                if (ratingOnly != null && Regex("""^[A-Za-z0-9_.-]{3,24}$""").matches(t)) {
                    return t to ratingOnly.groupValues[1]
                }
            }
        }
        return null to null
    }

    private fun parseScreen(site: String, texts: List<String>): PresencePayload {
        val joined = texts.joinToString(" | ")
        val lower = joined.lowercase()
        val mode = detectMode(joined)
        val material = detectMaterialDiff(texts)

        val isPuzzleRush = "puzzle rush" in lower || "puzzle storm" in lower || "puzzle streak" in lower
        val isPuzzles = "puzzles" in lower || "puzzle" in lower || "problemi" in lower
        val isAnalysis = "analysis" in lower || "analisi" in lower || "game review" in lower
        val isSpectating = "spectat" in lower || "lichess tv" in lower || "watch" in lower || "guarda" in lower
        val hasClock = texts.any { Regex("""^\d{1,2}:\d{2}(\.\d)?$""").matches(it.trim()) }

        if (isPuzzleRush) {
            gameStartedAt = null
            return PresencePayload(site = site, activity = "puzzle_rush")
        }

        if (isPuzzles && !hasClock) {
            gameStartedAt = null
            val rating = texts.firstNotNullOfOrNull { Regex("""\b(\d{3,4})\b""").find(it)?.groupValues?.get(1) }
            return PresencePayload(site = site, activity = "puzzles", rating = rating)
        }

        if (isAnalysis && !hasClock) {
            gameStartedAt = null
            return PresencePayload(site = site, activity = "analysis", materialDiff = material)
        }

        if (isSpectating) {
            if (gameStartedAt == null) gameStartedAt = System.currentTimeMillis()
            return PresencePayload(
                site = site,
                activity = "spectating",
                mode = mode,
                materialDiff = material,
                startedAt = gameStartedAt,
            )
        }

        if (hasClock || mode != null) {
            if (gameStartedAt == null) gameStartedAt = System.currentTimeMillis()
            val (opp, oppRating) = detectOpponentAndRating(texts)
            val result = when {
                "you won" in lower || "hai vinto" in lower || "victory" in lower -> "win"
                "you lost" in lower || "hai perso" in lower || "defeat" in lower -> "loss"
                "draw" in lower || "patta" in lower -> "draw"
                else -> null
            }
            return PresencePayload(
                site = site,
                activity = "playing",
                mode = mode ?: "game",
                opponent = opp,
                opponentRating = oppRating,
                materialDiff = material,
                result = result,
                startedAt = gameStartedAt,
            )
        }

        gameStartedAt = null
        return PresencePayload(site = site, activity = "browsing")
    }
}
