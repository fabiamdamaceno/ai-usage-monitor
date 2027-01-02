package com.aiusagemonitor.wear.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.aiusagemonitor.shared.domain.AppLanguage
import com.aiusagemonitor.shared.domain.PaceEngine
import com.aiusagemonitor.shared.domain.QuotaText
import com.aiusagemonitor.shared.model.ClientStatePayload
import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot
import com.aiusagemonitor.shared.model.SyncState
import com.aiusagemonitor.shared.theme.ThemeTokens
import com.aiusagemonitor.shared.theme.statusColorArgb
import com.aiusagemonitor.wear.R
import com.aiusagemonitor.wear.data.WearLocale
import com.aiusagemonitor.wear.data.WearPrefs
import com.aiusagemonitor.wear.data.WearSnapshotStore
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Watch app, drawn on a 438px round screen and scaled to the real one.
 * One frameless band per provider with a large 5h %, all three visible inside the round screen.
 */
class WearMainActivity : ComponentActivity() {
    private val store by lazy { WearSnapshotStore(applicationContext) }
    private var attachedLang: AppLanguage = AppLanguage.EN

    override fun attachBaseContext(newBase: Context) {
        attachedLang = WearPrefs(newBase).language
        super.attachBaseContext(WearLocale.localizedContext(newBase, attachedLang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WearLocale.syncSystemLocale(applicationContext, attachedLang)
        setContent {
            val scope = rememberCoroutineScope()
            // Reloads on start and whenever the phone pushes a new reading or language
            val version by WearSnapshotStore.updates.collectAsStateWithLifecycle()
            val payload = remember(version) { store.loadCached() }
            val currentLang = remember(version) { store.prefs.language }
            var sync by remember { mutableStateOf(SyncStatus.IDLE) }

            LaunchedEffect(currentLang) {
                if (currentLang != attachedLang) {
                    if (!WearLocale.syncSystemLocale(applicationContext, currentLang)) {
                        recreate()
                    }
                }
            }

            MaterialTheme {
                WearAppScreen(
                    payload = payload,
                    language = currentLang,
                    sync = sync,
                    onSync = {
                        scope.launch {
                            sync = SyncStatus.RUNNING
                            sync = if (store.sync()) SyncStatus.IDLE else SyncStatus.FAILED
                        }
                    },
                )
            }
        }
    }
}

private enum class SyncStatus(@StringRes val labelRes: Int) {
    IDLE(R.string.wear_sync_idle),
    RUNNING(R.string.wear_sync_running),
    FAILED(R.string.wear_sync_failed),
}

private fun paceColor(status: PaceStatus, stale: Boolean) = Color(statusColorArgb(status, stale))

private val MutedText = Color(ThemeTokens.Dark.colorStatusStale)

/** All sizes below come from the approved 438px design and scale with the real screen. */
private const val DESIGN_SIZE = 438f
private const val ROW_PITCH = 112f
private const val ROW_TOP_GAP = 14f
private const val ROW_CONTENT_END = 92f
private const val SIDE_INSET = 72f

private class DesignScale(private val density: Density, screenPx: Float) {
    private val unit = screenPx / DESIGN_SIZE
    fun dp(design: Float): Dp = with(density) { (design * unit).toDp() }

    // Ignores the system font scale on purpose: larger text would leave the round screen
    fun sp(design: Float): TextUnit = with(density) { (design * unit).toSp() }
}

@Composable
private fun WearAppScreen(
    payload: ClientStatePayload?,
    language: AppLanguage,
    sync: SyncStatus,
    onSync: () -> Unit,
) {
    val now = rememberLiveNow()
    val snap = payload?.snapshot
    val state = if (snap != null) PaceEngine.effectiveSyncState(snap.syncState, snap.fetchedAt, now) else SyncState.UNCONFIGURED
    val stale = PaceEngine.isStale(state)
    val ageSecs = if (snap != null && snap.fetchedAt > 0L) (now - snap.fetchedAt).coerceAtLeast(0L) else 0L
    val providers = snap?.providers.orEmpty().filter { it.bindingWindow != null }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        val density = LocalDensity.current
        val screenPx = min(constraints.maxWidth, constraints.maxHeight).toFloat()
        val scale = remember(density, screenPx) { DesignScale(density, screenPx) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = scale.dp(DESIGN_SIZE)),
            ) {
                if (providers.isEmpty()) {
                    EmptyState(scale, Modifier.align(Alignment.Center))
                } else {
                    val lastRow = (providers.size - 1) * ROW_PITCH
                    val top = ((DESIGN_SIZE - ROW_TOP_GAP - ROW_CONTENT_END - lastRow) / 2f).coerceAtLeast(0f)
                    Column(modifier = Modifier.padding(top = scale.dp(top))) {
                        for (prov in providers) {
                            ProviderBand(prov = prov, now = now, stale = stale || prov.stale, language = language, scale = scale)
                        }
                    }
                    if (stale) {
                        Text(
                            text = "⊘ ${PaceEngine.formatAge(ageSecs, language)}",
                            color = MutedText,
                            fontSize = scale.sp(22f),
                            maxLines = 1,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = scale.dp(18f)),
                        )
                    }
                }
            }

            if (payload != null) {
                Chip(
                    onClick = onSync,
                    enabled = sync != SyncStatus.RUNNING,
                    label = {
                        Text(
                            text = stringResource(sync.labelRes),
                            fontSize = scale.sp(26f),
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    colors = ChipDefaults.chipColors(
                        backgroundColor = Color(ThemeTokens.Dark.colorBgRaised),
                        contentColor = Color(ThemeTokens.Dark.colorAccentFocus),
                    ),
                    modifier = Modifier.padding(bottom = scale.dp(90f)),
                )
            }
        }
    }
}

/** Current time, refreshed while the app is visible so an old reading cannot keep looking new. */
@Composable
private fun rememberLiveNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis() / 1000L
                delay(30_000L)
            }
        }
    }
    return now
}

@Composable
private fun EmptyState(scale: DesignScale, modifier: Modifier) {
    Column(
        modifier = modifier.padding(horizontal = scale.dp(56f)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.wear_empty_title),
            color = Color.White,
            fontSize = scale.sp(34f),
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(scale.dp(8f)))
        Text(
            text = stringResource(R.string.wear_empty_body),
            color = MutedText,
            fontSize = scale.sp(26f),
            textAlign = TextAlign.Center,
        )
    }
}

/** One provider: icon, large %, time to reset, pace bar and the other window's %. Tap swaps 5h and 7d. */
@Composable
private fun ProviderBand(
    prov: ProviderQuotaSnapshot,
    now: Long,
    stale: Boolean,
    language: AppLanguage,
    scale: DesignScale,
) {
    val headline = prov.headlineWindow ?: return
    val secondary = prov.secondaryWindow
    var swapped by remember(headline.id) { mutableStateOf(false) }

    // The whole band follows the selected window; the other one moves to the small line
    val main = secondary?.takeIf { swapped } ?: headline
    val other = if (main === headline) secondary else headline
    val mainColor = paceColor(main.paceStatus, stale)
    val spoken = QuotaText.describe(prov, main, now, stale, language)
    val mainPct = main.remainingPercent.roundToInt()
    val otherPct = other?.remainingPercent?.roundToInt()
    // Old data says so with a symbol, not only with gray
    val resetText = if (stale) "⊘" else PaceEngine.formatShortCountdown(PaceEngine.liveSecondsUntilReset(main, now))
    // "100%" next to "7d 100%" is the only pair wider than the row
    val otherSize = if (mainPct == 100 && otherPct == 100) 20f else 24f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(scale.dp(ROW_PITCH))
            .clickable(enabled = secondary != null, onClickLabel = stringResource(R.string.wear_toggle_window)) { swapped = !swapped }
            .padding(horizontal = scale.dp(SIDE_INSET)),
    ) {
        Spacer(Modifier.height(scale.dp(3f)))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(scale.dp(68f))
                .clearAndSetSemantics { contentDescription = spoken },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(id = prov.kind.iconRes),
                contentDescription = null,
                tint = mainColor,
                modifier = Modifier.size(scale.dp(44f)),
            )
            Spacer(Modifier.width(scale.dp(8f)))
            Text(
                text = "$mainPct%",
                color = mainColor,
                fontSize = scale.sp(64f),
                lineHeight = scale.sp(68f),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = resetText,
                    color = Color.White,
                    fontSize = scale.sp(if ('d' in resetText) 25f else 30f),
                    lineHeight = scale.sp(32f),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                )
                if (other != null) {
                    Text(
                        text = "${other.id} $otherPct%",
                        color = paceColor(other.paceStatus, stale),
                        fontSize = scale.sp(otherSize),
                        lineHeight = scale.sp(28f),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        PaceBar(
            remainingPercent = main.remainingPercent,
            timeRemainingPercent = PaceEngine.liveTimeRemainingPercent(main, now),
            statusColor = mainColor,
            stale = stale,
            modifier = Modifier
                .fillMaxWidth()
                .height(scale.dp(26f)),
        )
    }
}

/** Remaining quota as a rounded bar, with a white needle marking the time left in the window. */
@Composable
private fun PaceBar(
    remainingPercent: Double,
    timeRemainingPercent: Double,
    statusColor: Color,
    stale: Boolean,
    modifier: Modifier,
) {
    Canvas(modifier = modifier) {
        val u = size.height / 26f
        val barH = 16f * u
        val barTop = 5f * u
        val radius = CornerRadius(barH / 2f, barH / 2f)
        drawRoundRect(Color(ThemeTokens.Dark.colorTrackUnlit), Offset(0f, barTop), Size(size.width, barH), radius)

        val frac = (remainingPercent.coerceIn(0.0, 100.0) / 100.0).toFloat()
        if (frac > 0f) {
            drawRoundRect(statusColor, Offset(0f, barTop), Size(max(barH, size.width * frac), barH), radius)
        }
        if (!stale) {
            val nx = size.width * (timeRemainingPercent.coerceIn(2.0, 98.0) / 100.0).toFloat()
            drawRoundRect(Color.Black, Offset(nx - 5f * u, 0f), Size(10f * u, size.height), CornerRadius(3f * u, 3f * u))
            drawRoundRect(Color.White, Offset(nx - 2f * u, u), Size(4f * u, 24f * u), CornerRadius(2f * u, 2f * u))
        }
    }
}
