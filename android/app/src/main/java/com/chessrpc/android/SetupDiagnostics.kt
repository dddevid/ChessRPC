package com.chessrpc.android

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import androidx.core.content.ContextCompat

enum class CheckStatus { OK, WARNING, ERROR }

enum class FixAction {
    NONE,
    RETRY_CONNECTION,
    LOGIN_DISCORD_APP,
    LOGIN_DISCORD_WEB,
    ENABLE_ACCESSIBILITY,
    OPEN_RESTRICTED_GUIDE,
    ALLOW_NOTIFICATIONS,
    IGNORE_BATTERY_OPT,
    START_SERVICE,
}

data class DiagnosticCheck(
    val id: String,
    val title: String,
    val badge: String,
    val detail: String,
    val status: CheckStatus,
    val actionLabel: String? = null,
    val action: FixAction = FixAction.NONE,
    val secondaryLabel: String? = null,
    val secondaryAction: FixAction = FixAction.NONE,
)

data class SystemHealth(
    val hasInternet: Boolean,
    val hasDiscordApp: Boolean,
    val hasChessComApp: Boolean,
    val hasLichessApp: Boolean,
    val lichessPackage: String?,
    val hasNotifications: Boolean,
    val hasAccessibility: Boolean,
    val ignoresBatteryOpt: Boolean,
)

object SetupDiagnostics {

    fun inspect(context: Context): SystemHealth {
        val lichessPkg = when {
            isPackageInstalled(context, "org.lichess.mobileV2") -> "org.lichess.mobileV2"
            isPackageInstalled(context, "org.lichess.mobileapp") -> "org.lichess.mobileapp"
            else -> null
        }

        return SystemHealth(
            hasInternet = checkInternet(context),
            hasDiscordApp = isPackageInstalled(context, "com.discord"),
            hasChessComApp = isPackageInstalled(context, "com.chess"),
            hasLichessApp = lichessPkg != null,
            lichessPackage = lichessPkg,
            hasNotifications = checkNotifications(context),
            hasAccessibility = checkAccessibility(context),
            ignoresBatteryOpt = checkBatteryOpt(context),
        )
    }

    fun allChecks(
        context: Context,
        health: SystemHealth = inspect(context),
        lastAuthError: String? = null,
    ): List<DiagnosticCheck> {
        val hasToken = ChessRpcService.getSavedToken(context).isNotEmpty()
        val running = ChessRpcService.isRunning
        val gwStatus = ChessRpcService.gatewayStatus
        val gwError = ChessRpcService.gatewayError
        val user = ChessRpcService.getSavedUsername(context)

        val list = mutableListOf<DiagnosticCheck>()

        list += if (health.hasInternet) {
            DiagnosticCheck(
                id = "network",
                title = context.getString(R.string.chk_net_title),
                badge = context.getString(R.string.chk_net_ok_badge),
                detail = context.getString(R.string.chk_net_ok_detail),
                status = CheckStatus.OK,
            )
        } else {
            DiagnosticCheck(
                id = "network",
                title = context.getString(R.string.chk_net_title),
                badge = context.getString(R.string.chk_net_err_badge),
                detail = context.getString(R.string.chk_net_err_detail),
                status = CheckStatus.ERROR,
                actionLabel = context.getString(R.string.chk_net_retry),
                action = FixAction.RETRY_CONNECTION,
            )
        }

        val tokenInvalid = gwStatus == "error" &&
            gwError?.contains("non valido", ignoreCase = true) == true
        val loginAction = if (health.hasDiscordApp) FixAction.LOGIN_DISCORD_APP else FixAction.LOGIN_DISCORD_WEB
        val loginLabel = if (health.hasDiscordApp) {
            context.getString(R.string.onb_discord_btn_app)
        } else {
            context.getString(R.string.onb_discord_btn_web)
        }

        list += when {
            !hasToken -> DiagnosticCheck(
                id = "discord",
                title = context.getString(R.string.chk_discord_title),
                badge = context.getString(R.string.chk_discord_missing_badge),
                detail = lastAuthError?.let { "$it." }
                    ?: context.getString(R.string.chk_discord_missing_detail),
                status = CheckStatus.ERROR,
                actionLabel = loginLabel,
                action = loginAction,
            )
            tokenInvalid -> DiagnosticCheck(
                id = "discord",
                title = context.getString(R.string.chk_discord_title),
                badge = context.getString(R.string.chk_discord_expired_badge),
                detail = context.getString(R.string.chk_discord_expired_detail),
                status = CheckStatus.ERROR,
                actionLabel = loginLabel,
                action = loginAction,
            )
            gwStatus == "error" -> DiagnosticCheck(
                id = "discord",
                title = context.getString(R.string.chk_discord_title),
                badge = context.getString(R.string.chk_discord_err_badge),
                detail = gwError ?: context.getString(R.string.chk_discord_err_detail),
                status = CheckStatus.ERROR,
                actionLabel = context.getString(R.string.chk_discord_reconnect),
                action = FixAction.RETRY_CONNECTION,
            )
            !running -> DiagnosticCheck(
                id = "discord",
                title = context.getString(R.string.chk_discord_service_title),
                badge = context.getString(R.string.chk_discord_paused_badge),
                detail = context.getString(
                    R.string.chk_discord_paused_detail,
                    user?.let { " ($it)" } ?: "",
                ),
                status = CheckStatus.WARNING,
                actionLabel = context.getString(R.string.home_btn_start),
                action = FixAction.START_SERVICE,
            )
            gwStatus == "connected" -> DiagnosticCheck(
                id = "discord",
                title = context.getString(R.string.chk_discord_title),
                badge = context.getString(R.string.chk_discord_ok_badge),
                detail = context.getString(R.string.chk_discord_ok_detail, user ?: "Discord"),
                status = CheckStatus.OK,
            )
            else -> DiagnosticCheck(
                id = "discord",
                title = context.getString(R.string.chk_discord_title),
                badge = context.getString(R.string.chk_discord_conn_badge),
                detail = context.getString(R.string.chk_discord_conn_detail),
                status = CheckStatus.WARNING,
            )
        }

        list += if (health.hasAccessibility) {
            DiagnosticCheck(
                id = "accessibility",
                title = context.getString(R.string.chk_acc_title),
                badge = context.getString(R.string.chk_acc_ok_badge),
                detail = context.getString(R.string.chk_acc_ok_detail),
                status = CheckStatus.OK,
            )
        } else {
            DiagnosticCheck(
                id = "accessibility",
                title = context.getString(R.string.chk_acc_title),
                badge = context.getString(R.string.chk_acc_err_badge),
                detail = context.getString(R.string.chk_acc_err_detail),
                status = CheckStatus.ERROR,
                actionLabel = context.getString(R.string.chk_acc_open),
                action = FixAction.ENABLE_ACCESSIBILITY,
                secondaryLabel = context.getString(R.string.chk_acc_restricted),
                secondaryAction = FixAction.OPEN_RESTRICTED_GUIDE,
            )
        }

        list += when {
            !health.hasNotifications -> DiagnosticCheck(
                id = "background",
                title = context.getString(R.string.chk_bg_title),
                badge = context.getString(R.string.chk_bg_notif_badge),
                detail = context.getString(R.string.chk_bg_notif_detail),
                status = CheckStatus.WARNING,
                actionLabel = context.getString(R.string.chk_bg_notif_btn),
                action = FixAction.ALLOW_NOTIFICATIONS,
            )
            !health.ignoresBatteryOpt -> DiagnosticCheck(
                id = "background",
                title = context.getString(R.string.chk_bg_title),
                badge = context.getString(R.string.chk_bg_bat_badge),
                detail = context.getString(R.string.chk_bg_bat_detail),
                status = CheckStatus.WARNING,
                actionLabel = context.getString(R.string.chk_bg_bat_btn),
                action = FixAction.IGNORE_BATTERY_OPT,
            )
            else -> DiagnosticCheck(
                id = "background",
                title = context.getString(R.string.chk_bg_title),
                badge = context.getString(R.string.chk_bg_ok_badge),
                detail = context.getString(R.string.chk_bg_ok_detail),
                status = CheckStatus.OK,
            )
        }

        val foundApps = buildList {
            if (health.hasChessComApp) add("Chess.com")
            if (health.hasLichessApp) add("Lichess")
        }
        list += if (foundApps.isNotEmpty()) {
            DiagnosticCheck(
                id = "chess_apps",
                title = context.getString(R.string.chk_apps_title),
                badge = context.getString(R.string.chk_apps_ok_badge, foundApps.size),
                detail = context.getString(R.string.chk_apps_ok_detail, foundApps.joinToString(", ")),
                status = CheckStatus.OK,
            )
        } else {
            DiagnosticCheck(
                id = "chess_apps",
                title = context.getString(R.string.chk_apps_title),
                badge = context.getString(R.string.chk_apps_none_badge),
                detail = context.getString(R.string.chk_apps_none_detail),
                status = CheckStatus.WARNING,
            )
        }

        return list
    }

    fun topIssue(context: Context, lastAuthError: String? = null): DiagnosticCheck? {
        val checks = allChecks(context, inspect(context), lastAuthError)
        return checks.firstOrNull { it.status == CheckStatus.ERROR }
            ?: checks.firstOrNull {
                it.status == CheckStatus.WARNING &&
                    (it.id != "discord" || it.action == FixAction.START_SERVICE)
            }
    }

    fun problemCount(context: Context): Int {
        return allChecks(context).count {
            it.status == CheckStatus.ERROR ||
                (it.status == CheckStatus.WARNING && !(it.id == "discord" && it.action == FixAction.NONE))
        }
    }

    private fun isPackageInstalled(context: Context, pkg: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(pkg, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun checkInternet(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun checkNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkAccessibility(context: Context): Boolean {
        val expected = ComponentName(context, ChessAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    private fun checkBatteryOpt(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }
}
