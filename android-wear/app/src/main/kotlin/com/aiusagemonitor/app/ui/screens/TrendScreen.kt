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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aiusagemonitor.app.ui.components.BurnDownChart
import com.aiusagemonitor.app.ui.theme.AppPalette
import com.aiusagemonitor.app.ui.theme.colorFor
import com.aiusagemonitor.shared.domain.PaceEngine
import com.aiusagemonitor.shared.model.ClientStatePayload
import com.aiusagemonitor.shared.model.ProviderKind
import com.aiusagemonitor.shared.model.SyncState
import kotlin.math.roundToInt

/**
 * Trend screen:
 * SRE Burn-down Chart (Fixed Y 0-100% + Steady-Burn Ideal Diagonal + [EST] Projection)
 * with interactive Codex | Gemini | Claude and 5h | 7d chips.
 */
@Composable
fun TrendScreen(
    payload: ClientStatePayload?,
    palette: AppPalette,
) {
    val now = System.currentTimeMillis() / 1000L
    val snap = payload?.snapshot
    val state = if (snap != null) PaceEngine.effectiveSyncState(snap.syncState, snap.fetchedAt, now) else SyncState.UNCONFIGURED
    val providers = snap?.providers.orEmpty()

    var selectedKind by remember { mutableStateOf(ProviderKind.CODEX) }
    var selectedWinId by remember { mutableStateOf("5h") }

    val activeProv = providers.firstOrNull { it.kind == selectedKind } ?: providers.firstOrNull()
    val stale = PaceEngine.isStale(state) || activeProv?.stale == true
    val activeWin = if (selectedWinId == "7d") {
        activeProv?.window7d ?: activeProv?.window5h
    } else {
        activeProv?.window5h ?: activeProv?.window7d
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Tendência",
            color = palette.textPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
        )

        if (activeProv == null || activeWin == null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.bgSurface,
                border = BorderStroke(1.dp, palette.borderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Aguardando leituras do daemon para exibir a curva burn-down.",
                    color = palette.textMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(16.dp),
                )
            }
            return@Column
        }

        // Chips row: [Codex | Gemini | Claude]   [5h | 7d]
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (p in providers) {
                FilterChipButton(
                    label = p.shortName,
                    selected = p.kind == activeProv.kind,
                    palette = palette,
                    onClick = { selectedKind = p.kind },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            for (wid in listOf("5h", "7d")) {
                FilterChipButton(
                    label = wid,
                    selected = activeWin.id == wid,
                    palette = palette,
                    onClick = { selectedWinId = wid },
                )
            }
        }

        // Burn-down Chart Card
        val series = payload?.cycleSeries?.get("${activeProv.id}:${activeWin.id}").orEmpty()
        val deltaSign = if (activeWin.paceDeltaPercent >= 0) "+" else ""
        val statusCol = palette.colorFor(activeWin.paceStatus, stale)

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.bgSurface,
            border = BorderStroke(1.dp, palette.borderStrong),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${activeProv.shortName} · Restante (${activeWin.id})",
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "$deltaSign${activeWin.paceDeltaPercent.roundToInt()}% vs ideal",
                        color = statusCol,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                BurnDownChart(
                    provider = activeProv,
                    window = activeWin,
                    series = series,
                    stale = stale,
                    palette = palette,
                    height = 200.dp,
                )

                Text(
                    text = "— Observado   --- Ritmo ideal   ··· Projeção [EST]",
                    color = palette.textMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                )
            }
        }

        // Compact [EST] & Credits Readout
        val est = activeProv.estimate
        val cred = activeProv.credits
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = palette.bgSurface,
            border = BorderStroke(1.dp, palette.borderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val estBurn = est?.burnRatePctPerHour
                val estEta = est?.projectedExhaustionSecs
                val estSust = est?.sustainableDailyPct
                val credBal = cred?.balanceNumeric
                val rateTxt = if (estBurn != null) {
                    "Ritmo recente: ~${estBurn}%/h [EST]"
                } else {
                    "Amostras no ciclo: ${series.size} (projeção após ≥2 leituras)"
                }
                val etaTxt = if (estEta != null) {
                    " · Esgota em ~${PaceEngine.formatCountdown(estEta)}"
                } else ""
                Text(
                    text = "$rateTxt$etaTxt",
                    color = palette.textPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                )

                val sustTxt = if (estSust != null) {
                    "Sustentável 7d: ~${estSust}%/dia"
                } else "Sustentável 7d: —"
                val credTxt = if (cred != null && cred.hasCredits && credBal != null) {
                    " · Créditos: ${"%.2f".format(credBal)}"
                } else ""
                Text(
                    text = "$sustTxt$credTxt",
                    color = palette.textMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun FilterChipButton(
    label: String,
    selected: Boolean,
    palette: AppPalette,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) palette.focus else palette.borderStrong),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) palette.bgRaised else palette.bgSurface,
            contentColor = if (selected) palette.textPrimary else palette.textMuted,
        ),
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
