package com.aiusagemonitor.app.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aiusagemonitor.app.notifications.QuotaNotifier
import com.aiusagemonitor.app.ui.theme.AppPalette

@Composable
fun SettingsScreen(
    initialUrl: String,
    initialToken: String,
    themeMode: String,
    previewEnabled: Boolean,
    notifyReset: Boolean,
    notifyCritical: Boolean,
    notifyFastBurn: Boolean,
    autoSyncMins: Int,
    connectionMessage: String?,
    palette: AppPalette,
    onSaveAndTest: (String, String) -> Unit,
    onChangeTheme: (String) -> Unit,
    onTogglePreview: (Boolean) -> Unit,
    onToggleNotifyReset: (Boolean) -> Unit,
    onToggleNotifyCritical: (Boolean) -> Unit,
    onToggleNotifyFastBurn: (Boolean) -> Unit,
    onChangeAutoSyncMins: (Int) -> Unit,
) {
    val context = LocalContext.current
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    var token by remember(initialToken) { mutableStateOf(initialToken) }
    var hasNotifPerm by remember { mutableStateOf(QuotaNotifier.hasPermission(context)) }
    var notifFeedback by remember { mutableStateOf<String?>(null) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotifPerm = granted
        notifFeedback = if (granted) "Permissão concedida · os avisos também chegam ao relógio" else "Permissão negada nas configurações"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Ajustes",
            color = palette.textPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
        )

        // Daemon connection (Tailscale HTTPS / LAN)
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
                    text = "Conexão com o servidor",
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "No computador ou Raspberry Pi, rode \"ai-usage-daemon pair\" e aponte a câmera para o QR code. Os campos abaixo se preenchem sozinhos.",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Endereço do servidor") },
                    placeholder = { Text("https://servidor.sua-rede.ts.net") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Senha de acesso (token)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { onSaveAndTest(url, token) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.focus, contentColor = palette.bgCanvas),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Salvar e testar", fontWeight = FontWeight.Bold)
                }
                if (!connectionMessage.isNullOrBlank()) {
                    Text(
                        text = connectionMessage,
                        color = palette.textSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                    )
                }

                Text(
                    text = "Atualizar widget e relógio a cada",
                    color = palette.textMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((mins, lbl) in listOf(2 to "2 min", 5 to "5 min", 15 to "15 min")) {
                        val sel = autoSyncMins == mins
                        OutlinedButton(
                            onClick = { onChangeAutoSyncMins(mins) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (sel) palette.focus else palette.borderStrong),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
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

        // Theme selector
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
                Text("Aparência", color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((code, lbl) in listOf("dark" to "Escuro", "light" to "Claro", "system" to "Sistema")) {
                        val sel = themeMode == code
                        OutlinedButton(
                            onClick = { onChangeTheme(code) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (sel) palette.focus else palette.borderStrong),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (sel) palette.bgRaised else palette.bgCanvas,
                                contentColor = if (sel) palette.textPrimary else palette.textMuted,
                            ),
                        ) {
                            Text(lbl, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Modo demonstração", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Exibe dados simulados enquanto não houver servidor", color = palette.textMuted, fontSize = 11.sp)
                    }
                    Switch(checked = previewEnabled, onCheckedChange = onTogglePreview)
                }
            }
        }

        // Focused Notifications (mirrored to the watch by Wear OS)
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
                    text = "Notificações",
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "No máximo uma de cada tipo por ciclo. Também aparecem no relógio.",
                    color = palette.textMuted,
                    fontSize = 11.sp,
                )

                if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Button(
                        onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.focus, contentColor = palette.bgCanvas),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Permitir notificações", fontWeight = FontWeight.Bold)
                    }
                }

                NotifSwitchRow(
                    title = "Franquia renovada (5h e 7d)",
                    subtitle = "Avisa na hora em que a franquia renovar",
                    checked = notifyReset,
                    palette = palette,
                    onCheckedChange = onToggleNotifyReset,
                )
                NotifSwitchRow(
                    title = "Crítico (≤15%) e Esgotado (0%)",
                    subtitle = "Avisa 1× por ciclo antes ou quando acabar",
                    checked = notifyCritical,
                    palette = palette,
                    onCheckedChange = onToggleNotifyCritical,
                )
                NotifSwitchRow(
                    title = "Ritmo acelerado (opcional)",
                    subtitle = "Avisa se cair abaixo da linha ideal (≤50%)",
                    checked = notifyFastBurn,
                    palette = palette,
                    onCheckedChange = onToggleNotifyFastBurn,
                )

                OutlinedButton(
                    onClick = {
                        if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            val ok = QuotaNotifier.sendTestNotification(context)
                            notifFeedback = if (ok) "Notificação de teste enviada!" else "Ative a permissão de notificações"
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.borderStrong),
                ) {
                    Text("Testar notificação", color = palette.textPrimary, fontWeight = FontWeight.Bold)
                }

                if (!notifFeedback.isNullOrBlank()) {
                    Text(
                        text = notifFeedback!!,
                        color = palette.textSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                    )
                }
            }
        }

        // Vendor battery managers (Samsung One UI and others) stop background syncs
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.bgSurface,
            border = BorderStroke(1.dp, palette.warn),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Widget parado? Libere a bateria",
                    color = palette.warn,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Alguns celulares suspendem apps em segundo plano. Para o widget continuar atualizando:\n" +
                        "1. Toque abaixo → Bateria → Sem restrições.\n" +
                        "2. Na Samsung, inclua também o app em Aplicativos nunca suspensos.",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                )
                OutlinedButton(
                    onClick = {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                        context.startActivity(intent)
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.warn),
                ) {
                    Text("Abrir configurações do app", color = palette.warn, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun NotifSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    palette: AppPalette,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = palette.textMuted, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
