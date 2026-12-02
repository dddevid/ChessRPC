package com.chessrpc.android

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.google.android.material.bottomnavigation.BottomNavigationView

interface RefreshableTab {
    fun refreshUi()
}

class MainActivity : AppCompatActivity() {

    private lateinit var bottomNav: BottomNavigationView
    private var remoteAuth: DiscordRemoteAuth? = null
    @Volatile var lastAuthError: String? = null
        private set

    private val notifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) UiMotion.hapticConfirm(bottomNav)
        refreshAll()
    }

    private val webLoginLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val token = result.data?.getStringExtra(DiscordLoginActivity.EXTRA_TOKEN).orEmpty()
            if (token.isNotEmpty()) {
                lastAuthError = null
                ChessRpcService.onTokenReceivedFromAuth(applicationContext, token)
                if (!ChessRpcService.isRunning) {
                    ChessRpcService.startService(this)
                }
                UiMotion.hapticConfirm(bottomNav)
                Toast.makeText(this, getString(R.string.toast_account_linked), Toast.LENGTH_SHORT).show()
                refreshAll()
            }
        }
    }

    private val serviceListener: () -> Unit = {
        runOnUiThread { refreshAll() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!ChessRpcService.isOnboardingDone(this)) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_main)

        val root = findViewById<LinearLayout>(R.id.mainRoot)
        bottomNav = findViewById(R.id.bottomNav)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, 0)
            bottomNav.setPadding(0, 0, 0, bars.bottom)
            insets
        }

        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> showTab(HomeFragment(), "home")
                R.id.nav_diagnostics -> showTab(DiagnosticsFragment(), "diagnostics")
                R.id.nav_settings -> showTab(SettingsFragment(), "settings")
                else -> false
            }
        }

        if (savedInstanceState == null) {
            showTab(HomeFragment(), "home")
        }
    }

    override fun onResume() {
        super.onResume()
        ChessRpcService.addListener(serviceListener)
        refreshAll()
    }

    override fun onPause() {
        ChessRpcService.removeListener(serviceListener)
        super.onPause()
    }

    override fun onDestroy() {
        remoteAuth?.stop()
        remoteAuth = null
        super.onDestroy()
    }

    private fun showTab(fragment: Fragment, tag: String): Boolean {
        val current = supportFragmentManager.findFragmentById(R.id.mainFragmentContainer)
        if (current?.tag == tag) return true

        supportFragmentManager.beginTransaction()
            .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
            .replace(R.id.mainFragmentContainer, fragment, tag)
            .commit()
        return true
    }

    fun selectDiagnosticsTab() {
        bottomNav.selectedItemId = R.id.nav_diagnostics
    }

    fun refreshAll() {
        updateDiagnosticsBadge()
        val current = supportFragmentManager.findFragmentById(R.id.mainFragmentContainer)
        if (current is RefreshableTab && current.isAdded) {
            current.refreshUi()
        }
    }

    private fun updateDiagnosticsBadge() {
        val count = SetupDiagnostics.problemCount(this)
        if (count > 0) {
            val badge = bottomNav.getOrCreateBadge(R.id.nav_diagnostics)
            badge.isVisible = true
            badge.number = count
            badge.backgroundColor = getColor(R.color.status_warn)
            badge.badgeTextColor = getColor(R.color.accent_on_primary)
        } else {
            bottomNav.removeBadge(R.id.nav_diagnostics)
        }
    }

    fun executeFixAction(action: FixAction) {
        when (action) {
            FixAction.RETRY_CONNECTION, FixAction.START_SERVICE -> {
                ChessRpcService.startService(this)
                refreshAll()
            }
            FixAction.LOGIN_DISCORD_APP -> startDiscordAppLogin()
            FixAction.LOGIN_DISCORD_WEB -> startDiscordWebLogin()
            FixAction.ENABLE_ACCESSIBILITY -> {
                Toast.makeText(
                    this,
                    getString(R.string.toast_acc_hint),
                    Toast.LENGTH_LONG,
                ).show()
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            FixAction.OPEN_RESTRICTED_GUIDE -> RestrictedSettingsBottomSheet.show(this)
            FixAction.ALLOW_NOTIFICATIONS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            FixAction.IGNORE_BATTERY_OPT -> requestIgnoreBatteryOpt()
            FixAction.NONE -> {}
        }
    }

    fun startDiscordAppLogin() {
        remoteAuth?.stop()
        lastAuthError = null
        if (!ChessRpcService.isRunning) {
            ChessRpcService.startService(this)
        }
        Toast.makeText(this, getString(R.string.toast_confirm_discord), Toast.LENGTH_SHORT).show()
        remoteAuth = DiscordRemoteAuth(
            onAuthUrlReady = { url ->
                runOnUiThread {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
            },
            onTokenCaptured = { token ->
                lastAuthError = null
                ChessRpcService.onTokenReceivedFromAuth(applicationContext, token)
                runOnUiThread {
                    UiMotion.hapticConfirm(bottomNav)
                    Toast.makeText(this, getString(R.string.toast_account_linked), Toast.LENGTH_SHORT).show()
                    refreshAll()
                }
            },
            onError = { err ->
                lastAuthError = err
                ChessRpcService.logInfo("Login Discord: $err")
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.toast_login_failed, err), Toast.LENGTH_LONG).show()
                    refreshAll()
                }
            },
            onLog = { msg -> ChessRpcService.logInfo(msg) },
        ).also { it.start() }
    }

    fun startDiscordWebLogin() {
        webLoginLauncher.launch(Intent(this, DiscordLoginActivity::class.java))
    }

    fun openOnboarding() {
        startActivity(Intent(this, OnboardingActivity::class.java))
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOpt() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }
}
