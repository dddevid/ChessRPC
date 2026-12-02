package com.chessrpc.android

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.fragment.app.Fragment
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.textfield.TextInputEditText

class SettingsFragment : Fragment(R.layout.fragment_settings), RefreshableTab {

    private var tvAccount: TextView? = null
    private var etLichess: TextInputEditText? = null
    private var btnLogout: MaterialButton? = null
    private var toggleLanguage: MaterialButtonToggleGroup? = null
    private var suppressLangCallback = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        tvAccount = view.findViewById(R.id.tvSettingsAccount)
        etLichess = view.findViewById(R.id.etSettingsLichess)
        btnLogout = view.findViewById(R.id.btnSettingsLogout)
        toggleLanguage = view.findViewById(R.id.toggleLanguage)

        val btnChange = view.findViewById<MaterialButton>(R.id.btnSettingsChangeAccount)
        val btnSaveLichess = view.findViewById<MaterialButton>(R.id.btnSaveLichess)
        val btnRerunOnb = view.findViewById<MaterialButton>(R.id.btnRerunOnboarding)
        val btnAdvanced = view.findViewById<MaterialButton>(R.id.btnOpenAdvancedSheet)

        UiMotion.attachPressFeedback(btnChange, btnLogout!!, btnSaveLichess, btnRerunOnb)

        val ctx = requireContext()
        val prefs = ctx.getSharedPreferences(ChessRpcService.PREFS_NAME, Context.MODE_PRIVATE)
        etLichess?.setText(prefs.getString(ChessRpcService.KEY_LICHESS_USER, ""))

        syncLanguageToggle()
        toggleLanguage?.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || suppressLangCallback) return@addOnButtonCheckedListener
            val tag = when (checkedId) {
                R.id.btnLangIt -> "it"
                R.id.btnLangEn -> "en"
                else -> ""
            }
            val locales = if (tag.isEmpty()) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(tag)
            }
            AppCompatDelegate.setApplicationLocales(locales)
        }

        btnChange.setOnClickListener {
            UiMotion.hapticTap(it)
            val host = activity as? MainActivity ?: return@setOnClickListener
            val health = SetupDiagnostics.inspect(ctx)
            if (health.hasDiscordApp) {
                host.startDiscordAppLogin()
            } else {
                host.startDiscordWebLogin()
            }
        }

        btnLogout?.setOnClickListener {
            UiMotion.hapticTap(it)
            ChessRpcService.clearSession(ctx)
            Toast.makeText(ctx, getString(R.string.settings_logged_out), Toast.LENGTH_SHORT).show()
            (activity as? MainActivity)?.refreshAll()
        }

        btnSaveLichess.setOnClickListener {
            UiMotion.hapticConfirm(it)
            val username = etLichess?.text?.toString()?.trim().orEmpty()
            prefs.edit().putString(ChessRpcService.KEY_LICHESS_USER, username).apply()
            Toast.makeText(ctx, getString(R.string.settings_lichess_saved), Toast.LENGTH_SHORT).show()
        }

        btnRerunOnb.setOnClickListener {
            UiMotion.hapticTap(it)
            (activity as? MainActivity)?.openOnboarding()
        }

        btnAdvanced.setOnClickListener {
            UiMotion.hapticTap(it)
            showAdvancedSheet()
        }

        refreshUi()
    }

    private fun syncLanguageToggle() {
        val locales = AppCompatDelegate.getApplicationLocales()
        val targetId = when {
            locales.isEmpty -> R.id.btnLangSystem
            locales[0]?.language == "it" -> R.id.btnLangIt
            locales[0]?.language == "en" -> R.id.btnLangEn
            else -> R.id.btnLangSystem
        }
        suppressLangCallback = true
        toggleLanguage?.check(targetId)
        suppressLangCallback = false
    }

    override fun refreshUi() {
        val ctx = context ?: return
        val hasToken = ChessRpcService.getSavedToken(ctx).isNotEmpty()
        val user = ChessRpcService.getSavedUsername(ctx)

        tvAccount?.text = when {
            !hasToken -> ctx.getString(R.string.settings_account_none)
            user != null -> ctx.getString(R.string.settings_account_connected, user)
            else -> ctx.getString(R.string.settings_account_generic)
        }
        btnLogout?.visibility = if (hasToken) View.VISIBLE else View.GONE
    }

    private fun showAdvancedSheet() {
        val ctx = context ?: return
        val prefs = ctx.getSharedPreferences(ChessRpcService.PREFS_NAME, Context.MODE_PRIVATE)
        val dialog = BottomSheetDialog(ctx)
        val view = LayoutInflater.from(ctx).inflate(R.layout.sheet_advanced_settings, null)

        val etToken = view.findViewById<TextInputEditText>(R.id.etSheetToken)
        val etClientId = view.findViewById<TextInputEditText>(R.id.etSheetClientId)
        val btnSave = view.findViewById<MaterialButton>(R.id.btnSheetSaveAdvanced)

        etToken.setText(prefs.getString(ChessRpcService.KEY_TOKEN, ""))
        etClientId.setText(prefs.getString(ChessRpcService.KEY_CLIENT_ID, ChessFormatter.DEFAULT_CLIENT_ID))

        UiMotion.attachPressFeedback(btnSave)
        btnSave.setOnClickListener {
            UiMotion.hapticConfirm(it)
            val token = etToken.text?.toString()?.trim().orEmpty()
            val clientId = etClientId.text?.toString()?.trim().orEmpty()
                .ifEmpty { ChessFormatter.DEFAULT_CLIENT_ID }

            prefs.edit()
                .putString(ChessRpcService.KEY_TOKEN, token)
                .putString(ChessRpcService.KEY_CLIENT_ID, clientId)
                .apply()

            if (token.isNotEmpty()) {
                ChessRpcService.onTokenReceivedFromAuth(ctx.applicationContext, token)
            }
            Toast.makeText(ctx, ctx.getString(R.string.settings_adv_saved), Toast.LENGTH_SHORT).show()
            dialog.dismiss()
            (activity as? MainActivity)?.refreshAll()
        }

        dialog.setContentView(view)
        dialog.show()
    }
}
