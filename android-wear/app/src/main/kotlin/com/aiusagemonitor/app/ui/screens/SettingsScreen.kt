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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aiusagemonitor.app.R
import com.aiusagemonitor.app.notifications.QuotaNotifier
import com.aiusagemonitor.app.ui.theme.AppPalette
import com.aiusagemonitor.shared.domain.AppLanguage

@Composable
fun SettingsScreen(
    initialUrl: String,
    initialToken: String,
    themeMode: String,
    language: AppLanguage,
    previewEnabled: Boolean,
    notifyReset: Boolean,
    notifyCritical: Boolean,
    notifyFastBurn: Boolean,
    autoSyncMins: Int,
    connectionMessage: String?,
    palette: AppPalette,
    onSaveAndTest: (String, String) -> Unit,
    onChangeTheme: (String) -> Unit,
    onChangeLanguage: (AppLanguage) -> Unit,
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
        notifFeedback = context.getString(
            if (granted) R.string.settings_notif_granted else R.string.settings_notif_denied,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_title),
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
                    text = stringResource(R.string.settings_server_title),
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.settings_server_hint),
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.settings_server_url_label)) },
                    placeholder = { Text(stringResource(R.string.settings_server_url_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(stringResource(R.string.settings_token_label)) },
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
                    Text(stringResource(R.string.settings_save_test), fontWeight = FontWeight.Bold)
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
                    text = stringResource(R.string.settings_autosync_label),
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

        // Appearance & Language selector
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
                Text(stringResource(R.string.settings_appearance_title), color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((code, lblRes) in listOf(
                        "dark" to R.string.settings_theme_dark,
                        "light" to R.string.settings_theme_light,
                        "system" to R.string.settings_theme_system,
                    )) {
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
                            Text(stringResource(lblRes), fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.settings_language_label),
                    color = palette.textMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((opt, lblRes) in listOf(
                        AppLanguage.EN to R.string.language_en,
                        AppLanguage.PT to R.string.language_pt,
                    )) {
                        val sel = language == opt
                        OutlinedButton(
                            onClick = { onChangeLanguage(opt) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (sel) palette.focus else palette.borderStrong),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (sel) palette.bgRaised else palette.bgCanvas,
                                contentColor = if (sel) palette.textPrimary else palette.textMuted,
                            ),
                        ) {
                            Text(stringResource(lblRes), fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_demo_title), color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.settings_demo_subtitle), color = palette.textMuted, fontSize = 11.sp)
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
                    text = stringResource(R.string.settings_notif_title),
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.settings_notif_hint),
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
                        Text(stringResource(R.string.settings_notif_allow), fontWeight = FontWeight.Bold)
                    }
                }

                NotifSwitchRow(
                    title = stringResource(R.string.settings_notif_reset_title),
                    subtitle = stringResource(R.string.settings_notif_reset_subtitle),
                    checked = notifyReset,
                    palette = palette,
                    onCheckedChange = onToggleNotifyReset,
                )
                NotifSwitchRow(
                    title = stringResource(R.string.settings_notif_crit_title),
                    subtitle = stringResource(R.string.settings_notif_crit_subtitle),
                    checked = notifyCritical,
                    palette = palette,
                    onCheckedChange = onToggleNotifyCritical,
                )
                NotifSwitchRow(
                    title = stringResource(R.string.settings_notif_fast_title),
                    subtitle = stringResource(R.string.settings_notif_fast_subtitle),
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
                            notifFeedback = context.getString(
                                if (ok) R.string.settings_notif_test_sent else R.string.settings_notif_test_need_perm,
                            )
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.borderStrong),
                ) {
                    Text(stringResource(R.string.settings_notif_test), color = palette.textPrimary, fontWeight = FontWeight.Bold)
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
                    text = stringResource(R.string.settings_battery_title),
                    color = palette.warn,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.settings_battery_body),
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
                    Text(stringResource(R.string.settings_battery_open), color = palette.warn, fontWeight = FontWeight.Bold)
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
