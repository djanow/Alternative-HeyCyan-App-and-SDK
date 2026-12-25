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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.custom.agent.voice.GeminiAppHandoff
import com.custom.agent.voice.AgentWakeWordEnroller
import com.custom.agent.vision.VlmState
import com.fersaiyan.cyanbridge.MainActivity
import com.fersaiyan.cyanbridge.ui.nav.AppRoute
import com.fersaiyan.cyanbridge.ui.theme.CyanBridgeTheme
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


private val EditLightColors = lightColorScheme(
    primary = Color(0xFF0E625C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC9EAE4),
    onPrimaryContainer = Color(0xFF00201D),
    secondary = Color(0xFFB45B35),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDCCB),
    onSecondaryContainer = Color(0xFF3A0B00),
    tertiary = Color(0xFF7A5B00),
    onTertiary = Color.White,
    background = Color(0xFFF7F3EA),
    onBackground = Color(0xFF1E1B17),
    surface = Color(0xFFFFFBF4),
    onSurface = Color(0xFF1E1B17),
    surfaceVariant = Color(0xFFEDE5D8),
    onSurfaceVariant = Color(0xFF4E463B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFCF8EF),
    surfaceContainer = Color(0xFFF5F0E5),
    surfaceContainerHigh = Color(0xFFEFE9DC),
    surfaceContainerHighest = Color(0xFFE9E2D5),
    outline = Color(0xFF81776A),
    outlineVariant = Color(0xFFD4C8B8),
    error = Color(0xFFB3261E),
    onError = Color.White,
)

private val EditDarkColors = darkColorScheme(
    primary = Color(0xFF7FD6CD),
    onPrimary = Color(0xFF003733),
    primaryContainer = Color(0xFF0A4B47),
    onPrimaryContainer = Color(0xFFC9EAE4),
    secondary = Color(0xFFF2A07A),
    onSecondary = Color(0xFF4A1A00),
    secondaryContainer = Color(0xFF6E341D),
    onSecondaryContainer = Color(0xFFFFDCCB),
    tertiary = Color(0xFFECCB69),
    onTertiary = Color(0xFF3F2E00),
    background = Color(0xFF12110F),
    onBackground = Color(0xFFE9E2D7),
    surface = Color(0xFF1B1916),
    onSurface = Color(0xFFE9E2D7),
    surfaceVariant = Color(0xFF2A2723),
    onSurfaceVariant = Color(0xFFD0C6B7),
    surfaceContainerLowest = Color(0xFF0D0C0B),
    surfaceContainerLow = Color(0xFF191714),
    surfaceContainer = Color(0xFF1F1C18),
    surfaceContainerHigh = Color(0xFF2A2620),
    surfaceContainerHighest = Color(0xFF353029),
    outline = Color(0xFF968B7D),
    outlineVariant = Color(0xFF4A453E),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

class AgentActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CyanBridgeTheme {
                AgentScreen()
            }
        }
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
    val geminiAppEnabled by prefs.geminiAppEnabled.collectAsState()
    val skipMediaTranscription by prefs.skipMediaTranscription.collectAsState()
    val usePcTts by prefs.usePcTts.collectAsState()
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
    val notes by core.repository.notes.collectAsState(initial = emptyList())
    val ocrRows by core.repository.ocr.collectAsState(initial = emptyList())
    val chatMessages by core.repository.chat.collectAsState(initial = emptyList())
    val logs by AgentLogStore.entries.collectAsState()

    var selectedTab by remember { mutableStateOf(0) }
    var briefBusy by remember { mutableStateOf(false) }
    var chatBusy by remember { mutableStateOf(false) }
    var memorySyncBusy by remember { mutableStateOf(false) }
    var cachedMemories by remember { mutableStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var pendingDictation by remember { mutableStateOf(false) }
    var pendingJournal by remember { mutableStateOf(false) }
    var pendingGesture by remember { mutableStateOf(false) }
    var pendingEnroll by remember { mutableStateOf(false) }
    var pendingAsk by remember { mutableStateOf(false) }
    var backendOnline by remember { mutableStateOf<Boolean?>(null) }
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

    fun sendChat(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || chatBusy) return
        scope.launch {
            chatBusy = true
            val answer = runCatching { core.runner.run(clean) }
                .getOrElse { error ->
                    AgentLogStore.error("Commande impossible", error)
                    "Erreur : ${error.message}"
                }
            AgentLogStore.add("ANSWER", answer)
            if (core.prefs.autoSpeakEnabled.value) {
                runCatching { core.speaker.speak(answer, core.prefs.ttsLanguage.value) }
            }
            chatBusy = false
        }
    }

    fun testVoice() {
        scope.launch {
            val ok = runCatching {
                core.speaker.speak(
                    "Bonjour, je suis Édit. Tu m'entends dans les lunettes ?",
                    prefs.ttsLanguage.value,
                )
            }.getOrDefault(false)
            AgentLogStore.info(if (ok) "Test voix envoyé" else "Test voix non confirmé")
        }
    }

    fun activatePcBrain() {
        prefs.setUseRemoteVlm(true)
        prefs.setRemoteBaseUrl(editBackendUrl.trimEnd('/') + "/v1")
        prefs.setRemoteModel("edit")
        prefs.setRemoteApiKey(editBackendToken)
        AgentLogStore.info("Cerveau PC activé comme VLM distant")
    }

    fun stopAllCamera() {
        prefs.setGestureEnabled(false)
        prefs.setFaceMemoryEnabled(false)
        prefs.setSceneMemoryEnabled(false)
        pendingGesture = false
        context.startService(
            Intent(context, AgentGestureService::class.java).setAction(AgentGestureService.ACTION_STOP),
        )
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

    fun syncMemory() {
        if (memorySyncBusy) return
        scope.launch {
            memorySyncBusy = true
            val synced = runCatching { core.repository.syncMemoryCache() }.getOrDefault(0)
            cachedMemories = withContext(Dispatchers.IO) {
                runCatching { core.repository.memoryCacheCount() }.getOrDefault(0)
            }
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
            deviceStatus = withContext(Dispatchers.IO) { core.tools.glassesStatus() }
            if (tick % 5 == 0) {
                backendOnline = if (core.editBackend.isEnabled()) {
                    withContext(Dispatchers.IO) { core.editBackend.health().contains("\"status\":\"ok\"") }
                } else {
                    false
                }
            }
            tick++
            delay(2_000)
        }
    }
    LaunchedEffect(Unit) {
        cachedMemories = withContext(Dispatchers.IO) {
            runCatching { core.repository.memoryCacheCount() }.getOrDefault(0)
        }
    }
    LaunchedEffect(backendOnline) {
        if (backendOnline == true) syncMemory()
    }
    LaunchedEffect(Unit) {
        if (prefs.wakeWordEnabled.value) {
            val microphone = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (!microphone) {
                permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            } else if (serviceRunning.not()) {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, AgentWakeService::class.java).setAction(AgentWakeService.ACTION_START),
                )
            }
        }
    }

    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) EditDarkColors else EditLightColors) {
    val isSubpage = selectedTab in listOf(1, 3, 4, 7)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    val pageTitle = when (selectedTab) {
                        2 -> "Lunettes"
                        5 -> "Historique"
                        6 -> "Discussion"
                        8, 1, 3, 4, 7 -> "Réglages"
                        else -> null
                    }
                    if (pageTitle != null) {
                        Text(pageTitle, fontWeight = FontWeight.SemiBold)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Édit",
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold,
                                fontSize = 28.sp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .background(
                                        if (backendOnline == true) Color(0xFF2D9C68) else MaterialTheme.colorScheme.outline,
                                        CircleShape,
                                    )
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (backendOnline == true) "PC en ligne" else "Mode local",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (isSubpage) {
                        TextButton(onClick = { selectedTab = 8 }) { Text("← Retour") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            AgentBottomBar(selectedTab) { target ->
                selectedTab = target
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp)) {
                when (selectedTab) {
                    0 -> DashboardTab(
                        wakeEnabled = wakeEnabled,
                        onWakeChange = { toggleWake(it) },
                        serviceRunning = serviceRunning,
                        serviceMessage = serviceMessage,
                        wakePhrase = wakePhrase,
                        onConfigureWake = { selectedTab = 1 },
                        journalEnabled = journalEnabled,
                        onJournalChange = { enabled -> if (enabled) startJournal() else stopJournal() },
                        onTalk = { startAsk() },
                        onDictate = { startDictation() },
                        onSummarizeDay = { summarizeDay() },
                        briefBusy = briefBusy,
                        onBrief = { generateBrief() },
                        memorySyncBusy = memorySyncBusy,
                        cachedMemories = cachedMemories,
                        onSyncMemory = { syncMemory() },
                        onOpenHistory = { selectedTab = 5 },
                        onOpenGeminiLive = { context.startActivity(AppRoute.GEMINI_LIVE.intent(context)) },
                        onOpenDiscussion = { selectedTab = 6 },
                        onOpenGlasses = { selectedTab = 2 },
                        notes = notes,
                        glassesStatus = deviceStatus,
                        backendOnline = backendOnline,
                        backendEnabled = editBackendEnabled,
                        vlmState = vlmStatus.state,
                        useRemote = useRemote,
                        onUsePcBrain = { activatePcBrain() },
                        localPath = localPath,
                    )
                    1 -> WakeWordTab(
                        wakeEnabled = wakeEnabled,
                        journalEnabled = journalEnabled,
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
                        onTestVoice = { testVoice() },
                    )
                    2 -> GlassesTab(
                        glassesStatus = deviceStatus,
                        wakeEnabled = wakeEnabled,
                        wakePhrase = wakePhrase,
                        serviceRunning = serviceRunning,
                        serviceMessage = serviceMessage,
                        gestureRunning = gestureRunning,
                        gestureMessage = gestureMessage,
                        vlmState = vlmStatus.state,
                        modelName = vlmStatus.modelName,
                        useRemote = useRemote,
                        backendOnline = backendOnline,
                        backendEnabled = editBackendEnabled,
                        cameraRequested = gestureEnabled || faceMemoryEnabled || sceneMemoryEnabled,
                        onTestVoice = { testVoice() },
                        onStopCamera = { stopAllCamera() },
                        onOpenCyanBridge = { context.startActivity(Intent(context, MainActivity::class.java)) },
                    )
                    3 -> ControlsTab(
                        autoOcrEnabled = autoOcrEnabled,
                        onAutoOcrChange = prefs::setAutoOcrEnabled,
                        transcriptionEnabled = transcriptionEnabled,
                        onTranscriptionChange = prefs::setTranscriptionEnabled,
                        autoSpeakEnabled = autoSpeakEnabled,
                        onAutoSpeakChange = prefs::setAutoSpeakEnabled,
                        geminiAppEnabled = geminiAppEnabled,
                        onGeminiAppChange = prefs::setGeminiAppEnabled,
                        skipMediaTranscription = skipMediaTranscription,
                        onSkipMediaChange = prefs::setSkipMediaTranscription,
                        usePcTts = usePcTts,
                        onUsePcTtsChange = prefs::setUsePcTts,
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
                        gestureRunning = gestureRunning,
                        gestureMessage = gestureMessage,
                        onStopCamera = { stopAllCamera() },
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
                        onUsePcBrain = { activatePcBrain() },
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
                    6 -> DiscussionTab(
                        chatMessages = chatMessages,
                        busy = chatBusy,
                        onSend = { sendChat(it) },
                    )
                    8 -> SettingsHubTab(
                        wakePhrase = wakePhrase,
                        serviceRunning = serviceRunning,
                        onOpenWake = { selectedTab = 1 },
                        onOpenControls = { selectedTab = 3 },
                        onOpenModels = { selectedTab = 4 },
                        onOpenTasker = { context.startActivity(AppRoute.EXTERNAL_ASSISTANT_SETUP.intent(context)) },
                        onOpenDebug = { selectedTab = 7 },
                    )
                    else -> DebugTab(
                        logs = logs,
                        onTestGeminiApp = {
                            val opened = GeminiAppHandoff.open(context, "Question de test Édit")
                            AgentLogStore.info(if (opened) "Test app Gemini : ouverte" else "Test app Gemini : indisponible")
                        },
                        onTestPcTts = {
                            scope.launch {
                                val ok = runCatching {
                                    core.speaker.speak(
                                        "Bonjour Jean-Marc, je suis Édit. Tu m'entends mieux comme ça ?",
                                        "fr",
                                    )
                                }.getOrDefault(false)
                                AgentLogStore.info(if (ok) "Test TTS PC : OK" else "Test TTS PC : échec")
                            }
                        },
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
    useRemote: Boolean,
    backendOnline: Boolean?,
    backendEnabled: Boolean,
) {
    val connected = status.get("ble_connected")?.asBoolean == true
    val glassesBattery = status.get("glasses_battery_percent")?.takeIf { !it.isJsonNull }?.asInt
    val phoneBattery = status.get("phone_battery_percent")?.takeIf { !it.isJsonNull }?.asInt
    val freeRam = status.get("free_ram_mb")?.takeIf { !it.isJsonNull }?.asInt
    val selected = status.get("selected_glasses")?.takeIf { it.isJsonPrimitive }?.asString ?: "?"
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(12.dp)) {
            val brain = brainLabel(useRemote, backendOnline, vlmState, modelName, backendEnabled)
            Text(
                "Cerveau : $brain  •  Service : ${if (serviceRunning) "actif" else "arrêté"}",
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

private fun brainLabel(
    useRemote: Boolean,
    backendOnline: Boolean?,
    vlmState: VlmState,
    modelName: String?,
    backendEnabled: Boolean,
): String = when {
    useRemote && backendOnline == true -> "PC (edit)"
    useRemote && backendOnline == false -> "PC hors ligne"
    useRemote -> "PC (vérification…)"
    vlmState == VlmState.READY -> "local (${modelName ?: "modèle"})"
    vlmState == VlmState.LOADING -> "local en chargement"
    backendEnabled -> "aucun — activez le PC"
    else -> "aucun"
}

private fun modelLabel(state: VlmState, modelName: String?): String = when (state) {
    VlmState.READY -> "prêt (${modelName ?: "local"})"
    VlmState.LOADING -> "chargement…"
    VlmState.ERROR -> "erreur"
    VlmState.UNLOADED -> "déchargé"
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
    briefBusy: Boolean,
    onBrief: () -> Unit,
    memorySyncBusy: Boolean,
    cachedMemories: Int,
    onSyncMemory: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenGeminiLive: () -> Unit,
    onOpenDiscussion: () -> Unit,
    onOpenGlasses: () -> Unit,
    notes: List<com.custom.agent.storage.AgentNoteEntity>,
    glassesStatus: JsonObject,
    backendOnline: Boolean?,
    backendEnabled: Boolean,
    vlmState: VlmState,
    useRemote: Boolean,
    onUsePcBrain: () -> Unit,
    localPath: String,
) {
    val glassesConnected = glassesStatus.get("ble_connected")?.asBoolean == true
    val glassesBattery = glassesStatus.get("glasses_battery_percent")?.takeIf { !it.isJsonNull }?.asInt
    val phoneBattery = glassesStatus.get("phone_battery_percent")?.takeIf { !it.isJsonNull }?.asInt
    val selected = glassesStatus.get("selected_glasses")?.takeIf { it.isJsonPrimitive }?.asString
        ?.takeUnless { it.isBlank() || it.equals("unknown", ignoreCase = true) } ?: "Aucune"
    val brain = brainLabel(useRemote, backendOnline, vlmState, null, backendEnabled)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        VoiceHero(
            serviceRunning = serviceRunning,
            serviceMessage = serviceMessage,
            wakePhrase = wakePhrase,
            wakeEnabled = wakeEnabled,
            onWakeChange = onWakeChange,
            onTalk = onTalk,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip(
                label = if (glassesConnected) "Lunettes connectées" else "Lunettes hors ligne",
                detail = glassesBattery?.let { "$it %" } ?: selected,
                active = glassesConnected,
                modifier = Modifier.weight(1f),
            )
            StatusChip(
                label = "Cerveau : ${if (useRemote) "PC" else "local"}",
                detail = if (backendOnline == true) "en ligne" else if (useRemote) "hors ligne" else brain,
                active = backendOnline == true || !useRemote,
                modifier = Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onConfigureWake, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp)) {
                Text("Configurer le wake word")
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (serviceRunning) "Écoute active" else "Écoute arrêtée",
                style = MaterialTheme.typography.labelMedium,
                color = if (serviceRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text("Raccourcis", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FeatureTile(
                title = "Gemini Live",
                subtitle = "Conversation vocale et vision",
                icon = Icons.Outlined.AutoAwesome,
                onClick = onOpenGeminiLive,
                modifier = Modifier.weight(1f),
            )
            FeatureTile(
                title = "Discussion",
                subtitle = "Écrire à Édit",
                icon = Icons.Outlined.ChatBubbleOutline,
                onClick = onOpenDiscussion,
                modifier = Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FeatureTile(
                title = "Lunettes",
                subtitle = if (glassesConnected) "Batterie $glassesBattery %" else "Connecter les lunettes",
                icon = Icons.Outlined.Visibility,
                onClick = onOpenGlasses,
                modifier = Modifier.weight(1f),
            )
            FeatureTile(
                title = "Historique",
                subtitle = "Journal et souvenirs",
                icon = Icons.Outlined.History,
                onClick = onOpenHistory,
                modifier = Modifier.weight(1f),
            )
        }
        Text("Aujourd'hui", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onBrief, enabled = !briefBusy, modifier = Modifier.weight(1f)) {
                Text(if (briefBusy) "Brief…" else "Brief du jour")
            }
            OutlinedButton(onClick = onDictate, modifier = Modifier.weight(1f)) {
                Text("Dicter une note")
            }
        }
        SwitchRow(
            "Journal de journée",
            "Transcrit les conversations et garde le wake word actif. Coupe-le si tu ne veux que les commandes.",
            journalEnabled,
            onJournalChange,
        )
        if (notes.isNotEmpty()) {
            Text("Derniers souvenirs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            notes.take(3).forEach { note ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(note.title.ifBlank { "Souvenir" }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(note.content.take(180), style = MaterialTheme.typography.bodySmall, maxLines = 3)
                    }
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Mémoire", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "$cachedMemories souvenirs disponibles hors ligne. Le PC garde la mémoire longue et l'historique Obsidian.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                OutlinedButton(onClick = onSyncMemory, enabled = !memorySyncBusy) {
                    Text(if (memorySyncBusy) "Synchronisation…" else "Synchroniser la mémoire PC")
                }
            }
        }
        if (!useRemote) {
            Button(onClick = onUsePcBrain, modifier = Modifier.fillMaxWidth()) {
                Text("Activer le cerveau PC")
            }
            Text(
                "Le PC apporte le LLM, le STT, la mémoire longue et la voix naturelle.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onSummarizeDay) { Text("Résumer la journée") }
    }
}

@Composable
private fun VoiceHero(
    serviceRunning: Boolean,
    serviceMessage: String,
    wakePhrase: String,
    wakeEnabled: Boolean,
    onWakeChange: (Boolean) -> Unit,
    onTalk: () -> Unit,
) {
    val pulse = rememberInfiniteTransition(label = "voice-pulse")
    val ringScale by pulse.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Reverse),
        label = "ring-scale",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF0C4F4A), Color(0xFF123B39), Color(0xFF17332F))
                )
            )
            .padding(22.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "ASSISTANTE",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.7f),
                    letterSpacing = 2.sp,
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .size(7.dp)
                        .background(if (serviceRunning) Color(0xFF8BE3B6) else Color.White.copy(alpha = 0.45f), CircleShape)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (serviceRunning) "À l'écoute" else "Prête",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.78f),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Bonjour Jean-Marc.",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 31.sp,
                color = Color.White,
            )
            Text(
                if (serviceRunning) "Je t'écoute. Dis « $wakePhrase »." else "Prête quand tu veux.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.78f),
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(64.dp)
                            .scale(ringScale)
                            .background(Color.White.copy(alpha = 0.08f), CircleShape)
                    )
                    Button(
                        onClick = onTalk,
                        shape = CircleShape,
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF0C4F4A),
                        ),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    ) {
                        Icon(Icons.Outlined.Mic, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Parler", fontWeight = FontWeight.SemiBold)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        if (wakeEnabled) "Wake word actif" else "Wake word coupé",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                    Text(
                        "« $wakePhrase »",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f),
                    )
                }
                Switch(
                    checked = wakeEnabled,
                    onCheckedChange = onWakeChange,
                    colors = androidx.compose.material3.SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF67BEB5),
                        uncheckedThumbColor = Color.White.copy(alpha = 0.75f),
                        uncheckedTrackColor = Color.White.copy(alpha = 0.22f),
                        uncheckedBorderColor = Color.White.copy(alpha = 0.35f),
                    ),
                )
            }
            if (serviceRunning && serviceMessage.isNotBlank()) {
                Text(
                    serviceMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.6f),
                )
            }
        }
    }
}

@Composable
private fun StatusChip(
    label: String,
    detail: String,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier.size(7.dp).background(
                    if (active) Color(0xFF2D9C68) else MaterialTheme.colorScheme.outline,
                    CircleShape,
                )
            )
            Column {
                Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun FeatureTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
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
    journalEnabled: Boolean,
    onWakeChange: (Boolean) -> Unit,
    serviceRunning: Boolean,
    serviceMessage: String,
    wakePhrase: String,
    onApplyWakePhrase: (String) -> Unit,
    onRecordWakeWord: () -> Unit,
    onTestVoice: () -> Unit,
) {
    var phrase by remember(wakePhrase) { mutableStateOf(wakePhrase) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
        SectionTitle("Mot-clé de réveil d’Édit")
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
                if (wakePhrase.equals("hey cyan", ignoreCase = true)) {
                    Text(
                        "Ancien mot-clé par défaut : choisis « hey édit » puis Appliquer pour qu’Édit réponde à son nom.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        SwitchRow(
            "Écoute du wake word",
            "Vosk hors-ligne dans un service de premier plan. Le mot-clé est reconnu via le micro du téléphone ou celui des lunettes si elles sont connectées, puis la commande est transcrite et traitée.",
            wakeEnabled,
            onWakeChange,
        )
        Text(
            "Quand l’écoute est active avec les lunettes connectées, la diode bleue clignote et un petit bip se fait entendre : c’est le micro des lunettes, pas un crash.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (journalEnabled) {
            Text(
                "Journal de journée actif : chaque phrase est transcrite sans wake word. Coupe-le sur Accueil pour n’écouter que le mot-clé.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        SectionTitle("Choisir un mot-clé")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("ok édit", "hey édit").forEach { preset ->
                OutlinedButton(onClick = { phrase = preset }, modifier = Modifier.weight(1f)) {
                    Text(preset, maxLines = 1)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("hey cyan", "assistant").forEach { preset ->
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
        OutlinedButton(onClick = onTestVoice) { Text("Tester la voix dans les lunettes") }
        Text(
            "Appliquer redémarre l’écoute si elle est active. Enregistrer coupe l’écoute, capture 2,5 s, transcrit avec Vosk et propose la phrase. C’est un mot-clé textuel personnalisé, pas un modèle acoustique entraîné.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun GlassesTab(
    glassesStatus: JsonObject,
    wakeEnabled: Boolean,
    wakePhrase: String,
    serviceRunning: Boolean,
    serviceMessage: String,
    gestureRunning: Boolean,
    gestureMessage: String,
    vlmState: VlmState,
    modelName: String?,
    useRemote: Boolean,
    backendOnline: Boolean?,
    backendEnabled: Boolean,
    cameraRequested: Boolean,
    onTestVoice: () -> Unit,
    onStopCamera: () -> Unit,
    onOpenCyanBridge: () -> Unit,
) {
    val connected = glassesStatus.get("ble_connected")?.asBoolean == true
    val selected = glassesStatus.get("selected_glasses")?.takeIf { it.isJsonPrimitive }?.asString
        ?.takeUnless { it.isBlank() || it.equals("unknown", ignoreCase = true) } ?: "Aucune"
    val battery = glassesStatus.get("glasses_battery_percent")?.takeIf { !it.isJsonNull }?.asInt
    val charging = glassesStatus.get("glasses_charging")?.takeIf { !it.isJsonNull }?.asBoolean == true
    val temperature = glassesStatus.get("glasses_temperature_c")?.takeIf { !it.isJsonNull }?.asDouble
    val phoneBattery = glassesStatus.get("phone_battery_percent")?.takeIf { !it.isJsonNull }?.asInt
    val freeRam = glassesStatus.get("free_ram_mb")?.takeIf { !it.isJsonNull }?.asInt
    val glassesName = if (selected == "Aucune") "Aucune lunette appairée"
    else selected.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    if (connected) "Connectées" else "Déconnectées",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
                Text(glassesName, style = MaterialTheme.typography.bodyMedium)
                if (connected) {
                    Text(
                        "Batterie lunettes : ${battery?.let { "$it %" } ?: "—"}" +
                            (if (charging) " (en charge)" else "") +
                            (temperature?.let { " • ${"%.1f".format(it)} °C" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text(
                        "Aucune liaison BLE. Ouvre CyanBridge pour appairer ou reconnecter les lunettes.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    "Téléphone : ${phoneBattery?.let { "$it %" } ?: "—"} • RAM libre : ${freeRam?.let { "$it Mo" } ?: "?"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        SectionTitle("Assistant")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    "Cerveau : ${brainLabel(useRemote, backendOnline, vlmState, modelName, backendEnabled)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (wakeEnabled) "Wake word actif — « $wakePhrase »" else "Wake word coupé",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (serviceRunning) {
                    Text(serviceMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        SectionTitle("Caméra")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    if (gestureRunning) "Caméra active — diode bleue allumée" else "Caméra inactive",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (gestureRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
                Text(
                    if (gestureRunning) gestureMessage else "Aucun flux caméra des lunettes.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onOpenCyanBridge, modifier = Modifier.fillMaxWidth()) {
            Text("Gérer les lunettes (CyanBridge)")
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onTestVoice, modifier = Modifier.fillMaxWidth()) {
            Text("Tester la voix dans les lunettes")
        }
        if (cameraRequested || gestureRunning) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onStopCamera, modifier = Modifier.fillMaxWidth()) {
                Text("Couper la caméra")
            }
        }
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
    geminiAppEnabled: Boolean,
    onGeminiAppChange: (Boolean) -> Unit,
    skipMediaTranscription: Boolean,
    onSkipMediaChange: (Boolean) -> Unit,
    usePcTts: Boolean,
    onUsePcTtsChange: (Boolean) -> Unit,
    journalEnabled: Boolean,
    onJournalChange: (Boolean) -> Unit,
    onSummarizeDay: () -> Unit,
    gestureEnabled: Boolean,
    onGestureChange: (Boolean) -> Unit,
    gestureRunning: Boolean,
    gestureMessage: String,
    onStopCamera: () -> Unit,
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
        SectionTitle("Caméra & micro")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    if (gestureRunning) "Caméra active — diode bleue allumée" else "Caméra inactive",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (gestureRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
                Text(
                    if (gestureRunning) gestureMessage else "Aucun flux caméra des lunettes.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onStopCamera,
                    enabled = gestureEnabled || faceMemoryEnabled || sceneMemoryEnabled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Tout couper (caméra)")
                }
            }
        }
        Text(
            "Gestes, mémoire des personnes et mémoire des scènes gardent le flux caméra ouvert : c’est la diode bleue. La mémoire des scènes prend aussi une photo toutes les 60 s. Ce bouton coupe les trois.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        SectionTitle("Réactivité")
        SwitchRow(
            "Ne pas transcrire vidéos/musique",
            "Quand une vidéo ou de la musique joue, le journal ignore la phrase. Les commandes « ok édit » restent possibles ; désactive si tu veux transcrire aussi les médias.",
            skipMediaTranscription,
            onSkipMediaChange,
        )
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
            "Paume ouverte = dicter, pincement = valider, poing = annuler, balayage gauche = statut, droite = lire la scène. Garde la caméra ouverte (diode bleue) tant que c’est allumé.",
            gestureEnabled,
            onGestureChange,
        )
        SwitchRow(
            "Mémoire des personnes (visages)",
            "Enrôlement local automatique des visages ; résumé par personne, oubli après 30 jours si la personne n’est pas nommée. Aucune image ne quitte le téléphone. Garde la caméra ouverte tant que c’est allumé.",
            faceMemoryEnabled,
            onFaceMemoryChange,
        )
        SwitchRow(
            "Mémoire des scènes (VLM)",
            "Toutes les 60 s, une image est prise par les lunettes, décrite par le VLM (local ou PC) et enregistrée comme souvenir « SCENE » avec l’image. Garde la caméra ouverte et nécessite un VLM configuré.",
            sceneMemoryEnabled,
            onSceneMemoryChange,
        )
        AgentField(ttsLanguage, onTtsLanguageChange, "Langue TTS (fr)")
        SwitchRow(
            "Voix naturelle PC (Pocket TTS)",
            "Lit les réponses en français avec la voix neuronale du PC (estelle) ; repli sur le TTS Android si le PC est indisponible.",
            usePcTts,
            onUsePcTtsChange,
        )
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

        SectionTitle("Questions -> Gemini")
        SwitchRow(
            "Ouvrir les questions dans Gemini",
            "Les questions générales partent vers l'app Gemini ou gemini.google.com ; les commandes photo/OCR/notes restent sur Édit. Si Gemini manque, le PC répond.",
            geminiAppEnabled,
            onGeminiAppChange,
        )
        Text(
            "Android ne fournit pas d'API officielle pour envoyer une question à l'app Gemini : selon la version, elle peut demander une confirmation ou ne pas se préremplir.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        if (notes.isEmpty() && ocrRows.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Outlined.History,
                    title = "Rien à relire pour l’instant",
                    text = "Dicte une note ou demande une photo : les résumés, OCR et souvenirs apparaîtront ici.",
                )
            }
        } else {
        item { SectionTitle("Notes (${notes.size})") }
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
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(12.dp)) {
                    Text(noteDate(row.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(row.text.ifBlank { "(texte vide)" }, style = MaterialTheme.typography.bodySmall, maxLines = 6)
                    Text(row.imagePath, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        }
    }
}

@Composable
private fun DiscussionTab(
    chatMessages: List<com.custom.agent.storage.AgentChatEntity>,
    busy: Boolean,
    onSend: (String) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(vertical = 12.dp)) {
        if (chatMessages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Outlined.ChatBubbleOutline,
                    title = "Commence une conversation",
                    text = "Écris à Édit ou reviens à l’accueil pour lui parler à voix haute. Les échanges restent enregistrés.",
                )
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp),
        ) {
            items(chatMessages, key = { it.id }) { message ->
                val assistant = message.role == "assistant"
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (assistant) 0.dp else 56.dp,
                            end = if (assistant) 56.dp else 0.dp,
                        )
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text(
                            if (assistant) "Édit" else "Vous",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(message.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Écrire à Édit…") },
                maxLines = 4,
                enabled = !busy,
                shape = RoundedCornerShape(22.dp),
            )
            Button(
                onClick = {
                    val text = input
                    if (text.isNotBlank() && !busy) {
                        input = ""
                        onSend(text)
                    }
                },
                enabled = input.isNotBlank() && !busy,
            ) {
                Text(if (busy) "…" else "Envoyer")
            }
        }
    }
}

@Composable
private fun DebugTab(
    logs: List<com.custom.agent.core.AgentLogEntry>,
    onTestGeminiApp: () -> Unit,
    onTestPcTts: () -> Unit,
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
            OutlinedButton(onClick = onTestGeminiApp) {
                Text("Tester l'app Gemini")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onTestPcTts) {
                Text("Tester TTS PC")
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
private fun EmptyState(icon: ImageVector, title: String, text: String) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(30.dp))
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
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


@Composable
private fun AgentBottomBar(selectedTab: Int, onSelect: (Int) -> Unit) {
    val destinations = listOf(
        Triple(0, "Accueil", Icons.Outlined.Mic),
        Triple(2, "Lunettes", Icons.Outlined.Visibility),
        Triple(6, "Discussion", Icons.Outlined.ChatBubbleOutline),
        Triple(5, "Historique", Icons.Outlined.History),
        Triple(8, "Réglages", Icons.Outlined.Settings),
    )
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
    ) {
        destinations.forEach { (index, label, icon) ->
            NavigationBarItem(
                selected = selectedTab == index,
                onClick = { onSelect(index) },
                modifier = Modifier.semantics { contentDescription = label },
                icon = { Icon(icon, contentDescription = null) },
                label = { Text(label, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun SettingsHubTab(
    wakePhrase: String,
    serviceRunning: Boolean,
    onOpenWake: () -> Unit,
    onOpenControls: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenTasker: () -> Unit,
    onOpenDebug: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "Configure Édit sans quitter l’essentiel.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SettingsRow(
            title = "Mot-clé et écoute",
            subtitle = "« $wakePhrase » · ${if (serviceRunning) "écoute active" else "écoute arrêtée"}",
            icon = Icons.Outlined.Mic,
            onClick = onOpenWake,
        )
        SettingsRow(
            title = "Contrôles",
            subtitle = "Voix, journal, caméra, mémoire, automatisation",
            icon = Icons.Outlined.Settings,
            onClick = onOpenControls,
        )
        SettingsRow(
            title = "Modèles",
            subtitle = "VLM local et cerveau sur le PC",
            icon = Icons.Outlined.AutoAwesome,
            onClick = onOpenModels,
        )
        SettingsRow(
            title = "Tasker et plugins",
            subtitle = "Automatisation du téléphone et des lunettes",
            icon = Icons.Outlined.Summarize,
            onClick = onOpenTasker,
        )
        SettingsRow(
            title = "Debug",
            subtitle = "Tests, outils bruts et journaux",
            icon = Icons.Outlined.EditNote,
            onClick = onOpenDebug,
        )
    }
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.outline)
        }
    }
}
