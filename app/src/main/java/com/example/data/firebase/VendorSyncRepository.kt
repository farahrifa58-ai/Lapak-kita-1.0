package com.example.data.firebase

import android.util.Log
import com.example.data.model.AdminFeeCalculator
import com.example.data.model.AppSettings
import com.example.data.model.Seller
import com.example.data.model.ShopProfile
import com.example.data.model.VendorCodeGenerator
import com.example.data.repository.ProductDetailItem
import com.example.data.repository.SellerDetailItem
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

data class WebNewProductPayload(
    val name: String,
    val category: String,
    val unit: String,
    val sellingPrice: Double,
    val initialStock: Int,
    val clientItemId: String = ""
)

data class WebEditedProductPayload(
    val localProductId: Long,
    val name: String,
    val category: String,
    val unit: String,
    val sellingPrice: Double
)

data class WebStockAdditionPayload(
    val localProductId: Long,
    val addedQty: Int,
    val deliveryId: String = "",
    val productName: String = "",
    val unit: String = ""
)

data class VendorSubmissionRemote(
    val submissionId: String,
    val ownerUid: String,
    val vendorCode: String,
    val status: String,
    val newProducts: List<WebNewProductPayload>,
    val editedProducts: List<WebEditedProductPayload>,
    val stockAdditions: List<WebStockAdditionPayload>,
    val note: String,
    val createdAtMillis: Long,
    val stockAppliedAtomically: Boolean = false
)

data class CloudOwnerProductRecord(
    val productId: String,
    val ownerUid: String,
    val vendorCode: String,
    val localSellerId: Long,
    val localProductId: Long,
    val supplierName: String,
    val name: String,
    val category: String,
    val unit: String,
    val sellingPrice: Double,
    val basePrice: Double,
    val sellerShare: Double,
    val commission: Double,
    val adminProfitPerUnit: Double,
    val stock: Int,
    val isActive: Boolean,
    val updatedAtMillis: Long
)

data class CloudSupplierLogRecord(
    val logId: String,
    val ownerUid: String,
    val vendorCode: String,
    val productId: String,
    val localProductId: Long,
    val productName: String,
    val supplierName: String,
    val unit: String,
    val qty: Int,
    val note: String,
    val cycleDate: String,
    val timestampMillis: Long
)

class VendorSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    companion object {
        fun buildCloudProductId(vendorCode: String, localProductId: Long): String {
            val cleanCode = vendorCode.trim().uppercase().replace(Regex("[^A-Z0-9\\-]"), "")
            return "${cleanCode}_${localProductId.coerceAtLeast(0L)}"
        }
    }

    private val vendorsCollection = db.collection("lapak_vendors")
    private val submissionsCollection = db.collection("lapak_vendor_submissions")
    private val supplierLogsCollection = db.collection("supplier_logs")

    private fun ownerProductsCollection(ownerUid: String) =
        db.collection("owners").document(ownerUid).collection("products")

    private fun requireMatchingUserId(expectedUid: String? = null): String {
        val activeUid = auth.currentUser?.uid
            ?: throw IllegalStateException("Admin harus masuk ke akun terlebih dahulu.")
        if (!expectedUid.isNullOrBlank() && activeUid != expectedUid) {
            throw IllegalStateException("Sesi akun telah berubah. Sinkronisasi Web Penyetor dibatalkan demi keamanan data.")
        }
        return activeUid
    }

    suspend fun syncVendorToFirestore(
        sellerDetail: SellerDetailItem,
        sellerProducts: List<ProductDetailItem>,
        shopProfile: ShopProfile,
        appSettings: AppSettings,
        lastProcessedSubmissionId: String = "",
        expectedUid: String? = null,
        authoritativeStockByProductId: Map<String, Int> = emptyMap(),
        allowStockOverwrite: Boolean = false
    ): Result<Unit> {
        val seller = sellerDetail.seller
        val vendorCode = seller.vendorCode.trim().uppercase()
        val writeToken = seller.writeToken.trim()
        if (!VendorCodeGenerator.isValidVendorCode(vendorCode) || !VendorCodeGenerator.isValidWriteToken(writeToken)) {
            return Result.failure(IllegalArgumentException("Kode penyetor atau token tulis tidak valid"))
        }

        val uid = try {
            requireMatchingUserId(expectedUid)
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val (feeType, feeValue) = AdminFeeCalculator.resolveEffectiveFee(seller, appSettings)
        val safeShopName = shopProfile.shopName.trim().ifEmpty { "Lapak Kita" }.take(100)
        val safeSellerName = seller.name.trim().ifEmpty { "Penyetor" }.take(100)
        val safeStatus = seller.status.name.takeIf { it in setOf("AKTIF", "LIBUR", "NONAKTIF") } ?: "AKTIF"

        val currentCycleTotalSold = sellerProducts.sumOf { it.todaySoldCount.coerceAtLeast(0) }

        val vendorPath = "lapak_vendors/$vendorCode"
        val vendorRef = vendorsCollection.document(vendorCode)
        val authPath = "lapak_vendors/$vendorCode/private/auth"
        val authRef = vendorRef.collection("private").document("auth")

        return try {
            withTimeout(12_000L) {
                val existingVendor = vendorRef.get().await()
                val preservedCreatedAt: Any
                val preservedSubmissionId: String
                val existingVendorStockByLocalId = mutableMapOf<Long, Int>()

                if (existingVendor.exists()) {
                    val existingOwner = existingVendor.getString("ownerUid")
                    if (existingOwner != null && existingOwner != uid) {
                        throw IllegalStateException("Kode penyetor $vendorCode sudah terdaftar di akun lain (izin ditolak).")
                    }
                    preservedCreatedAt = existingVendor.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()
                    preservedSubmissionId = lastProcessedSubmissionId.ifBlank {
                        existingVendor.getString("lastProcessedSubmissionId").orEmpty()
                    }.take(128)
                    val rawExistingProducts = existingVendor.get("products") as? List<*> ?: emptyList<Any>()
                    for (entry in rawExistingProducts) {
                        val map = entry as? Map<*, *> ?: continue
                        val localId = (map["localProductId"] as? Number)?.toLong()
                            ?: (map["id"] as? Number)?.toLong()
                            ?: continue
                        val st = (map["stock"] as? Number)?.toInt()
                            ?: (map["currentStock"] as? Number)?.toInt()
                            ?: continue
                        existingVendorStockByLocalId[localId] = st.coerceAtLeast(0)
                    }
                } else {
                    preservedCreatedAt = FieldValue.serverTimestamp()
                    preservedSubmissionId = lastProcessedSubmissionId.take(128)
                }

                var summaryTotalStock = 0
                val productMaps = sellerProducts.take(100).map { detail ->
                    val p = detail.product
                    val safePrice = p.sellingPrice.coerceAtLeast(0.0)
                    val safeShare = p.sellerShare.coerceIn(0.0, safePrice)
                    val safeAdminProfit = (safePrice - safeShare).coerceAtLeast(0.0)
                    val cloudProductId = buildCloudProductId(vendorCode, p.id)
                    val localStock = detail.currentStock.coerceAtLeast(0)
                    val safeStock = when {
                        allowStockOverwrite -> localStock
                        authoritativeStockByProductId.containsKey(cloudProductId) ->
                            authoritativeStockByProductId[cloudProductId]!!.coerceAtLeast(0)
                        localStock == 0 && (existingVendorStockByLocalId[p.id] ?: 0) > 0 ->
                            existingVendorStockByLocalId[p.id]!!
                        else -> localStock
                    }
                    summaryTotalStock += safeStock
                    mapOf(
                        "id" to p.id,
                        "localProductId" to p.id,
                        "productId" to cloudProductId,
                        "cloudProductId" to cloudProductId,
                        "name" to p.name.trim().ifEmpty { "Produk" }.take(100),
                        "category" to p.category.trim().ifEmpty { "Makanan" }.take(50),
                        "unit" to p.unit.trim().ifEmpty { "pcs" }.take(20),
                        "sellingPrice" to safePrice,
                        "basePrice" to safeShare,
                        "sellerShare" to safeShare,
                        "commission" to safeAdminProfit,
                        "adminProfitPerUnit" to safeAdminProfit,
                        "stock" to safeStock,
                        "currentStock" to safeStock,
                        "soldCount" to detail.todaySoldCount.coerceAtLeast(0),
                        "todaySoldCount" to detail.todaySoldCount.coerceAtLeast(0),
                        "lifetimeSoldCount" to detail.soldCount.coerceAtLeast(0),
                        "isActive" to p.isActive
                    )
                }

                // Full clean set() overwrite (NO merge) with authoritative live stock preserved
                val fullPayload = mapOf(
                    "ownerUid" to uid,
                    "vendorCode" to vendorCode,
                    "localSellerId" to seller.id.coerceAtLeast(0L),
                    "shopName" to safeShopName,
                    "sellerName" to safeSellerName,
                    "sellerStatus" to safeStatus,
                    "adminFeeType" to feeType,
                    "adminFeeValue" to feeValue,
                    "summaryTotalStock" to summaryTotalStock.coerceAtLeast(0),
                    "summaryTotalSold" to currentCycleTotalSold,
                    "summaryUnpaidBalance" to sellerDetail.remainingBalance.coerceAtLeast(0.0),
                    "products" to productMaps,
                    "lastProcessedSubmissionId" to preservedSubmissionId,
                    "createdAt" to preservedCreatedAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                vendorRef.set(fullPayload).await()

                // Guarantee private writeToken document exists & is 100% identical to seller.writeToken
                val existingAuth = authRef.get().await()
                if (!existingAuth.exists()) {
                    authRef.set(
                        mapOf(
                            "ownerUid" to uid,
                            "writeToken" to writeToken,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    val existingAuthOwner = existingAuth.getString("ownerUid")
                    if (existingAuthOwner != null && existingAuthOwner != uid) {
                        throw IllegalStateException("Token akses penyetor $vendorCode dimiliki akun lain (izin ditolak).")
                    }
                    if (existingAuth.getString("writeToken") != writeToken) {
                        authRef.update(
                            mapOf(
                                "writeToken" to writeToken,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }

            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            Log.w("VendorSyncRepository", "Timeout syncing $vendorPath (offline/slow network)")
            Result.failure(
                IllegalStateException("Offline atau koneksi ke server Web Portal lambat. Periksa internet Anda.")
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            val friendlyMsg = when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Izin Firestore ditolak untuk $vendorCode (PERMISSION_DENIED)."
                FirebaseFirestoreException.Code.UNAVAILABLE ->
                    "Server Web Portal tidak terjangkau / perangkat sedang offline."
                FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    "Sesi login berakhir. Silakan login ulang."
                else ->
                    "Gagal menulis ke Firestore (${e.code.name}): ${e.message.orEmpty()}"
            }
            Log.e("VendorSyncRepository", "Firestore error syncing $vendorPath: $friendlyMsg", e)
            runCatching { handleFirestoreError(e, OperationType.WRITE, vendorPath) }
            Result.failure(IllegalStateException(friendlyMsg, e))
        } catch (e: Exception) {
            Log.e("VendorSyncRepository", "Failed syncing $vendorPath / $authPath", e)
            Result.failure(e)
        }
    }

    suspend fun deleteVendorFromFirestore(
        vendorCode: String,
        expectedUid: String? = null
    ): Result<Unit> {
        if (!VendorCodeGenerator.isValidVendorCode(vendorCode)) return Result.success(Unit)
        try {
            requireMatchingUserId(expectedUid)
        } catch (_: Exception) {
            return Result.success(Unit)
        }

        val vendorPath = "lapak_vendors/$vendorCode"
        return try {
            val vendorRef = vendorsCollection.document(vendorCode)
            runCatching { vendorRef.collection("private").document("auth").delete().await() }
            runCatching { vendorRef.delete().await() }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            try {
                handleFirestoreError(e, OperationType.DELETE, vendorPath)
            } catch (wrapped: IllegalStateException) {
                Result.failure(wrapped)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observePendingSubmissions(ownerUid: String): Flow<List<VendorSubmissionRemote>> {
        if (ownerUid.isBlank()) return emptyFlow()
        val path = "lapak_vendor_submissions"
        return submissionsCollection
            .whereEqualTo("ownerUid", ownerUid)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    val status = doc.getString("status") ?: return@mapNotNull null
                    if (status != "PENDING") return@mapNotNull null
                    parseSubmission(doc)
                }.sortedBy { it.createdAtMillis }
            }
            .catch { cause ->
                if (cause is CancellationException && cause.cause == null) {
                    throw cause
                }
                val rootError = (cause as? CancellationException)?.cause ?: cause
                handleFirestoreError(rootError, OperationType.LIST, path)
            }
    }

    suspend fun markSubmissionStatus(
        submissionId: String,
        status: String,
        expectedUid: String? = null
    ): Result<Unit> {
        val path = "lapak_vendor_submissions/$submissionId"
        return try {
            requireMatchingUserId(expectedUid)
            submissionsCollection.document(submissionId).update(
                mapOf(
                    "status" to status,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            try {
                handleFirestoreError(e, OperationType.UPDATE, path)
            } catch (wrapped: IllegalStateException) {
                Result.failure(wrapped)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseSubmission(doc: DocumentSnapshot): VendorSubmissionRemote? {
        val ownerUid = doc.getString("ownerUid") ?: return null
        val vendorCode = doc.getString("vendorCode") ?: return null
        val status = doc.getString("status") ?: return null
        val note = doc.getString("note").orEmpty()
        val createdAtMillis = doc.getTimestamp(
            "createdAt",
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )?.toDate()?.time ?: System.currentTimeMillis()

        val rawNew = doc.get("newProducts") as? List<*> ?: emptyList<Any>()
        val newProducts = rawNew.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val name = (map["name"] as? String)?.trim().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            val category = (map["category"] as? String)?.trim().orEmpty().ifEmpty { "Makanan" }
            val unit = (map["unit"] as? String)?.trim().orEmpty().ifEmpty { "pcs" }
            val sellingPrice = (map["sellingPrice"] as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0
            val initialStock = (map["initialStock"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
            val clientItemId = (map["clientItemId"] as? String)?.trim().orEmpty()
            WebNewProductPayload(name, category, unit, sellingPrice, initialStock, clientItemId)
        }

        val rawEdited = doc.get("editedProducts") as? List<*> ?: emptyList<Any>()
        val editedProducts = rawEdited.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val localId = (map["localProductId"] as? Number)?.toLong() ?: return@mapNotNull null
            val name = (map["name"] as? String)?.trim().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            val category = (map["category"] as? String)?.trim().orEmpty().ifEmpty { "Makanan" }
            val unit = (map["unit"] as? String)?.trim().orEmpty().ifEmpty { "pcs" }
            val sellingPrice = (map["sellingPrice"] as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0
            WebEditedProductPayload(localId, name, category, unit, sellingPrice)
        }

        val rawStock = doc.get("stockAdditions") as? List<*> ?: emptyList<Any>()
        val stockAdditions = rawStock.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val localId = (map["localProductId"] as? Number)?.toLong() ?: return@mapNotNull null
            val addedQty = (map["addedQty"] as? Number)?.toInt() ?: 0
            if (addedQty <= 0) return@mapNotNull null
            val deliveryId = (map["deliveryId"] as? String)?.trim().orEmpty()
                .ifBlank { "log_${doc.id}_${localId}" }
            val productName = (map["productName"] as? String)?.trim().orEmpty()
            val unit = (map["unit"] as? String)?.trim().orEmpty().ifEmpty { "pcs" }
            WebStockAdditionPayload(
                localProductId = localId,
                addedQty = addedQty,
                deliveryId = deliveryId,
                productName = productName,
                unit = unit
            )
        }

        val stockAppliedAtomically = doc.getBoolean("stockAppliedAtomically") ?: false

        return VendorSubmissionRemote(
            submissionId = doc.id,
            ownerUid = ownerUid,
            vendorCode = vendorCode,
            status = status,
            newProducts = newProducts,
            editedProducts = editedProducts,
            stockAdditions = stockAdditions,
            note = note,
            createdAtMillis = createdAtMillis,
            stockAppliedAtomically = stockAppliedAtomically
        )
    }

    // =========================================================================
    // AUTHORITATIVE PRODUCT STOCK COLLECTION: `owners/{ownerUid}/products/{productId}`
    // & SUPPLIER DEPOSIT LOGS: `supplier_logs/{logId}`
    // =========================================================================

    private fun buildOwnerProductCreatePayload(
        ownerUid: String,
        seller: Seller,
        detail: ProductDetailItem,
        initialStock: Int
    ): Map<String, Any> {
        val vendorCode = seller.vendorCode.trim().uppercase()
        val p = detail.product
        val productId = buildCloudProductId(vendorCode, p.id)
        val safePrice = p.sellingPrice.coerceAtLeast(0.0)
        val safeShare = p.sellerShare.coerceIn(0.0, safePrice)
        val safeCommission = (safePrice - safeShare).coerceAtLeast(0.0)
        return mapOf(
            "ownerUid" to ownerUid,
            "productId" to productId,
            "vendorCode" to vendorCode,
            "localSellerId" to seller.id.coerceAtLeast(0L),
            "localProductId" to p.id.coerceAtLeast(0L),
            "supplierName" to seller.name.trim().ifEmpty { "Penyetor" }.take(100),
            "name" to p.name.trim().ifEmpty { "Produk" }.take(100),
            "category" to p.category.trim().ifEmpty { "Makanan" }.take(50),
            "unit" to p.unit.trim().ifEmpty { "pcs" }.take(20),
            "sellingPrice" to safePrice,
            "basePrice" to safeShare,
            "sellerShare" to safeShare,
            "commission" to safeCommission,
            "adminProfitPerUnit" to safeCommission,
            "stock" to initialStock.coerceAtLeast(0),
            "isActive" to p.isActive,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    /**
     * Syncs product metadata (name, price, commission, category, unit, supplierName, isActive)
     * to `owners/{ownerUid}/products/{productId}` WITHOUT EVER overwriting `stock` on existing docs.
     * Creates missing docs with current local stock ONLY if the cloud document does not exist yet.
     */
    suspend fun syncOwnerProductsMetadataWithoutOverwritingStock(
        sellerDetail: SellerDetailItem,
        sellerProducts: List<ProductDetailItem>,
        expectedUid: String? = null
    ): Result<Map<String, Int>> {
        val seller = sellerDetail.seller
        val vendorCode = seller.vendorCode.trim().uppercase()
        if (!VendorCodeGenerator.isValidVendorCode(vendorCode)) {
            return Result.success(emptyMap())
        }
        val uid = try {
            requireMatchingUserId(expectedUid)
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val resolvedCloudStocks = mutableMapOf<String, Int>()
        return try {
            withTimeout(12_000L) {
                val col = ownerProductsCollection(uid)
                for (detail in sellerProducts.take(100)) {
                    val p = detail.product
                    val productId = buildCloudProductId(vendorCode, p.id)
                    val docRef = col.document(productId)
                    val existing = docRef.get().await()
                    val safePrice = p.sellingPrice.coerceAtLeast(0.0)
                    val safeShare = p.sellerShare.coerceIn(0.0, safePrice)
                    val safeCommission = (safePrice - safeShare).coerceAtLeast(0.0)
                    if (!existing.exists()) {
                        val initStock = detail.currentStock.coerceAtLeast(0)
                        docRef.set(buildOwnerProductCreatePayload(uid, seller, detail, initStock)).await()
                        resolvedCloudStocks[productId] = initStock
                    } else {
                        // STRICTLY metadata-only update — NEVER touch `stock` field, and skip no-op writes!
                        val existingStock = (existing.get("stock") as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
                        resolvedCloudStocks[productId] = existingStock
                        val targetSupplierName = seller.name.trim().ifEmpty { "Penyetor" }.take(100)
                        val targetName = p.name.trim().ifEmpty { "Produk" }.take(100)
                        val targetCategory = p.category.trim().ifEmpty { "Makanan" }.take(50)
                        val targetUnit = p.unit.trim().ifEmpty { "pcs" }.take(20)
                        val metadataChanged =
                            (existing.get("localSellerId") as? Number)?.toLong() != seller.id.coerceAtLeast(0L) ||
                            (existing.get("localProductId") as? Number)?.toLong() != p.id.coerceAtLeast(0L) ||
                            existing.getString("supplierName") != targetSupplierName ||
                            existing.getString("name") != targetName ||
                            existing.getString("category") != targetCategory ||
                            existing.getString("unit") != targetUnit ||
                            kotlin.math.abs(((existing.get("sellingPrice") as? Number)?.toDouble() ?: -1.0) - safePrice) > 0.001 ||
                            kotlin.math.abs(((existing.get("basePrice") as? Number)?.toDouble() ?: -1.0) - safeShare) > 0.001 ||
                            kotlin.math.abs(((existing.get("sellerShare") as? Number)?.toDouble() ?: -1.0) - safeShare) > 0.001 ||
                            kotlin.math.abs(((existing.get("commission") as? Number)?.toDouble() ?: -1.0) - safeCommission) > 0.001 ||
                            kotlin.math.abs(((existing.get("adminProfitPerUnit") as? Number)?.toDouble() ?: -1.0) - safeCommission) > 0.001 ||
                            (existing.getBoolean("isActive") ?: true) != p.isActive
                        if (metadataChanged) {
                            docRef.update(
                                mapOf(
                                    "localSellerId" to seller.id.coerceAtLeast(0L),
                                    "localProductId" to p.id.coerceAtLeast(0L),
                                    "supplierName" to targetSupplierName,
                                    "name" to targetName,
                                    "category" to targetCategory,
                                    "unit" to targetUnit,
                                    "sellingPrice" to safePrice,
                                    "basePrice" to safeShare,
                                    "sellerShare" to safeShare,
                                    "commission" to safeCommission,
                                    "adminProfitPerUnit" to safeCommission,
                                    "isActive" to p.isActive,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        }
                    }
                }
            }
            Result.success(resolvedCloudStocks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("VendorSyncRepository", "Metadata-only owner product sync warning: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Atomically increments or decrements `stock` on `owners/{ownerUid}/products/{productId}`
     * using `FieldValue.increment(delta)` (e.g., `-qtyTerjual` on Cashier checkout, `+qty` on restock/cancel).
     */
    suspend fun incrementOwnerProductStock(
        vendorCode: String,
        localProductId: Long,
        delta: Long,
        fallbackSeller: Seller? = null,
        fallbackProduct: ProductDetailItem? = null,
        expectedUid: String? = null
    ): Result<Unit> {
        if (delta == 0L) return Result.success(Unit)
        val cleanCode = vendorCode.trim().uppercase()
        if (!VendorCodeGenerator.isValidVendorCode(cleanCode) || localProductId <= 0L) {
            return Result.success(Unit)
        }
        val uid = try {
            requireMatchingUserId(expectedUid)
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val productId = buildCloudProductId(cleanCode, localProductId)
        val path = "owners/$uid/products/$productId"
        val docRef = ownerProductsCollection(uid).document(productId)
        return try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "stock" to FieldValue.increment(delta),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else if (fallbackSeller != null && fallbackProduct != null) {
                val initStock = fallbackProduct.currentStock.coerceAtLeast(0)
                docRef.set(buildOwnerProductCreatePayload(uid, fallbackSeller, fallbackProduct, initStock)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            Log.e("VendorSyncRepository", "Atomic stock increment failed for $path: ${e.message}", e)
            runCatching { handleFirestoreError(e, OperationType.UPDATE, path) }
            Result.failure(e)
        } catch (e: Exception) {
            Log.e("VendorSyncRepository", "Atomic stock increment failed for $path", e)
            Result.failure(e)
        }
    }

    /**
     * Explicitly sets `stock` on `owners/{ownerUid}/products/{productId}`.
     * MUST ONLY be invoked for explicit Admin stock adjustments, explicit Daily Reset / Closing RESET_ZERO,
     * and Emergency Web Supplier Stock Recovery — NEVER on app startup, login, or metadata edits.
     */
    suspend fun setOwnerProductStockExplicitly(
        vendorCode: String,
        localProductId: Long,
        targetStock: Int,
        fallbackSeller: Seller? = null,
        fallbackProduct: ProductDetailItem? = null,
        expectedUid: String? = null
    ): Result<Unit> {
        val cleanCode = vendorCode.trim().uppercase()
        if (!VendorCodeGenerator.isValidVendorCode(cleanCode) || localProductId <= 0L) {
            return Result.success(Unit)
        }
        val uid = try {
            requireMatchingUserId(expectedUid)
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val safeTarget = targetStock.coerceAtLeast(0)
        val productId = buildCloudProductId(cleanCode, localProductId)
        val path = "owners/$uid/products/$productId"
        val docRef = ownerProductsCollection(uid).document(productId)
        return try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "stock" to safeTarget,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else if (fallbackSeller != null && fallbackProduct != null) {
                docRef.set(buildOwnerProductCreatePayload(uid, fallbackSeller, fallbackProduct, safeTarget)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            Log.e("VendorSyncRepository", "Explicit stock set failed for $path: ${e.message}", e)
            runCatching { handleFirestoreError(e, OperationType.UPDATE, path) }
            Result.failure(e)
        } catch (e: Exception) {
            Log.e("VendorSyncRepository", "Explicit stock set failed for $path", e)
            Result.failure(e)
        }
    }

    suspend fun deleteOwnerProduct(
        vendorCode: String,
        localProductId: Long,
        expectedUid: String? = null
    ): Result<Unit> {
        val cleanCode = vendorCode.trim().uppercase()
        if (!VendorCodeGenerator.isValidVendorCode(cleanCode) || localProductId <= 0L) {
            return Result.success(Unit)
        }
        val uid = try {
            requireMatchingUserId(expectedUid)
        } catch (_: Exception) {
            return Result.success(Unit)
        }
        val productId = buildCloudProductId(cleanCode, localProductId)
        return try {
            ownerProductsCollection(uid).document(productId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeOwnerProductsWithMetadata(ownerUid: String): Flow<CloudSnapshotBatch<CloudOwnerProductRecord>> {
        if (ownerUid.isBlank()) return emptyFlow()
        val path = "owners/$ownerUid/products"
        return ownerProductsCollection(ownerUid)
            .snapshots(MetadataChanges.INCLUDE)
            .map { snapshot ->
                CloudSnapshotBatch(
                    items = snapshot.documents.mapNotNull { parseOwnerProduct(it) },
                    isFromCache = snapshot.metadata.isFromCache
                )
            }
            .catch { cause ->
                if (cause is CancellationException && cause.cause == null) throw cause
                val rootError = (cause as? CancellationException)?.cause ?: cause
                handleFirestoreError(rootError, OperationType.LIST, path)
            }
    }

    suspend fun fetchOwnerProductsDirect(expectedUid: String? = null): Result<List<CloudOwnerProductRecord>> {
        val uid = try {
            requireMatchingUserId(expectedUid)
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "owners/$uid/products"
        return try {
            val snap = ownerProductsCollection(uid).get().await()
            Result.success(snap.documents.mapNotNull { parseOwnerProduct(it) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            try {
                handleFirestoreError(e, OperationType.LIST, path)
            } catch (wrapped: IllegalStateException) {
                Result.failure(wrapped)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchSupplierLogsForOwner(expectedUid: String? = null): Result<List<CloudSupplierLogRecord>> {
        val uid = try {
            requireMatchingUserId(expectedUid)
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "supplier_logs"
        return try {
            val snap = supplierLogsCollection
                .whereEqualTo("ownerUid", uid)
                .get()
                .await()
            val logs = snap.documents.mapNotNull { parseSupplierLog(it) }
                .sortedBy { it.timestampMillis }
            Result.success(logs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            try {
                handleFirestoreError(e, OperationType.LIST, path)
            } catch (wrapped: IllegalStateException) {
                Result.failure(wrapped)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchPendingSubmissionsDirect(expectedUid: String? = null): Result<List<VendorSubmissionRemote>> {
        val uid = try {
            requireMatchingUserId(expectedUid)
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "lapak_vendor_submissions"
        return try {
            val snap = submissionsCollection
                .whereEqualTo("ownerUid", uid)
                .get()
                .await()
            val pending = snap.documents.mapNotNull { doc ->
                val status = doc.getString("status") ?: return@mapNotNull null
                if (status != "PENDING") return@mapNotNull null
                parseSubmission(doc)
            }.sortedBy { it.createdAtMillis }
            Result.success(pending)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            try {
                handleFirestoreError(e, OperationType.LIST, path)
            } catch (wrapped: IllegalStateException) {
                Result.failure(wrapped)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchAllVendorSubmissionsForOwner(expectedUid: String? = null): Result<List<VendorSubmissionRemote>> {
        val uid = try {
            requireMatchingUserId(expectedUid)
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "lapak_vendor_submissions"
        return try {
            val snap = submissionsCollection
                .whereEqualTo("ownerUid", uid)
                .get()
                .await()
            val subs = snap.documents.mapNotNull { parseSubmission(it) }
                .sortedBy { it.createdAtMillis }
            Result.success(subs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            try {
                handleFirestoreError(e, OperationType.LIST, path)
            } catch (wrapped: IllegalStateException) {
                Result.failure(wrapped)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseOwnerProduct(doc: DocumentSnapshot): CloudOwnerProductRecord? {
        val ownerUid = doc.getString("ownerUid") ?: return null
        val vendorCode = doc.getString("vendorCode")?.trim()?.uppercase() ?: return null
        val name = doc.getString("name")?.trim().orEmpty()
        if (name.isEmpty()) return null
        val productId = doc.getString("productId")?.trim().orEmpty().ifEmpty { doc.id }
        val sellingPrice = (doc.get("sellingPrice") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0
        val sellerShare = (doc.get("sellerShare") as? Number)?.toDouble()
            ?: (doc.get("basePrice") as? Number)?.toDouble()
            ?: sellingPrice
        val commission = (doc.get("adminProfitPerUnit") as? Number)?.toDouble()
            ?: (doc.get("commission") as? Number)?.toDouble()
            ?: (sellingPrice - sellerShare).coerceAtLeast(0.0)
        val stock = (doc.get("stock") as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
        val updatedAtMillis = doc.getTimestamp(
            "updatedAt",
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )?.toDate()?.time ?: 0L

        return CloudOwnerProductRecord(
            productId = productId,
            ownerUid = ownerUid,
            vendorCode = vendorCode,
            localSellerId = (doc.get("localSellerId") as? Number)?.toLong() ?: 0L,
            localProductId = (doc.get("localProductId") as? Number)?.toLong() ?: 0L,
            supplierName = doc.getString("supplierName")?.trim().orEmpty().ifEmpty { "Penyetor" },
            name = name,
            category = doc.getString("category")?.trim().orEmpty().ifEmpty { "Makanan" },
            unit = doc.getString("unit")?.trim().orEmpty().ifEmpty { "pcs" },
            sellingPrice = sellingPrice,
            basePrice = sellerShare.coerceIn(0.0, sellingPrice),
            sellerShare = sellerShare.coerceIn(0.0, sellingPrice),
            commission = commission.coerceAtLeast(0.0),
            adminProfitPerUnit = commission.coerceAtLeast(0.0),
            stock = stock,
            isActive = doc.getBoolean("isActive") ?: true,
            updatedAtMillis = updatedAtMillis
        )
    }

    private fun parseSupplierLog(doc: DocumentSnapshot): CloudSupplierLogRecord? {
        val ownerUid = doc.getString("ownerUid") ?: return null
        val vendorCode = doc.getString("vendorCode")?.trim()?.uppercase() ?: return null
        val qty = (doc.get("qty") as? Number)?.toInt() ?: return null
        if (qty <= 0) return null
        val timestampMillis = doc.getTimestamp(
            "timestamp",
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )?.toDate()?.time
            ?: doc.getTimestamp(
                "createdAt",
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )?.toDate()?.time
            ?: 0L

        return CloudSupplierLogRecord(
            logId = doc.id,
            ownerUid = ownerUid,
            vendorCode = vendorCode,
            productId = doc.getString("productId")?.trim().orEmpty(),
            localProductId = (doc.get("localProductId") as? Number)?.toLong() ?: 0L,
            productName = doc.getString("productName")?.trim().orEmpty(),
            supplierName = doc.getString("supplierName")?.trim().orEmpty(),
            unit = doc.getString("unit")?.trim().orEmpty().ifEmpty { "pcs" },
            qty = qty,
            note = doc.getString("note").orEmpty(),
            cycleDate = doc.getString("cycleDate").orEmpty(),
            timestampMillis = timestampMillis
        )
    }
}
