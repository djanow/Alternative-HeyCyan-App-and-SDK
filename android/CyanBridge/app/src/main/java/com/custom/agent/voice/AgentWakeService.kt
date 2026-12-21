package com.custom.agent.voice

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.custom.agent.AgentCore
import com.custom.agent.core.AgentLogStore
import com.custom.agent.ui.AgentActivity
import com.fersaiyan.cyanbridge.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Low-power offline wake-word listener. Vosk's grammar-restricted recognizer runs only on
 * speech frames; the heavier command recognizer is created after "hey cyan" is heard.
 */
class AgentWakeService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var engine: AgentVoiceEngine? = null
    private var started = false
    private lateinit var core: AgentCore

    override fun onCreate() {
        super.onCreate()
        core = AgentCore.get(applicationContext)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            core.prefs.setWakeWordEnabled(false)
            stopListening("Arrêté par l'utilisateur")
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_START) {
            core.prefs.setWakeWordEnabled(true)
        } else if (intent == null && !core.prefs.wakeWordEnabled.value) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!core.prefs.wakeWordEnabled.value) {
            stopSelf()
            return START_NOT_STICKY
        }
        startListening()
        return START_STICKY
    }

    private fun startListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            AgentLogStore.error("Permission microphone manquante pour le wake word")
            AgentServiceStatus.update(false, "Permission microphone requise")
            core.prefs.setWakeWordEnabled(false)
            stopSelf()
            return
        }
        if (started) return
        started = true
        AgentServiceStatus.update(true, "Démarrage de l'écoute hors-ligne…")
        startForeground(
            NOTIFICATION_ID,
            notification("Démarrage de l'écoute hors-ligne…"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
        )
        val listener = object : AgentVoiceEngine.Listener {
            override fun onWake() {
                AgentServiceStatus.update(true, "Mot-clé détecté — dites votre commande")
                updateNotification("Mot-clé détecté — dites votre commande")
            }

            override fun onCommand(text: String, durationMs: Long) {
                AgentServiceStatus.update(true, "Commande : ${text.take(60)}")
                updateNotification("Commande : ${text.take(60)}")
                handleCommand(text, durationMs)
            }

            override fun onError(error: Throwable) {
                AgentServiceStatus.update(false, "Erreur du moteur vocal : ${error.message}")
                updateNotification("Erreur du moteur vocal")
                stopListening("Erreur du moteur vocal")
                stopSelf()
            }
        }
        engine = AgentVoiceEngine(
            context = applicationContext,
            wakePhrase = { core.prefs.wakePhrase.value },
            listener = listener,
        ).also { it.start() }
        AgentLogStore.info("Service de wake word démarré")
    }

    private fun handleCommand(text: String, durationMs: Long) {
        serviceScope.launch {
            AgentLogStore.add("VOICE", "Commande reconnue : $text")
            if (core.prefs.transcriptionEnabled.value) {
                runCatching { core.repository.saveVoiceTranscript(text, durationMs) }
                    .onFailure { AgentLogStore.error("Note vocale non enregistrée", it) }
            }
            val answer = runCatching { core.runner.run(text) }
                .getOrElse { error ->
                    AgentLogStore.error("Commande en échec", error)
                    "Désolé, la commande a échoué."
                }
            AgentServiceStatus.update(true, "Réponse prête")
            updateNotification("Réponse prête")
            if (core.prefs.autoSpeakEnabled.value) {
                engine?.setPaused(true)
                runCatching { core.speaker.speak(answer, core.prefs.ttsLanguage.value) }
                delay(350)
                engine?.setPaused(false)
            }
            if (engine?.isRunning() == true) {
                AgentServiceStatus.update(true, "Écoute hors-ligne active — dites « ${core.prefs.wakePhrase.value} »")
                updateNotification("Écoute hors-ligne active — dites « ${core.prefs.wakePhrase.value} »")
            }
        }
    }

    override fun onDestroy() {
        engine?.stop()
        engine = null
        serviceScope.cancel()
        started = false
        AgentServiceStatus.update(false, "Arrêté")
        AgentLogStore.info("Service de wake word arrêté")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun stopListening(message: String) {
        engine?.stop()
        engine = null
        started = false
        AgentServiceStatus.update(false, message)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, notification(text))
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.custom_agent_notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.custom_agent_notification_channel_description)
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun notification(text: String) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle(getString(R.string.custom_agent_notification_title))
        .setContentText(text)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, AgentActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        )
        .addAction(
            R.mipmap.ic_launcher,
            getString(R.string.custom_agent_notification_stop),
            PendingIntent.getService(
                this,
                1,
                Intent(this, AgentWakeService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .build()

    companion object {
        const val ACTION_START = "com.custom.agent.action.START"
        const val ACTION_STOP = "com.custom.agent.action.STOP"
        private const val CHANNEL_ID = "custom_agent_wake"
        private const val NOTIFICATION_ID = 4817
    }
}
