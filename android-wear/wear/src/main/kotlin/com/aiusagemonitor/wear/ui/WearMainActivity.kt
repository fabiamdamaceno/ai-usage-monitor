package com.aiusagemonitor.wear.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.aiusagemonitor.shared.domain.PaceEngine
import com.aiusagemonitor.shared.model.ClientStatePayload
import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot
import com.aiusagemonitor.shared.model.SyncState
import com.aiusagemonitor.shared.theme.ThemeTokens
import com.aiusagemonitor.shared.theme.statusColorArgb
import com.aiusagemonitor.wear.data.WearSnapshotStore
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Watch app, drawn on a 438px round screen and scaled to the real one.
 * One frameless band per provider with a large 5h %, all three visible inside the round screen.
 */
class WearMainActivity : ComponentActivity() {
    private val store by lazy { WearSnapshotStore(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val scope = rememberCoroutineScope()
            // Reloads on start and whenever the phone pushes a new reading
            val version by WearSnapshotStore.updates.collectAsStateWithLifecycle()
            val payload = remember(version) { store.loadCached() }
            var sync by remember { mutableStateOf(SyncStatus.IDLE) }

            MaterialTheme {
                WearAppScreen(
                    payload = payload,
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

private enum class SyncStatus(val label: String) {
    IDLE("Atualizar"),
    RUNNING("Atualizando…"),
    FAILED("Falhou · repetir"),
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
    sync: SyncStatus,
    onSync: () -> Unit,
) {
    val now = System.currentTimeMillis() / 1000L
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
                            ProviderBand(prov = prov, now = now, stale = stale || prov.stale, scale = scale)
                        }
                    }
                    if (stale) {
                        Text(
                            text = "⊘ ${PaceEngine.formatAge(ageSecs)}",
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
                            text = sync.label,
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

@Composable
private fun EmptyState(scale: DesignScale, modifier: Modifier) {
    Column(
        modifier = modifier.padding(horizontal = scale.dp(56f)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Sem dados ainda",
            color = Color.White,
            fontSize = scale.sp(34f),
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(scale.dp(8f)))
        Text(
            text = "Abra o app AI Usage Monitor no celular",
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
    scale: DesignScale,
) {
    val w5 = prov.window5h ?: prov.bindingWindow ?: return
    val w7 = prov.window7d?.takeIf { it.id != w5.id }
    // A spent week blocks the provider, so open on it instead of a green 5h that cannot be used
    var showWeekly by remember(prov.isWeeklyExhausted) { mutableStateOf(prov.isWeeklyExhausted) }

    // The whole band follows the selected window; the other one moves to the small line
    val weekly = showWeekly && w7 != null
    val main = if (weekly) w7!! else w5
    val other = if (weekly) w5 else w7
    val mainColor = paceColor(main.paceStatus, stale)
    val mainPct = main.remainingPercent.roundToInt()
    val otherPct = other?.remainingPercent?.roundToInt()
    val resetText = PaceEngine.formatShortCountdown(PaceEngine.liveSecondsUntilReset(main, now))
    // "100%" next to "7d 100%" is the only pair wider than the row
    val otherSize = if (mainPct == 100 && otherPct == 100) 20f else 24f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(scale.dp(ROW_PITCH))
            .clickable(enabled = w7 != null, onClickLabel = "Alternar entre 5h e 7 dias") { showWeekly = !showWeekly }
            .padding(horizontal = scale.dp(SIDE_INSET)),
    ) {
        Spacer(Modifier.height(scale.dp(3f)))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(scale.dp(68f)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(id = prov.kind.iconRes),
                contentDescription = prov.shortName,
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
