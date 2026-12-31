package com.example.util

import android.content.Context
import android.content.SharedPreferences

/**
 * UID-scoped persistent tombstones & safe upgrade gate for 2-HP real-time Firestore sync.
 *
 * Ensures that:
 * 1. Locally deleted sellers/products/transactions are NEVER resurrected by stale Firestore snapshots
 *    (even if deleted while offline).
 * 2. Devices upgrading from the earlier Full Offline version with existing local data do NOT
 *    blindly pull old stale Firestore records on top of clean local Room data.
 */
object SyncDeletionPrefs {
    private const val PREFS_NAME = "lapakkita_sync_tombstones"

    private const val KEY_DELETED_VENDORS_PREFIX = "deleted_vendors_"
    private const val KEY_DELETED_NAMES_PREFIX = "deleted_names_"
    private const val KEY_DELETED_TRX_PREFIX = "deleted_trx_"
    private const val KEY_PENDING_DELETE_VENDORS_PREFIX = "pending_del_vendors_"
    private const val KEY_PENDING_DELETE_TRX_PREFIX = "pending_del_trx_"
    private const val KEY_REALTIME_APPROVED_PREFIX = "realtime_pull_approved_v2_"
    private const val KEY_PENDING_CLOUD_OVERWRITE_PREFIX = "pending_cloud_overwrite_v1_"

    private val lock = Any()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun uidKey(uid: String?): String =
        uid?.trim()?.ifBlank { "default" } ?: "default"

    fun isRealtimePullApproved(context: Context, uid: String): Boolean =
        prefs(context).getBoolean(KEY_REALTIME_APPROVED_PREFIX + uidKey(uid), false)

    fun setRealtimePullApproved(context: Context, uid: String, approved: Boolean) {
        prefs(context).edit().putBoolean(KEY_REALTIME_APPROVED_PREFIX + uidKey(uid), approved).apply()
    }

    fun isPendingCloudOverwrite(context: Context, uid: String): Boolean =
        prefs(context).getBoolean(KEY_PENDING_CLOUD_OVERWRITE_PREFIX + uidKey(uid), false)

    fun setPendingCloudOverwrite(context: Context, uid: String, pending: Boolean) {
        prefs(context).edit().putBoolean(KEY_PENDING_CLOUD_OVERWRITE_PREFIX + uidKey(uid), pending).apply()
    }

    fun markSellerDeleted(context: Context, uid: String, vendorCode: String, sellerName: String) {
        val code = vendorCode.trim().uppercase()
        val name = sellerName.trim().lowercase()
        synchronized(lock) {
            if (code.isNotBlank()) {
                addToSetLocked(context, KEY_DELETED_VENDORS_PREFIX + uidKey(uid), code)
                addToSetLocked(context, KEY_PENDING_DELETE_VENDORS_PREFIX + uidKey(uid), code)
            }
            if (name.isNotBlank()) {
                addToSetLocked(context, KEY_DELETED_NAMES_PREFIX + uidKey(uid), name)
            }
        }
    }

    fun unmarkSellerDeletedIfRecreated(context: Context, uid: String, vendorCode: String, sellerName: String) {
        val code = vendorCode.trim().uppercase()
        val name = sellerName.trim().lowercase()
        synchronized(lock) {
            if (code.isNotBlank()) {
                removeFromSetLocked(context, KEY_DELETED_VENDORS_PREFIX + uidKey(uid), code)
                removeFromSetLocked(context, KEY_PENDING_DELETE_VENDORS_PREFIX + uidKey(uid), code)
            }
            if (name.isNotBlank()) {
                removeFromSetLocked(context, KEY_DELETED_NAMES_PREFIX + uidKey(uid), name)
            }
        }
    }

    fun markTransactionDeleted(context: Context, uid: String, trxNumber: String) {
        val clean = trxNumber.trim()
        if (clean.isEmpty()) return
        synchronized(lock) {
            addToSetLocked(context, KEY_DELETED_TRX_PREFIX + uidKey(uid), clean)
            addToSetLocked(context, KEY_PENDING_DELETE_TRX_PREFIX + uidKey(uid), clean)
        }
    }

    fun getDeletedVendorCodes(context: Context, uid: String): Set<String> =
        synchronized(lock) { readSetLocked(context, KEY_DELETED_VENDORS_PREFIX + uidKey(uid)) }

    fun getDeletedSellerNames(context: Context, uid: String): Set<String> =
        synchronized(lock) { readSetLocked(context, KEY_DELETED_NAMES_PREFIX + uidKey(uid)) }

    fun getDeletedTransactionNumbers(context: Context, uid: String): Set<String> =
        synchronized(lock) { readSetLocked(context, KEY_DELETED_TRX_PREFIX + uidKey(uid)) }

    fun getPendingDeleteVendorCodes(context: Context, uid: String): Set<String> =
        synchronized(lock) { readSetLocked(context, KEY_PENDING_DELETE_VENDORS_PREFIX + uidKey(uid)) }

    fun clearPendingDeleteVendorCode(context: Context, uid: String, vendorCode: String) {
        synchronized(lock) {
            removeFromSetLocked(context, KEY_PENDING_DELETE_VENDORS_PREFIX + uidKey(uid), vendorCode.trim().uppercase())
        }
    }

    fun getPendingDeleteTransactions(context: Context, uid: String): Set<String> =
        synchronized(lock) { readSetLocked(context, KEY_PENDING_DELETE_TRX_PREFIX + uidKey(uid)) }

    fun clearPendingDeleteTransaction(context: Context, uid: String, trxNumber: String) {
        synchronized(lock) {
            removeFromSetLocked(context, KEY_PENDING_DELETE_TRX_PREFIX + uidKey(uid), trxNumber.trim())
        }
    }

    fun clearAllTombstonesForUid(context: Context, uid: String) {
        val k = uidKey(uid)
        synchronized(lock) {
            prefs(context).edit()
                .remove(KEY_DELETED_VENDORS_PREFIX + k)
                .remove(KEY_DELETED_NAMES_PREFIX + k)
                .remove(KEY_DELETED_TRX_PREFIX + k)
                .remove(KEY_PENDING_DELETE_VENDORS_PREFIX + k)
                .remove(KEY_PENDING_DELETE_TRX_PREFIX + k)
                .apply()
        }
    }

    private fun readSetLocked(context: Context, key: String): Set<String> =
        prefs(context).getStringSet(key, emptySet())?.toSet().orEmpty()

    private fun addToSetLocked(context: Context, key: String, value: String) {
        val updated = readSetLocked(context, key).toMutableSet()
        updated.add(value)
        // Bound tombstones to prevent unbounded prefs growth
        val bounded = if (updated.size > 500) updated.toList().takeLast(500).toSet() else updated
        prefs(context).edit().putStringSet(key, bounded).apply()
    }

    private fun removeFromSetLocked(context: Context, key: String, value: String) {
        val updated = readSetLocked(context, key).toMutableSet()
        if (updated.remove(value)) {
            prefs(context).edit().putStringSet(key, updated).apply()
        }
    }
}
