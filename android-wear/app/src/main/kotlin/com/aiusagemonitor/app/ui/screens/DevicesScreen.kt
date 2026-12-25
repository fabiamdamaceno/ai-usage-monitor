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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aiusagemonitor.app.ui.components.ProviderIcon
import com.aiusagemonitor.app.ui.theme.AppPalette
import com.aiusagemonitor.shared.model.ProviderKind
import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot

@Composable
fun DevicesScreen(
    widgetFilter: String,
    providers: List<ProviderQuotaSnapshot>,
    palette: AppPalette,
    onChangeWidgetFilter: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Dispositivos",
            color = palette.textPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
        )

        // Widget
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.bgSurface,
            border = BorderStroke(1.dp, palette.borderStrong),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Widget na tela inicial",
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Pressione e segure a tela inicial → Widgets → AI Usage Monitor. Ajuste o tamanho como quiser; com 4×2 cabem os três provedores com as barras.",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                )
                Text(
                    text = "Mostrar no widget",
                    color = palette.textMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((code, lbl) in listOf("all" to "Todos", "codex" to "Codex", "gemini" to "Gemini", "claude" to "Claude")) {
                        val sel = widgetFilter == code
                        OutlinedButton(
                            onClick = { onChangeWidgetFilter(code) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (sel) palette.focus else palette.borderStrong),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (sel) palette.bgRaised else palette.bgCanvas,
                                contentColor = if (sel) palette.textPrimary else palette.textMuted,
                            ),
                        ) {
                            Text(lbl, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Provedores suportados
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.bgSurface,
            border = BorderStroke(1.dp, palette.borderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Provedores",
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                for ((kind, title) in listOf(
                    ProviderKind.CODEX to "ChatGPT e Codex",
                    ProviderKind.GEMINI to "Gemini (Antigravity)",
                    ProviderKind.CLAUDE to "Claude",
                )) {
                    val connected = providers.firstOrNull { it.kind == kind }
                    val desc = when {
                        connected == null -> "Não conectado no servidor"
                        connected.stale -> "Sem leitura recente"
                        else -> "Conectado"
                    }
                    val col = if (connected == null || connected.stale) palette.stale else palette.ok
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProviderIcon(kind = kind, color = col, size = 20.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(title, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(desc, color = palette.textMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Watch
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.bgSurface,
            border = BorderStroke(1.dp, palette.borderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Relógio (Wear OS)",
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Com o app instalado no relógio, os dados chegam sozinhos por este celular. No mostrador, toque em Personalizar → Complicações para incluir cada franquia; nos blocos, adicione Franquias IA.",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                )
            }
        }
    }
}
