package com.example.util

import android.content.Context
import android.content.SharedPreferences

enum class OwnerNotifSound(
    val key: String,
    val label: String,
    val subtitle: String
) {
    CASH_REGISTER("CASH_REGISTER", "Kasir Ka-Ching", "Nada mesin kasir klasik yang nyaring"),
    BELL_BRIGHT("BELL_BRIGHT", "Bel Toko Cerah", "Dering bel toko jernih saat ada pembeli"),
    CHIME_SOFT("CHIME_SOFT", "Lonceng Lembut", "Nada lembut & nyaman untuk pemantauan"),
    ALERT_DOUBLE("ALERT_DOUBLE", "Notifikasi Ganda", "Dua ketukan tegas mudah terdengar"),
    DEFAULT("DEFAULT", "Nada Bawaan HP", "Menggunakan nada notifikasi standar perangkat"),
    CUSTOM("CUSTOM", "Nada Pilihan dari HP", "Pilih file nada dering / notifikasi sendiri");

    companion object {
        fun fromKey(key: String?): OwnerNotifSound =
            entries.firstOrNull { it.key == key } ?: CASH_REGISTER
    }
}

object OwnerNotificationPrefs {
    private const val PREFS_NAME = "lapakkita_owner_notif_prefs"

    private const val KEY_ACTIVE_UID = "active_session_uid"
    private const val KEY_IS_OWNER_MODE = "is_owner_mode"
    private const val KEY_NOTIF_ENABLED_PREFIX = "notif_enabled_"
    private const val KEY_BG_MONITOR_PREFIX = "bg_monitor_enabled_"
    private const val KEY_SOUND_KEY_PREFIX = "sound_key_"
    private const val KEY_CUSTOM_URI_PREFIX = "custom_sound_uri_"
    private const val KEY_CUSTOM_TITLE_PREFIX = "custom_sound_title_"
    private const val KEY_VIBRATE_PREFIX = "vibrate_enabled_"
    private const val KEY_LOCAL_TRX_PREFIX = "local_created_trx_"
    private const val KEY_NOTIFIED_TRX_PREFIX = "notified_trx_"

    private const val MAX_RING_SIZE = 300
    private val ringLock = Any()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun uidKey(uid: String?): String =
        uid?.trim()?.ifBlank { "default" } ?: "default"

    fun setActiveSession(context: Context, uid: String?, isOwner: Boolean) {
        prefs(context).edit()
            .putString(KEY_ACTIVE_UID, uid?.trim().orEmpty())
            .putBoolean(KEY_IS_OWNER_MODE, isOwner)
            .apply()
    }

    fun clearActiveSession(context: Context) {
        prefs(context).edit()
            .remove(KEY_ACTIVE_UID)
            .putBoolean(KEY_IS_OWNER_MODE, false)
            .apply()
    }

    fun getActiveSessionUid(context: Context): String =
        prefs(context).getString(KEY_ACTIVE_UID, "").orEmpty()

    fun setOwnerMode(context: Context, isOwner: Boolean) {
        prefs(context).edit().putBoolean(KEY_IS_OWNER_MODE, isOwner).apply()
    }

    fun isOwnerMode(context: Context): Boolean =
        prefs(context).getBoolean(KEY_IS_OWNER_MODE, false)

    fun isNotificationsEnabled(context: Context, uid: String = getActiveSessionUid(context)): Boolean =
        prefs(context).getBoolean(KEY_NOTIF_ENABLED_PREFIX + uidKey(uid), true)

    fun setNotificationsEnabled(context: Context, enabled: Boolean, uid: String = getActiveSessionUid(context)) {
        prefs(context).edit().putBoolean(KEY_NOTIF_ENABLED_PREFIX + uidKey(uid), enabled).apply()
    }

    fun isBackgroundMonitorEnabled(context: Context, uid: String = getActiveSessionUid(context)): Boolean =
        prefs(context).getBoolean(KEY_BG_MONITOR_PREFIX + uidKey(uid), true)

    fun setBackgroundMonitorEnabled(context: Context, enabled: Boolean, uid: String = getActiveSessionUid(context)) {
        prefs(context).edit().putBoolean(KEY_BG_MONITOR_PREFIX + uidKey(uid), enabled).apply()
    }

    fun getSoundKey(context: Context, uid: String = getActiveSessionUid(context)): String =
        prefs(context).getString(KEY_SOUND_KEY_PREFIX + uidKey(uid), OwnerNotifSound.CASH_REGISTER.key)
            ?: OwnerNotifSound.CASH_REGISTER.key

    fun setSoundKey(context: Context, soundKey: String, uid: String = getActiveSessionUid(context)) {
        prefs(context).edit().putString(KEY_SOUND_KEY_PREFIX + uidKey(uid), soundKey).apply()
    }

    fun getCustomSoundUri(context: Context, uid: String = getActiveSessionUid(context)): String =
        prefs(context).getString(KEY_CUSTOM_URI_PREFIX + uidKey(uid), "").orEmpty()

    fun getCustomSoundTitle(context: Context, uid: String = getActiveSessionUid(context)): String =
        prefs(context).getString(KEY_CUSTOM_TITLE_PREFIX + uidKey(uid), "").orEmpty()

    fun setCustomSound(context: Context, uri: String, title: String, uid: String = getActiveSessionUid(context)) {
        prefs(context).edit()
            .putString(KEY_CUSTOM_URI_PREFIX + uidKey(uid), uri)
            .putString(KEY_CUSTOM_TITLE_PREFIX + uidKey(uid), title)
            .putString(KEY_SOUND_KEY_PREFIX + uidKey(uid), OwnerNotifSound.CUSTOM.key)
            .apply()
    }

    fun isVibrateEnabled(context: Context, uid: String = getActiveSessionUid(context)): Boolean =
        prefs(context).getBoolean(KEY_VIBRATE_PREFIX + uidKey(uid), true)

    fun setVibrateEnabled(context: Context, enabled: Boolean, uid: String = getActiveSessionUid(context)) {
        prefs(context).edit().putBoolean(KEY_VIBRATE_PREFIX + uidKey(uid), enabled).apply()
    }

    fun recordLocalCreatedTransaction(context: Context, trxNumber: String, uid: String = getActiveSessionUid(context)) {
        val clean = trxNumber.trim()
        if (clean.isEmpty()) return
        appendToRingBuffer(context, KEY_LOCAL_TRX_PREFIX + uidKey(uid), clean)
    }

    fun isLocalCreatedTransaction(context: Context, trxNumber: String, uid: String = getActiveSessionUid(context)): Boolean {
        val clean = trxNumber.trim()
        if (clean.isEmpty()) return false
        return readRingBuffer(context, KEY_LOCAL_TRX_PREFIX + uidKey(uid)).contains(clean)
    }

    fun markTransactionNotified(context: Context, trxNumber: String, uid: String = getActiveSessionUid(context)): Boolean {
        val clean = trxNumber.trim()
        if (clean.isEmpty()) return false
        synchronized(ringLock) {
            val key = KEY_NOTIFIED_TRX_PREFIX + uidKey(uid)
            val list = readRingBufferLocked(context, key)
            if (list.contains(clean)) return false
            list.add(clean)
            while (list.size > MAX_RING_SIZE) {
                list.removeAt(0)
            }
            prefs(context).edit().putString(key, list.joinToString("\n")).apply()
            return true
        }
    }

    fun hasTransactionBeenNotified(context: Context, trxNumber: String, uid: String = getActiveSessionUid(context)): Boolean {
        val clean = trxNumber.trim()
        if (clean.isEmpty()) return false
        return readRingBuffer(context, KEY_NOTIFIED_TRX_PREFIX + uidKey(uid)).contains(clean)
    }

    private fun appendToRingBuffer(context: Context, key: String, value: String) {
        synchronized(ringLock) {
            val list = readRingBufferLocked(context, key)
            list.remove(value)
            list.add(value)
            while (list.size > MAX_RING_SIZE) {
                list.removeAt(0)
            }
            prefs(context).edit().putString(key, list.joinToString("\n")).apply()
        }
    }

    private fun readRingBuffer(context: Context, key: String): Set<String> =
        synchronized(ringLock) {
            readRingBufferLocked(context, key).toSet()
        }

    private fun readRingBufferLocked(context: Context, key: String): MutableList<String> {
        val raw = prefs(context).getString(key, "").orEmpty()
        if (raw.isBlank()) return mutableListOf()
        return raw.split('\n').filter { it.isNotBlank() }.toMutableList()
    }
}
