package com.chessrpc.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.LayoutInflater
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton

object RestrictedSettingsBottomSheet {

    fun show(context: Context) {
        val dialog = BottomSheetDialog(context)
        val view = LayoutInflater.from(context).inflate(R.layout.sheet_restricted_settings, null)
        val btnAcc = view.findViewById<MaterialButton>(R.id.btnSheetOpenAccessibility)
        val btnAppInfo = view.findViewById<MaterialButton>(R.id.btnSheetOpenAppInfo)

        UiMotion.attachPressFeedback(btnAcc, btnAppInfo)

        btnAcc.setOnClickListener {
            UiMotion.hapticTap(it)
            dialog.dismiss()
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnAppInfo.setOnClickListener {
            UiMotion.hapticTap(it)
            dialog.dismiss()
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            context.startActivity(intent)
        }

        dialog.setContentView(view)
        dialog.show()
    }
}
