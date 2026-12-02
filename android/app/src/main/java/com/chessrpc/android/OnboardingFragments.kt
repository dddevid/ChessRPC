package com.chessrpc.android

import android.os.Bundle
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton

class OnbWelcomeFragment : Fragment(R.layout.fragment_onb_welcome) {

    private var animated = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val heroCard = view.findViewById<View>(R.id.welcomeHeroCard)
        val textBlock = view.findViewById<View>(R.id.welcomeTextBlock)
        val btnStart = view.findViewById<MaterialButton>(R.id.btnWelcomeStart)

        UiMotion.attachPressFeedback(btnStart)
        btnStart.setOnClickListener {
            UiMotion.hapticTap(it)
            (activity as? OnboardingActivity)?.goNext()
        }

        if (!animated) {
            animated = true
            val easeOut = PathInterpolator(0.23f, 1f, 0.32f, 1f)
            val dp = resources.displayMetrics.density

            heroCard.alpha = 0f
            heroCard.translationY = 12 * dp
            heroCard.scaleX = 0.96f
            heroCard.scaleY = 0.96f
            heroCard.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(320L)
                .setInterpolator(easeOut)
                .start()

            textBlock.alpha = 0f
            textBlock.translationY = 8 * dp
            textBlock.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(60L)
                .setDuration(260L)
                .setInterpolator(easeOut)
                .start()

            btnStart.alpha = 0f
            btnStart.translationY = 6 * dp
            btnStart.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(110L)
                .setDuration(240L)
                .setInterpolator(easeOut)
                .start()
        }
    }
}

class OnbDiscordFragment : Fragment(R.layout.fragment_onb_discord), RefreshableOnboardingPage {

    private var subtitle: TextView? = null
    private var statusCard: LinearLayout? = null
    private var statusTitle: TextView? = null
    private var statusBody: TextView? = null
    private var btnApp: MaterialButton? = null
    private var btnWeb: MaterialButton? = null
    private var btnContinue: MaterialButton? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        subtitle = view.findViewById(R.id.tvOnbDiscordSubtitle)
        statusCard = view.findViewById(R.id.cardOnbDiscordStatus)
        statusTitle = view.findViewById(R.id.tvOnbDiscordStateTitle)
        statusBody = view.findViewById(R.id.tvOnbDiscordStateBody)
        btnApp = view.findViewById(R.id.btnOnbDiscordApp)
        btnWeb = view.findViewById(R.id.btnOnbDiscordWeb)
        btnContinue = view.findViewById(R.id.btnOnbDiscordContinue)

        UiMotion.attachPressFeedback(btnApp!!, btnWeb!!, btnContinue!!)

        btnApp?.setOnClickListener {
            UiMotion.hapticTap(it)
            (activity as? OnboardingActivity)?.startDiscordAppLogin()
        }

        btnWeb?.setOnClickListener {
            UiMotion.hapticTap(it)
            (activity as? OnboardingActivity)?.startDiscordWebLogin()
        }

        btnContinue?.setOnClickListener {
            UiMotion.hapticTap(it)
            (activity as? OnboardingActivity)?.goNext()
        }

        refreshState()
    }

    override fun refreshState() {
        val ctx = context ?: return
        val host = activity as? OnboardingActivity ?: return
        val health = SetupDiagnostics.inspect(ctx)
        val hasToken = ChessRpcService.getSavedToken(ctx).isNotEmpty()
        val user = ChessRpcService.getSavedUsername(ctx)

        btnApp?.visibility = if (health.hasDiscordApp && !hasToken) View.VISIBLE else View.GONE
        btnApp?.isEnabled = !host.authInProgress
        btnApp?.text = ctx.getString(
            if (host.authInProgress) R.string.onb_discord_btn_opening else R.string.onb_discord_btn_app
        )

        subtitle?.text = ctx.getString(
            if (health.hasDiscordApp) R.string.onb_discord_sub_app else R.string.onb_discord_sub_web
        )

        when {
            !health.hasInternet -> {
                statusCard?.visibility = View.VISIBLE
                statusCard?.setBackgroundResource(R.drawable.bg_card_err)
                statusTitle?.setTextColor(ctx.getColor(R.color.status_err))
                statusTitle?.text = ctx.getString(R.string.onb_net_err_title)
                statusBody?.text = ctx.getString(R.string.onb_net_err_body)
            }
            host.lastAuthError != null && !hasToken -> {
                statusCard?.visibility = View.VISIBLE
                statusCard?.setBackgroundResource(R.drawable.bg_card_err)
                statusTitle?.setTextColor(ctx.getColor(R.color.status_err))
                statusTitle?.text = ctx.getString(R.string.onb_discord_err_title)
                statusBody?.text = ctx.getString(R.string.onb_discord_err_body, host.lastAuthError)
            }
            hasToken -> {
                statusCard?.visibility = View.VISIBLE
                statusCard?.setBackgroundResource(R.drawable.bg_card_active)
                statusTitle?.setTextColor(ctx.getColor(R.color.status_ok))
                statusTitle?.text = if (user != null) {
                    ctx.getString(R.string.onb_discord_connected_as, user)
                } else {
                    ctx.getString(R.string.onb_discord_connected_generic)
                }
                statusBody?.text = ctx.getString(R.string.onb_discord_connected_body)
            }
            host.authInProgress -> {
                statusCard?.visibility = View.VISIBLE
                statusCard?.setBackgroundResource(R.drawable.bg_card_surface)
                statusTitle?.setTextColor(ctx.getColor(R.color.ink_primary))
                statusTitle?.text = ctx.getString(R.string.onb_discord_waiting_title)
                statusBody?.text = ctx.getString(R.string.onb_discord_waiting_body)
            }
            else -> {
                statusCard?.visibility = View.GONE
            }
        }

        btnWeb?.text = ctx.getString(
            if (hasToken) R.string.onb_discord_btn_switch else R.string.onb_discord_btn_web
        )
        btnContinue?.visibility = if (hasToken) View.VISIBLE else View.GONE
    }
}

class OnbPermissionsFragment : Fragment(R.layout.fragment_onb_permissions), RefreshableOnboardingPage {

    private var tvNotif: TextView? = null
    private var btnNotif: MaterialButton? = null
    private var tvAcc: TextView? = null
    private var btnAcc: MaterialButton? = null
    private var btnRestricted: MaterialButton? = null
    private var tvBattery: TextView? = null
    private var btnBattery: MaterialButton? = null
    private var btnContinue: MaterialButton? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        tvNotif = view.findViewById(R.id.tvOnbNotifStatus)
        btnNotif = view.findViewById(R.id.btnOnbNotif)
        tvAcc = view.findViewById(R.id.tvOnbAccStatus)
        btnAcc = view.findViewById(R.id.btnOnbAcc)
        btnRestricted = view.findViewById(R.id.btnOnbRestrictedHelp)
        tvBattery = view.findViewById(R.id.tvOnbBatteryStatus)
        btnBattery = view.findViewById(R.id.btnOnbBattery)
        btnContinue = view.findViewById(R.id.btnOnbPermContinue)

        UiMotion.attachPressFeedback(btnNotif!!, btnAcc!!, btnBattery!!, btnContinue!!)

        btnNotif?.setOnClickListener {
            UiMotion.hapticTap(it)
            (activity as? OnboardingActivity)?.requestNotifications()
        }

        btnAcc?.setOnClickListener {
            UiMotion.hapticTap(it)
            (activity as? OnboardingActivity)?.openAccessibilitySettings()
        }

        btnRestricted?.setOnClickListener {
            UiMotion.hapticTap(it)
            context?.let { c -> RestrictedSettingsBottomSheet.show(c) }
        }

        btnBattery?.setOnClickListener {
            UiMotion.hapticTap(it)
            (activity as? OnboardingActivity)?.requestIgnoreBatteryOpt()
        }

        btnContinue?.setOnClickListener {
            UiMotion.hapticTap(it)
            (activity as? OnboardingActivity)?.goNext()
        }

        refreshState()
    }

    override fun refreshState() {
        val ctx = context ?: return
        val health = SetupDiagnostics.inspect(ctx)

        tvNotif?.text = ctx.getString(
            if (health.hasNotifications) R.string.onb_perm_notif_ok else R.string.onb_perm_notif_pending
        )
        tvNotif?.setTextColor(ctx.getColor(if (health.hasNotifications) R.color.status_ok else R.color.ink_secondary))
        btnNotif?.isEnabled = !health.hasNotifications
        btnNotif?.text = ctx.getString(
            if (health.hasNotifications) R.string.onb_perm_notif_btn_ok else R.string.onb_perm_notif_btn_allow
        )

        tvAcc?.text = ctx.getString(
            if (health.hasAccessibility) R.string.onb_perm_acc_ok else R.string.onb_perm_acc_pending
        )
        tvAcc?.setTextColor(ctx.getColor(if (health.hasAccessibility) R.color.status_ok else R.color.ink_secondary))
        btnAcc?.isEnabled = !health.hasAccessibility
        btnAcc?.text = ctx.getString(
            if (health.hasAccessibility) R.string.onb_perm_acc_btn_ok else R.string.onb_perm_acc_btn_enable
        )
        btnRestricted?.visibility = if (health.hasAccessibility) View.GONE else View.VISIBLE

        tvBattery?.text = ctx.getString(
            if (health.ignoresBatteryOpt) R.string.onb_perm_battery_ok else R.string.onb_perm_battery_pending
        )
        tvBattery?.setTextColor(ctx.getColor(if (health.ignoresBatteryOpt) R.color.status_ok else R.color.ink_secondary))
        btnBattery?.isEnabled = !health.ignoresBatteryOpt
        btnBattery?.text = ctx.getString(
            if (health.ignoresBatteryOpt) R.string.onb_perm_battery_btn_ok else R.string.onb_perm_battery_btn
        )

        val requiredOk = health.hasNotifications && health.hasAccessibility
        btnContinue?.text = ctx.getString(
            if (requiredOk) R.string.action_continue else R.string.action_continue_anyway
        )
    }
}

class OnbReadyFragment : Fragment(R.layout.fragment_onb_ready), RefreshableOnboardingPage {

    private var tvDiscord: TextView? = null
    private var tvPerms: TextView? = null
    private var tvApps: TextView? = null
    private var btnFinish: MaterialButton? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        tvDiscord = view.findViewById(R.id.tvReadyDiscord)
        tvPerms = view.findViewById(R.id.tvReadyPermissions)
        tvApps = view.findViewById(R.id.tvReadyApps)
        btnFinish = view.findViewById(R.id.btnOnbFinish)

        UiMotion.attachPressFeedback(btnFinish!!)
        btnFinish?.setOnClickListener {
            UiMotion.hapticConfirm(it)
            (activity as? OnboardingActivity)?.finishOnboarding(startServiceNow = true)
        }

        refreshState()
    }

    override fun refreshState() {
        val ctx = context ?: return
        val health = SetupDiagnostics.inspect(ctx)
        val hasToken = ChessRpcService.getSavedToken(ctx).isNotEmpty()
        val user = ChessRpcService.getSavedUsername(ctx)

        tvDiscord?.text = if (hasToken) {
            if (user != null) {
                ctx.getString(R.string.onb_ready_discord_ok, user)
            } else {
                ctx.getString(R.string.onb_ready_discord_ok_generic)
            }
        } else {
            ctx.getString(R.string.onb_ready_discord_missing)
        }
        tvDiscord?.setTextColor(ctx.getColor(if (hasToken) R.color.status_ok else R.color.status_warn))

        val permsOk = health.hasNotifications && health.hasAccessibility
        tvPerms?.text = ctx.getString(
            if (permsOk) R.string.onb_ready_perms_ok else R.string.onb_ready_perms_missing
        )
        tvPerms?.setTextColor(ctx.getColor(if (permsOk) R.color.status_ok else R.color.status_warn))

        val apps = buildList {
            if (health.hasChessComApp) add("Chess.com")
            if (health.hasLichessApp) add("Lichess")
        }
        tvApps?.text = if (apps.isNotEmpty()) {
            ctx.getString(R.string.onb_ready_apps_found, apps.joinToString(", "))
        } else {
            ctx.getString(R.string.onb_ready_apps_none)
        }
    }
}
