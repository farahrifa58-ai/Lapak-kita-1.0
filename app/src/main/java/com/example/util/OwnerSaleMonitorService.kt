package com.example.util

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Query

class OwnerSaleMonitorService : Service() {

    private var listenerRegistration: ListenerRegistration? = null
    private var attachedUid: String? = null
    private var initialSnapshotSeen = false
    private var baselineTimestampMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        if (action == ACTION_STOP) {
            detachListener()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val uid = resolveAuthorizedUid()
        val shouldRun = uid != null &&
            OwnerNotificationPrefs.isOwnerMode(this) &&
            OwnerNotificationPrefs.isNotificationsEnabled(this, uid) &&
            OwnerNotificationPrefs.isBackgroundMonitorEnabled(this, uid)

        if (!shouldRun || uid == null) {
            detachListener()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val started = startForegroundSafely()
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }

        attachListenerIfNeeded(uid)
        return START_STICKY
    }

    override fun onDestroy() {
        detachListener()
        super.onDestroy()
    }

    private fun resolveAuthorizedUid(): String? {
        val authUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
        val savedUid = OwnerNotificationPrefs.getActiveSessionUid(this)
        return when {
            !authUid.isNullOrBlank() && savedUid.isNotBlank() && authUid == savedUid -> authUid
            !authUid.isNullOrBlank() && savedUid.isBlank() -> authUid
            else -> null
        }
    }

    private fun startForegroundSafely(): Boolean {
        val notif = OwnerNotificationHelper.buildMonitorStatusNotification(this)
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    OwnerNotificationHelper.NOTIF_ID_STATUS,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(OwnerNotificationHelper.NOTIF_ID_STATUS, notif)
            }
            true
        }.getOrElse {
            false
        }
    }

    private fun stopForegroundCompat() {
        runCatching {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    private fun attachListenerIfNeeded(uid: String) {
        if (attachedUid == uid && listenerRegistration != null) return
        detachListener()
        attachedUid = uid
        initialSnapshotSeen = false
        baselineTimestampMs = System.currentTimeMillis() - 10_000L

        val dbId = getString(R.string.firestore_database_id).trim()
        val db = runCatching {
            FirebaseFirestore.getInstance(dbId).apply {
                runCatching {
                    firestoreSettings = FirebaseFirestoreSettings.Builder()
                        .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                        .build()
                }
            }
        }.getOrNull() ?: return

        OwnerNotificationHelper.refreshSaleAlertChannel(this, uid)

        listenerRegistration = db.collection("users")
            .document(uid)
            .collection("transactions")
            .orderBy("timestampMillis", Query.Direction.DESCENDING)
            .limit(25)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                if (!OwnerNotificationPrefs.isOwnerMode(this) ||
                    !OwnerNotificationPrefs.isNotificationsEnabled(this, uid)
                ) {
                    return@addSnapshotListener
                }

                if (!initialSnapshotSeen) {
                    // Record existing transactions as baseline so opening/starting service never spams old sales
                    for (doc in snapshot.documents) {
                        val trxNum = doc.getString("transactionNumber")?.trim().orEmpty()
                        if (trxNum.isNotEmpty()) {
                            OwnerNotificationPrefs.markTransactionNotified(this, trxNum, uid)
                        }
                    }
                    if (!snapshot.metadata.isFromCache) {
                        initialSnapshotSeen = true
                        baselineTimestampMs = System.currentTimeMillis() - 10_000L
                    }
                    return@addSnapshotListener
                }

                if (snapshot.metadata.isFromCache) return@addSnapshotListener

                for (change in snapshot.documentChanges) {
                    if (change.type != DocumentChange.Type.ADDED) continue
                    handlePotentialNewSale(change.document, uid)
                }
            }
    }

    private fun handlePotentialNewSale(doc: DocumentSnapshot, uid: String) {
        val trxNumber = doc.getString("transactionNumber")?.trim().orEmpty()
        if (trxNumber.isEmpty()) return
        if (doc.getBoolean("cancelled") == true) return

        val tsMillis = (doc.get("timestampMillis") as? Number)?.toLong() ?: 0L
        if (tsMillis in 1 until baselineTimestampMs) return

        // Skip transactions created on this very HP (Kasir echo)
        if (OwnerNotificationPrefs.isLocalCreatedTransaction(this, trxNumber, uid)) return

        // Deduplicate with ViewModel real-time listener
        val isFirstAlert = OwnerNotificationPrefs.markTransactionNotified(this, trxNumber, uid)
        if (!isFirstAlert) return

        val totalAmount = (doc.get("totalAmount") as? Number)?.toDouble() ?: 0.0
        val paymentMethod = doc.getString("paymentMethod").orEmpty().ifBlank { "Tunai" }
        val rawItems = doc.get("items") as? List<*> ?: emptyList<Any>()
        val itemsCount = (doc.get("totalItemsCount") as? Number)?.toInt()
            ?: rawItems.sumOf { entry ->
                val m = entry as? Map<*, *>
                (m?.get("quantity") as? Number)?.toInt() ?: 0
            }
        val summary = rawItems.take(3).mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            val name = (m["productName"] as? String)?.trim().orEmpty()
            val qty = (m["quantity"] as? Number)?.toInt() ?: 0
            if (name.isEmpty()) null else if (qty > 0) "$name x$qty" else name
        }.joinToString(", ")

        OwnerNotificationHelper.showNewSaleNotification(
            context = this,
            trxNumber = trxNumber,
            totalAmount = totalAmount,
            itemsCount = itemsCount,
            paymentMethod = paymentMethod,
            summaryText = summary,
            uid = uid
        )
    }

    private fun detachListener() {
        runCatching { listenerRegistration?.remove() }
        listenerRegistration = null
        attachedUid = null
        initialSnapshotSeen = false
    }

    companion object {
        const val ACTION_START = "com.example.action.OWNER_MONITOR_START"
        const val ACTION_STOP = "com.example.action.OWNER_MONITOR_STOP"

        fun syncServiceState(context: Context) {
            val appCtx = context.applicationContext
            val uid = OwnerNotificationPrefs.getActiveSessionUid(appCtx)
            val authUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
            val shouldStart = uid.isNotBlank() &&
                authUid == uid &&
                OwnerNotificationPrefs.isOwnerMode(appCtx) &&
                OwnerNotificationPrefs.isNotificationsEnabled(appCtx, uid) &&
                OwnerNotificationPrefs.isBackgroundMonitorEnabled(appCtx, uid)

            if (shouldStart) {
                val intent = Intent(appCtx, OwnerSaleMonitorService::class.java).apply {
                    action = ACTION_START
                }
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        ContextCompat.startForegroundService(appCtx, intent)
                    } else {
                        appCtx.startService(intent)
                    }
                }
            } else {
                stopService(appCtx)
            }
        }

        fun stopService(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                appCtx.stopService(Intent(appCtx, OwnerSaleMonitorService::class.java))
            }
        }
    }
}
