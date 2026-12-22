package com.custom.agent.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.custom.agent.AgentCore
import com.custom.agent.core.AgentLogStore
import com.custom.agent.core.ToolCallParser
import com.custom.agent.core.AgentModelOutput
import com.custom.agent.gesture.AgentGestureService
import com.custom.agent.gesture.AgentGestureStatus
import com.custom.agent.storage.AgentModelStore
import com.custom.agent.voice.AgentServiceStatus
import com.custom.agent.voice.AgentWakeService
import com.custom.agent.voice.AgentWakeWordEnroller
import com.fersaiyan.cyanbridge.diagnostics.CrashRecorder
import com.fersaiyan.cyanbridge.diagnostics.SavedCrash
import com.fersaiyan.cyanbridge.glasses.GlassesDeviceInfoReader
import com.custom.agent.vision.VlmState
import com.fersaiyan.cyanbridge.ui.theme.CyanBridgeTheme
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AgentComposeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val installedAt = runCatching { packageManager.getPackageInfo(packageName, 0).lastUpdateTime }.getOrDefault(0L)
        val savedCrash = CrashRecorder.readSaved(applicationContext)?.takeIf { it.timeMs >= installedAt }
        val coreResult = runCatching { AgentCore.get(applicationContext) }
        setContent {
            CyanBridgeTheme {
                var dismissed by remember { mutableStateOf(false) }
                when {
                    savedCrash != null && !dismissed -> CrashReportScreen(
                        saved = savedCrash,
                        onRetry = {
                            CrashRecorder.clearSaved(applicationContext)
                            dismissed = true
                        },
                        onOpenClassic = {
                            runCatching {
                                startActivity(Intent(this, com.fersaiyan.cyanbridge.MainActivity::class.java))
                            }
                        },
                    )
                    coreResult.isFailure -> StartupErrorScreen(
                        coreResult.exceptionOrNull(),
                        onOpenClassic = {
                            runCatching {
                                startActivity(Intent(this, com.fersaiyan.cyanbridge.MainActivity::class.java))
                            }
                        },
                    )
                    else -> AgentScreen()
                }
            }
        }
    }
}

@Composable
private fun CrashReportScreen(
    saved: SavedCrash,
    onRetry: () -> Unit,
    onOpenClassic: () -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Édit — démarrage interrompu", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Le dernier lancement s'est arrêté. Voici la pile pour diagnostic ; elle est aussi dans le rapport de support CyanBridge.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        SelectionContainer {
            Text(
                saved.stack.take(20000),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onRetry) { Text("Réessayer d'ouvrir Édit") }
        OutlinedButton(onClick = onOpenClassic) { Text("Ouvrir CyanBridge classique") }
    }
}

@Composable
private fun StartupErrorScreen(error: Throwable?, onOpenClassic: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Édit — erreur de démarrage", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        SelectionContainer {
            Text(
                error?.stackTraceToString() ?: "Erreur inconnue",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenClassic) { Text("Ouvrir CyanBridge classique") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgentScreen() {
    val context = LocalContext.current
    val core = remember { AgentCore.get(context) }
    val prefs = core.prefs
    val scope = rememberCoroutineScope()

    val wakeEnabled by prefs.wakeWordEnabled.collectAsState()
    val autoOcrEnabled by prefs.autoOcrEnabled.collectAsState()
    val transcriptionEnabled by prefs.transcriptionEnabled.collectAsState()
    val journalEnabled by prefs.journalEnabled.collectAsState()
    val gestureEnabled by prefs.gestureEnabled.collectAsState()
    val faceMemoryEnabled by prefs.faceMemoryEnabled.collectAsState()
    val sceneMemoryEnabled by prefs.sceneMemoryEnabled.collectAsState()
    val autoSpeakEnabled by prefs.autoSpeakEnabled.collectAsState()
    val wakePhrase by prefs.wakePhrase.collectAsState()
    val ttsLanguage by prefs.ttsLanguage.collectAsState()
    val useRemote by prefs.useRemoteVlm.collectAsState()
    val localPath by prefs.localModelPath.collectAsState()
    val remoteBaseUrl by prefs.remoteBaseUrl.collectAsState()
    val remoteApiKey by prefs.remoteApiKey.collectAsState()
    val remoteModel by prefs.remoteModel.collectAsState()
    val editBackendEnabled by prefs.editBackendEnabled.collectAsState()
    val editBackendUrl by prefs.editBackendUrl.collectAsState()
    val editBackendToken by prefs.editBackendToken.collectAsState()
    val webhookUrl by prefs.webhookUrl.collectAsState()
    val webhookToken by prefs.webhookToken.collectAsState()
    val idleUnload by prefs.idleUnloadSeconds.collectAsState()

    val serviceRunning by AgentServiceStatus.running.collectAsState()
    val serviceMessage by AgentServiceStatus.message.collectAsState()
    val gestureRunning by AgentGestureStatus.running.collectAsState()
    val gestureMessage by AgentGestureStatus.message.collectAsState()
    val vlmStatus by core.vlm.status.collectAsState()
    val notes by core.repository.notes
        .catch { error ->
            AgentLogStore.error("Lecture des notes impossible", error)
            emit(emptyList())
        }
        .collectAsState(initial = emptyList())
    val ocrRows by core.repository.ocr
        .catch { error ->
            AgentLogStore.error("Lecture des OCR impossible", error)
            emit(emptyList())
        }
        .collectAsState(initial = emptyList())
    val logs by AgentLogStore.entries.collectAsState()

    var selectedTab by remember { mutableStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var pendingDictation by remember { mutableStateOf(false) }
    var pendingJournal by remember { mutableStateOf(false) }
    var pendingGesture by remember { mutableStateOf(false) }
    var pendingEnroll by remember { mutableStateOf(false) }
    var pendingAsk by remember { mutableStateOf(false) }
    var backendOnline by remember { mutableStateOf<Boolean?>(null) }
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var glassesBusy by remember { mutableStateOf(false) }
    var firmwareSummary by remember { mutableStateOf("") }
    var briefBusy by remember { mutableStateOf(false) }
    var memorySyncBusy by remember { mutableStateOf(false) }
    var cachedMemories by remember { mutableStateOf(0) }
    var showWakeWordDialog by remember { mutableStateOf(false) }
    var enrollBusy by remember { mutableStateOf(false) }
    var enrollText by remember { mutableStateOf("") }
    var enrollError by remember { mutableStateOf<String?>(null) }
    var deviceStatus by remember { mutableStateOf(core.tools.glassesStatus()) }

    val permissions = remember {
        buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(Manifest.permission.BLUETOOTH_CONNECT)
        }.toTypedArray()
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val microphone = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        micGranted = microphone
        if (microphone) {
            if (pendingAsk) {
                pendingAsk = false
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_ASK),
                )
            } else if (pendingEnroll) {
                pendingEnroll = false
                showWakeWordDialog = true
            } else if (pendingGesture) {
                pendingGesture = false
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, AgentGestureService::class.java).setAction(AgentGestureService.ACTION_START),
                )
            } else if (pendingJournal) {
                pendingJournal = false
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_START_JOURNAL),
                )
            } else if (pendingDictation) {
                pendingDictation = false
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_DICTATE),
                )
            } else if (prefs.wakeWordEnabled.value) {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_START),
                )
            }
        } else {
            pendingDictation = false
            pendingJournal = false
            pendingGesture = false
            pendingEnroll = false
            pendingAsk = false
            prefs.setWakeWordEnabled(false)
            prefs.setJournalEnabled(false)
            prefs.setGestureEnabled(false)
            prefs.setFaceMemoryEnabled(false)
            prefs.setSceneMemoryEnabled(false)
            AgentLogStore.error("Permission microphone refusée : wake word, journal et dictée désactivés")
        }
    }
    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        AgentLogStore.info("Permissions agenda : ${result.entries.joinToString { "${it.key.substringAfterLast('.')}=${it.value}" }}")
    }
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { AgentModelStore.importModel(context, uri) } }
                result.onSuccess { file -> prefs.setLocalModelPath(file.absolutePath) }
                    .onFailure { AgentLogStore.error("Import du modèle impossible", it) }
                importing = false
            }
        }
    }

    fun resumeWakeAfterEnrollment() {
        if (prefs.wakeWordEnabled.value && !prefs.journalEnabled.value) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_START),
            )
        }
    }

    fun openWakeWordEnrollment() {
        if (prefs.journalEnabled.value) {
            AgentLogStore.warn("Coupe le journal de journée avant d'enregistrer un wake word")
            return
        }
        if (prefs.wakeWordEnabled.value) {
            context.stopService(Intent(context, AgentWakeService::class.java))
        }
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            pendingEnroll = true
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            pendingEnroll = false
            showWakeWordDialog = true
        }
    }

    fun startGestures() {
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        prefs.setGestureEnabled(true)
        if (missing.isNotEmpty()) {
            pendingGesture = true
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            pendingGesture = false
            ContextCompat.startForegroundService(
                context,
                Intent(context, AgentGestureService::class.java).setAction(AgentGestureService.ACTION_START),
            )
        }
    }

    fun stopGestures() {
        prefs.setGestureEnabled(false)
        pendingGesture = false
        if (!prefs.faceMemoryEnabled.value && !prefs.sceneMemoryEnabled.value) {
            context.startService(
                Intent(context, AgentGestureService::class.java).setAction(AgentGestureService.ACTION_STOP),
            )
        }
    }

    fun startFaceMemory() {
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        prefs.setFaceMemoryEnabled(true)
        if (missing.isNotEmpty()) {
            pendingGesture = true
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            pendingGesture = false
            ContextCompat.startForegroundService(
                context,
                Intent(context, AgentGestureService::class.java).setAction(AgentGestureService.ACTION_START),
            )
        }
    }

    fun stopFaceMemory() {
        prefs.setFaceMemoryEnabled(false)
        pendingGesture = false
        if (!prefs.gestureEnabled.value && !prefs.sceneMemoryEnabled.value) {
            context.startService(
                Intent(context, AgentGestureService::class.java).setAction(AgentGestureService.ACTION_STOP),
            )
        }
    }

    fun startSceneMemory() {
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        prefs.setSceneMemoryEnabled(true)
        if (missing.isNotEmpty()) {
            pendingGesture = true
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            pendingGesture = false
            ContextCompat.startForegroundService(
                context,
                Intent(context, AgentGestureService::class.java).setAction(AgentGestureService.ACTION_START),
            )
        }
    }

    fun stopSceneMemory() {
        prefs.setSceneMemoryEnabled(false)
        pendingGesture = false
        if (!prefs.gestureEnabled.value && !prefs.faceMemoryEnabled.value) {
            context.startService(
                Intent(context, AgentGestureService::class.java).setAction(AgentGestureService.ACTION_STOP),
            )
        }
    }

    fun startJournal() {
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        prefs.setJournalEnabled(true)
        if (missing.isNotEmpty()) {
            pendingJournal = true
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            pendingJournal = false
            ContextCompat.startForegroundService(
                context,
                Intent(context, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_START_JOURNAL),
            )
        }
    }

    fun stopJournal() {
        prefs.setJournalEnabled(false)
        pendingJournal = false
        context.startService(
            Intent(context, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_STOP_JOURNAL),
        )
    }

    fun syncMemory() {
        if (memorySyncBusy) return
        scope.launch {
            memorySyncBusy = true
            val synced = runCatching { core.repository.syncMemoryCache() }.getOrDefault(0)
            cachedMemories = withContext(Dispatchers.IO) { core.repository.memoryCacheCount() }
            AgentLogStore.info("Mémoire PC synchronisée : $synced éléments (cache total $cachedMemories)")
            memorySyncBusy = false
        }
    }

    fun generateBrief() {
        if (briefBusy) return
        scope.launch {
            briefBusy = true
            val brief = runCatching { core.dailyBrief.generate() }
                .getOrElse { error ->
                    AgentLogStore.error("Brief du jour impossible", error)
                    "Je n'ai pas réussi à préparer le brief."
                }
            AgentLogStore.add("BRIEF", brief)
            if (core.prefs.autoSpeakEnabled.value) {
                runCatching { core.speaker.speak(brief, core.prefs.ttsLanguage.value) }
            }
            briefBusy = false
        }
    }

    fun testVoice() {
        scope.launch {
            val ok = runCatching {
                core.speaker.speak("Bonjour, je suis Édit. Tu m'entends dans les lunettes ?", prefs.ttsLanguage.value)
            }.getOrDefault(false)
            AgentLogStore.info(if (ok) "Test voix envoyé" else "Test voix non confirmé")
        }
    }

    fun refreshGlasses() {
        scope.launch {
            glassesBusy = true
            deviceStatus = withContext(Dispatchers.IO) { core.tools.glassesStatus() }
            glassesBusy = false
        }
    }

    fun captureGlassesPhoto() {
        scope.launch {
            glassesBusy = true
            val result = core.registry.execute("capture_photo", JsonObject())
            AgentLogStore.add(if (result.ok) "LUNETTES" else "LUNETTES-ERR", result.describe())
            deviceStatus = withContext(Dispatchers.IO) { core.tools.glassesStatus() }
            glassesBusy = false
        }
    }

    fun readGlassesScene() {
        scope.launch {
            glassesBusy = true
            val answer = runCatching { core.runner.run("lis ce que je vois") }
                .getOrElse { error ->
                    AgentLogStore.error("Lecture de scène impossible", error)
                    "Je n'ai pas réussi à lire la scène."
                }
            AgentLogStore.add("LUNETTES", answer)
            if (core.prefs.autoSpeakEnabled.value) {
                runCatching { core.speaker.speak(answer, core.prefs.ttsLanguage.value) }
            }
            glassesBusy = false
        }
    }

    fun readGlassesFirmware() {
        scope.launch {
            glassesBusy = true
            val info = withContext(Dispatchers.IO) {
                runCatching { GlassesDeviceInfoReader.readGlassesDeviceInfo() }.getOrNull()
            }
            firmwareSummary = if (info == null) {
                "Aucune réponse firmware (lunettes non connectées ou SDK muet)."
            } else {
                "BLE HW ${info.hardwareVersion.orEmpty()} • FW ${info.firmwareVersion.orEmpty()}\n" +
                    "Wi-Fi HW ${info.wifiHardwareVersion.orEmpty()} • FW ${info.wifiFirmwareVersion.orEmpty()}"
            }
            glassesBusy = false
        }
    }

    fun startAsk() {
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            pendingAsk = true
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            pendingAsk = false
            ContextCompat.startForegroundService(
                context,
                Intent(context, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_ASK),
            )
        }
    }

    fun summarizeDay() {
        scope.launch {
            val now = System.currentTimeMillis()
            val today = java.time.LocalDate.now()
            val start = today.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val text = runCatching { core.repository.journalText(start, now) }.getOrDefault("")
            if (text.isBlank()) {
                AgentLogStore.warn("Aucune note JOURNAL aujourd'hui")
                return@launch
            }
            AgentLogStore.info("Résumé de ${text.length} caractères de journal…")
            val summary = core.editBackend.summarizeJournal(text, today.toString())
            if (summary == null) {
                AgentLogStore.warn("Résumé impossible : backend PC indisponible")
                return@launch
            }
            core.repository.saveJournalSummary(summary, today.toString())
            AgentLogStore.add("JOURNAL", summary)
            if (core.prefs.autoSpeakEnabled.value) {
                runCatching { core.speaker.speak(summary, core.prefs.ttsLanguage.value) }
            }
        }
    }

    fun startDictation() {
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            pendingDictation = true
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            pendingDictation = false
            ContextCompat.startForegroundService(
                context,
                Intent(context, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_DICTATE),
            )
        }
    }

    fun startWakeWithPermission() {
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            prefs.setWakeWordEnabled(true)
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            prefs.setWakeWordEnabled(true)
            ContextCompat.startForegroundService(
                context,
                Intent(context, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_START),
            )
        }
    }

    fun toggleWake(enabled: Boolean) {
        if (enabled) {
            startWakeWithPermission()
        } else {
            prefs.setWakeWordEnabled(false)
            context.stopService(Intent(context, AgentWakeService::class.java))
        }
    }

    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            deviceStatus = withContext(Dispatchers.IO) {
                runCatching { core.tools.glassesStatus() }.getOrElse { error ->
                    AgentLogStore.error("Statut lunettes illisible", error)
                    JsonObject()
                }
            }
            if (tick % 5 == 0) {
                backendOnline = if (core.editBackend.isEnabled()) {
                    withContext(Dispatchers.IO) {
                        runCatching { core.editBackend.health() }
                            .getOrDefault("")
                            .contains("\"status\":\"ok\"")
                    }
                } else {
                    false
                }
            }
            tick++
            delay(2_000)
        }
    }
    LaunchedEffect(Unit) {
        cachedMemories = withContext(Dispatchers.IO) { runCatching { core.repository.memoryCacheCount() }.getOrDefault(0) }
    }
    LaunchedEffect(Unit) {
        if (prefs.wakeWordEnabled.value && serviceRunning.not() &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_START),
                )
            }.onFailure { error ->
                AgentLogStore.error("Redémarrage du wake word impossible", error)
            }
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Agent IA") }) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            AgentStatusCard(deviceStatus, vlmStatus.state, vlmStatus.modelName, serviceRunning, serviceMessage, gestureRunning, gestureMessage)
            ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 16.dp) {
                listOf("Accueil", "Lunettes", "Wake", "Contrôles", "Modèles", "Historique", "Debug").forEachIndexed { index, title ->
                    Tab(selected = selectedTab == index, onClick = { selectedTab = index }, text = { Text(title) })
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp)) {
                when (selectedTab) {
                    0 -> DashboardTab(
                        wakeEnabled = wakeEnabled,
                        onWakeChange = { toggleWake(it) },
                        serviceRunning = serviceRunning,
                        serviceMessage = serviceMessage,
                        wakePhrase = wakePhrase,
                        onConfigureWake = { selectedTab = 2 },
                        journalEnabled = journalEnabled,
                        onJournalChange = { enabled -> if (enabled) startJournal() else stopJournal() },
                        onTalk = { startAsk() },
                        onDictate = { startDictation() },
                        onSummarizeDay = { summarizeDay() },
                        onOpenHistory = { selectedTab = 5 },
                        onOpenSettings = { selectedTab = 3 },
                        onOpenGlasses = { selectedTab = 1 },
                        onOpenModels = { selectedTab = 4 },
                        micGranted = micGranted,
                        onTestBackend = {
                            scope.launch {
                                val result = core.editBackend.health()
                                AgentLogStore.add("PC", result.take(1200))
                            }
                        },
                        briefBusy = briefBusy,
                        onBrief = { generateBrief() },
                        memorySyncBusy = memorySyncBusy,
                        cachedMemories = cachedMemories,
                        onSyncMemory = { syncMemory() },
                        onOpenClassic = {
                            runCatching {
                                context.startActivity(Intent(context, com.fersaiyan.cyanbridge.MainActivity::class.java))
                            }
                        },
                        notes = notes,
                        glassesStatus = deviceStatus,
                        backendOnline = backendOnline,
                        backendEnabled = editBackendEnabled,
                        vlmState = vlmStatus.state,
                        useRemote = useRemote,
                        localPath = localPath,
                    )
                    1 -> LunettesTab(
                        status = deviceStatus,
                        busy = glassesBusy,
                        firmwareSummary = firmwareSummary,
                        onRefresh = { refreshGlasses() },
                        onCapture = { captureGlassesPhoto() },
                        onReadScene = { readGlassesScene() },
                        onReadFirmware = { readGlassesFirmware() },
                        onTestVoice = { testVoice() },
                        onOpenClassic = {
                            runCatching {
                                context.startActivity(Intent(context, com.fersaiyan.cyanbridge.MainActivity::class.java))
                            }
                        },
                    )
                    2 -> WakeWordTab(
                        wakeEnabled = wakeEnabled,
                        onWakeChange = { enabled ->
                            if (enabled) {
                                startWakeWithPermission()
                            } else {
                                prefs.setWakeWordEnabled(false)
                                context.stopService(Intent(context, AgentWakeService::class.java))
                            }
                        },
                        serviceRunning = serviceRunning,
                        serviceMessage = serviceMessage,
                        wakePhrase = wakePhrase,
                        onApplyWakePhrase = { phrase ->
                            if (phrase.isNotBlank()) {
                                prefs.setWakePhrase(phrase)
                                AgentLogStore.info("Wake word appliqué : « $phrase »")
                                if (prefs.wakeWordEnabled.value && !prefs.journalEnabled.value) {
                                    context.stopService(Intent(context, AgentWakeService::class.java))
                                    ContextCompat.startForegroundService(
                                        context,
                                        Intent(context, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_START),
                                    )
                                }
                            }
                        },
                        onRecordWakeWord = { openWakeWordEnrollment() },
                    )
                    3 -> ControlsTab(
                        autoOcrEnabled = autoOcrEnabled,
                        onAutoOcrChange = prefs::setAutoOcrEnabled,
                        transcriptionEnabled = transcriptionEnabled,
                        onTranscriptionChange = prefs::setTranscriptionEnabled,
                        autoSpeakEnabled = autoSpeakEnabled,
                        onAutoSpeakChange = prefs::setAutoSpeakEnabled,
                        journalEnabled = journalEnabled,
                        onJournalChange = { enabled -> if (enabled) startJournal() else stopJournal() },
                        onSummarizeDay = {
                            scope.launch {
                                val now = System.currentTimeMillis()
                                val today = java.time.LocalDate.now()
                                val start = today.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                                val text = runCatching { core.repository.journalText(start, now) }.getOrDefault("")
                                if (text.isBlank()) {
                                    AgentLogStore.warn("Aucune note JOURNAL aujourd'hui")
                                    return@launch
                                }
                                AgentLogStore.info("Résumé de ${text.length} caractères de journal…")
                                val summary = core.editBackend.summarizeJournal(text, today.toString())
                                if (summary == null) {
                                    AgentLogStore.warn("Résumé impossible : backend PC indisponible")
                                    return@launch
                                }
                                core.repository.saveJournalSummary(summary, today.toString())
                                AgentLogStore.add("JOURNAL", summary)
                                if (core.prefs.autoSpeakEnabled.value) {
                                    runCatching { core.speaker.speak(summary, core.prefs.ttsLanguage.value) }
                                }
                            }
                        },
                        gestureEnabled = gestureEnabled,
                        onGestureChange = { enabled -> if (enabled) startGestures() else stopGestures() },
                        faceMemoryEnabled = faceMemoryEnabled,
                        onFaceMemoryChange = { enabled -> if (enabled) startFaceMemory() else stopFaceMemory() },
                        sceneMemoryEnabled = sceneMemoryEnabled,
                        onSceneMemoryChange = { enabled -> if (enabled) startSceneMemory() else stopSceneMemory() },
                        ttsLanguage = ttsLanguage,
                        onTtsLanguageChange = prefs::setTtsLanguage,
                        webhookUrl = webhookUrl,
                        onWebhookUrlChange = prefs::setWebhookUrl,
                        webhookToken = webhookToken,
                        onWebhookTokenChange = prefs::setWebhookToken,
                        onTestStatus = {
                            scope.launch {
                                val result = core.registry.execute("get_glasses_status", JsonObject())
                                AgentLogStore.add("TOOL", result.describe())
                            }
                        },
                        onOpenNotificationAccess = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                                .onFailure { AgentLogStore.error("Réglages notifications indisponibles", it) }
                        },
                        onDictate = { startDictation() },
                        editBackendEnabled = editBackendEnabled,
                        onEditBackendEnabledChange = prefs::setEditBackendEnabled,
                        editBackendUrl = editBackendUrl,
                        onEditBackendUrlChange = prefs::setEditBackendUrl,
                        editBackendToken = editBackendToken,
                        onEditBackendTokenChange = prefs::setEditBackendToken,
                        onTestBackend = {
                            scope.launch {
                                val result = core.editBackend.health()
                                AgentLogStore.add("PC", result.take(1200))
                            }
                        },
                        onRequestCalendar = {
                            calendarLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                        },
                        onUsePcBrain = {
                            prefs.setUseRemoteVlm(true)
                            prefs.setRemoteBaseUrl(editBackendUrl.trimEnd('/') + "/v1")
                            prefs.setRemoteModel("edit")
                            prefs.setRemoteApiKey(editBackendToken)
                            AgentLogStore.info("Cerveau PC activé comme VLM distant")
                        },
                    )
                    4 -> ModelsTab(
                        localPath = localPath,
                        importing = importing,
                        vlmState = vlmStatus.state,
                        vlmMessage = vlmStatus.message,
                        remoteEnabled = useRemote,
                        onRemoteEnabledChange = prefs::setUseRemoteVlm,
                        remoteBaseUrl = remoteBaseUrl,
                        onRemoteBaseUrlChange = prefs::setRemoteBaseUrl,
                        remoteApiKey = remoteApiKey,
                        onRemoteApiKeyChange = prefs::setRemoteApiKey,
                        remoteModel = remoteModel,
                        onRemoteModelChange = prefs::setRemoteModel,
                        idleUnload = idleUnload,
                        onIdleUnloadChange = prefs::setIdleUnloadSeconds,
                        onPickModel = { modelPicker.launch(arrayOf("*/*")) },
                        onLoadModel = { scope.launch { core.vlm.loadLocal() } },
                        onUnloadModel = { scope.launch { core.vlm.unloadLocal() } },
                    )
                    5 -> HistoryTab(notes = notes, ocrRows = ocrRows)
                    else -> DebugTab(
                        logs = logs,
                        onRunCommand = { command, onDone ->
                            scope.launch {
                                val answer = runCatching { core.runner.run(command) }
                                    .getOrElse { error ->
                                        AgentLogStore.error("Commande impossible", error)
                                        "Erreur : ${error.message}"
                                    }
                                AgentLogStore.add("ANSWER", answer)
                                onDone()
                            }
                        },
                        onRunRawTool = { raw ->
                            scope.launch {
                                when (val parsed = ToolCallParser.parse(raw)) {
                                    is AgentModelOutput.Calls -> {
                                        for (call in parsed.calls) {
                                            val result = core.registry.execute(call.name, call.arguments)
                                            AgentLogStore.add(if (result.ok) "TOOL" else "TOOL-ERR", "${call.name} -> ${result.describe()}")
                                        }
                                    }
                                    is AgentModelOutput.Answer -> AgentLogStore.add("DEBUG", "Texte, pas un appel d'outil : ${parsed.text}")
                                    is AgentModelOutput.Invalid -> AgentLogStore.add("DEBUG", "JSON invalide : ${parsed.raw.take(300)}")
                                }
                            }
                        },
                        onClearLogs = AgentLogStore::clear,
                    )
                }
            }
        }
    }

    if (showWakeWordDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!enrollBusy) {
                    showWakeWordDialog = false
                    resumeWakeAfterEnrollment()
                }
            },
            title = { Text("Enregistrer un wake word") },
            text = {
                Column {
                    Text(
                        "Dis ton mot-clé (par exemple « Hey Édit »), puis appuie sur Enregistrer. " +
                            "Le téléphone écoute 2,5 s et le transcrit localement.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (enrollBusy) {
                        Text("Enregistrement et transcription…", style = MaterialTheme.typography.bodyMedium)
                    } else if (enrollText.isNotBlank()) {
                        AgentField(enrollText, { enrollText = it }, "Mot-clé reconnu (modifiable)")
                    }
                    enrollError?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                enrollBusy = true
                                enrollError = null
                                enrollText = ""
                                runCatching { AgentWakeWordEnroller.recordAndTranscribe(context) }
                                    .onSuccess { text ->
                                        if (text.isBlank()) enrollError = "Aucune parole détectée. Réessaie en parlant plus fort."
                                        else enrollText = text
                                    }
                                    .onFailure { enrollError = it.message ?: "Enregistrement impossible" }
                                enrollBusy = false
                            }
                        },
                        enabled = !enrollBusy,
                    ) {
                        Text(if (enrollText.isBlank()) "Enregistrer" else "Recommencer")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val phrase = enrollText.trim()
                        if (phrase.isNotEmpty()) {
                            prefs.setWakePhrase(phrase)
                            AgentLogStore.info("Wake word enregistré : « $phrase »")
                            showWakeWordDialog = false
                            resumeWakeAfterEnrollment()
                        }
                    },
                    enabled = !enrollBusy && enrollText.isNotBlank(),
                ) { Text("Utiliser ce mot-clé") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showWakeWordDialog = false
                        resumeWakeAfterEnrollment()
                    },
                    enabled = !enrollBusy,
                ) { Text("Annuler") }
            },
        )
    }
}

@Composable
private fun AgentStatusCard(
    status: JsonObject,
    vlmState: VlmState,
    modelName: String?,
    serviceRunning: Boolean,
    serviceMessage: String,
    gestureRunning: Boolean,
    gestureMessage: String,
) {
    val connected = status.get("ble_connected")?.asBoolean == true
    val glassesBattery = status.get("glasses_battery_percent")?.takeIf { !it.isJsonNull }?.asInt
    val phoneBattery = status.get("phone_battery_percent")?.takeIf { !it.isJsonNull }?.asInt
    val freeRam = status.get("free_ram_mb")?.takeIf { !it.isJsonNull }?.asInt
    val selected = status.get("selected_glasses")?.takeIf { it.isJsonPrimitive }?.asString ?: "?"
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(
                "VLM : ${modelLabel(vlmState, modelName)}  •  Service : ${if (serviceRunning) "actif" else "arrêté"}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Lunettes : $selected, ${if (connected) "BLE connecté" else "BLE déconnecté"}" +
                    (glassesBattery?.let { ", $it %" } ?: "") +
                    "  •  Téléphone : ${phoneBattery?.let { "$it %" } ?: "?"}" +
                    "  •  RAM libre : ${freeRam?.let { "$it Mo" } ?: "?"}",
                style = MaterialTheme.typography.bodySmall,
            )
            if (serviceRunning) {
                Text(serviceMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            if (gestureRunning) {
                Text("Gestes : $gestureMessage", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

private fun modelLabel(state: VlmState, modelName: String?): String = when (state) {
    VlmState.READY -> "prêt (${modelName ?: "local"})"
    VlmState.LOADING -> "chargement…"
    VlmState.ERROR -> "erreur"
    VlmState.UNLOADED -> "déchargé"
}

@Composable
private fun LunettesTab(
    status: JsonObject,
    busy: Boolean,
    firmwareSummary: String,
    onRefresh: () -> Unit,
    onCapture: () -> Unit,
    onReadScene: () -> Unit,
    onReadFirmware: () -> Unit,
    onTestVoice: () -> Unit,
    onOpenClassic: () -> Unit,
) {
    val connected = status.get("ble_connected")?.asBoolean == true
    val model = status.get("selected_glasses")?.takeIf { it.isJsonPrimitive }?.asString ?: "?"
    val battery = status.get("glasses_battery_percent")?.takeIf { !it.isJsonNull }?.asInt
    val charging = status.get("glasses_charging")?.takeIf { !it.isJsonNull }?.asBoolean
    val temperature = status.get("glasses_temperature_c")?.takeIf { !it.isJsonNull }?.asInt
    val wifiEnabled = status.get("wifi_enabled")?.takeIf { !it.isJsonNull }?.asBoolean
    val wifiPreferred = status.get("glasses_wifi_direct_preferred")?.takeIf { !it.isJsonNull }?.asBoolean
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Lunettes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(model, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        if (connected) "Connectées" else "Hors ligne",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("Batterie : ${battery?.let { "$it %" } ?: "inconnue"}${if (charging == true) " • en charge" else ""}", style = MaterialTheme.typography.bodyMedium)
                if (temperature != null) {
                    Text("Température : $temperature °C", style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    "Wi-Fi téléphone : ${if (wifiEnabled == true) "activé" else "désactivé"}" +
                        " • Wi-Fi direct préféré : ${if (wifiPreferred == true) "oui" else "non"}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (!connected) {
            TipCard("Connexion", "Les lunettes ne répondent pas en BLE. Ouvre CyanBridge classique pour les appairer ou les reconnecter.")
        }
        if (battery != null && battery <= 15 && charging != true) {
            TipCard("Batterie faible", "Sous 15 %, les lunettes ne démarrent pas le Wi-Fi pour la synchro. Pose-les sur le chargeur.")
        }
        if (temperature != null && temperature >= 70) {
            TipCard("Lunettes chaudes", "La puce Wi-Fi throttle à partir de 70 °C et coupe la synchro à 107 °C. Laisse-les refroidir.")
        }
        SectionTitle("Actions")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRefresh, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Rafraîchir") }
            OutlinedButton(onClick = onCapture, enabled = !busy && connected, modifier = Modifier.weight(1f)) { Text("Photo") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onReadScene, enabled = !busy && connected, modifier = Modifier.weight(1f)) { Text("Lire la scène") }
            OutlinedButton(onClick = onReadFirmware, enabled = !busy && connected, modifier = Modifier.weight(1f)) { Text("Firmware") }
        }
        if (busy) {
            Text("Action en cours…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        if (firmwareSummary.isNotBlank()) {
            Text(firmwareSummary, style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = onTestVoice, enabled = !busy) { Text("Tester la voix dans les lunettes") }
        SectionTitle("Live, synchro, OTA")
        Text(
            "L’aperçu live, la synchronisation des médias et les mises à jour OTA restent dans CyanBridge classique. L’onglet Lunettes d’Édit sert au diagnostic rapide et aux actions photo/scène.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(onClick = onOpenClassic) { Text("Ouvrir CyanBridge classique") }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SetupRow(title: String, ok: Boolean, detail: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        }
        if (!ok) {
            TextButton(onClick = action) { Text("Configurer") }
        } else {
            Text("OK", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun TipCard(title: String, text: String) {
    Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun DashboardTab(
    wakeEnabled: Boolean,
    onWakeChange: (Boolean) -> Unit,
    serviceRunning: Boolean,
    serviceMessage: String,
    wakePhrase: String,
    onConfigureWake: () -> Unit,
    journalEnabled: Boolean,
    onJournalChange: (Boolean) -> Unit,
    onTalk: () -> Unit,
    onDictate: () -> Unit,
    onSummarizeDay: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGlasses: () -> Unit,
    onOpenModels: () -> Unit,
    micGranted: Boolean,
    onTestBackend: () -> Unit,
    briefBusy: Boolean,
    onBrief: () -> Unit,
    memorySyncBusy: Boolean,
    cachedMemories: Int,
    onSyncMemory: () -> Unit,
    onOpenClassic: () -> Unit,
    notes: List<com.custom.agent.storage.AgentNoteEntity>,
    glassesStatus: JsonObject,
    backendOnline: Boolean?,
    backendEnabled: Boolean,
    vlmState: VlmState,
    useRemote: Boolean,
    localPath: String,
) {
    val glassesConnected = glassesStatus.get("ble_connected")?.asBoolean == true
    val glassesBattery = glassesStatus.get("glasses_battery_percent")?.takeIf { !it.isJsonNull }?.asInt
    val phoneBattery = glassesStatus.get("phone_battery_percent")?.takeIf { !it.isJsonNull }?.asInt
    val freeRam = glassesStatus.get("free_ram_mb")?.takeIf { !it.isJsonNull }?.asInt
    val selected = glassesStatus.get("selected_glasses")?.takeIf { it.isJsonPrimitive }?.asString ?: "?"
    val brain = when {
        useRemote -> "Cerveau PC"
        vlmState == VlmState.READY -> "VLM local"
        localPath.isNotBlank() -> "Local à charger"
        else -> "Mode démo"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Édit", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Build ${com.fersaiyan.cyanbridge.BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            if (serviceRunning) "À l’écoute — « $wakePhrase »" else "Prête quand tu veux",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        if (serviceRunning) "ON" else "OFF",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (serviceRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onTalk, modifier = Modifier.weight(1f)) { Text("Parler") }
                    OutlinedButton(onClick = { onWakeChange(!wakeEnabled) }, modifier = Modifier.weight(1f)) {
                        Text(if (wakeEnabled) "Couper" else "Wake word")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onConfigureWake, modifier = Modifier.weight(1f)) {
                        Text("Configurer le wake word")
                    }
                }
                if (serviceRunning) {
                    Text(serviceMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStatusCard(
                "Lunettes",
                if (glassesConnected) "Connectées" else "Hors ligne",
                glassesBattery?.let { "$it % • $selected" } ?: selected,
                Modifier.weight(1f),
            )
            MiniStatusCard(
                "PC",
                when (backendOnline) {
                    true -> "En ligne"
                    false -> "Hors ligne"
                    null -> "Vérification…"
                },
                if (backendEnabled) brain else "Mémoire PC coupée",
                Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStatusCard("Téléphone", "${phoneBattery?.let { "$it %" } ?: "—"}", "RAM libre ${freeRam?.let { "$it Mo" } ?: "?"}", Modifier.weight(1f))
            MiniStatusCard(
                "Mémoire",
                "${notes.size} souvenir${if (notes.size > 1) "s" else ""}",
                "cache PC $cachedMemories élément${if (cachedMemories > 1) "s" else ""}",
                Modifier.weight(1f),
            )
        }
        val allReady = micGranted && wakeEnabled && serviceRunning && backendOnline == true &&
            glassesConnected && (useRemote || vlmState == VlmState.READY)
        if (!allReady) {
            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Mise en route", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    SetupRow("Micro", micGranted, if (micGranted) "autorisé" else "à autoriser") {
                        if (!micGranted) onWakeChange(true)
                    }
                    SetupRow("Wake word", wakeEnabled && serviceRunning, if (wakeEnabled && serviceRunning) "écoute active" else "à activer") {
                        onConfigureWake()
                    }
                    SetupRow("Cerveau PC", backendOnline == true, when (backendOnline) { true -> "en ligne"; false -> "hors ligne"; null -> "vérification" }) {
                        onTestBackend()
                    }
                    SetupRow("Lunettes", glassesConnected, if (glassesConnected) "connectées" else "hors ligne") {
                        onOpenGlasses()
                    }
                    SetupRow("VLM", useRemote || vlmState == VlmState.READY, if (useRemote) "cerveau PC" else if (vlmState == VlmState.READY) "local chargé" else "mode démo") {
                        onOpenModels()
                    }
                }
            }
        }
        SectionTitle("Actions rapides")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onDictate, modifier = Modifier.weight(1f)) { Text("Dicter une note") }
            Button(onClick = onBrief, enabled = !briefBusy, modifier = Modifier.weight(1f)) {
                Text(if (briefBusy) "Brief…" else "Brief du jour")
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onSummarizeDay, modifier = Modifier.weight(1f)) { Text("Résumer la journée") }
            OutlinedButton(onClick = onOpenHistory, modifier = Modifier.weight(1f)) { Text("Historique") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenSettings, modifier = Modifier.weight(1f)) { Text("Réglages") }
            OutlinedButton(onClick = onOpenGlasses, modifier = Modifier.weight(1f)) { Text("Gérer les lunettes") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenClassic, modifier = Modifier.weight(1f)) { Text("Ouvrir CyanBridge classique") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onSyncMemory, enabled = !memorySyncBusy, modifier = Modifier.weight(1f)) {
                Text(if (memorySyncBusy) "Synchronisation…" else "Synchroniser la mémoire PC")
            }
        }
        SwitchRow(
            "Journal de journée",
            "Transcrit tout ce qui est dit et garde le wake word actif.",
            journalEnabled,
            onJournalChange,
        )
        if (notes.isNotEmpty()) {
            SectionTitle("Derniers souvenirs")
            notes.take(3).forEach { note ->
                Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Column(Modifier.padding(10.dp)) {
                        Text(note.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("${note.type} • ${noteDate(note.createdAt)}", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        AsterixTip(serviceRunning, glassesConnected, backendOnline, vlmState, useRemote, wakePhrase)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun MiniStatusCard(title: String, primary: String, detail: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(primary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.labelSmall, maxLines = 2)
        }
    }
}

@Composable
private fun AsterixTip(
    listening: Boolean,
    glassesConnected: Boolean,
    backendOnline: Boolean?,
    vlmState: VlmState,
    useRemote: Boolean,
    wakePhrase: String,
) {
    val quote = when {
        listening -> "La potion magique est prête : dis « $wakePhrase » et on y va."
        !glassesConnected -> "Pas de lunettes, pas de menhir : je reste dans ta poche."
        backendOnline == false -> "Par Toutatis, le PC fait dodo ! Je garde la potion pour plus tard."
        vlmState == VlmState.UNLOADED && !useRemote -> "Pas de VLM chargé : on peut quand même discuter en mode démo."
        else -> "Un petit coup de potion magique ? Appuie sur Parler."
    }
    Card(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text("Le conseil d’Astérix", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(quote, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun WakeWordTab(
    wakeEnabled: Boolean,
    onWakeChange: (Boolean) -> Unit,
    serviceRunning: Boolean,
    serviceMessage: String,
    wakePhrase: String,
    onApplyWakePhrase: (String) -> Unit,
    onRecordWakeWord: () -> Unit,
) {
    var phrase by remember(wakePhrase) { mutableStateOf(wakePhrase) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
        SectionTitle("Wake word d’Édit")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    if (serviceRunning) "Service d’écoute actif" else "Service d’écoute arrêté",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (serviceRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
                Text(
                    serviceMessage,
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Mot-clé actuel : « $wakePhrase »",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        SwitchRow(
            "Écoute du wake word",
            "Vosk hors-ligne dans un service de premier plan. Le mot-clé est reconnu sur le téléphone, puis la commande est transcrite et traitée.",
            wakeEnabled,
            onWakeChange,
        )
        SectionTitle("Choisir un mot-clé")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("hey édit", "hey cyan").forEach { preset ->
                OutlinedButton(onClick = { phrase = preset }, modifier = Modifier.weight(1f)) {
                    Text(preset, maxLines = 1)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("ok édit", "assistant").forEach { preset ->
                OutlinedButton(onClick = { phrase = preset }, modifier = Modifier.weight(1f)) {
                    Text(preset, maxLines = 1)
                }
            }
        }
        AgentField(phrase, { phrase = it }, "Mot-clé (modifiable)")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onApplyWakePhrase(phrase) }, enabled = phrase.isNotBlank()) {
                Text("Appliquer")
            }
            OutlinedButton(onClick = onRecordWakeWord) {
                Text("Enregistrer un wake word")
            }
        }
        Text(
            "Appliquer redémarre l’écoute si elle est active. Enregistrer coupe l’écoute, capture 2,5 s, transcrit avec Vosk et propose la phrase. C’est un mot-clé textuel personnalisé, pas un modèle acoustique entraîné.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ControlsTab(
    autoOcrEnabled: Boolean,
    onAutoOcrChange: (Boolean) -> Unit,
    transcriptionEnabled: Boolean,
    onTranscriptionChange: (Boolean) -> Unit,
    autoSpeakEnabled: Boolean,
    onAutoSpeakChange: (Boolean) -> Unit,
    journalEnabled: Boolean,
    onJournalChange: (Boolean) -> Unit,
    onSummarizeDay: () -> Unit,
    gestureEnabled: Boolean,
    onGestureChange: (Boolean) -> Unit,
    faceMemoryEnabled: Boolean,
    onFaceMemoryChange: (Boolean) -> Unit,
    sceneMemoryEnabled: Boolean,
    onSceneMemoryChange: (Boolean) -> Unit,
    ttsLanguage: String,
    onTtsLanguageChange: (String) -> Unit,
    webhookUrl: String,
    onWebhookUrlChange: (String) -> Unit,
    webhookToken: String,
    onWebhookTokenChange: (String) -> Unit,
    onTestStatus: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onDictate: () -> Unit,
    editBackendEnabled: Boolean,
    onEditBackendEnabledChange: (Boolean) -> Unit,
    editBackendUrl: String,
    onEditBackendUrlChange: (String) -> Unit,
    editBackendToken: String,
    onEditBackendTokenChange: (String) -> Unit,
    onTestBackend: () -> Unit,
    onUsePcBrain: () -> Unit,
    onRequestCalendar: () -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
        SectionTitle("Réactivité")
        SwitchRow(
            "Journal de journée",
            "Transcrit chaque phrase en notes « JOURNAL » locales et synchronisées au PC ; aucune lecture TTS pendant le journal. Dis « arrête le journal » ou coupe l’interrupteur.",
            journalEnabled,
            onJournalChange,
        )
        OutlinedButton(onClick = onSummarizeDay) { Text("Résumer la journée") }
        Text(
            "Envoie les notes JOURNAL du jour au PC, enregistre le résumé et le lit. Le backend doit être joignable.",
            style = MaterialTheme.typography.bodySmall,
        )
        SwitchRow(
            "Gestes des mains (caméra lunettes)",
            "Paume ouverte = dicter, pincement = valider, poing = annuler, balayage gauche = statut, droite = lire la scène. Lunettes HeyCyan sélectionnées.",
            gestureEnabled,
            onGestureChange,
        )
        SwitchRow(
            "Mémoire des personnes (visages)",
            "Enrôlement local automatique des visages ; résumé par personne, oubli après 30 jours si la personne n’est pas nommée. Aucune image ne quitte le téléphone.",
            faceMemoryEnabled,
            onFaceMemoryChange,
        )
        SwitchRow(
            "Mémoire des scènes (VLM)",
            "Toutes les 60 s, une image est décrite par le VLM (local ou PC) et enregistrée comme souvenir « SCENE » avec l’image. Nécessite un VLM configuré.",
            sceneMemoryEnabled,
            onSceneMemoryChange,
        )
        AgentField(ttsLanguage, onTtsLanguageChange, "Langue TTS (fr)")
        Spacer(Modifier.height(8.dp))

        SectionTitle("Capture & notes")
        SwitchRow(
            "OCR automatique",
            "Après une photo de l'agent : texte extrait localement, associé à l'image et à une note.",
            autoOcrEnabled,
            onAutoOcrChange,
        )
        SwitchRow(
            "Transcription nommée",
            "Chaque commande vocale est enregistrée avec titre, type, tags et résumé locaux.",
            transcriptionEnabled,
            onTranscriptionChange,
        )
        SwitchRow(
            "Lire la réponse (TTS)",
            "La réponse courte est lue dans les haut-parleurs des lunettes ou du téléphone.",
            autoSpeakEnabled,
            onAutoSpeakChange,
        )
        OutlinedButton(onClick = onDictate) {
            Text("Dicter une note maintenant")
        }
        Text(
            "Le prochain énoncé est transcrit et enregistré comme note nommée, sans mot-clé.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))

        SectionTitle("Cerveau PC (Édit backend)")
        SwitchRow(
            "Mémoire PC active",
            "Les notes, OCR et transcriptions sont poussés vers la mémoire vectorielle du PC ; les souvenirs pertinents sont injectés dans le prompt.",
            editBackendEnabled,
            onEditBackendEnabledChange,
        )
        AgentField(editBackendUrl, onEditBackendUrlChange, "URL du backend (ex. http://100.111.33.89:8787)")
        AgentField(editBackendToken, onEditBackendTokenChange, "Jeton Édit (optionnel)", password = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onTestBackend) { Text("Tester le PC") }
            OutlinedButton(onClick = onUsePcBrain) { Text("Utiliser le PC comme LLM") }
        }
        Text(
            "Le PC presque toujours allumé apporte le LLM 7B abliterated et la mémoire longue ; en cas d’échec, le téléphone reprend avec son petit modèle local.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))

        SectionTitle("Notifications")
        OutlinedButton(onClick = onOpenNotificationAccess) { Text("Autoriser l’accès aux notifications") }
        Text(
            "Ouvre les réglages Android d’accès aux notifications. Édit lit ensuite les dernières notifications avec l’outil read_notifications.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))

        SectionTitle("Agenda")
        OutlinedButton(onClick = onRequestCalendar) { Text("Autoriser l’agenda") }
        Text(
            "Édit peut lister et créer des rendez-vous avec rappel via le calendrier Android ; l’accès reste révocable dans les réglages système.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))

        SectionTitle("Automatisation")
        AgentField(webhookUrl, onWebhookUrlChange, "URL de webhook (ex. http://192.168.1.20:8080/agent)")
        AgentField(
            value = webhookToken,
            onValueChange = onWebhookTokenChange,
            label = "Jeton Bearer (optionnel)",
            password = true,
        )
        OutlinedButton(onClick = onTestStatus) {
            Text("Tester get_glasses_status")
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ModelsTab(
    localPath: String,
    importing: Boolean,
    vlmState: VlmState,
    vlmMessage: String?,
    remoteEnabled: Boolean,
    onRemoteEnabledChange: (Boolean) -> Unit,
    remoteBaseUrl: String,
    onRemoteBaseUrlChange: (String) -> Unit,
    remoteApiKey: String,
    onRemoteApiKeyChange: (String) -> Unit,
    remoteModel: String,
    onRemoteModelChange: (String) -> Unit,
    idleUnload: Int,
    onIdleUnloadChange: (Int) -> Unit,
    onPickModel: () -> Unit,
    onLoadModel: () -> Unit,
    onUnloadModel: () -> Unit,
) {
    var idleText by remember(idleUnload) { mutableStateOf(idleUnload.toString()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
        SectionTitle("VLM local (LiteRT-LM)")
        Text(
            if (localPath.isBlank()) "Aucun fichier sélectionné." else localPath,
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            when (vlmState) {
                VlmState.READY -> "Chargé : ${vlmMessage ?: "prêt"}"
                VlmState.LOADING -> "Chargement en cours…"
                VlmState.ERROR -> "Erreur : ${vlmMessage ?: "chargement impossible"}"
                VlmState.UNLOADED -> vlmMessage ?: "Déchargé"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPickModel, enabled = !importing) {
                Text(if (importing) "Import…" else "Choisir un modèle")
            }
            OutlinedButton(onClick = onLoadModel, enabled = localPath.isNotBlank() && !importing && vlmState != VlmState.LOADING) {
                Text("Charger")
            }
            OutlinedButton(onClick = onUnloadModel, enabled = vlmState == VlmState.READY) {
                Text("Décharger")
            }
        }
        AgentField(idleText, { value -> idleText = value.filter { it.isDigit() } }, "Déchargement après inactivité (secondes)")
        OutlinedButton(onClick = { idleText.toIntOrNull()?.let(onIdleUnloadChange) }) {
            Text("Appliquer le délai")
        }
        Text(
            "Le modèle est déchargé de la mémoire après ${idleUnload}s sans requête, et immédiatement via « Décharger ». " +
                "Il est rechargé à la première commande.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(16.dp))

        SectionTitle("VLM distant (OpenAI-compatible)")
        SwitchRow(
            "Utiliser le serveur distant en priorité",
            "En cas d'échec, l'agent retombe sur le modèle local s'il est configuré.",
            remoteEnabled,
            onRemoteEnabledChange,
        )
        AgentField(remoteBaseUrl, onRemoteBaseUrlChange, "URL de base (ex. http://hôte:11434/v1)")
        AgentField(remoteModel, onRemoteModelChange, "Modèle distant")
        AgentField(remoteApiKey, onRemoteApiKeyChange, "Clé API (optionnelle)", password = true)
        Text(
            "Les images sont envoyées en base64 uniquement lorsque le mode distant est actif.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun HistoryTab(
    notes: List<com.custom.agent.storage.AgentNoteEntity>,
    ocrRows: List<com.custom.agent.storage.AgentOcrEntity>,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { SectionTitle("Notes nommées (${notes.size})") }
        if (notes.isEmpty()) {
            item { EmptyLine("Aucune transcription ni note enregistrée.") }
        }
        items(notes, key = { "n${it.id}" }) { note ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(note.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${note.type} • ${note.tags} • ${noteDate(note.createdAt)} • ${note.source}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(note.content, style = MaterialTheme.typography.bodySmall, maxLines = 6)
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)); SectionTitle("OCR (${ocrRows.size})") }
        if (ocrRows.isEmpty()) {
            item { EmptyLine("Aucun OCR enregistré.") }
        }
        items(ocrRows, key = { "o${it.id}" }) { row ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(noteDate(row.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(row.text.ifBlank { "(texte vide)" }, style = MaterialTheme.typography.bodySmall, maxLines = 6)
                    Text(row.imagePath, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun DebugTab(
    logs: List<com.custom.agent.core.AgentLogEntry>,
    onRunCommand: (String, () -> Unit) -> Unit,
    onRunRawTool: (String) -> Unit,
    onClearLogs: () -> Unit,
) {
    var command by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var rawTool by remember { mutableStateOf("{\"tool\":\"get_glasses_status\",\"args\":{}}") }
    Column(Modifier.fillMaxSize().padding(vertical = 12.dp)) {
        SectionTitle("Tool calling")
        AgentField(command, { command = it }, "Commande (ex. lis le panneau, puis enregistre une note)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (command.isNotBlank() && !busy) {
                    busy = true
                    onRunCommand(command) { busy = false }
                }
            }, enabled = !busy) {
                Text(if (busy) "Exécution…" else "Exécuter")
            }
            OutlinedButton(onClick = { onRunRawTool(rawTool) }, enabled = !busy) {
                Text("Tester le JSON")
            }
        }
        AgentField(rawTool, { rawTool = it }, "Appel d'outil brut")
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Journal (${logs.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onClearLogs) { Text("Vider") }
        }
        LazyColumn(Modifier.fillMaxSize().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(logs, key = { "${it.timestamp}-${it.message.hashCode()}" }) { entry ->
                Text(
                    "${entry.formattedTime()} [${entry.level}] ${entry.message}",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
    )
}

@Composable
private fun EmptyLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AgentField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    password: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
}

private fun noteDate(timestamp: Long): String =
    SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(timestamp))
