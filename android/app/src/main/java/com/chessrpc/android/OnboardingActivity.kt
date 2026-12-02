package com.chessrpc.android

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.button.MaterialButton

class OnboardingActivity : AppCompatActivity() {

    private lateinit var pager: ViewPager2
    private lateinit var btnBack: ImageButton
    private lateinit var btnSkip: MaterialButton
    private lateinit var indicators: List<View>

    private var remoteAuth: DiscordRemoteAuth? = null
    @Volatile var authInProgress: Boolean = false
        private set
    @Volatile var lastAuthError: String? = null
        private set

    private val notifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) UiMotion.hapticConfirm(pager)
        notifyPagesRefresh()
    }

    private val webLoginLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val token = result.data?.getStringExtra(DiscordLoginActivity.EXTRA_TOKEN).orEmpty()
            if (token.isNotEmpty()) {
                lastAuthError = null
                ChessRpcService.onTokenReceivedFromAuth(applicationContext, token)
                UiMotion.hapticConfirm(pager)
                notifyPagesRefresh()
                if (pager.currentItem == 1) {
                    pager.setCurrentItem(2, true)
                }
            }
        }
    }

    private val serviceListener: () -> Unit = {
        runOnUiThread { notifyPagesRefresh() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding)

        val root = findViewById<LinearLayout>(R.id.onbRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        pager = findViewById(R.id.onbPager)
        btnBack = findViewById(R.id.btnOnbBack)
        btnSkip = findViewById(R.id.btnOnbSkip)
        indicators = listOf(
            findViewById(R.id.ind0),
            findViewById(R.id.ind1),
            findViewById(R.id.ind2),
            findViewById(R.id.ind3),
        )

        pager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount(): Int = 4
            override fun createFragment(position: Int): Fragment = when (position) {
                0 -> OnbWelcomeFragment()
                1 -> OnbDiscordFragment()
                2 -> OnbPermissionsFragment()
                else -> OnbReadyFragment()
            }
        }
        pager.offscreenPageLimit = 3

        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateChrome(position)
                notifyPagesRefresh()
            }
        })

        btnBack.setOnClickListener {
            UiMotion.hapticTap(it)
            if (pager.currentItem > 0) {
                pager.setCurrentItem(pager.currentItem - 1, true)
            }
        }

        btnSkip.setOnClickListener {
            UiMotion.hapticTap(it)
            finishOnboarding(startServiceNow = ChessRpcService.getSavedToken(this).isNotEmpty())
        }

        updateChrome(0)
    }

    override fun onResume() {
        super.onResume()
        ChessRpcService.addListener(serviceListener)
        notifyPagesRefresh()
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

    private fun updateChrome(position: Int) {
        btnBack.visibility = if (position > 0) View.VISIBLE else View.INVISIBLE
        btnSkip.visibility = if (position < 3) View.VISIBLE else View.INVISIBLE

        val dp = resources.displayMetrics.density
        indicators.forEachIndexed { idx, view ->
            val active = idx == position
            view.setBackgroundResource(if (active) R.drawable.bg_pill_active else R.drawable.bg_pill_idle)
            val lp = view.layoutParams as ViewGroup.MarginLayoutParams
            lp.width = ((if (active) 24 else 8) * dp).toInt()
            view.layoutParams = lp
        }
    }

    fun goNext() {
        if (pager.currentItem < 3) {
            pager.setCurrentItem(pager.currentItem + 1, true)
        }
    }

    fun startDiscordAppLogin() {
        remoteAuth?.stop()
        lastAuthError = null
        authInProgress = true
        if (!ChessRpcService.isRunning) {
            ChessRpcService.startService(this)
        }
        notifyPagesRefresh()

        remoteAuth = DiscordRemoteAuth(
            onAuthUrlReady = { url ->
                runOnUiThread {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
            },
            onTokenCaptured = { token ->
                authInProgress = false
                lastAuthError = null
                ChessRpcService.onTokenReceivedFromAuth(applicationContext, token)
                runOnUiThread {
                    UiMotion.hapticConfirm(pager)
                    notifyPagesRefresh()
                    if (pager.currentItem == 1) {
                        pager.setCurrentItem(2, true)
                    }
                }
            },
            onError = { err ->
                authInProgress = false
                lastAuthError = err
                ChessRpcService.logInfo("Login Discord: $err")
                runOnUiThread { notifyPagesRefresh() }
            },
            onLog = { msg -> ChessRpcService.logInfo(msg) },
        ).also { it.start() }
    }

    fun startDiscordWebLogin() {
        webLoginLauncher.launch(Intent(this, DiscordLoginActivity::class.java))
    }

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun openAccessibilitySettings() {
        Toast.makeText(
            this,
            getString(R.string.toast_acc_hint),
            Toast.LENGTH_LONG,
        ).show()
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    @SuppressLint("BatteryLife")
    fun requestIgnoreBatteryOpt() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    fun finishOnboarding(startServiceNow: Boolean) {
        ChessRpcService.setOnboardingDone(this, true)
        if (startServiceNow && ChessRpcService.getSavedToken(this).isNotEmpty()) {
            ChessRpcService.startService(this)
        }
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
        )
        finish()
    }

    private fun notifyPagesRefresh() {
        supportFragmentManager.fragments.forEach { frag ->
            if (frag is RefreshableOnboardingPage && frag.isAdded) {
                frag.refreshState()
            }
        }
    }
}

interface RefreshableOnboardingPage {
    fun refreshState()
}
