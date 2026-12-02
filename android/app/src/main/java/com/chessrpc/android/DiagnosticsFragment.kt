package com.chessrpc.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton

class DiagnosticsFragment : Fragment(R.layout.fragment_diagnostics), RefreshableTab {

    private var tvSummary: TextView? = null
    private var containerChecks: LinearLayout? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        tvSummary = view.findViewById(R.id.tvDiagSummary)
        containerChecks = view.findViewById(R.id.containerChecks)

        val btnTest = view.findViewById<MaterialButton>(R.id.btnDiagTestRpc)
        val btnLogs = view.findViewById<MaterialButton>(R.id.btnDiagLogs)
        UiMotion.attachPressFeedback(btnTest, btnLogs)

        btnTest.setOnClickListener {
            UiMotion.hapticTap(it)
            val ctx = context ?: return@setOnClickListener
            if (!ChessRpcService.isRunning) {
                Toast.makeText(ctx, ctx.getString(R.string.diag_start_first), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            ChessRpcService.sendTestPresence(ctx)
            Toast.makeText(ctx, ctx.getString(R.string.diag_test_sent), Toast.LENGTH_SHORT).show()
        }

        btnLogs.setOnClickListener {
            UiMotion.hapticTap(it)
            showLogsSheet()
        }

        refreshUi()
    }

    override fun refreshUi() {
        val ctx = context ?: return
        val host = activity as? MainActivity
        val container = containerChecks ?: return

        val checks = SetupDiagnostics.allChecks(ctx, SetupDiagnostics.inspect(ctx), host?.lastAuthError)
        val problems = checks.count { it.status != CheckStatus.OK }

        tvSummary?.text = when (problems) {
            0 -> ctx.getString(R.string.diag_all_ok)
            1 -> ctx.getString(R.string.diag_one_issue)
            else -> ctx.getString(R.string.diag_many_issues, problems)
        }

        container.removeAllViews()
        val inflater = LayoutInflater.from(ctx)

        for (item in checks) {
            val row = inflater.inflate(R.layout.item_diagnostic_check, container, false)
            val tvTitle = row.findViewById<TextView>(R.id.tvCheckTitle)
            val tvBadge = row.findViewById<TextView>(R.id.tvCheckBadge)
            val tvDetail = row.findViewById<TextView>(R.id.tvCheckDetail)
            val btnAction = row.findViewById<MaterialButton>(R.id.btnCheckAction)
            val btnSecondary = row.findViewById<MaterialButton>(R.id.btnCheckSecondary)

            tvTitle.text = item.title
            tvBadge.text = item.badge
            tvDetail.text = item.detail

            when (item.status) {
                CheckStatus.OK -> {
                    row.setBackgroundResource(R.drawable.bg_card_surface)
                    tvBadge.setBackgroundResource(R.drawable.bg_status_ok_pill)
                    tvBadge.setTextColor(ctx.getColor(R.color.status_ok))
                }
                CheckStatus.WARNING -> {
                    row.setBackgroundResource(R.drawable.bg_card_warn)
                    tvBadge.setBackgroundResource(R.drawable.bg_status_warn_pill)
                    tvBadge.setTextColor(ctx.getColor(R.color.status_warn))
                }
                CheckStatus.ERROR -> {
                    row.setBackgroundResource(R.drawable.bg_card_err)
                    tvBadge.setBackgroundResource(R.drawable.bg_status_err_pill)
                    tvBadge.setTextColor(ctx.getColor(R.color.status_err))
                }
            }

            if (item.actionLabel != null && item.action != FixAction.NONE) {
                btnAction.visibility = View.VISIBLE
                btnAction.text = item.actionLabel
                UiMotion.attachPressFeedback(btnAction)
                btnAction.setOnClickListener {
                    UiMotion.hapticTap(it)
                    host?.executeFixAction(item.action)
                }
            }

            if (item.secondaryLabel != null && item.secondaryAction != FixAction.NONE) {
                btnSecondary.visibility = View.VISIBLE
                btnSecondary.text = item.secondaryLabel
                btnSecondary.setOnClickListener {
                    UiMotion.hapticTap(it)
                    host?.executeFixAction(item.secondaryAction)
                }
            }

            container.addView(row)
        }
    }

    private fun showLogsSheet() {
        val ctx = context ?: return
        val dialog = BottomSheetDialog(ctx)
        val view = LayoutInflater.from(ctx).inflate(R.layout.sheet_logs, null)
        val tvLogs = view.findViewById<TextView>(R.id.tvSheetLogs)
        val btnCopy = view.findViewById<MaterialButton>(R.id.btnSheetCopyLogs)

        val logContent = ChessRpcService.getLogsText().ifEmpty { ctx.getString(R.string.diag_logs_empty) }
        tvLogs.text = logContent

        UiMotion.attachPressFeedback(btnCopy)
        btnCopy.setOnClickListener {
            UiMotion.hapticTap(it)
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("ChessRPC Logs", logContent))
            Toast.makeText(ctx, ctx.getString(R.string.diag_logs_copied), Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        dialog.setContentView(view)
        dialog.show()
    }
}
