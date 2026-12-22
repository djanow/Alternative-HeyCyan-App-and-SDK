package com.custom.agent.ui

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Build
import com.fersaiyan.cyanbridge.BuildConfig
import com.fersaiyan.cyanbridge.diagnostics.CrashRecorder
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Diagnostic-only provider. When the APK is built with -PdiagnosticMinimalApplication=true it
 * uploads the installed version and the previous crash/exit traces to the local backend before
 * any Activity starts. Normal builds do nothing.
 */
class AgentRemoteDiagProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val app = context?.applicationContext ?: return true
        if (!BuildConfig.DIAGNOSTIC_REMOTE) return true
        runCatching {
            val thread = Thread { upload(app) }
            thread.start()
            thread.join(4_000)
        }
        return true
    }

    private fun upload(app: android.content.Context) {
        runCatching {
            val info = app.packageManager.getPackageInfo(app.packageName, 0)
            val payload = JSONObject().apply {
                put("versionName", info.versionName)
                put("versionCode", info.longVersionCode)
                put("installedAt", info.lastUpdateTime)
                put("process", android.os.Process.myPid())
                CrashRecorder.readSaved(app)?.let { crash ->
                    put("crash", JSONObject().apply {
                        put("timeMs", crash.timeMs)
                        put("stack", crash.stack.take(60_000))
                    })
                }
                put("exits", JSONArray().apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val manager = app.getSystemService(ActivityManager::class.java)
                        manager?.getHistoricalProcessExitReasons(app.packageName, 0, 10)
                            ?.sortedByDescending { it.timestamp }
                            ?.take(6)
                            ?.forEach { exit ->
                                put(JSONObject().apply {
                                    put("timestamp", exit.timestamp)
                                    put("reason", reasonName(exit.reason))
                                    put("status", exit.status)
                                    put("description", exit.description.orEmpty())
                                    val trace = runCatching {
                                        exit.traceInputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                                    }.getOrDefault("")
                                    put("trace", trace.take(20_000))
                                })
                            }
                    }
                })
            }
            val connection = (URL("http://100.111.33.89:8787/diag").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 2_000
                readTimeout = 2_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            connection.responseCode
            connection.disconnect()
        }
    }

    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "crash Java"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash natif"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "OOM"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "init failure"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "user requested"
        ApplicationExitInfo.REASON_USER_STOPPED -> "user stopped"
        ApplicationExitInfo.REASON_SIGNALED -> "signal"
        ApplicationExitInfo.REASON_EXIT_SELF -> "exit self"
        else -> "reason $reason"
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
