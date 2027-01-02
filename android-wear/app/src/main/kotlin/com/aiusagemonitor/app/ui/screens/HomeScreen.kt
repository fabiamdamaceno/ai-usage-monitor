package com.aiusagemonitor.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.aiusagemonitor.app.R
import com.aiusagemonitor.app.ui.components.ProviderIcon
import com.aiusagemonitor.app.ui.components.TickBar40
import com.aiusagemonitor.app.ui.theme.AppPalette
import com.aiusagemonitor.app.ui.theme.colorFor
import com.aiusagemonitor.shared.domain.AppLanguage
import com.aiusagemonitor.shared.domain.PaceEngine
import com.aiusagemonitor.shared.domain.QuotaText
import com.aiusagemonitor.shared.model.ClientStatePayload
import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot
import com.aiusagemonitor.shared.model.SyncState
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Home screen:
 * Only the connected providers (Codex, Gemini, Claude) with geometric icons, %, Reset and 40-tick high-contrast bars.
 * Alerts appear ONLY if offline, auth_expired, unconfigured or exhausted.
 */
@Composable
fun HomeScreen(
    payload: ClientStatePayload?,
    isSyncing: Boolean,
    isSimulatedPreview: Boolean,
    language: AppLanguage,
    palette: AppPalette,
    onSync: () -> Unit,
    onOpenSettings: () -> Unit,
    onEnablePreview: () -> Unit,
) {
    val now = rememberLiveNow()
    val snap = payload?.snapshot
    val state = if (snap != null) {
        PaceEngine.effectiveSyncState(snap.syncState, snap.fetchedAt, now)
    } else {
        SyncState.UNCONFIGURED
    }
    val stale = PaceEngine.isStale(state)
    val ageSecs = if (snap != null && snap.fetchedAt > 0L) (now - snap.fetchedAt).coerceAtLeast(0L) else 0L
    val ageText = PaceEngine.formatAge(ageSecs, language)
    val providers = snap?.providers.orEmpty()
    // 3 cards plus a status banner must fit on a common phone without scrolling
    val compact = providers.size > 2

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = if (compact) 10.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
    ) {
        // Minimal Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.app_name),
                color = palette.textPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = onSync,
                enabled = !isSyncing,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, palette.borderStrong),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = palette.bgRaised,
                    contentColor = palette.textPrimary,
                ),
            ) {
                Text(
                    text = if (isSyncing) "..." else stringResource(R.string.action_sync),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        if (isSimulatedPreview) {
            StatusBanner(
                text = stringResource(R.string.home_demo_banner),
                borderColor = palette.focus,
                textColor = palette.focus,
                palette = palette,
            )
        }

        if (providers.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = palette.bgSurface,
                border = BorderStroke(1.dp, palette.borderStrong),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (state == SyncState.AUTH_EXPIRED) R.string.home_auth_rejected_title
                            else R.string.home_connect_title,
                        ),
                        color = palette.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = snap?.errorMessage ?: stringResource(R.string.home_connect_hint),
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onOpenSettings,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.focus, contentColor = palette.bgCanvas),
                        ) {
                            Text(stringResource(R.string.home_open_settings), fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onEnablePreview,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, palette.borderStrong),
                        ) {
                            Text(stringResource(R.string.home_try_demo), color = palette.textPrimary)
                        }
                    }
                }
            }
            return@Column
        }

        // Only show banner if stale / offline / 401 / exhausted
        if (stale) {
            val msg = stringResource(
                if (state == SyncState.AUTH_EXPIRED) R.string.home_stale_auth else R.string.home_stale_generic,
                ageText,
            )
            StatusBanner(listOfNotNull(msg, snap?.errorMessage).joinToString("\n"), palette.stale, palette.textSecondary, palette)
        } else {
            val spent = providers.filter { !it.stale }.mapNotNull { prov ->
                prov.bindingWindow?.takeIf { it.paceStatus == PaceStatus.EXHAUSTED }?.let { win ->
                    val left = PaceEngine.formatCountdown(PaceEngine.liveSecondsUntilReset(win, now))
                    stringResource(R.string.home_spent_banner, prov.shortName, win.id, left)
                }
            }
            if (spent.isNotEmpty()) {
                StatusBanner(
                    text = spent.joinToString("\n"),
                    borderColor = palette.critical,
                    textColor = palette.critical,
                    palette = palette,
                )
            }
            // One provider may fail while the others are fine; say which and why
            snap?.errorMessage?.let { StatusBanner("⊘ $it", palette.stale, palette.textSecondary, palette) }
        }

        // Minimal Provider Cards (Codex, Gemini, Claude)
        for (prov in providers) {
            ProviderMinimalCard(
                prov = prov,
                now = now,
                stale = stale || prov.stale,
                compact = compact,
                language = language,
                palette = palette,
            )
        }

        // Minimal Footer
        Text(
            text = stringResource(
                if (stale) R.string.home_footer_stale else R.string.home_footer_fresh,
                ageText,
            ),
            color = palette.textMuted,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** Current time, refreshed while the screen is visible so ages and countdowns do not freeze. */
@Composable
private fun rememberLiveNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis() / 1000L
                delay(5_000L)
            }
        }
    }
    return now
}

@Composable
private fun StatusBanner(
    text: String,
    borderColor: androidx.compose.ui.graphics.Color,
    textColor: androidx.compose.ui.graphics.Color,
    palette: AppPalette,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.bgSurface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            color = textColor,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun ProviderMinimalCard(
    prov: ProviderQuotaSnapshot,
    now: Long,
    stale: Boolean,
    compact: Boolean,
    language: AppLanguage,
    palette: AppPalette,
) {
    val iconColor = palette.colorFor(prov.worstStatus, stale)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.bgSurface,
        border = BorderStroke(1.dp, palette.borderStrong),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = if (compact) 12.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProviderIcon(kind = prov.kind, color = iconColor, size = 20.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = prov.shortName,
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (prov.stale && prov.fetchedAt > 0L) {
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "⊘ ${PaceEngine.formatAge(now - prov.fetchedAt, language)}",
                        color = palette.textMuted,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                    )
                }
            }

            for (win in prov.primaryBucketWindows) {
                val secsLeft = PaceEngine.liveSecondsUntilReset(win, now)
                val timeRemPct = PaceEngine.liveTimeRemainingPercent(win, now)
                val wColor = palette.colorFor(win.paceStatus, stale)
                val spoken = QuotaText.describe(prov, win, now, stale, language)
                Column(
                    modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = win.id,
                                color = palette.textSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 3.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${win.remainingPercent.roundToInt()}%",
                                color = wColor,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            QuotaText.statusWord(win.paceStatus, stale, language)?.let { word ->
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = word,
                                    color = wColor,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                        }
                        Text(
                            text = QuotaText.renewal(secsLeft, stale, language),
                            color = palette.textSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    TickBar40(
                        remainingPercent = win.remainingPercent,
                        timeRemainingPercent = timeRemPct,
                        statusColor = wColor,
                        palette = palette,
                        stale = stale,
                        ticks = 40,
                        height = 24.dp,
                    )
                }
            }
        }
    }
}
