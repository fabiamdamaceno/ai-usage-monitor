package com.aiusagemonitor.app.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aiusagemonitor.app.data.SetupLink
import com.aiusagemonitor.app.data.SnapshotRepository
import com.aiusagemonitor.app.notifications.QuotaNotifier
import com.aiusagemonitor.app.sync.AutoSyncScheduler
import com.aiusagemonitor.app.sync.QuotaSyncWorker
import com.aiusagemonitor.app.sync.WearSyncBridge
import com.aiusagemonitor.app.ui.screens.DevicesScreen
import com.aiusagemonitor.app.ui.screens.HomeScreen
import com.aiusagemonitor.app.ui.screens.SettingsScreen
import com.aiusagemonitor.app.ui.screens.TrendScreen
import com.aiusagemonitor.app.ui.theme.AiUsageMonitorTheme
import com.aiusagemonitor.app.ui.theme.AppPalette
import com.aiusagemonitor.app.widget.AiUsageGlanceWidget
import com.aiusagemonitor.shared.model.ClientStatePayload
import com.aiusagemonitor.shared.model.SyncState
import com.aiusagemonitor.shared.network.normalizeServerUrl
import com.aiusagemonitor.shared.network.serverUrlProblem
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
    INICIO("Início"),
    TENDENCIA("Tendência"),
    DISPOSITIVOS("Dispositivos"),
    AJUSTES("Ajustes"),
}

class MainActivity : ComponentActivity() {
    private var setupLink by mutableStateOf<SetupLink?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        SetupLink.from(intent)?.let { setupLink = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Reopening from recents repeats the old intent; a used link must not come back
        if (savedInstanceState == null) setupLink = SetupLink.from(intent)
        QuotaNotifier.ensureChannels(applicationContext)
        QuotaSyncWorker.schedulePeriodic(applicationContext)
        AutoSyncScheduler.scheduleNext(applicationContext)

        setContent {
            val repo = remember { SnapshotRepository(applicationContext) }
            val scope = rememberCoroutineScope()

            var tab by remember { mutableStateOf(AppTab.INICIO) }
            var themeMode by remember { mutableStateOf(repo.prefs.themeMode) }
            var widgetFilter by remember { mutableStateOf(repo.prefs.widgetProviderFilter) }
            var previewEnabled by remember { mutableStateOf(repo.prefs.useSimulatedPreview) }
            var notifyReset by remember { mutableStateOf(repo.prefs.notifyOnReset) }
            var notifyCritical by remember { mutableStateOf(repo.prefs.notifyOnCriticalOrExhausted) }
            var notifyFastBurn by remember { mutableStateOf(repo.prefs.notifyOnFastBurn) }
            var autoSyncMins by remember { mutableStateOf(repo.prefs.autoSyncIntervalMins) }
            var payload by remember { mutableStateOf<ClientStatePayload?>(repo.loadCached()) }
            var isSyncing by remember { mutableStateOf(false) }
            var connMsg by remember { mutableStateOf<String?>(null) }

            val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

            // The alert switches start on, so ask as soon as there is something to alert about
            fun askForNotificationsOnce() {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
                if (repo.prefs.askedForNotifications || QuotaNotifier.hasPermission(applicationContext)) return
                repo.prefs.askedForNotifications = true
                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }

            fun triggerSync(remoteRefresh: Boolean) {
                scope.launch {
                    isSyncing = true
                    val synced = repo.syncFromDaemon(triggerRemoteRefresh = remoteRefresh)
                    payload = synced
                    AiUsageGlanceWidget.refresh(applicationContext)
                    WearSyncBridge.pushSnapshotToWatch(applicationContext, synced)
                    // After the reading, so a server that came back is asked at the normal pace again
                    AutoSyncScheduler.scheduleNext(applicationContext)
                    isSyncing = false
                    if (synced.snapshot.syncState == SyncState.FRESH) askForNotificationsOnce()
                }
            }

            LaunchedEffect(setupLink) {
                if (setupLink != null) {
                    tab = AppTab.AJUSTES
                    connMsg = "Confira o servidor e toque em \"Salvar e testar\"."
                }
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val obs = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME && repo.prefs.daemonUrl.isNotBlank()) {
                        triggerSync(remoteRefresh = false)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }

            AiUsageMonitorTheme(themeMode = themeMode) { palette ->
                Scaffold(
                    containerColor = palette.bgCanvas,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                    bottomBar = {
                        OneUiBottomNav(
                            active = tab,
                            palette = palette,
                            onSelect = { tab = it },
                        )
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        when (tab) {
                            AppTab.INICIO -> HomeScreen(
                                payload = payload,
                                isSyncing = isSyncing,
                                isSimulatedPreview = previewEnabled && repo.prefs.daemonUrl.isBlank(),
                                palette = palette,
                                onSync = { triggerSync(remoteRefresh = true) },
                                onOpenSettings = { tab = AppTab.AJUSTES },
                                onEnablePreview = {
                                    repo.prefs.useSimulatedPreview = true
                                    previewEnabled = true
                                    payload = repo.loadCached()
                                    scope.launch { AiUsageGlanceWidget.refresh(applicationContext) }
                                },
                            )
                            AppTab.TENDENCIA -> TrendScreen(
                                payload = payload,
                                palette = palette,
                            )
                            AppTab.DISPOSITIVOS -> DevicesScreen(
                                widgetFilter = widgetFilter,
                                providers = payload?.snapshot?.providers.orEmpty(),
                                palette = palette,
                                onChangeWidgetFilter = { f ->
                                    repo.prefs.widgetProviderFilter = f
                                    widgetFilter = f
                                    scope.launch { AiUsageGlanceWidget.refresh(applicationContext) }
                                },
                            )
                            AppTab.AJUSTES -> SettingsScreen(
                                initialUrl = setupLink?.url ?: repo.prefs.daemonUrl,
                                initialToken = setupLink?.token ?: repo.prefs.bearerToken,
                                themeMode = themeMode,
                                previewEnabled = previewEnabled,
                                notifyReset = notifyReset,
                                notifyCritical = notifyCritical,
                                notifyFastBurn = notifyFastBurn,
                                autoSyncMins = autoSyncMins,
                                connectionMessage = connMsg,
                                palette = palette,
                                onSaveAndTest = { rawUrl, t ->
                                    val u = normalizeServerUrl(rawUrl)
                                    val problem = serverUrlProblem(u)
                                    if (problem != null) {
                                        connMsg = problem
                                        return@SettingsScreen
                                    }
                                    repo.prefs.daemonUrl = u
                                    repo.prefs.bearerToken = t
                                    setupLink = null
                                    scope.launch {
                                        connMsg = "Testando conexão..."
                                        connMsg = repo.testConnection(u, t)
                                        val synced = repo.syncFromDaemon(triggerRemoteRefresh = false)
                                        payload = synced
                                        AiUsageGlanceWidget.refresh(applicationContext)
                                        WearSyncBridge.pushConfigToWatch(applicationContext, u, t)
                                        WearSyncBridge.pushSnapshotToWatch(applicationContext, synced)
                                        AutoSyncScheduler.scheduleNext(applicationContext)
                                        if (synced.snapshot.syncState == SyncState.FRESH) askForNotificationsOnce()
                                    }
                                },
                                onChangeTheme = { m ->
                                    repo.prefs.themeMode = m
                                    themeMode = m
                                    scope.launch { AiUsageGlanceWidget.refresh(applicationContext) }
                                },
                                onTogglePreview = { enabled ->
                                    repo.prefs.useSimulatedPreview = enabled
                                    previewEnabled = enabled
                                    payload = repo.loadCached()
                                    scope.launch { AiUsageGlanceWidget.refresh(applicationContext) }
                                },
                                onToggleNotifyReset = { enabled ->
                                    repo.prefs.notifyOnReset = enabled
                                    notifyReset = enabled
                                },
                                onToggleNotifyCritical = { enabled ->
                                    repo.prefs.notifyOnCriticalOrExhausted = enabled
                                    notifyCritical = enabled
                                },
                                onToggleNotifyFastBurn = { enabled ->
                                    repo.prefs.notifyOnFastBurn = enabled
                                    notifyFastBurn = enabled
                                },
                                onChangeAutoSyncMins = { mins ->
                                    repo.prefs.autoSyncIntervalMins = mins
                                    autoSyncMins = mins
                                    AutoSyncScheduler.scheduleNext(applicationContext)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OneUiBottomNav(
    active: AppTab,
    palette: AppPalette,
    onSelect: (AppTab) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.bgSurface,
        border = BorderStroke(1.dp, palette.borderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (t in AppTab.entries) {
                val isSel = t == active
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSel) palette.bgRaised else palette.bgSurface,
                    modifier = Modifier
                        .weight(1f)
                        .selectable(selected = isSel, role = Role.Tab) { onSelect(t) },
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = t.label,
                            color = if (isSel) palette.focus else palette.textMuted,
                            fontSize = 12.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
