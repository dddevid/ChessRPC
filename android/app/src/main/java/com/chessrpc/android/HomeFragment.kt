package com.chessrpc.android

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton

class HomeFragment : Fragment(R.layout.fragment_home), RefreshableTab {

    private var tvConnPill: TextView? = null
    private var alertCard: LinearLayout? = null
    private var tvAlertTitle: TextView? = null
    private var tvAlertBody: TextView? = null
    private var btnAlertFix: MaterialButton? = null

    private var tvDiscordHeader: TextView? = null
    private var tvLiveTitle: TextView? = null
    private var tvLiveDetails: TextView? = null
    private var tvLiveState: TextView? = null
    private var tvLiveElapsed: TextView? = null
    private var layoutQuickApps: LinearLayout? = null
    private var btnOpenChessCom: MaterialButton? = null
    private var spacerApps: View? = null
    private var btnOpenLichess: MaterialButton? = null

    private var tvServiceTitle: TextView? = null
    private var tvServiceSub: TextView? = null
    private var btnToggleService: MaterialButton? = null

    private var currentFix: FixAction = FixAction.NONE
    private var lichessPkg: String? = null

    private val handler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            updateElapsedTimer()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        tvConnPill = view.findViewById(R.id.tvHomeConnPill)
        alertCard = view.findViewById(R.id.homeAlertCard)
        tvAlertTitle = view.findViewById(R.id.tvHomeAlertTitle)
        tvAlertBody = view.findViewById(R.id.tvHomeAlertBody)
        btnAlertFix = view.findViewById(R.id.btnHomeAlertFix)

        tvDiscordHeader = view.findViewById(R.id.tvDiscordHeader)
        tvLiveTitle = view.findViewById(R.id.tvLiveTitle)
        tvLiveDetails = view.findViewById(R.id.tvLiveDetails)
        tvLiveState = view.findViewById(R.id.tvLiveState)
        tvLiveElapsed = view.findViewById(R.id.tvLiveElapsed)
        layoutQuickApps = view.findViewById(R.id.layoutQuickApps)
        btnOpenChessCom = view.findViewById(R.id.btnHomeOpenChessCom)
        spacerApps = view.findViewById(R.id.spacerHomeApps)
        btnOpenLichess = view.findViewById(R.id.btnHomeOpenLichess)

        tvServiceTitle = view.findViewById(R.id.tvServiceStateTitle)
        tvServiceSub = view.findViewById(R.id.tvServiceStateSub)
        btnToggleService = view.findViewById(R.id.btnHomeToggleService)

        UiMotion.attachPressFeedback(btnAlertFix!!, btnOpenChessCom!!, btnOpenLichess!!, btnToggleService!!)

        btnAlertFix?.setOnClickListener {
            UiMotion.hapticTap(it)
            (activity as? MainActivity)?.executeFixAction(currentFix)
        }

        btnOpenChessCom?.setOnClickListener {
            UiMotion.hapticTap(it)
            launchApp("com.chess")
        }

        btnOpenLichess?.setOnClickListener {
            UiMotion.hapticTap(it)
            lichessPkg?.let { pkg -> launchApp(pkg) }
        }

        btnToggleService?.setOnClickListener {
            UiMotion.hapticTap(it)
            val ctx = context ?: return@setOnClickListener
            if (ChessRpcService.isRunning) {
                ChessRpcService.stopService(ctx)
            } else {
                if (ChessRpcService.getSavedToken(ctx).isEmpty()) {
                    (activity as? MainActivity)?.selectDiagnosticsTab()
                } else {
                    ChessRpcService.startService(ctx)
                }
            }
        }

        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        handler.post(clockTick)
        refreshUi()
    }

    override fun onPause() {
        handler.removeCallbacks(clockTick)
        super.onPause()
    }

    private fun launchApp(pkg: String) {
        val ctx = context ?: return
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            startActivity(intent)
        } else {
            Toast.makeText(ctx, getString(R.string.toast_app_not_found), Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateElapsedTimer() {
        val start = ChessRpcService.currentActivity?.startTimestamp
        if (start != null && start > 0L) {
            val sec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
            val mins = sec / 60L
            val rem = sec % 60L
            tvLiveElapsed?.text = String.format("%02d:%02d", mins, rem)
            tvLiveElapsed?.visibility = View.VISIBLE
        } else {
            tvLiveElapsed?.visibility = View.GONE
        }
    }

    override fun refreshUi() {
        val ctx = context ?: return
        val host = activity as? MainActivity
        val health = SetupDiagnostics.inspect(ctx)
        lichessPkg = health.lichessPackage

        when (ChessRpcService.gatewayStatus) {
            "connected" -> {
                tvConnPill?.visibility = View.VISIBLE
                tvConnPill?.text = ChessRpcService.getSavedUsername(ctx)
                    ?: ctx.getString(R.string.home_pill_connected)
                tvConnPill?.setTextColor(ctx.getColor(R.color.status_ok))
            }
            "connecting" -> {
                tvConnPill?.visibility = View.VISIBLE
                tvConnPill?.text = ctx.getString(R.string.home_pill_connecting)
                tvConnPill?.setTextColor(ctx.getColor(R.color.ink_secondary))
            }
            "error" -> {
                tvConnPill?.visibility = View.VISIBLE
                tvConnPill?.text = ctx.getString(R.string.home_pill_error)
                tvConnPill?.setTextColor(ctx.getColor(R.color.status_err))
            }
            else -> tvConnPill?.visibility = View.GONE
        }

        val topIssue = SetupDiagnostics.topIssue(ctx, host?.lastAuthError)
        if (topIssue != null) {
            currentFix = topIssue.action
            val isErr = topIssue.status == CheckStatus.ERROR
            alertCard?.setBackgroundResource(if (isErr) R.drawable.bg_card_err else R.drawable.bg_card_warn)
            tvAlertTitle?.setTextColor(ctx.getColor(if (isErr) R.color.status_err else R.color.status_warn))
            tvAlertTitle?.text = topIssue.title
            tvAlertBody?.text = topIssue.detail
            if (topIssue.actionLabel != null && topIssue.action != FixAction.NONE) {
                btnAlertFix?.visibility = View.VISIBLE
                btnAlertFix?.text = topIssue.actionLabel
            } else {
                btnAlertFix?.visibility = View.GONE
            }
            alertCard?.visibility = View.VISIBLE
        } else {
            currentFix = FixAction.NONE
            alertCard?.visibility = View.GONE
        }

        val act = ChessRpcService.currentActivity
        if (act != null) {
            tvDiscordHeader?.text = ctx.getString(R.string.onb_preview_playing)
            tvLiveTitle?.text = act.name
            tvLiveDetails?.text = act.details
            tvLiveState?.text = act.state
            tvLiveState?.visibility = View.VISIBLE
        } else {
            tvDiscordHeader?.text = ctx.getString(R.string.home_discord_header)
            tvLiveTitle?.text = ctx.getString(
                if (ChessRpcService.isRunning) R.string.home_live_waiting else R.string.home_live_none
            )
            tvLiveDetails?.text = ctx.getString(R.string.home_live_sub)
            tvLiveState?.visibility = View.GONE
        }
        updateElapsedTimer()

        btnOpenChessCom?.visibility = if (health.hasChessComApp) View.VISIBLE else View.GONE
        btnOpenLichess?.visibility = if (health.hasLichessApp) View.VISIBLE else View.GONE
        spacerApps?.visibility = if (health.hasChessComApp && health.hasLichessApp) View.VISIBLE else View.GONE
        layoutQuickApps?.visibility = if (health.hasChessComApp || health.hasLichessApp) View.VISIBLE else View.GONE

        val running = ChessRpcService.isRunning
        val user = ChessRpcService.getSavedUsername(ctx)
        tvServiceTitle?.text = ctx.getString(
            if (running) R.string.home_service_active else R.string.home_service_paused
        )
        tvServiceSub?.text = if (running) {
            if (user != null) {
                ctx.getString(R.string.home_service_sub_active_user, user)
            } else {
                ctx.getString(R.string.home_service_sub_active)
            }
        } else {
            ctx.getString(R.string.home_service_sub_paused)
        }
        btnToggleService?.text = ctx.getString(
            if (running) R.string.home_btn_pause else R.string.home_btn_start
        )
    }
}
