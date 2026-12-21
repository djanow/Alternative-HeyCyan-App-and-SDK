package com.custom.agent.gesture

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.custom.agent.AgentCore
import com.custom.agent.core.AgentLogStore
import com.custom.agent.ui.AgentActivity
import com.custom.agent.voice.AgentWakeService
import com.fersaiyan.cyanbridge.R
import com.fersaiyan.cyanbridge.devices.DeviceProfileStore
import com.fersaiyan.cyanbridge.glasses.GlassesSession
import com.fersaiyan.cyanbridge.glasses.GlassesSessionCoordinator
import com.fersaiyan.cyanbridge.glasses.GlassesSessionLease
import com.fersaiyan.cyanbridge.ota.LivePreviewManager
import com.fersaiyan.cyanbridge.shared.devices.DeviceClass
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hand gestures on the glasses' live camera. HeyCyan frames come from the same headless
 * LivePreviewManager Walking Aid uses; MediaPipe finds the 21 landmarks and our classifier
 * turns them into voice/assistant actions.
 */
class AgentGestureService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val busy = AtomicBoolean(false)
    private val classifier = GestureClassifier()
    private var manager: LivePreviewManager? = null
    private var lease: GlassesSessionLease? = null
    private var landmarker: HandLandmarker? = null
    private var started = false
    private var lastGesture: HandGesture? = null
    private var lastGestureAt = 0L
    private lateinit var core: AgentCore

    override fun onCreate() {
        super.onCreate()
        core = AgentCore.get(applicationContext)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            core.prefs.setGestureEnabled(false)
            stopGesture("Arrêté")
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_START) core.prefs.setGestureEnabled(true)
        if (!core.prefs.gestureEnabled.value) {
            stopSelf()
            return START_NOT_STICKY
        }
        startGesture()
        return START_NOT_STICKY
    }

    private fun startGesture() {
        if (started) return
        if (DeviceProfileStore.selectedClass(this) != DeviceClass.HEY_CYAN) {
            fail("Les gestes nécessitent les lunettes HeyCyan sélectionnées")
            return
        }
        val acquired = GlassesSessionCoordinator.tryAcquireLease(GlassesSession.LIVE_PREVIEW)
        if (acquired == null) {
            fail("Caméra des lunettes déjà occupée (aperçu, Walking Aid ou autre capture)")
            return
        }
        lease = acquired
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification("Gestes des mains actifs"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(
                    BaseOptions.builder()
                        .setModelAssetPath("custom_agent/hand_landmarker.task")
                        .build()
                )
                .setRunningMode(RunningMode.IMAGE)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.5f)
                .build()
            landmarker = HandLandmarker.createFromOptions(this, options)
            val preview = LivePreviewManager(applicationContext)
            manager = preview
            preview.startFrames(
                onFrame = { bitmap -> onFrame(bitmap) },
                onSessionFinished = {
                    AgentLogStore.warn("Flux caméra des lunettes terminé")
                    scope.launch { stopSelf() }
                },
            )
            started = true
            AgentGestureStatus.update(true, "Gestes actifs — main devant la caméra des lunettes")
            AgentLogStore.info("Service de gestes démarré")
        } catch (error: Throwable) {
            fail("Gestes indisponibles : ${error.message}")
        }
    }

    private fun onFrame(bitmap: Bitmap) {
        if (!busy.compareAndSet(false, true)) {
            bitmap.recycle()
            return
        }
        var scaled: Bitmap? = null
        try {
            val active = landmarker ?: return
            scaled = Bitmap.createScaledBitmap(bitmap, 320, 240, false)
            val image = BitmapImageBuilder(scaled).build()
            val result = active.detect(image)
            val landmarks = result.landmarks().firstOrNull()?.map { HandLandmark(it.x(), it.y(), it.z()) }
            if (landmarks.isNullOrEmpty()) {
                classifier.reset()
            } else {
                classifier.classify(landmarks, SystemClock.elapsedRealtime())?.let(::onGesture)
            }
        } catch (error: Throwable) {
            AgentLogStore.warn("Analyse de geste impossible : ${error.message}")
        } finally {
            if (scaled != null && scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            busy.set(false)
        }
    }

    private fun onGesture(gesture: HandGesture) {
        val now = SystemClock.elapsedRealtime()
        if (gesture == lastGesture && now - lastGestureAt < 2_200L) return
        lastGesture = gesture
        lastGestureAt = now
        AgentLogStore.info("Geste reconnu : $gesture")
        AgentGestureStatus.update(true, "Geste : ${gesture.name.lowercase()}")
        when (gesture) {
            HandGesture.OPEN_PALM -> startDictation()
            HandGesture.PINCH -> say("Validé.")
            HandGesture.FIST -> say("Annulé.")
            HandGesture.SWIPE_LEFT -> runVoiceCommand("quel est l'état des lunettes")
            HandGesture.SWIPE_RIGHT -> runVoiceCommand("lis ce que je vois")
        }
    }

    private fun startDictation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            say("Autorise le microphone pour dicter.")
            return
        }
        ContextCompat.startForegroundService(
            this,
            Intent(this, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_DICTATE),
        )
    }

    private fun runVoiceCommand(command: String) {
        scope.launch {
            val answer = runCatching { core.runner.run(command) }
                .getOrElse { error ->
                    AgentLogStore.error("Commande gestuelle en échec", error)
                    "Je n'ai pas réussi."
                }
            say(answer)
        }
    }

    private fun say(text: String) {
        if (!core.prefs.autoSpeakEnabled.value) return
        scope.launch {
            runCatching { core.speaker.speak(text, core.prefs.ttsLanguage.value) }
        }
    }

    private fun fail(message: String) {
        AgentLogStore.error(message)
        AgentGestureStatus.update(false, message)
        core.prefs.setGestureEnabled(false)
        stopGesture(message)
        stopSelf()
    }

    private fun stopGesture(message: String) {
        started = false
        runCatching { manager?.stop() }
        runCatching { manager?.release() }
        manager = null
        runCatching { landmarker?.close() }
        landmarker = null
        lease?.let { runCatching { GlassesSessionCoordinator.release(it) } }
        lease = null
        AgentGestureStatus.update(false, message)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        stopGesture("Arrêté")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Gestes Édit",
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = "Reconnaissance des gestes des mains sur la caméra des lunettes" }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun notification(text: String) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle("Édit — gestes")
        .setContentText(text)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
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
            "Arrêter",
            PendingIntent.getService(
                this,
                1,
                Intent(this, AgentGestureService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .build()

    companion object {
        const val ACTION_START = "com.custom.agent.action.START_GESTURES"
        const val ACTION_STOP = "com.custom.agent.action.STOP_GESTURES"
        private const val CHANNEL_ID = "custom_agent_gestures"
        private const val NOTIFICATION_ID = 4818
    }
}
