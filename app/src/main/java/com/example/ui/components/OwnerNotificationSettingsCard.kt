package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.screens.SettingsSubPageCard
import com.example.ui.theme.LocalLapakColors
import com.example.util.OwnerNotifSound
import com.example.util.OwnerNotificationHelper
import com.example.util.OwnerNotificationPrefs
import com.example.util.OwnerSaleMonitorService

@SuppressLint("BatteryLife")
@Composable
fun OwnerNotificationSettingsSubPage(
    currentUserId: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lapakColors = LocalLapakColors.current

    var hasNotifPermission by remember {
        mutableStateOf(OwnerNotificationHelper.hasNotificationPermission(context))
    }
    var notifEnabled by remember(currentUserId) {
        mutableStateOf(OwnerNotificationPrefs.isNotificationsEnabled(context, currentUserId))
    }
    var bgMonitorEnabled by remember(currentUserId) {
        mutableStateOf(OwnerNotificationPrefs.isBackgroundMonitorEnabled(context, currentUserId))
    }
    var selectedSoundKey by remember(currentUserId) {
        mutableStateOf(OwnerNotificationPrefs.getSoundKey(context, currentUserId))
    }
    var customSoundUri by remember(currentUserId) {
        mutableStateOf(OwnerNotificationPrefs.getCustomSoundUri(context, currentUserId))
    }
    var customSoundTitle by remember(currentUserId) {
        mutableStateOf(OwnerNotificationPrefs.getCustomSoundTitle(context, currentUserId))
    }
    var vibrateEnabled by remember(currentUserId) {
        mutableStateOf(OwnerNotificationPrefs.isVibrateEnabled(context, currentUserId))
    }
    var isIgnoringBattery by remember {
        mutableStateOf(isIgnoringBatteryOptimizations(context))
    }

    DisposableEffect(Unit) {
        onDispose {
            OwnerNotificationHelper.stopPreviewSound()
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
        if (granted) {
            OwnerNotificationHelper.refreshSaleAlertChannel(context, currentUserId)
            OwnerSaleMonitorService.syncServiceState(context)
            Toast.makeText(context, "Izin notifikasi diaktifkan", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(
                context,
                "Izin notifikasi diperlukan agar nada penjualan berbunyi di HP Owner",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (pickedUri != null) {
                val title = runCatching {
                    RingtoneManager.getRingtone(context, pickedUri)?.getTitle(context)
                }.getOrNull().orEmpty().ifBlank { "Nada Kustom" }
                customSoundUri = pickedUri.toString()
                customSoundTitle = title
                selectedSoundKey = OwnerNotifSound.CUSTOM.key
                OwnerNotificationPrefs.setCustomSound(context, pickedUri.toString(), title, currentUserId)
                OwnerNotificationHelper.refreshSaleAlertChannel(context, currentUserId)
                OwnerNotificationHelper.playPreviewSound(context, OwnerNotifSound.CUSTOM.key, pickedUri.toString())
                Toast.makeText(context, "Nada dipilih: $title", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val batterySettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        isIgnoringBattery = isIgnoringBatteryOptimizations(context)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        // Android 13+ permission banner if not granted
        if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            SettingsSubPageCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NeuIconBadge(accentColor = MaterialTheme.colorScheme.error, size = 40.dp) {
                        Icon(
                            imageVector = Icons.Default.NotificationsOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Izin Notifikasi Belum Aktif",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "Aktifkan izin agar HP Owner berbunyi saat transaksi masuk dari HP Kasir.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_request_notif_permission")
                ) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Izinkan Notifikasi", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Card 1: Pengaturan Notifikasi Real-Time
        SettingsSubPageCard {
            Text(
                text = "Notifikasi Transaksi Real-Time",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Setiap ada penjualan di HP Kasir (akun email yang sama), HP Owner akan otomatis menerima notifikasi disertai nada.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            NotifSwitchRow(
                title = "Notifikasi Penjualan (Mode Owner)",
                subtitle = "Bunyikan peringatan saat transaksi baru masuk",
                checked = notifEnabled,
                onCheckedChange = { enabled ->
                    notifEnabled = enabled
                    OwnerNotificationPrefs.setNotificationsEnabled(context, enabled, currentUserId)
                    OwnerSaleMonitorService.syncServiceState(context)
                },
                testTag = "switch_owner_notif_enabled"
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = lapakColors.cardBorder
            )

            NotifSwitchRow(
                title = "Aktif Saat Layar Mati / Di Luar Aplikasi",
                subtitle = "Jalankan layanan pemantau latar belakang agar nada tetap hidup saat HP terkunci atau aplikasi ditutup",
                checked = bgMonitorEnabled,
                enabled = notifEnabled,
                onCheckedChange = { enabled ->
                    bgMonitorEnabled = enabled
                    OwnerNotificationPrefs.setBackgroundMonitorEnabled(context, enabled, currentUserId)
                    OwnerSaleMonitorService.syncServiceState(context)
                },
                testTag = "switch_owner_bg_monitor"
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = lapakColors.cardBorder
            )

            NotifSwitchRow(
                title = "Getar Saat Notifikasi Masuk",
                subtitle = "Tambahkan pola getaran singkat bersama nada",
                checked = vibrateEnabled,
                enabled = notifEnabled,
                onCheckedChange = { enabled ->
                    vibrateEnabled = enabled
                    OwnerNotificationPrefs.setVibrateEnabled(context, enabled, currentUserId)
                    OwnerNotificationHelper.refreshSaleAlertChannel(context, currentUserId)
                },
                testTag = "switch_owner_notif_vibrate"
            )
        }

        // Card 2: Pilihan Nada Notifikasi
        SettingsSubPageCard {
            Text(
                text = "Pilihan Nada Notifikasi",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Ketuk nada untuk memilih dan mendengarkan pratinjau langsung.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OwnerNotifSound.entries.forEach { sound ->
                    val isSelected = selectedSoundKey == sound.key
                    val subtitleText = if (sound == OwnerNotifSound.CUSTOM && customSoundTitle.isNotBlank()) {
                        "Terpilih: $customSoundTitle"
                    } else {
                        sound.subtitle
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else lapakColors.cardBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable {
                                if (sound == OwnerNotifSound.CUSTOM) {
                                    val pickerIntent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                                        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Pilih Nada Notifikasi Penjualan")
                                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                        if (customSoundUri.isNotBlank()) {
                                            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(customSoundUri))
                                        }
                                    }
                                    runCatching { ringtonePickerLauncher.launch(pickerIntent) }
                                        .onFailure {
                                            Toast.makeText(context, "Pemilih nada tidak tersedia di perangkat ini", Toast.LENGTH_SHORT).show()
                                        }
                                } else {
                                    selectedSoundKey = sound.key
                                    OwnerNotificationPrefs.setSoundKey(context, sound.key, currentUserId)
                                    OwnerNotificationHelper.refreshSaleAlertChannel(context, currentUserId)
                                    OwnerNotificationHelper.playPreviewSound(context, sound.key)
                                }
                            }
                            .testTag("sound_option_${sound.key.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = when {
                                    sound == OwnerNotifSound.CUSTOM -> Icons.Default.LibraryMusic
                                    sound == OwnerNotifSound.DEFAULT -> Icons.Default.PhoneAndroid
                                    isSelected -> Icons.Default.MusicNote
                                    else -> Icons.Default.NotificationsNone
                                },
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sound.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (sound != OwnerNotifSound.CUSTOM) {
                                IconButton(
                                    onClick = {
                                        OwnerNotificationHelper.playPreviewSound(context, sound.key)
                                    },
                                    modifier = Modifier.testTag("btn_preview_sound_${sound.key.lowercase()}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Putar pratinjau ${sound.label}",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = "Pilih dari perangkat",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    if (!OwnerNotificationHelper.hasNotificationPermission(context) &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    ) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        OwnerNotificationHelper.refreshSaleAlertChannel(context, currentUserId)
                        OwnerNotificationHelper.showTestSaleNotification(context, currentUserId)
                        Toast.makeText(context, "Notifikasi uji dikirim!", Toast.LENGTH_SHORT).show()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("btn_test_owner_notification")
            ) {
                Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Uji Notifikasi & Nada Sekarang", fontWeight = FontWeight.Bold)
            }
        }

        // Card 3: Optimasi Baterai (agar notifikasi tidak dihentikan Android saat layar mati lama)
        SettingsSubPageCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NeuIconBadge(
                    accentColor = if (isIgnoringBattery) lapakColors.omzetCardAccent
                    else MaterialTheme.colorScheme.tertiary,
                    size = 40.dp
                ) {
                    Icon(
                        imageVector = if (isIgnoringBattery) Icons.Default.BatteryChargingFull else Icons.Default.BatteryAlert,
                        contentDescription = null,
                        tint = if (isIgnoringBattery) lapakColors.omzetCardAccent else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isIgnoringBattery) "Bebas Batasan Baterai Aktif"
                        else "Bebaskan dari Hemat Baterai",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isIgnoringBattery) {
                            "Layanan notifikasi terlindungi saat layar mati atau HP terkunci lama."
                        } else {
                            "Disarankan agar sistem HP tidak mematikan notifikasi penjualan saat layar terkunci."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!isIgnoringBattery) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        val intent = runCatching {
                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                        }.getOrNull()
                        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        runCatching {
                            batterySettingsLauncher.launch(intent ?: fallback)
                        }.onFailure {
                            runCatching { batterySettingsLauncher.launch(fallback) }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_disable_battery_optimization")
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Atur Bebas Batasan Baterai", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Honest Android hardware note
        Text(
            text = "Catatan: Notifikasi tetap berbunyi saat layar mati, HP terkunci, atau aplikasi ditutup selama HP masih menyala dan terhubung internet. Saat HP mati total, notifikasi tidak dapat diterima dan pemantauan otomatis aktif kembali setelah HP dinyalakan.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun NotifSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    } else {
        true
    }
}
