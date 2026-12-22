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
import com.fersaiyan.cyanbridge.diagnostics.CrashRecorder
import com.fersaiyan.cyanbridge.diagnostics.SavedCrash
import java.util.Date

/**
 * Native launcher guard. It never initializes the agent stack or Compose: it either opens
 * [AgentComposeActivity] or, when the previous launch crashed, shows the saved stack.
 * This keeps the crash report reachable even when the Compose screen itself is the cause.
 */
class AgentActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val installedAt = runCatching {
            packageManager.getPackageInfo(packageName, 0).lastUpdateTime
        }.getOrDefault(0L)
        val crash = CrashRecorder.readSaved(applicationContext)?.takeIf { it.timeMs >= installedAt }
        if (crash != null) {
            showCrash(crash)
            return
        }
        val exit = recentExit(installedAt)
        if (exit != null) {
            showExitInfo(exit)
            return
        }
        openCompose()
    }

    /**
     * Java crashes are in CrashRecorder. Native crashes, ANRs and low-memory kills are only
     * visible through ApplicationExitInfo (API 30+); this is what makes them diagnosable.
     */
    private fun recentExit(installedAt: Long): ApplicationExitInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val manager = getSystemService(ActivityManager::class.java) ?: return null
        val relevant = setOf(
            ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_LOW_MEMORY,
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
        )
        return runCatching {
            manager.getHistoricalProcessExitReasons(packageName, 0, 10)
                .filter { it.timestamp >= installedAt && it.reason in relevant }
                .maxByOrNull { it.timestamp }
        }.getOrNull()
    }

    private fun showExitInfo(exit: ApplicationExitInfo) {
        val trace = runCatching {
            exit.traceInputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        }.getOrDefault("")
        val reason = when (exit.reason) {
            ApplicationExitInfo.REASON_CRASH -> "crash Java"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash natif"
            ApplicationExitInfo.REASON_ANR -> "ANR"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "mémoire insuffisante"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "échec d'initialisation"
            else -> "raison ${exit.reason}"
        }
        showCrashText(
            "Édit — arrêt précédent ($reason)",
            buildString {
                appendLine("Date : ${Date(exit.timestamp)}")
                appendLine("Description : ${exit.description.orEmpty()}")
                appendLine("Statut : ${exit.status}")
                appendLine()
                appendLine(trace.take(25000))
            },
        )
    }

    private fun openCompose() {
        // Diagnostic builds must never depend on Compose: the known "Édit" icon opens the
        // native diagnostic screen directly. Normal builds open the real agent UI.
        if (com.fersaiyan.cyanbridge.BuildConfig.DIAGNOSTIC_REMOTE) {
            runCatching {
                startActivity(Intent(this, AgentDiagnosticActivity::class.java))
                finish()
            }.onFailure { error ->
                showCrashText("Erreur de lancement diagnostic", error.stackTraceToString())
            }
            return
        }
        runCatching {
            startActivity(Intent(this, AgentComposeActivity::class.java))
            finish()
        }.onFailure { error ->
            showCrashText("Erreur de lancement", error.stackTraceToString())
        }
    }

    private fun showCrash(crash: SavedCrash) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.WHITE)
        }
        root.addView(TextView(this).apply {
            text = "Édit — démarrage interrompu"
            textSize = 22f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Dernier incident : ${Date(crash.timeMs)}\nVoici la pile d'erreur. Copie-la ou fais une capture pour diagnostic."
            textSize = 13f
            setTextColor(Color.DKGRAY)
            setPadding(0, 12, 0, 12)
        })
        root.addView(ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
            addView(TextView(this@AgentActivity).apply {
                text = crash.stack.take(30000)
                textSize = 11f
                setTextColor(Color.BLACK)
                typeface = Typeface.MONOSPACE
                setPadding(0, 8, 0, 8)
            })
        })
        root.addView(Button(this).apply {
            text = "Réessayer d'ouvrir Édit"
            setOnClickListener {
                CrashRecorder.clearSaved(applicationContext)
                openCompose()
            }
        })
        root.addView(Button(this).apply {
            text = "Ouvrir CyanBridge classique"
            setOnClickListener {
                runCatching {
                    startActivity(Intent(this@AgentActivity, com.fersaiyan.cyanbridge.MainActivity::class.java))
                    finish()
                }
            }
        })
        setContentView(root)
    }

    private fun showCrashText(title: String, stack: String) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.WHITE)
        }
        root.addView(TextView(this).apply {
            text = title
            textSize = 22f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = stack.take(30000)
            textSize = 11f
            setTextColor(Color.BLACK)
            typeface = Typeface.MONOSPACE
            setPadding(0, 12, 0, 0)
        })
        setContentView(root)
    }
}
