package com.custom.agent.ui

import android.app.Activity
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.fersaiyan.cyanbridge.diagnostics.CrashRecorder
import java.util.Date

/** Native, independent diagnostic entry. It never starts Compose or AgentCore. */
class AgentDiagnosticActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val info = runCatching { packageManager.getPackageInfo(packageName, 0) }.getOrNull()
        val crash = CrashRecorder.readSaved(applicationContext)
        val exits = readExits()
        val report = buildString {
            appendLine("Édit — diagnostic natif")
            appendLine("Version installée : ${info?.versionName ?: "?"} (code ${info?.longVersionCode ?: "?"})")
            appendLine("Installée le : ${Date(info?.lastUpdateTime ?: 0L)}")
            appendLine("Processus : ${android.os.Process.myPid()} — ${if (isRunningInForeground()) "au premier plan" else "pas au premier plan"}")
            appendLine()
            appendLine("Dernier crash Java enregistré :")
            if (crash == null) {
                appendLine("aucun")
            } else {
                appendLine(Date(crash.timeMs).toString())
                appendLine(crash.stack.take(12000))
            }
            appendLine()
            appendLine("Historique des arrêts (ApplicationExitInfo) :")
            if (exits.isEmpty()) appendLine("aucun")
            else exits.take(6).forEach { exit ->
                appendLine("--- ${Date(exit.timestamp)} — ${reasonName(exit.reason)} — statut ${exit.status}")
                appendLine("description : ${exit.description.orEmpty()}")
                val trace = runCatching {
                    exit.traceInputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                }.getOrDefault("")
                if (trace.isNotBlank()) appendLine(trace.take(6000))
            }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.WHITE)
        }
        root.addView(TextView(this).apply {
            text = "Édit Diag .9"
            textSize = 22f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
        })
        root.addView(ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(TextView(this@AgentDiagnosticActivity).apply {
                text = report
                textSize = 11f
                setTextColor(Color.BLACK)
                typeface = Typeface.MONOSPACE
                setPadding(0, 8, 0, 8)
            })
        })
        root.addView(Button(this).apply {
            text = "Ouvrir Édit"
            setOnClickListener {
                runCatching { startActivity(Intent(this@AgentDiagnosticActivity, AgentActivity::class.java)) }
                    .onFailure {
                        Toast.makeText(
                            this@AgentDiagnosticActivity,
                            "Édit n'est pas disponible dans cette version diagnostic",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
            }
        })
        if (application.javaClass.simpleName == "MyApplication") {
            root.addView(Button(this).apply {
                text = "Ouvrir CyanBridge classique"
                setOnClickListener {
                    runCatching {
                        startActivity(Intent(this@AgentDiagnosticActivity, com.fersaiyan.cyanbridge.MainActivity::class.java))
                    }
                }
            })
        }
        setContentView(root)
    }

    private fun readExits(): List<ApplicationExitInfo> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        return runCatching {
            getSystemService(ActivityManager::class.java)
                ?.getHistoricalProcessExitReasons(packageName, 0, 20)
                .orEmpty()
                .sortedByDescending { it.timestamp }
        }.getOrDefault(emptyList())
    }

    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "crash Java"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash natif"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "mémoire insuffisante"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "échec d'initialisation"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "demandé par l'utilisateur"
        ApplicationExitInfo.REASON_USER_STOPPED -> "arrêté par l'utilisateur"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "ressources excessives"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "changement de permission"
        ApplicationExitInfo.REASON_SIGNALED -> "signal"
        ApplicationExitInfo.REASON_EXIT_SELF -> "exit self"
        else -> "raison $reason"
    }

    private fun isRunningInForeground(): Boolean {
        val manager = getSystemService(ActivityManager::class.java) ?: return false
        return runCatching {
            manager.runningAppProcesses.orEmpty().any { it.pid == android.os.Process.myPid() && it.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND }
        }.getOrDefault(false)
    }
}
