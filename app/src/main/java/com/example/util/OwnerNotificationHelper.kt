package com.example.util

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

object OwnerNotificationHelper {
    const val CHANNEL_STATUS_ID = "lapak_owner_monitor_status"
    private const val CHANNEL_ALERT_PREFIX = "lapak_owner_sale_alert_"
    const val NOTIF_ID_STATUS = 4100
    private const val NOTIF_ID_TEST = 4199
    private val VIBRATION_PATTERN = longArrayOf(0L, 250L, 120L, 250L)

    @Volatile
    private var activePreviewRingtone: Ringtone? = null

    private val rupiahFormatter: NumberFormat
        get() = NumberFormat.getNumberInstance(Locale("id", "ID")).apply {
            maximumFractionDigits = 0
        }

    fun formatRupiah(amount: Double): String = "Rp ${rupiahFormatter.format(amount.toLong())}"

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun resolveSoundUri(
        context: Context,
        soundKey: String,
        customUriString: String = ""
    ): Uri {
        val pkg = context.packageName
        return when (OwnerNotifSound.fromKey(soundKey)) {
            OwnerNotifSound.CASH_REGISTER ->
                Uri.parse("android.resource://$pkg/${R.raw.notif_cash_register}")
            OwnerNotifSound.BELL_BRIGHT ->
                Uri.parse("android.resource://$pkg/${R.raw.notif_bell_bright}")
            OwnerNotifSound.CHIME_SOFT ->
                Uri.parse("android.resource://$pkg/${R.raw.notif_chime_soft}")
            OwnerNotifSound.ALERT_DOUBLE ->
                Uri.parse("android.resource://$pkg/${R.raw.notif_alert_double}")
            OwnerNotifSound.DEFAULT ->
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            OwnerNotifSound.CUSTOM -> {
                if (customUriString.isNotBlank()) {
                    runCatching { Uri.parse(customUriString) }.getOrNull()
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                } else {
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                }
            }
        }
    }

    fun resolveDisplaySoundName(context: Context, uid: String = OwnerNotificationPrefs.getActiveSessionUid(context)): String {
        val sound = OwnerNotifSound.fromKey(OwnerNotificationPrefs.getSoundKey(context, uid))
        return if (sound == OwnerNotifSound.CUSTOM) {
            OwnerNotificationPrefs.getCustomSoundTitle(context, uid).ifBlank { sound.label }
        } else {
            sound.label
        }
    }

    fun ensureStatusChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = nm.getNotificationChannel(CHANNEL_STATUS_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_STATUS_ID,
            "Pemantauan Transaksi Owner",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Menjaga sinkronisasi dan notifikasi penjualan real-time tetap aktif di latar belakang."
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        nm.createNotificationChannel(channel)
    }

    fun ensureSaleAlertChannel(
        context: Context,
        soundKey: String,
        customUriString: String,
        vibrateEnabled: Boolean
    ): String {
        val sig = when (OwnerNotifSound.fromKey(soundKey)) {
            OwnerNotifSound.CUSTOM -> "CUSTOM_${abs(customUriString.hashCode())}"
            else -> OwnerNotifSound.fromKey(soundKey).key
        }
        val vibTag = if (vibrateEnabled) "v1" else "v0"
        val channelId = "${CHANNEL_ALERT_PREFIX}${sig}_$vibTag"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            // Remove stale alert channels so Android Settings stays clean and new sound takes effect cleanly
            runCatching {
                nm.notificationChannels
                    .filter { it.id.startsWith(CHANNEL_ALERT_PREFIX) && it.id != channelId }
                    .forEach { nm.deleteNotificationChannel(it.id) }
            }

            if (nm.getNotificationChannel(channelId) == null) {
                val soundUri = resolveSoundUri(context, soundKey, customUriString)
                val audioAttrs = AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .build()

                val channel = NotificationChannel(
                    channelId,
                    "Notifikasi Penjualan Real-Time",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Notifikasi berbunyi saat terjadi transaksi baru di HP Kasir."
                    setSound(soundUri, audioAttrs)
                    enableVibration(vibrateEnabled)
                    if (vibrateEnabled) {
                        vibrationPattern = VIBRATION_PATTERN
                    }
                    enableLights(true)
                    setShowBadge(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(channel)
            }
        }
        return channelId
    }

    fun refreshSaleAlertChannel(context: Context, uid: String = OwnerNotificationPrefs.getActiveSessionUid(context)): String {
        val soundKey = OwnerNotificationPrefs.getSoundKey(context, uid)
        val customUri = OwnerNotificationPrefs.getCustomSoundUri(context, uid)
        val vibrate = OwnerNotificationPrefs.isVibrateEnabled(context, uid)
        return ensureSaleAlertChannel(context, soundKey, customUri, vibrate)
    }

    fun buildMonitorStatusNotification(context: Context): Notification {
        ensureStatusChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_STATUS_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Pemantau Penjualan Owner Aktif")
            .setContentText("Siap menerima notifikasi transaksi real-time dari HP Kasir")
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
    }

    fun showNewSaleNotification(
        context: Context,
        trxNumber: String,
        totalAmount: Double,
        itemsCount: Int,
        paymentMethod: String,
        summaryText: String,
        uid: String = OwnerNotificationPrefs.getActiveSessionUid(context)
    ) {
        if (!hasNotificationPermission(context)) return

        // Brief wake lock so audio plays crisply even when screen is off or locked
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = runCatching {
            pm?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "LapakKita:OwnerSaleAlert"
            )?.apply { acquire(3_000L) }
        }.getOrNull()

        try {
            val soundKey = OwnerNotificationPrefs.getSoundKey(context, uid)
            val customUri = OwnerNotificationPrefs.getCustomSoundUri(context, uid)
            val vibrate = OwnerNotificationPrefs.isVibrateEnabled(context, uid)
            val channelId = ensureSaleAlertChannel(context, soundKey, customUri, vibrate)
            val soundUri = resolveSoundUri(context, soundKey, customUri)

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("open_trx_number", trxNumber)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                abs(trxNumber.hashCode()),
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val title = "Penjualan Baru • ${formatRupiah(totalAmount)}"
            val line = buildString {
                if (itemsCount > 0) append("$itemsCount item")
                if (paymentMethod.isNotBlank()) {
                    if (isNotEmpty()) append(" • ")
                    append(paymentMethod)
                }
                if (trxNumber.isNotBlank()) {
                    if (isNotEmpty()) append(" • ")
                    append(trxNumber)
                }
            }
            val body = if (summaryText.isNotBlank()) "$line\n$summaryText" else line

            val builder = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(line.ifBlank { "Transaksi baru tercatat di HP Kasir" })
                .setStyle(NotificationCompat.BigTextStyle().bigText(body.ifBlank { "Transaksi baru tercatat di HP Kasir" }))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                builder.setSound(soundUri)
                if (vibrate) {
                    builder.setVibrate(VIBRATION_PATTERN)
                }
            }

            val notifId = 5000 + (abs(trxNumber.hashCode()) % 50_000)
            runCatching {
                NotificationManagerCompat.from(context).notify(notifId, builder.build())
            }
        } finally {
            runCatching {
                if (wakeLock?.isHeld == true) wakeLock.release()
            }
        }
    }

    fun showTestSaleNotification(context: Context, uid: String = OwnerNotificationPrefs.getActiveSessionUid(context)) {
        if (!hasNotificationPermission(context)) return
        val soundKey = OwnerNotificationPrefs.getSoundKey(context, uid)
        val customUri = OwnerNotificationPrefs.getCustomSoundUri(context, uid)
        val vibrate = OwnerNotificationPrefs.isVibrateEnabled(context, uid)
        val channelId = ensureSaleAlertChannel(context, soundKey, customUri, vibrate)
        val soundUri = resolveSoundUri(context, soundKey, customUri)
        val soundName = resolveDisplaySoundName(context, uid)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            NOTIF_ID_TEST,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Uji Notifikasi • Rp 25.000")
            .setContentText("Nada aktif: $soundName • Transaksi HP Kasir akan berbunyi seperti ini.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Nada aktif: $soundName\nNotifikasi penjualan real-time siap berbunyi saat layar mati, terkunci, atau aplikasi ditutup."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pi)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setSound(soundUri)
            if (vibrate) builder.setVibrate(VIBRATION_PATTERN)
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_TEST, builder.build())
        }
    }

    fun playPreviewSound(context: Context, soundKey: String, customUriString: String = "") {
        stopPreviewSound()
        runCatching {
            val uri = resolveSoundUri(context, soundKey, customUriString)
            val ringtone = RingtoneManager.getRingtone(context.applicationContext, uri)
            if (ringtone != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    ringtone.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                }
                activePreviewRingtone = ringtone
                ringtone.play()
            }
        }
    }

    fun stopPreviewSound() {
        runCatching {
            activePreviewRingtone?.stop()
        }
        activePreviewRingtone = null
    }
}
