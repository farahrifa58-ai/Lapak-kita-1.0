package com.example.data.repository

import com.example.data.dao.LapakDao
import com.example.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

data class CartItem(
    val product: Product,
    val seller: Seller,
    val stockLot: StockLot,
    var quantity: Int
) {
    val subtotal: Double get() = quantity * product.sellingPrice
    val totalSellerShare: Double get() = quantity * product.sellerShare
    val totalAdminProfit: Double get() = quantity * (product.sellingPrice - product.sellerShare)
}

enum class BundleDiscountMode {
    SELLER_100,   // Bebas biaya lapak: 100% pendapatan bundling milik penyetor
    ADMIN_PROFIT, // Kept for backward compatibility with saved presets (treated as SELLER_100)
    PROPORTIONAL  // Kept for backward compatibility with saved presets (treated as SELLER_100)
}

data class CartBundleConfig(
    val name: String = "Paket Bundling",
    val bundledProductIds: Set<Long>,
    val bundlePrice: Double,
    val discountMode: BundleDiscountMode = BundleDiscountMode.SELLER_100
)

data class ProductDetailItem(
    val product: Product,
    val seller: Seller,
    val currentStock: Int,
    val activeLots: List<StockLot>,
    val soldCount: Int = 0,
    val todaySoldCount: Int = 0
)

data class SellerDetailItem(
    val seller: Seller,
    val products: List<Product>,
    val totalStock: Int,
    val totalSoldQty: Int,
    val totalRights: Double,
    val totalPaid: Double,
    val remainingBalance: Double,
    val paymentStatus: String // "Lunas", "Dibayar Sebagian", "Belum Dibayar"
)

data class DashboardSummary(
    val totalOmzet: Double,
    val totalSellerShare: Double,
    val grossAdminProfit: Double,
    val operatingExpenses: Double,
    val netAdminProfit: Double,
    val totalItemsSold: Int,
    val activeSellersCount: Int,
    val leaveSellersCount: Int,
    val availableStockCount: Int,
    val totalUnpaidSellerPayables: Double,
    val topSellingProducts: List<TopProductSummary>,
    val lowStockProducts: List<LowStockItem>,
    val dailyTrend: List<DailyMetric>
)

data class TopProductSummary(
    val productName: String,
    val sellerName: String, // Internal admin view
    val soldQty: Int,
    val revenue: Double,
    val adminProfit: Double
)

data class LowStockItem(
    val product: Product,
    val sellerName: String,
    val currentStock: Int
)

data class DailyMetric(
    val dateLabel: String,
    val revenue: Double,
    val adminProfit: Double,
    val itemsCount: Int
)

data class StockResetResult(
    val resetProductsCount: Int,
    val totalArchivedQty: Int,
    val cycleId: String,
    val isAutoReset: Boolean
)

data class WebStockRecoveryItem(
    val seller: Seller,
    val product: Product,
    val suppliedQty: Int,
    val soldQty: Int,
    val previousStock: Int,
    val recoveredStock: Int
)

data class WebStockRecoveryResult(
    val restoredProductsCount: Int,
    val totalSuppliedQty: Int,
    val totalSoldQty: Int,
    val totalRecoveredStock: Int,
    val recoveredItems: List<WebStockRecoveryItem>
)

data class LocalFinancialSyncSnapshot(
    val sellers: List<Seller>,
    val transactions: List<LapakTransaction>,
    val itemsByTransactionId: Map<Long, List<TransactionItem>>,
    val expenses: List<OperatingExpense>,
    val payments: List<SellerPayment>
)

data class SellerCloudSyncSnapshot(
    val sellerDetail: SellerDetailItem,
    val sellerProducts: List<ProductDetailItem>,
    val shopProfile: ShopProfile,
    val appSettings: AppSettings
)

data class TransactionEditResult(
    val transaction: LapakTransaction,
    val items: List<TransactionItem>,
    val affectedSellerIds: Set<Long>
)

class LapakRepository(private val dao: LapakDao) {

    // Shop Profile
    val shopProfile: Flow<ShopProfile> = dao.getShopProfileListFlow().map {
        it.firstOrNull() ?: ShopProfile()
    }

    suspend fun updateShopProfile(profile: ShopProfile) = withContext(Dispatchers.IO) {
        dao.insertOrUpdateShopProfile(profile)
    }

    // App Settings
    val appSettings: Flow<AppSettings> = dao.getAppSettingsListFlow().map {
        it.firstOrNull() ?: AppSettings()
    }

    suspend fun updateAppSettings(settings: AppSettings) = withContext(Dispatchers.IO) {
        dao.insertOrUpdateAppSettings(settings)
    }

    /**
     * Ensures a fresh per-UID local database has clean default profile & settings rows
     * without inserting any demo sellers, products, transactions, or expenses.
     */
    suspend fun ensureDefaultProfileAndSettings(initialBusinessName: String? = null) = withContext(Dispatchers.IO) {
        if (dao.getShopProfile() == null) {
            val cleanShopName = initialBusinessName?.trim().orEmpty().ifBlank { "Lapak Kita" }
            dao.insertOrUpdateShopProfile(
                ShopProfile(
                    id = 1,
                    shopName = cleanShopName,
                    ownerName = "",
                    whatsappNumber = "",
                    address = "",
                    footerMessage = "Terima kasih atas kunjungan & kepercayaan Anda berbelanja di $cleanShopName!"
                )
            )
        }
        if (dao.getAppSettings() == null) {
            dao.insertOrUpdateAppSettings(
                AppSettings(
                    id = 1,
                    themeMode = ThemeMode.SYSTEM,
                    language = "id",
                    adminFeeType = AdminFeeType.FIXED,
                    adminFeeValue = 2000.0,
                    webPortalBaseUrl = DEFAULT_WEB_PORTAL_BASE_URL,
                    autoResetStockEnabled = false,
                    autoResetHour = 17,
                    lastStockResetCycleId = OperationalCycleHelper.getOperationalCycleDate(17),
                    autoClosingEnabled = true,
                    autoClosingHour = 16,
                    autoClosingMinute = 59,
                    autoClosingLeftoverMode = AutoClosingLeftoverMode.RESET_ZERO,
                    lastClosedDate = "",
                    cashierShowOmzet = false,
                    cashierShowProfit = false,
                    cashierShowExpenses = false,
                    printerName = "",
                    printerAddress = "",
                    printerPaperSize = PrinterPaperSize.MM_58
                )
            )
        }
    }

    // Sellers
    val allSellers: Flow<List<Seller>> = dao.getAllSellersFlow()

    suspend fun addSeller(seller: Seller): Long = withContext(Dispatchers.IO) {
        val enriched = seller.copy(
            vendorCode = seller.vendorCode.takeIf { VendorCodeGenerator.isValidVendorCode(it) }
                ?: VendorCodeGenerator.generateVendorCode(),
            writeToken = seller.writeToken.takeIf { VendorCodeGenerator.isValidWriteToken(it) }
                ?: VendorCodeGenerator.generateWriteToken()
        )
        dao.insertSeller(enriched)
    }

    suspend fun ensureAllSellersHaveVendorCodes(): List<Seller> = withContext(Dispatchers.IO) {
        val all = dao.getAllSellersDirect()
        val updatedList = mutableListOf<Seller>()
        for (s in all) {
            if (!VendorCodeGenerator.isValidVendorCode(s.vendorCode) || !VendorCodeGenerator.isValidWriteToken(s.writeToken)) {
                val fixed = s.copy(
                    vendorCode = s.vendorCode.takeIf { VendorCodeGenerator.isValidVendorCode(it) }
                        ?: VendorCodeGenerator.generateVendorCode(),
                    writeToken = s.writeToken.takeIf { VendorCodeGenerator.isValidWriteToken(it) }
                        ?: VendorCodeGenerator.generateWriteToken()
                )
                dao.updateSeller(fixed)
                updatedList.add(fixed)
            } else {
                updatedList.add(s)
            }
        }
        updatedList
    }

    private val stockResetMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Checks WIB operational cycle (default 17:00 -> 17:00 next day).
     * - Initializes baseline cycle ID on first run without wiping pre-existing stock.
     * - When cycle rolls over past resetHour and autoResetStockEnabled is ON,
     *   archives remaining stock into StockMovement history and resets all product stocks to 0.
     */
    suspend fun checkAndRunAutoStockResetIfNeeded(): StockResetResult? = withContext(Dispatchers.IO) {
        stockResetMutex.lock()
        try {
            val settings = dao.getAppSettings() ?: AppSettings().also {
                dao.insertOrUpdateAppSettings(it)
            }
            val currentCycleId = OperationalCycleHelper.getOperationalCycleDate(settings.autoResetHour)

            if (settings.lastStockResetCycleId.isBlank()) {
                dao.insertOrUpdateAppSettings(settings.copy(lastStockResetCycleId = currentCycleId))
                return@withContext null
            }

            if (settings.autoClosingEnabled || !settings.autoResetStockEnabled) {
                return@withContext null
            }

            if (settings.lastStockResetCycleId != currentCycleId) {
                return@withContext performResetAllStocksLocked(
                    settings = settings,
                    cycleId = currentCycleId,
                    isAutoReset = true
                )
            }
            null
        } finally {
            stockResetMutex.unlock()
        }
    }

    /**
     * Manually archives all remaining stock to daily history and resets every product stock to 0.
     */
    suspend fun resetAllStocksManually(
        nowMillis: Long = System.currentTimeMillis()
    ): StockResetResult = withContext(Dispatchers.IO) {
        stockResetMutex.lock()
        try {
            val settings = dao.getAppSettings() ?: AppSettings()
            val currentCycleId = OperationalCycleHelper.getOperationalCycleDate(settings.autoResetHour, nowMillis)
            performResetAllStocksLocked(
                settings = settings,
                cycleId = currentCycleId,
                isAutoReset = false,
                nowMillis = nowMillis
            )
        } finally {
            stockResetMutex.unlock()
        }
    }

    private suspend fun performResetAllStocksLocked(
        settings: AppSettings,
        cycleId: String,
        isAutoReset: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): StockResetResult {
        val safeResetHour = settings.autoResetHour.coerceIn(0, 23)
        val activeLots = dao.getAllStockLotsDirect().filter { lot ->
            if (lot.currentQty <= 0) return@filter false
            if (!isAutoReset) return@filter true
            OperationalCycleHelper.getOperationalCycleDate(safeResetHour, lot.depositDate) < cycleId
        }
        val lotsByProduct = activeLots.groupBy { it.productId }
        val resetHourLabel = OperationalCycleHelper.formatResetHour(settings.autoResetHour)

        var resetProductsCount = 0
        var totalArchivedQty = 0

        for ((productId, lots) in lotsByProduct) {
            val sumRemaining = lots.sumOf { it.currentQty }
            if (sumRemaining <= 0) continue

            val firstLot = lots.first()
            for (lot in lots) {
                dao.updateStockLot(lot.copy(currentQty = 0))
            }

            val archiveNote = if (isAutoReset) {
                "Arsip Auto-Reset Harian ($resetHourLabel WIB • Siklus $cycleId): sisa $sumRemaining ${firstLot.unit} direset ke 0"
            } else {
                "Arsip Reset Stok Manual (Siklus $cycleId): sisa $sumRemaining ${firstLot.unit} direset ke 0"
            }

            dao.insertMovement(
                StockMovement(
                    productId = productId,
                    sellerId = firstLot.sellerId,
                    stockLotId = firstLot.id,
                    type = StockMovementType.PENGEMBALIAN,
                    quantityChange = -sumRemaining,
                    finalStock = 0,
                    reasonOrNote = archiveNote
                )
            )
            resetProductsCount++
            totalArchivedQty += sumRemaining
        }

        dao.insertOrUpdateAppSettings(
            settings.copy(
                lastStockResetCycleId = cycleId,
                lastCycleResetAtMillis = maxOf(settings.lastCycleResetAtMillis, nowMillis)
            )
        )
        return StockResetResult(
            resetProductsCount = resetProductsCount,
            totalArchivedQty = totalArchivedQty,
            cycleId = cycleId,
            isAutoReset = isAutoReset
        )
    }

    suspend fun applyWebVendorSubmission(
        submission: com.example.data.firebase.VendorSubmissionRemote,
        liveStockByCloudId: Map<String, Int> = emptyMap()
    ): Result<String> = withContext(Dispatchers.IO) {
        cloudMergeMutex.lock()
        try {
            val seller = dao.getSellerByVendorCode(submission.vendorCode)
                ?: return@withContext Result.failure(Exception("Penyetor ${submission.vendorCode} tidak ditemukan"))
            val settings = dao.getAppSettings() ?: AppSettings()
            val (feeType, feeValue) = AdminFeeCalculator.resolveEffectiveFee(seller, settings)

            val wibTz = java.util.TimeZone.getTimeZone("Asia/Jakarta")
            val dateTimeFmt = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale("id", "ID")).apply {
                timeZone = wibTz
            }
            val eventMillis = submission.createdAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
            val dateTimeWib = dateTimeFmt.format(java.util.Date(eventMillis))
            val cycleDateStr = OperationalCycleHelper.getOperationalCycleDate(settings.autoResetHour, eventMillis)

            var addedProductsCount = 0
            var editedProductsCount = 0
            var totalAddedStock = 0

            // 1. Add new products from Web Penyetor (with strict deliveryId & anti-duplication check)
            val existingByNormName = dao.getProductsBySellerDirect(seller.id)
                .associateBy { it.name.trim().lowercase() }
                .toMutableMap()
            val seenClientIds = mutableSetOf<String>()
            val seenBatchNames = mutableSetOf<String>()

            for (np in submission.newProducts) {
                val cleanName = np.name.trim()
                if (cleanName.isEmpty()) continue
                val normName = cleanName.lowercase()
                if (np.clientItemId.isNotBlank() && !seenClientIds.add(np.clientItemId)) continue
                if (!seenBatchNames.add(normName)) continue

                val deliveryKey = np.clientItemId.trim().ifBlank { "new_${submission.submissionId}_${normName}" }
                if (dao.getProcessedWebDelivery(deliveryKey) != null) continue

                val calc = AdminFeeCalculator.calculate(np.sellingPrice, feeType, feeValue)
                val alreadyExists = existingByNormName[normName]
                val targetProdId = if (alreadyExists != null) {
                    val updated = alreadyExists.copy(
                        category = np.category,
                        unit = np.unit,
                        sellingPrice = calc.sellingPrice,
                        sellerShare = calc.sellerShare,
                        adminProfitPerUnit = calc.adminFee,
                        isActive = true
                    )
                    dao.updateProduct(updated)
                    existingByNormName[normName] = updated
                    editedProductsCount++
                    updated.id
                } else {
                    val created = Product(
                        sellerId = seller.id,
                        name = cleanName,
                        category = np.category,
                        unit = np.unit,
                        sellingPrice = calc.sellingPrice,
                        sellerShare = calc.sellerShare,
                        adminProfitPerUnit = calc.adminFee
                    )
                    val insertedId = dao.insertProduct(created)
                    existingByNormName[normName] = created.copy(id = insertedId)
                    addedProductsCount++
                    insertedId
                }

                if (np.initialStock > 0) {
                    val noteSuffix = if (submission.note.isNotBlank()) " • Catatan: ${submission.note}" else ""
                    val lotNote = "Sumber: Web Penyetor • $dateTimeWib WIB • ID: $deliveryKey$noteSuffix"
                    val lotId = dao.insertStockLot(
                        StockLot(
                            productId = targetProdId,
                            sellerId = seller.id,
                            initialQty = np.initialStock,
                            currentQty = np.initialStock,
                            unit = np.unit,
                            sellingPrice = calc.sellingPrice,
                            sellerShare = calc.sellerShare,
                            notes = lotNote,
                            depositDate = eventMillis
                        )
                    )
                    val currentTotalStock = dao.getProductTotalStock(targetProdId)
                    dao.insertMovement(
                        StockMovement(
                            productId = targetProdId,
                            sellerId = seller.id,
                            stockLotId = lotId,
                            type = StockMovementType.SETORAN_TAMBAHAN,
                            quantityChange = np.initialStock,
                            finalStock = currentTotalStock,
                            reasonOrNote = "Sumber: Web Penyetor • $dateTimeWib WIB • $cleanName (+${np.initialStock} ${np.unit}) • ID: $deliveryKey$noteSuffix",
                            timestamp = eventMillis
                        )
                    )
                    totalAddedStock += np.initialStock
                }
                dao.insertProcessedWebDelivery(
                    ProcessedWebDelivery(
                        deliveryKey = deliveryKey,
                        submissionId = submission.submissionId,
                        vendorCode = seller.vendorCode.trim().uppercase(),
                        productId = targetProdId,
                        productName = cleanName,
                        qty = np.initialStock,
                        source = "Web Penyetor",
                        deliveryTimestamp = eventMillis,
                        processedAtMillis = System.currentTimeMillis()
                    )
                )
            }

            // 2. Edit existing products belonging strictly to this seller
            val existingSellerProducts = dao.getProductsBySellerDirect(seller.id).associateBy { it.id }
            for (ep in submission.editedProducts) {
                val editKey = "edit_${submission.submissionId}_${ep.localProductId}"
                if (dao.getProcessedWebDelivery(editKey) != null) continue
                val existing = existingSellerProducts[ep.localProductId] ?: continue
                val existingPrice = existing.sellingPrice.coerceAtLeast(0.0)
                val existingShare = existing.sellerShare.coerceIn(0.0, existingPrice)
                val existingCommission = (existingPrice - existingShare).coerceAtLeast(0.0)
                val globalCalcForOldPrice = AdminFeeCalculator.calculate(existingPrice, feeType, feeValue)
                val hasCustomItemCommission = kotlin.math.abs(existingCommission - globalCalcForOldPrice.adminFee) > 0.01
                val priceUnchanged = kotlin.math.abs(ep.sellingPrice - existingPrice) < 0.01

                val (finalPrice, finalShare, finalCommission) = when {
                    priceUnchanged -> Triple(existingPrice, existingShare, existingCommission)
                    hasCustomItemCommission -> {
                        val safeNewPrice = ep.sellingPrice.coerceAtLeast(0.0)
                        val preservedCommission = existingCommission.coerceIn(0.0, safeNewPrice)
                        val recalculatedShare = (safeNewPrice - preservedCommission).coerceAtLeast(0.0)
                        Triple(safeNewPrice, recalculatedShare, preservedCommission)
                    }
                    else -> {
                        val calc = AdminFeeCalculator.calculate(ep.sellingPrice, feeType, feeValue)
                        Triple(calc.sellingPrice, calc.sellerShare, calc.adminFee)
                    }
                }

                dao.updateProduct(
                    existing.copy(
                        name = ep.name,
                        category = ep.category,
                        unit = ep.unit,
                        sellingPrice = finalPrice,
                        sellerShare = finalShare,
                        adminProfitPerUnit = finalCommission
                    )
                )
                dao.insertProcessedWebDelivery(
                    ProcessedWebDelivery(
                        deliveryKey = editKey,
                        submissionId = submission.submissionId,
                        vendorCode = seller.vendorCode.trim().uppercase(),
                        productId = existing.id,
                        productName = ep.name,
                        qty = 0,
                        source = "Web Penyetor",
                        deliveryTimestamp = eventMillis,
                        processedAtMillis = System.currentTimeMillis()
                    )
                )
                editedProductsCount++
            }

            // 3. Apply daily stock additions with unique deliveryId deduplication & direct Room persistence
            val refreshedSellerProducts = dao.getProductsBySellerDirect(seller.id)
            val prodById = refreshedSellerProducts.associateBy { it.id }
            val prodByNormName = refreshedSellerProducts.associateBy { it.name.trim().lowercase() }

            for (sa in submission.stockAdditions) {
                val prod = prodById[sa.localProductId]
                    ?: sa.productName.trim().takeIf { it.isNotEmpty() }?.let { prodByNormName[it.lowercase()] }
                    ?: continue
                if (sa.addedQty <= 0) continue

                val deliveryKey = sa.deliveryId.trim().ifBlank { "log_${submission.submissionId}_${prod.id}" }
                if (dao.getProcessedWebDelivery(deliveryKey) != null) continue

                val cloudId = com.example.data.firebase.VendorSyncRepository.buildCloudProductId(seller.vendorCode, prod.id)
                val authoritativeCloudStock = liveStockByCloudId[cloudId]
                val currentTotalStock = dao.getProductTotalStock(prod.id)
                val noteSuffix = if (submission.note.isNotBlank()) " • Catatan: ${submission.note}" else ""

                // Persist StockLot to Room unless authoritative cloud stream already reconciled this increment
                val shouldInsertRoomLot = !submission.stockAppliedAtomically ||
                    authoritativeCloudStock == null ||
                    (currentTotalStock + sa.addedQty <= authoritativeCloudStock)

                var insertedLotId: Long? = null
                if (shouldInsertRoomLot) {
                    insertedLotId = dao.insertStockLot(
                        StockLot(
                            productId = prod.id,
                            sellerId = seller.id,
                            initialQty = sa.addedQty,
                            currentQty = sa.addedQty,
                            unit = prod.unit,
                            sellingPrice = prod.sellingPrice,
                            sellerShare = prod.sellerShare,
                            notes = "Sumber: Web Penyetor • $dateTimeWib WIB • ID: $deliveryKey$noteSuffix",
                            depositDate = eventMillis
                        )
                    )
                }

                val updatedStock = dao.getProductTotalStock(prod.id)
                dao.insertMovement(
                    StockMovement(
                        productId = prod.id,
                        sellerId = seller.id,
                        stockLotId = insertedLotId,
                        type = StockMovementType.SETORAN_TAMBAHAN,
                        quantityChange = sa.addedQty,
                        finalStock = updatedStock,
                        reasonOrNote = "Sumber: Web Penyetor • $dateTimeWib WIB • ${prod.name} (+${sa.addedQty} ${prod.unit}) • ID: $deliveryKey$noteSuffix",
                        timestamp = eventMillis
                    )
                )
                dao.insertProcessedWebDelivery(
                    ProcessedWebDelivery(
                        deliveryKey = deliveryKey,
                        submissionId = submission.submissionId,
                        vendorCode = seller.vendorCode.trim().uppercase(),
                        productId = prod.id,
                        productName = prod.name,
                        qty = sa.addedQty,
                        source = "Web Penyetor",
                        deliveryTimestamp = eventMillis,
                        processedAtMillis = System.currentTimeMillis()
                    )
                )
                totalAddedStock += sa.addedQty
            }

            val summaryParts = mutableListOf<String>()
            if (addedProductsCount > 0) summaryParts.add("$addedProductsCount produk baru")
            if (editedProductsCount > 0) summaryParts.add("$editedProductsCount produk diperbarui")
            if (totalAddedStock > 0) summaryParts.add("+$totalAddedStock stok masuk")
            val summaryMsg = if (summaryParts.isEmpty()) {
                "Update dari ${seller.name} diterima"
            } else {
                "Web Penyetor (${seller.name}): ${summaryParts.joinToString(", ")}"
            }
            Result.success(summaryMsg)
        } finally {
            cloudMergeMutex.unlock()
        }
    }

    /**
     * Pull-and-merge ingestion of immutable `supplier_logs` from Cloud into Room DB.
     * Guarantees every Web Penyetor stock delivery in the active operational cycle is deduplicated
     * via `processed_web_deliveries`, saved into Room (`StockLot` + `StockMovement` with source
     * "Web Penyetor"), and visible to "Pulihkan Stok".
     */
    suspend fun ingestSupplierLogsIntoRoom(
        supplierLogs: List<com.example.data.firebase.CloudSupplierLogRecord>,
        liveStockByCloudId: Map<String, Int> = emptyMap(),
        nowMillis: Long = System.currentTimeMillis()
    ): Int = withContext(Dispatchers.IO) {
        if (supplierLogs.isEmpty()) return@withContext 0
        cloudMergeMutex.lock()
        try {
            val settings = dao.getAppSettings() ?: AppSettings()
            val archives = dao.getAllDailyClosingArchivesDirect()
            val cycleStartMillis = computeCurrentCycleStartMillis(settings, archives, nowMillis)
            val cutoffHour = settings.autoResetHour.coerceIn(0, 23)
            val activeCycleDate = OperationalCycleHelper.getOperationalCycleDate(cutoffHour, nowMillis)
            val (activeBoundsStart, _) = OperationalCycleHelper.operationalCycleBoundsWib(activeCycleDate, cutoffHour)
            val hasClosedCurrentCycle = cycleStartMillis > activeBoundsStart

            val sellers = dao.getAllSellersDirect()
            val sellerByCode = sellers.filter { it.vendorCode.isNotBlank() }
                .associateBy { it.vendorCode.trim().uppercase() }
            val productsBySellerId = dao.getAllProductsDirect().groupBy { it.sellerId }

            val wibTz = java.util.TimeZone.getTimeZone("Asia/Jakarta")
            val dateTimeFmt = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale("id", "ID")).apply {
                timeZone = wibTz
            }

            var ingestedCount = 0
            for (log in supplierLogs.sortedBy { it.timestampMillis }) {
                if (log.qty <= 0) continue
                val inActiveCycle = if (hasClosedCurrentCycle) {
                    log.timestampMillis >= cycleStartMillis
                } else {
                    log.timestampMillis >= cycleStartMillis ||
                        (log.cycleDate.isNotBlank() && log.cycleDate == activeCycleDate)
                }
                if (!inActiveCycle) continue

                val deliveryKey = log.logId.trim()
                if (deliveryKey.isEmpty() || dao.getProcessedWebDelivery(deliveryKey) != null) continue

                val seller = sellerByCode[log.vendorCode.trim().uppercase()] ?: continue
                val sellerProds = productsBySellerId[seller.id].orEmpty()
                val prod = (if (log.localProductId > 0L) sellerProds.firstOrNull { it.id == log.localProductId } else null)
                    ?: sellerProds.firstOrNull { log.productName.isNotBlank() && it.name.trim().equals(log.productName.trim(), ignoreCase = true) }
                    ?: continue

                val eventMillis = log.timestampMillis.takeIf { it > 0L } ?: nowMillis
                val dateTimeWib = dateTimeFmt.format(java.util.Date(eventMillis))
                val cloudId = com.example.data.firebase.VendorSyncRepository.buildCloudProductId(seller.vendorCode, prod.id)
                val authoritativeCloudStock = liveStockByCloudId[cloudId]
                val currentTotalStock = dao.getProductTotalStock(prod.id)
                val noteSuffix = if (log.note.isNotBlank()) " • Catatan: ${log.note}" else ""

                val shouldInsertLot = authoritativeCloudStock == null ||
                    (currentTotalStock + log.qty <= authoritativeCloudStock)

                var insertedLotId: Long? = null
                if (shouldInsertLot) {
                    insertedLotId = dao.insertStockLot(
                        StockLot(
                            productId = prod.id,
                            sellerId = seller.id,
                            initialQty = log.qty,
                            currentQty = log.qty,
                            unit = prod.unit,
                            sellingPrice = prod.sellingPrice,
                            sellerShare = prod.sellerShare,
                            notes = "Sumber: Web Penyetor • $dateTimeWib WIB • ID: $deliveryKey$noteSuffix",
                            depositDate = eventMillis
                        )
                    )
                }

                val updatedStock = dao.getProductTotalStock(prod.id)
                dao.insertMovement(
                    StockMovement(
                        productId = prod.id,
                        sellerId = seller.id,
                        stockLotId = insertedLotId,
                        type = StockMovementType.SETORAN_TAMBAHAN,
                        quantityChange = log.qty,
                        finalStock = updatedStock,
                        reasonOrNote = "Sumber: Web Penyetor • $dateTimeWib WIB • ${prod.name} (+${log.qty} ${prod.unit}) • ID: $deliveryKey$noteSuffix",
                        timestamp = eventMillis
                    )
                )
                dao.insertProcessedWebDelivery(
                    ProcessedWebDelivery(
                        deliveryKey = deliveryKey,
                        submissionId = deliveryKey,
                        vendorCode = seller.vendorCode.trim().uppercase(),
                        productId = prod.id,
                        productName = prod.name,
                        qty = log.qty,
                        source = "Web Penyetor",
                        deliveryTimestamp = eventMillis,
                        processedAtMillis = System.currentTimeMillis()
                    )
                )
                ingestedCount++
            }
            ingestedCount
        } finally {
            cloudMergeMutex.unlock()
        }
    }

    suspend fun updateSeller(seller: Seller) = withContext(Dispatchers.IO) {
        val existing = dao.getSellerById(seller.id)
        val cleanName = seller.name.trim().ifEmpty { existing?.name ?: "Penyetor" }
        val safeSeller = seller.copy(
            name = cleanName,
            whatsappNumber = seller.whatsappNumber.trim(),
            address = seller.address.trim(),
            notes = seller.notes.trim(),
            vendorCode = seller.vendorCode.takeIf { VendorCodeGenerator.isValidVendorCode(it) }
                ?: existing?.vendorCode?.takeIf { VendorCodeGenerator.isValidVendorCode(it) }
                ?: VendorCodeGenerator.generateVendorCode(),
            writeToken = seller.writeToken.takeIf { VendorCodeGenerator.isValidWriteToken(it) }
                ?: existing?.writeToken?.takeIf { VendorCodeGenerator.isValidWriteToken(it) }
                ?: VendorCodeGenerator.generateWriteToken(),
            bankName = seller.bankName.trim(),
            bankAccountNumber = seller.bankAccountNumber.trim(),
            bankAccountHolder = seller.bankAccountHolder.trim(),
            ewalletType = seller.ewalletType.trim(),
            ewalletNumber = seller.ewalletNumber.trim(),
            ewalletHolder = seller.ewalletHolder.trim()
        )
        dao.updateSeller(safeSeller)
        if (existing == null || existing.name != safeSeller.name) {
            dao.updateSellerNameInTransactionItems(safeSeller.id, safeSeller.name)
        }
    }

    suspend fun updateSellerPaymentAccount(
        sellerId: Long,
        bankName: String,
        bankAccountNumber: String,
        bankAccountHolder: String,
        ewalletType: String,
        ewalletNumber: String,
        ewalletHolder: String
    ): Seller? = withContext(Dispatchers.IO) {
        val existing = dao.getSellerById(sellerId) ?: return@withContext null
        val updated = existing.copy(
            bankName = bankName.trim(),
            bankAccountNumber = bankAccountNumber.trim(),
            bankAccountHolder = bankAccountHolder.trim(),
            ewalletType = ewalletType.trim(),
            ewalletNumber = ewalletNumber.trim(),
            ewalletHolder = ewalletHolder.trim()
        )
        dao.updateSeller(updated)
        updated
    }

    suspend fun deleteSeller(seller: Seller) = withContext(Dispatchers.IO) {
        dao.deleteSeller(seller)
    }

    data class SellerCleanupSummary(
        val seller: Seller,
        val productCount: Int,
        val transactionItemCount: Int,
        val paymentCount: Int,
        val unpaidAmount: Double,
        val totalSoldAmount: Double
    )

    data class DeletedSellerCleanupResult(
        val deletedSellerVendorCodes: List<String>,
        val deletedSellerNames: List<String>,
        val deletedTransactionNumbers: List<String>,
        val affectedTransactionsToResync: List<Long>,
        val deletedPayments: List<SellerPayment>
    )

    suspend fun getSellerCleanupSummaries(): List<SellerCleanupSummary> = withContext(Dispatchers.IO) {
        val sellers = dao.getAllSellersDirect()
        val products = dao.getAllProductsDirect().groupBy { it.sellerId }
        val payments = dao.getAllSellerPaymentsDirect().groupBy { it.sellerId }
        val trxById = dao.getAllTransactionsDirect().associateBy { it.id }
        val itemsBySeller = dao.getAllTransactionItemsDirect().groupBy { it.sellerId }

        sellers.map { seller ->
            val sellerItems = itemsBySeller[seller.id].orEmpty()
            val validItems = sellerItems.filter { trxById[it.transactionId]?.isCancelled == false }
            SellerCleanupSummary(
                seller = seller,
                productCount = products[seller.id].orEmpty().size,
                transactionItemCount = sellerItems.size,
                paymentCount = payments[seller.id].orEmpty().size,
                unpaidAmount = validItems.filter { !it.isPaidToVendor }.sumOf { it.totalSellerShare },
                totalSoldAmount = validItems.sumOf { it.totalSellerShare }
            )
        }.sortedWith(compareByDescending<SellerCleanupSummary> { it.unpaidAmount > 0.0 }.thenBy { it.seller.name.lowercase() })
    }

    /**
     * Removes one or more sellers cleanly. When [deleteAssociatedRecords] is true, also removes
     * their products, stock lots, movements, payout history, and transaction line items, deletes
     * any transactions left empty, and recomputes totals for mixed transactions.
     */
    suspend fun deleteSellersCompletely(
        sellers: List<Seller>,
        deleteAssociatedRecords: Boolean = true
    ): DeletedSellerCleanupResult = withContext(Dispatchers.IO) {
        val deletedCodes = mutableListOf<String>()
        val deletedNames = mutableListOf<String>()
        val deletedTrxNumbers = mutableListOf<String>()
        val affectedTrxIds = mutableSetOf<Long>()
        val deletedPayments = mutableListOf<SellerPayment>()

        val allPaymentsBySeller = dao.getAllSellerPaymentsDirect().groupBy { it.sellerId }

        for (seller in sellers) {
            if (seller.vendorCode.isNotBlank()) deletedCodes.add(seller.vendorCode.trim().uppercase())
            if (seller.name.isNotBlank()) deletedNames.add(seller.name.trim())

            if (deleteAssociatedRecords) {
                affectedTrxIds.addAll(dao.getTransactionIdsContainingSeller(seller.id))
                deletedPayments.addAll(allPaymentsBySeller[seller.id].orEmpty())
                dao.deleteTransactionItemsBySeller(seller.id)
                dao.deleteStockMovementsBySeller(seller.id)
                dao.deleteStockLotsBySeller(seller.id)
                dao.deleteProductsBySeller(seller.id)
                dao.deleteSellerPaymentsBySeller(seller.id)
                dao.deleteSellerStatusHistoryBySeller(seller.id)
            }
            dao.deleteSeller(seller)
        }

        val remainingTrxIdsToResync = mutableListOf<Long>()
        if (deleteAssociatedRecords && affectedTrxIds.isNotEmpty()) {
            val emptyTrx = dao.getEmptyTransactionsDirect()
            val emptyIdsToDelete = emptyTrx.filter { it.id in affectedTrxIds }
            if (emptyIdsToDelete.isNotEmpty()) {
                deletedTrxNumbers.addAll(emptyIdsToDelete.map { it.transactionNumber })
                dao.deleteTransactionsByIds(emptyIdsToDelete.map { it.id })
            }
            val emptyIdSet = emptyIdsToDelete.map { it.id }.toSet()
            val stillPopulated = affectedTrxIds.filter { it !in emptyIdSet }
            if (stillPopulated.isNotEmpty()) {
                dao.recomputeTransactionTotalsByIds(stillPopulated)
                remainingTrxIdsToResync.addAll(stillPopulated)
            }
        }

        DeletedSellerCleanupResult(
            deletedSellerVendorCodes = deletedCodes.distinct(),
            deletedSellerNames = deletedNames.distinct(),
            deletedTransactionNumbers = deletedTrxNumbers.distinct(),
            affectedTransactionsToResync = remainingTrxIdsToResync,
            deletedPayments = deletedPayments
        )
    }

    suspend fun updateSellerStatus(
        sellerId: Long,
        newStatus: SellerStatus,
        leaveStartDate: Long? = null,
        leaveEndDate: Long? = null,
        leaveReason: String? = null
    ) = withContext(Dispatchers.IO) {
        val seller = dao.getSellerById(sellerId) ?: return@withContext
        val oldStatus = seller.status
        val updated = seller.copy(
            status = newStatus,
            leaveStartDate = if (newStatus == SellerStatus.LIBUR) leaveStartDate ?: System.currentTimeMillis() else null,
            leaveEndDate = if (newStatus == SellerStatus.LIBUR) leaveEndDate else null,
            leaveReason = if (newStatus == SellerStatus.LIBUR) leaveReason else null
        )
        dao.updateSeller(updated)
        dao.insertStatusHistory(
            SellerStatusHistory(
                sellerId = sellerId,
                previousStatus = oldStatus,
                newStatus = newStatus,
                reason = leaveReason ?: "Status diubah ke $newStatus"
            )
        )
    }

    fun getStatusHistoryForSeller(sellerId: Long) = dao.getStatusHistoryForSellerFlow(sellerId)

    // Products
    val allProducts: Flow<List<Product>> = dao.getAllProductsFlow()

    suspend fun addProduct(product: Product): Long = withContext(Dispatchers.IO) {
        dao.insertProduct(product)
    }

    suspend fun updateProduct(product: Product) = withContext(Dispatchers.IO) {
        val existing = dao.getProductById(product.id)
        val cleanName = product.name.trim().ifEmpty { existing?.name ?: "Produk" }
        val cleanCategory = product.category.trim().ifEmpty { existing?.category ?: "Makanan" }
        val cleanUnit = product.unit.trim().ifEmpty { existing?.unit ?: "pcs" }
        val safePrice = product.sellingPrice.coerceAtLeast(0.0)
        val safeShare = product.sellerShare.coerceIn(0.0, safePrice)
        val safeProfit = (safePrice - safeShare).coerceAtLeast(0.0)
        val normalized = product.copy(
            name = cleanName,
            category = cleanCategory,
            unit = cleanUnit,
            sellingPrice = safePrice,
            sellerShare = safeShare,
            adminProfitPerUnit = safeProfit
        )
        dao.updateProduct(normalized)
        // Keep active stock lots aligned with updated product price/share/unit
        val activeLots = dao.getActiveStockLotsForProduct(normalized.id)
        for (lot in activeLots) {
            if (lot.sellingPrice != safePrice || lot.sellerShare != safeShare || lot.unit != normalized.unit) {
                dao.updateStockLot(
                    lot.copy(
                        unit = normalized.unit,
                        sellingPrice = safePrice,
                        sellerShare = safeShare
                    )
                )
            }
        }
        // Propagate updated display name/unit to transaction_items while preserving historical sold prices/quantities
        if (existing == null || existing.name != normalized.name || existing.unit != normalized.unit) {
            dao.updateProductMetadataInTransactionItems(normalized.id, normalized.name, normalized.unit)
        }
    }

    suspend fun deleteProduct(product: Product) = withContext(Dispatchers.IO) {
        dao.deleteProduct(product)
    }

    /**
     * Builds an immediately consistent, fresh cloud-sync snapshot directly from Room DAO
     * (never relies on possibly stale Flow emissions or arbitrary delays after a local edit).
     */
    suspend fun getSellerSyncSnapshotDirect(
        sellerId: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): SellerCloudSyncSnapshot? = withContext(Dispatchers.IO) {
        val rawSeller = dao.getSellerById(sellerId) ?: return@withContext null
        val seller = if (!VendorCodeGenerator.isValidVendorCode(rawSeller.vendorCode) ||
            !VendorCodeGenerator.isValidWriteToken(rawSeller.writeToken)
        ) {
            val fixed = rawSeller.copy(
                vendorCode = rawSeller.vendorCode.takeIf { VendorCodeGenerator.isValidVendorCode(it) }
                    ?: VendorCodeGenerator.generateVendorCode(),
                writeToken = rawSeller.writeToken.takeIf { VendorCodeGenerator.isValidWriteToken(it) }
                    ?: VendorCodeGenerator.generateWriteToken()
            )
            dao.updateSeller(fixed)
            fixed
        } else {
            rawSeller
        }

        reconcileLegacyPaidItemsForSeller(seller.id)

        val settings = dao.getAppSettings() ?: AppSettings()
        val archives = dao.getAllDailyClosingArchivesDirect()
        val cycleStartMillis = computeCurrentCycleStartMillis(settings, archives, nowMillis)

        val sellerProductsRaw = dao.getProductsBySellerDirect(seller.id)
        val allLots = dao.getAllStockLotsDirect()
        val sellerLots = allLots.filter { it.sellerId == seller.id }
        val lotsByProd = sellerLots.groupBy { it.productId }

        val validTransactions = dao.getAllTransactionsDirect().filter { !it.isCancelled }
        val validTrxTimestampById = validTransactions.associate { it.id to it.timestamp }

        val sellerSoldItems = dao.getAllTransactionItemsDirect()
            .filter { it.sellerId == seller.id && it.transactionId in validTrxTimestampById }

        val productDetails = sellerProductsRaw.map { prod ->
            val activeLots = lotsByProd[prod.id]?.filter { it.currentQty > 0 }.orEmpty()
            val matchingItems = sellerSoldItems.filter { matchesProduct(it, prod) }
            val totalSoldForProd = matchingItems.sumOf { it.quantity }
            val cycleSoldForProd = matchingItems
                .filter { (validTrxTimestampById[it.transactionId] ?: 0L) >= cycleStartMillis }
                .sumOf { it.quantity }
            ProductDetailItem(
                product = prod,
                seller = seller,
                currentStock = activeLots.sumOf { it.currentQty },
                activeLots = activeLots,
                soldCount = totalSoldForProd,
                todaySoldCount = cycleSoldForProd
            )
        }

        val sellerPayments = dao.getAllSellerPaymentsDirect()
            .filter { it.sellerId == seller.id }

        val totalStock = sellerLots.sumOf { it.currentQty }
        val cycleSoldQty = sellerSoldItems
            .filter { (validTrxTimestampById[it.transactionId] ?: 0L) >= cycleStartMillis }
            .sumOf { it.quantity }
        val totalRights = sellerSoldItems.sumOf { it.totalSellerShare }
        val totalPaid = sellerPayments.sumOf { it.amount }
        val remainingBalance = (totalRights - totalPaid).coerceAtLeast(0.0)
        val paymentStatus = when {
            totalRights == 0.0 -> "Lunas"
            remainingBalance <= 0.0 -> "Lunas"
            totalPaid > 0.0 -> "Dibayar Sebagian"
            else -> "Belum Dibayar"
        }

        SellerCloudSyncSnapshot(
            sellerDetail = SellerDetailItem(
                seller = seller,
                products = sellerProductsRaw,
                totalStock = totalStock,
                totalSoldQty = cycleSoldQty,
                totalRights = totalRights,
                totalPaid = totalPaid,
                remainingBalance = remainingBalance,
                paymentStatus = paymentStatus
            ),
            sellerProducts = productDetails,
            shopProfile = dao.getShopProfile() ?: ShopProfile(),
            appSettings = settings
        )
    }

    suspend fun getSellerSyncSnapshotByCodeDirect(vendorCode: String): SellerCloudSyncSnapshot? = withContext(Dispatchers.IO) {
        val seller = dao.getSellerByVendorCode(vendorCode.trim().uppercase()) ?: return@withContext null
        getSellerSyncSnapshotDirect(seller.id)
    }

    private fun computeCurrentCycleStartMillis(
        settings: AppSettings,
        archives: List<DailyClosingArchive>,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val cycleHour = settings.autoResetHour.coerceIn(0, 23)
        val useOperationalBounds = OperationalCycleHelper.isOperationalCutoffClosing(
            settings.autoClosingHour,
            settings.autoClosingMinute,
            cycleHour
        )
        val activeCycleDate = if (useOperationalBounds) {
            OperationalCycleHelper.getOperationalCycleDate(cycleHour, nowMillis)
        } else {
            DailyClosingHelper.todayDateString(nowMillis)
        }
        val (cycleStart, _) = if (useOperationalBounds) {
            OperationalCycleHelper.operationalCycleBoundsWib(activeCycleDate, cycleHour)
        } else {
            DailyClosingHelper.dayBoundsWib(activeCycleDate)
        }
        val currentOrLaterClosedAt = archives
            .filter { it.closingDate >= activeCycleDate }
            .maxOfOrNull { it.closedAtMillis } ?: 0L
        return maxOf(cycleStart, currentOrLaterClosedAt, settings.lastCycleResetAtMillis)
    }

    private fun matchesProduct(item: TransactionItem, product: Product): Boolean {
        if (item.productId > 0L && item.productId == product.id) return true
        return item.productId == 0L &&
            item.sellerId == product.sellerId &&
            item.productName.trim().equals(product.name.trim(), ignoreCase = true)
    }

    private val operationalCycleBoundaryFlow: Flow<Pair<AppSettings, List<DailyClosingArchive>>> = combine(
        dao.getAppSettingsListFlow(),
        dao.getAllDailyClosingArchivesFlow()
    ) { settingsList, archives ->
        (settingsList.firstOrNull() ?: AppSettings()) to archives
    }

    // Combined Products with real-time stock, seller details, and strict transaction-derived soldCount
    val productsWithDetails: Flow<List<ProductDetailItem>> = combine(
        combine(
            dao.getAllProductsFlow(),
            dao.getAllSellersFlow(),
            dao.getAllStockLotsFlow()
        ) { products, sellers, lots -> Triple(products, sellers, lots) },
        dao.getAllTransactionsFlow(),
        dao.getAllTransactionItemsFlow(),
        operationalCycleBoundaryFlow
    ) { (products, sellers, lots), transactions, txItems, (settings, archives) ->
        val sellerMap = sellers.associateBy { it.id }
        val lotMap = lots.groupBy { it.productId }
        val validTrxTimestampById = transactions
            .filter { !it.isCancelled }
            .associate { it.id to it.timestamp }
        val cycleStartMillis = computeCurrentCycleStartMillis(settings, archives)

        val validItemsBySeller = txItems
            .filter { it.transactionId in validTrxTimestampById }
            .groupBy { it.sellerId }

        products.map { product ->
            val seller = sellerMap[product.sellerId] ?: Seller(id = product.sellerId, name = "Penyetor #${product.sellerId}", whatsappNumber = "")
            val activeLots = lotMap[product.id]?.filter { it.currentQty > 0 } ?: emptyList()
            val currentStock = activeLots.sumOf { it.currentQty }
            val sellerValidItems = validItemsBySeller[product.sellerId].orEmpty()
            val matchingItems = sellerValidItems.filter { matchesProduct(it, product) }
            val soldCount = matchingItems.sumOf { it.quantity }
            val todaySoldCount = matchingItems
                .filter { (validTrxTimestampById[it.transactionId] ?: 0L) >= cycleStartMillis }
                .sumOf { it.quantity }
            ProductDetailItem(
                product = product,
                seller = seller,
                currentStock = currentStock,
                activeLots = activeLots,
                soldCount = soldCount,
                todaySoldCount = todaySoldCount
            )
        }
    }

data class InventoryData(
    val sellers: List<Seller>,
    val products: List<Product>,
    val lots: List<StockLot>
)

data class FinancialData(
    val transactions: List<LapakTransaction>,
    val items: List<TransactionItem>,
    val expenses: List<OperatingExpense>,
    val payments: List<SellerPayment>
)

    val inventoryData: Flow<InventoryData> = combine(
        dao.getAllSellersFlow(),
        dao.getAllProductsFlow(),
        dao.getAllStockLotsFlow()
    ) { s, p, l -> InventoryData(s, p, l) }

    val financialData: Flow<FinancialData> = combine(
        dao.getAllTransactionsFlow(),
        dao.getAllTransactionItemsFlow(),
        dao.getAllExpensesFlow(),
        dao.getAllPaymentsFlow()
    ) { t, i, e, p -> FinancialData(t, i, e, p) }

    val returnMovements: Flow<List<StockMovement>> =
        dao.getMovementsByTypeFlow(StockMovementType.PENGEMBALIAN)

    // Combined Sellers with financial & stock statistics
    val sellersWithStats: Flow<List<SellerDetailItem>> = combine(
        inventoryData,
        financialData
    ) { inv, fin ->
        val validTrxIds = fin.transactions.filter { !it.isCancelled }.map { it.id }.toSet()
        val validItems = fin.items.filter { it.transactionId in validTrxIds }

        val productsBySeller = inv.products.groupBy { it.sellerId }
        val lotsBySeller = inv.lots.groupBy { it.sellerId }
        val itemsBySeller = validItems.groupBy { it.sellerId }
        val paymentsBySeller = fin.payments.groupBy { it.sellerId }

        inv.sellers.map { seller ->
            val sellerProducts = productsBySeller[seller.id] ?: emptyList()
            val sellerLots = lotsBySeller[seller.id] ?: emptyList()
            val sellerSoldItems = itemsBySeller[seller.id] ?: emptyList()
            val sellerPayments = paymentsBySeller[seller.id] ?: emptyList()

            val totalStock = sellerLots.sumOf { it.currentQty }
            val totalSoldQty = sellerSoldItems.sumOf { it.quantity }
            val totalRights = sellerSoldItems.sumOf { it.totalSellerShare }
            val totalPaid = sellerPayments.sumOf { it.amount }
            val remainingBalance = (totalRights - totalPaid).coerceAtLeast(0.0)

            val paymentStatus = when {
                totalRights == 0.0 -> "Lunas"
                remainingBalance <= 0.0 -> "Lunas"
                totalPaid > 0.0 -> "Dibayar Sebagian"
                else -> "Belum Dibayar"
            }

            SellerDetailItem(
                seller = seller,
                products = sellerProducts,
                totalStock = totalStock,
                totalSoldQty = totalSoldQty,
                totalRights = totalRights,
                totalPaid = totalPaid,
                remainingBalance = remainingBalance,
                paymentStatus = paymentStatus
            )
        }
    }

    // Consignment Deposit
    suspend fun depositStock(
        sellerId: Long,
        productId: Long,
        quantity: Int,
        unit: String,
        sellingPrice: Double,
        sellerShare: Double,
        notes: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        val seller = dao.getSellerById(sellerId) ?: return@withContext Result.failure(Exception("Penyetor tidak ditemukan"))
        val product = dao.getProductById(productId) ?: return@withContext Result.failure(Exception("Produk tidak ditemukan"))

        val lotId = dao.insertStockLot(
            StockLot(
                productId = productId,
                sellerId = sellerId,
                initialQty = quantity,
                currentQty = quantity,
                unit = unit,
                sellingPrice = sellingPrice,
                sellerShare = sellerShare,
                notes = notes
            )
        )

        val currentTotalStock = dao.getProductTotalStock(productId)
        dao.insertMovement(
            StockMovement(
                productId = productId,
                sellerId = sellerId,
                stockLotId = lotId,
                type = StockMovementType.SETORAN_TAMBAHAN,
                quantityChange = quantity,
                finalStock = currentTotalStock,
                reasonOrNote = notes.ifEmpty { "Setoran baru: $quantity $unit" }
            )
        )

        Result.success(lotId)
    }

    /**
     * Resolves yesterday's (or closest earlier date's) ready stock list directly from Room history.
     * Priority:
     * 1. `daily_closing_archives` before today WIB (uses `qtyIn` if > 0 else `qtyLeftover`).
     * 2. `stock_lots` deposited on the latest date before today WIB (summed `initialQty`).
     */
    suspend fun getYesterdayReadyStockTemplateData(
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<String, List<com.example.util.StockTemplateItem>>? = withContext(Dispatchers.IO) {
        val todayKey = DailyClosingHelper.todayDateString(nowMillis)
        val allProducts = dao.getAllProductsDirect()
        val allSellers = dao.getAllSellersDirect().associateBy { it.id }
        val productById = allProducts.associateBy { it.id }
        val productByKey = allProducts.associateBy { p ->
            val sName = allSellers[p.sellerId]?.name.orEmpty().trim().lowercase()
            "${p.name.trim().lowercase()}|$sName"
        }

        // 1. Try latest closing archive strictly before today
        val archivesBeforeToday = dao.getAllDailyClosingArchivesDirect()
            .filter { it.closingDate < todayKey }
            .sortedByDescending { it.closingDate }
        for (archive in archivesBeforeToday) {
            val decoded = decodeClosingItemsJson(archive.itemsBreakdownJson)
            val resolved = decoded.mapNotNull { rec ->
                val qty = if (rec.qtyIn > 0) rec.qtyIn else rec.qtyLeftover
                if (qty <= 0) return@mapNotNull null
                val matchedProd = (if (rec.productId > 0L) productById[rec.productId] else null)
                    ?: productByKey["${rec.productName.trim().lowercase()}|${rec.sellerName.trim().lowercase()}"]
                    ?: return@mapNotNull null
                val sellerName = allSellers[matchedProd.sellerId]?.name ?: rec.sellerName
                com.example.util.StockTemplateItem(
                    productId = matchedProd.id,
                    sellerId = matchedProd.sellerId,
                    productName = matchedProd.name,
                    sellerName = sellerName,
                    unit = matchedProd.unit,
                    quantity = qty
                )
            }.groupBy { it.productId }
                .values
                .map { group -> group.first().copy(quantity = group.sumOf { it.quantity }) }
                .sortedBy { it.productName.lowercase() }

            if (resolved.isNotEmpty()) {
                return@withContext "Dari Tutup Buku (${archive.closingDate})" to resolved
            }
        }

        // 2. Fallback: stock_lots deposited on the latest date strictly before today
        val (todayStart, _) = DailyClosingHelper.dayBoundsWib(todayKey)
        val lotsBeforeToday = dao.getAllStockLotsDirect()
            .filter { it.depositDate < todayStart && it.initialQty > 0 }
        if (lotsBeforeToday.isEmpty()) return@withContext null

        val wibDateFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("Asia/Jakarta")
        }
        val lotsByDate = lotsBeforeToday.groupBy { wibDateFmt.format(java.util.Date(it.depositDate)) }
        val latestDateKey = lotsByDate.keys.maxOrNull() ?: return@withContext null
        val lotsForDay = lotsByDate[latestDateKey].orEmpty()

        val resolvedFromLots = lotsForDay
            .groupBy { it.productId }
            .mapNotNull { (prodId, prodLots) ->
                val prod = productById[prodId] ?: return@mapNotNull null
                val qty = prodLots.sumOf { it.initialQty }
                if (qty <= 0) return@mapNotNull null
                val sellerName = allSellers[prod.sellerId]?.name.orEmpty().ifBlank { "Penyetor" }
                com.example.util.StockTemplateItem(
                    productId = prod.id,
                    sellerId = prod.sellerId,
                    productName = prod.name,
                    sellerName = sellerName,
                    unit = prod.unit,
                    quantity = qty
                )
            }
            .sortedBy { it.productName.lowercase() }

        if (resolvedFromLots.isEmpty()) null
        else "Dari Stok Tanggal $latestDateKey" to resolvedFromLots
    }

    /**
     * Full admin stock correction: supports increasing (+), decreasing (-), or setting exact
     * stock quantity (including 0) when a vendor makes an input mistake on the web portal.
     */
    suspend fun adjustProductStock(
        sellerId: Long,
        productId: Long,
        targetStock: Int,
        reason: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (targetStock < 0) {
            return@withContext Result.failure(IllegalArgumentException("Stok tidak boleh bernilai negatif"))
        }
        val seller = dao.getSellerById(sellerId)
            ?: return@withContext Result.failure(Exception("Penyetor tidak ditemukan"))
        val product = dao.getProductById(productId)
            ?: return@withContext Result.failure(Exception("Produk tidak ditemukan"))
        if (product.sellerId != seller.id) {
            return@withContext Result.failure(Exception("Produk tidak sesuai dengan penyetor"))
        }

        val activeLots = dao.getActiveStockLotsForProduct(productId)
        val currentTotal = activeLots.sumOf { it.currentQty }
        val delta = targetStock - currentTotal
        if (delta == 0) {
            return@withContext Result.success(currentTotal)
        }

        val cleanReason = reason.trim().ifBlank {
            if (delta > 0) "Koreksi stok admin (+$delta ${product.unit})"
            else "Koreksi stok admin ($delta ${product.unit})"
        }

        if (delta > 0) {
            val lotId = dao.insertStockLot(
                StockLot(
                    productId = productId,
                    sellerId = sellerId,
                    initialQty = delta,
                    currentQty = delta,
                    unit = product.unit,
                    sellingPrice = product.sellingPrice,
                    sellerShare = product.sellerShare,
                    notes = cleanReason
                )
            )
            val finalStock = dao.getProductTotalStock(productId)
            dao.insertMovement(
                StockMovement(
                    productId = productId,
                    sellerId = sellerId,
                    stockLotId = lotId,
                    type = StockMovementType.KOREKSI,
                    quantityChange = delta,
                    finalStock = finalStock,
                    reasonOrNote = "$cleanReason ($currentTotal -> $finalStock ${product.unit})"
                )
            )
            Result.success(finalStock)
        } else {
            var remainingToDeduct = -delta
            var firstTouchedLotId: Long? = null
            for (lot in activeLots) {
                if (remainingToDeduct <= 0) break
                val deduct = minOf(lot.currentQty, remainingToDeduct)
                if (deduct > 0) {
                    if (firstTouchedLotId == null) firstTouchedLotId = lot.id
                    dao.updateStockLot(lot.copy(currentQty = (lot.currentQty - deduct).coerceAtLeast(0)))
                    remainingToDeduct -= deduct
                }
            }
            val finalStock = dao.getProductTotalStock(productId)
            dao.insertMovement(
                StockMovement(
                    productId = productId,
                    sellerId = sellerId,
                    stockLotId = firstTouchedLotId,
                    type = StockMovementType.KOREKSI,
                    quantityChange = finalStock - currentTotal,
                    finalStock = finalStock,
                    reasonOrNote = "$cleanReason ($currentTotal -> $finalStock ${product.unit})"
                )
            )
            Result.success(finalStock)
        }
    }

    // Checkout Transaction (with optional Cashier Bundling custom price)
    suspend fun checkout(
        cartItems: List<CartItem>,
        cashReceived: Double,
        paymentMethod: String,
        bundleConfig: CartBundleConfig? = null
    ): Result<LapakTransaction> = withContext(Dispatchers.IO) {
        if (cartItems.isEmpty()) {
            return@withContext Result.failure(Exception("Keranjang belanja kosong"))
        }

        // Verify stock sufficiency for every item
        for (item in cartItems) {
            val freshLots = dao.getActiveStockLotsForProduct(item.product.id)
            val available = freshLots.sumOf { it.currentQty }
            if (available < item.quantity) {
                return@withContext Result.failure(
                    Exception("Stok '${item.product.name}' milik '${item.seller.name}' tidak mencukupi (Tersedia: $available, Diminta: ${item.quantity})")
                )
            }
        }

        // Compute optional bundle discount allocations accurately so sum(item.subtotal) == totalAmount
        val bundledItems = if (bundleConfig != null) {
            cartItems.filter { it.product.id in bundleConfig.bundledProductIds }
        } else emptyList()
        val normalBundledTotal = bundledItems.sumOf { it.subtotal }
        val isBundleEffective = bundleConfig != null &&
            bundledItems.isNotEmpty() &&
            bundleConfig.bundlePrice >= 0.0 &&
            bundleConfig.bundlePrice <= normalBundledTotal

        data class ItemMoney(
            val unitPrice: Double,
            val subtotal: Double,
            val sellerSharePerUnit: Double,
            val totalSellerShare: Double,
            val adminProfitPerUnit: Double,
            val totalAdminProfit: Double
        )

        val moneyByKey = mutableMapOf<String, ItemMoney>()
        if (isBundleEffective && bundleConfig != null) {
            val targetBundleTotal = bundleConfig.bundlePrice.coerceIn(0.0, normalBundledTotal)
            var allocatedSubtotal = 0.0
            bundledItems.forEachIndexed { idx, item ->
                val newSubtotal = if (idx == bundledItems.lastIndex) {
                    (targetBundleTotal - allocatedSubtotal).coerceAtLeast(0.0)
                } else if (normalBundledTotal > 0.0) {
                    kotlin.math.round(targetBundleTotal * (item.subtotal / normalBundledTotal)).coerceAtLeast(0.0)
                } else {
                    0.0
                }
                allocatedSubtotal += newSubtotal
                // Bundling / promo rule: NO lapak admin fee — 100% revenue belongs to the seller(s)!
                val newSellerShareTotal = newSubtotal
                val newAdminProfitTotal = 0.0
                val qty = item.quantity.coerceAtLeast(1)
                moneyByKey["${item.product.id}_${item.seller.id}"] = ItemMoney(
                    unitPrice = newSubtotal / qty,
                    subtotal = newSubtotal,
                    sellerSharePerUnit = newSellerShareTotal / qty,
                    totalSellerShare = newSellerShareTotal,
                    adminProfitPerUnit = 0.0,
                    totalAdminProfit = newAdminProfitTotal
                )
            }
        }

        val resolvedMoneyList = cartItems.map { item ->
            val key = "${item.product.id}_${item.seller.id}"
            moneyByKey[key] ?: ItemMoney(
                unitPrice = item.product.sellingPrice,
                subtotal = item.subtotal,
                sellerSharePerUnit = item.product.sellerShare,
                totalSellerShare = item.totalSellerShare,
                adminProfitPerUnit = (item.product.sellingPrice - item.product.sellerShare).coerceAtLeast(0.0),
                totalAdminProfit = item.totalAdminProfit.coerceAtLeast(0.0)
            )
        }

        val totalAmount = resolvedMoneyList.sumOf { it.subtotal }.coerceAtLeast(0.0)
        val totalItemsCount = cartItems.sumOf { it.quantity }
        val totalSellerShare = resolvedMoneyList.sumOf { it.totalSellerShare }.coerceAtLeast(0.0)
        val totalAdminProfit = resolvedMoneyList.sumOf { it.totalAdminProfit }.coerceAtLeast(0.0)
        val changeGiven = (cashReceived - totalAmount).coerceAtLeast(0.0)

        val sdf = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.getDefault())
        val trxNumber = "TRX-${sdf.format(Date())}-${(100..999).random()}"

        val transaction = LapakTransaction(
            transactionNumber = trxNumber,
            timestamp = System.currentTimeMillis(),
            totalAmount = totalAmount,
            totalItemsCount = totalItemsCount,
            cashReceived = cashReceived,
            changeGiven = changeGiven,
            paymentMethod = paymentMethod,
            totalAdminProfit = totalAdminProfit,
            totalSellerShare = totalSellerShare
        )

        val trxId = dao.insertTransaction(transaction)
        val savedTrx = transaction.copy(id = trxId)

        val trxItems = mutableListOf<TransactionItem>()

        // Deduct stock from the seller's specific stock lots FIFO
        cartItems.forEachIndexed { idx, item ->
            val itemMoney = resolvedMoneyList[idx]
            var neededQty = item.quantity
            val activeLots = dao.getActiveStockLotsForProduct(item.product.id)

            for (lot in activeLots) {
                if (neededQty <= 0) break
                val deduct = minOf(lot.currentQty, neededQty)
                val newQty = lot.currentQty - deduct
                dao.updateStockLot(lot.copy(currentQty = newQty))
                neededQty -= deduct

                val finalProductStock = dao.getProductTotalStock(item.product.id)
                dao.insertMovement(
                    StockMovement(
                        productId = item.product.id,
                        sellerId = item.seller.id,
                        stockLotId = lot.id,
                        type = StockMovementType.PENJUALAN,
                        quantityChange = -deduct,
                        finalStock = finalProductStock,
                        reasonOrNote = if (isBundleEffective && item.product.id in bundleConfig!!.bundledProductIds) {
                            "Penjualan (${bundleConfig.name}) No: $trxNumber"
                        } else {
                            "Penjualan No: $trxNumber"
                        }
                    )
                )
            }

            trxItems.add(
                TransactionItem(
                    transactionId = trxId,
                    productId = item.product.id,
                    sellerId = item.seller.id,
                    stockLotId = item.stockLot.id,
                    productName = item.product.name,
                    sellerName = item.seller.name,
                    unit = item.product.unit,
                    unitPrice = itemMoney.unitPrice,
                    sellerSharePerUnit = itemMoney.sellerSharePerUnit,
                    adminProfitPerUnit = itemMoney.adminProfitPerUnit,
                    quantity = item.quantity,
                    subtotal = itemMoney.subtotal,
                    totalSellerShare = itemMoney.totalSellerShare,
                    totalAdminProfit = itemMoney.totalAdminProfit
                )
            )
        }

        dao.insertTransactionItems(trxItems)
        Result.success(savedTrx)
    }

    // Cancel Transaction (Return stock to original seller & adjust rights)
    suspend fun cancelTransaction(transactionId: Long, reason: String): Result<Unit> = withContext(Dispatchers.IO) {
        val trx = dao.getTransactionById(transactionId) ?: return@withContext Result.failure(Exception("Transaksi tidak ditemukan"))
        if (trx.isCancelled) {
            return@withContext Result.failure(Exception("Transaksi sudah dibatalkan sebelumnya"))
        }

        val items = dao.getItemsForTransaction(transactionId)

        // Restore stock to seller lots
        for (item in items) {
            // Find active or latest lot for this product and seller
            val lots = dao.getActiveStockLotsForProduct(item.productId)
            val targetLot = lots.firstOrNull { it.sellerId == item.sellerId }
                ?: dao.getAllStockLotsForProductFlow(item.productId).first().firstOrNull { it.sellerId == item.sellerId }

            if (targetLot != null) {
                val restoredQty = targetLot.currentQty + item.quantity
                dao.updateStockLot(targetLot.copy(currentQty = restoredQty))
            } else {
                // If no lot exists, recreate one
                dao.insertStockLot(
                    StockLot(
                        productId = item.productId,
                        sellerId = item.sellerId,
                        initialQty = item.quantity,
                        currentQty = item.quantity,
                        unit = item.unit,
                        sellingPrice = item.unitPrice,
                        sellerShare = item.sellerSharePerUnit,
                        notes = "Restorasi stok dari pembatalan transaksi ${trx.transactionNumber}"
                    )
                )
            }

            val finalStock = dao.getProductTotalStock(item.productId)
            dao.insertMovement(
                StockMovement(
                    productId = item.productId,
                    sellerId = item.sellerId,
                    type = StockMovementType.PENGEMBALIAN,
                    quantityChange = item.quantity,
                    finalStock = finalStock,
                    reasonOrNote = "Pembatalan TRX ${trx.transactionNumber}: $reason"
                )
            )
        }

        val updatedTrx = trx.copy(
            isCancelled = true,
            cancellationReason = reason,
            cancelledAt = System.currentTimeMillis()
        )
        dao.updateTransaction(updatedTrx)

        Result.success(Unit)
    }

    /**
     * Edits an existing non-cancelled transaction IN-PLACE (preserving its original `id` and `transactionNumber`),
     * reconciles stock lots FIFO for any item quantity increases/decreases/removals, logs StockMovement(KOREKSI),
     * and recalculates totalAmount, totalItemsCount, totalSellerShare, totalAdminProfit, cashReceived, and changeGiven.
     */
    suspend fun updateTransaction(
        transactionId: Long,
        paymentMethod: String,
        cashReceived: Double,
        updatedItemQuantities: Map<Long, Int>
    ): Result<TransactionEditResult> = withContext(Dispatchers.IO) {
        val existingTrx = dao.getTransactionById(transactionId)
            ?: return@withContext Result.failure(Exception("Transaksi tidak ditemukan"))
        if (existingTrx.isCancelled) {
            return@withContext Result.failure(Exception("Transaksi yang sudah dibatalkan tidak dapat diedit"))
        }

        val existingItems = dao.getItemsForTransaction(transactionId)
        if (existingItems.isEmpty()) {
            return@withContext Result.failure(Exception("Detail item transaksi tidak ditemukan"))
        }

        val cleanMethod = paymentMethod.trim().ifEmpty { existingTrx.paymentMethod }
        val proposedPlan = existingItems.map { item ->
            val newQty = (updatedItemQuantities[item.id] ?: item.quantity).coerceAtLeast(0)
            item to newQty
        }

        if (proposedPlan.none { it.second > 0 }) {
            return@withContext Result.failure(Exception("Transaksi harus memiliki minimal 1 item. Gunakan fitur Batalkan jika ingin menghapus seluruh transaksi."))
        }

        // First pass: validate sufficient stock before mutating anything
        val additionalStockNeededByProduct = mutableMapOf<Long, Int>()
        for ((item, newQty) in proposedPlan) {
            val qtyDelta = newQty - item.quantity
            if (qtyDelta > 0 && item.productId > 0L) {
                additionalStockNeededByProduct[item.productId] =
                    (additionalStockNeededByProduct[item.productId] ?: 0) + qtyDelta
            }
        }
        for ((productId, neededExtra) in additionalStockNeededByProduct) {
            val available = dao.getProductTotalStock(productId)
            if (available < neededExtra) {
                val prodName = existingItems.firstOrNull { it.productId == productId }?.productName ?: "Produk"
                return@withContext Result.failure(
                    Exception("Stok '$prodName' tidak mencukupi untuk penambahan (Tersedia: $available, Tambahan: $neededExtra)")
                )
            }
        }

        val projectedTotalAmount = proposedPlan.sumOf { (item, newQty) -> newQty * item.unitPrice }
        val effectiveCash = if (cleanMethod.equals("Tunai", ignoreCase = true)) {
            if (cashReceived < projectedTotalAmount) {
                return@withContext Result.failure(
                    Exception("Uang diterima kurang dari total belanja terbaru")
                )
            }
            cashReceived
        } else {
            projectedTotalAmount
        }

        val now = System.currentTimeMillis()
        val affectedSellerIds = mutableSetOf<Long>()
        val finalItems = mutableListOf<TransactionItem>()

        // Second pass: reconcile stock lots & update/delete transaction items in-place
        for ((item, newQty) in proposedPlan) {
            if (item.sellerId > 0L) affectedSellerIds.add(item.sellerId)
            val qtyDelta = newQty - item.quantity

            if (qtyDelta > 0 && item.productId > 0L) {
                var toDeduct = qtyDelta
                val activeLots = dao.getActiveStockLotsForProduct(item.productId)
                for (lot in activeLots) {
                    if (toDeduct <= 0) break
                    val deduct = minOf(lot.currentQty, toDeduct)
                    dao.updateStockLot(lot.copy(currentQty = (lot.currentQty - deduct).coerceAtLeast(0)))
                    toDeduct -= deduct
                    val finalStock = dao.getProductTotalStock(item.productId)
                    dao.insertMovement(
                        StockMovement(
                            productId = item.productId,
                            sellerId = item.sellerId,
                            stockLotId = lot.id,
                            type = StockMovementType.KOREKSI,
                            quantityChange = -deduct,
                            finalStock = finalStock,
                            reasonOrNote = "Edit TRX ${existingTrx.transactionNumber} (+$deduct ${item.unit})",
                            timestamp = now
                        )
                    )
                }
            } else if (qtyDelta < 0 && item.productId > 0L) {
                val restoreQty = -qtyDelta
                val allLotsForProd = dao.getAllStockLotsForProductFlow(item.productId).first()
                val targetLot = allLotsForProd.firstOrNull { it.id == item.stockLotId && item.stockLotId > 0L }
                    ?: allLotsForProd.firstOrNull { it.sellerId == item.sellerId && it.currentQty > 0 }
                    ?: allLotsForProd.firstOrNull { it.sellerId == item.sellerId }
                if (targetLot != null) {
                    dao.updateStockLot(targetLot.copy(currentQty = targetLot.currentQty + restoreQty))
                } else {
                    dao.insertStockLot(
                        StockLot(
                            productId = item.productId,
                            sellerId = item.sellerId,
                            initialQty = restoreQty,
                            currentQty = restoreQty,
                            unit = item.unit,
                            sellingPrice = item.unitPrice,
                            sellerShare = item.sellerSharePerUnit,
                            notes = "Restorasi edit transaksi ${existingTrx.transactionNumber}"
                        )
                    )
                }
                val finalStock = dao.getProductTotalStock(item.productId)
                dao.insertMovement(
                    StockMovement(
                        productId = item.productId,
                        sellerId = item.sellerId,
                        stockLotId = targetLot?.id,
                        type = StockMovementType.KOREKSI,
                        quantityChange = restoreQty,
                        finalStock = finalStock,
                        reasonOrNote = "Edit TRX ${existingTrx.transactionNumber} (-$restoreQty ${item.unit})",
                        timestamp = now
                    )
                )
            }

            if (newQty == 0) {
                dao.deleteTransactionItem(item)
            } else if (newQty != item.quantity) {
                val updatedItem = item.copy(
                    quantity = newQty,
                    subtotal = newQty * item.unitPrice,
                    totalSellerShare = newQty * item.sellerSharePerUnit,
                    totalAdminProfit = newQty * item.adminProfitPerUnit
                )
                dao.updateTransactionItem(updatedItem)
                finalItems.add(updatedItem)
            } else {
                finalItems.add(item)
            }
        }

        val newTotalAmount = finalItems.sumOf { it.subtotal }
        val newTotalItemsCount = finalItems.sumOf { it.quantity }
        val newTotalSellerShare = finalItems.sumOf { it.totalSellerShare }
        val newTotalAdminProfit = finalItems.sumOf { it.totalAdminProfit }
        val finalCashReceived = if (cleanMethod.equals("Tunai", ignoreCase = true)) effectiveCash else newTotalAmount
        val newChangeGiven = (finalCashReceived - newTotalAmount).coerceAtLeast(0.0)

        val updatedTrx = existingTrx.copy(
            totalAmount = newTotalAmount,
            totalItemsCount = newTotalItemsCount,
            cashReceived = finalCashReceived,
            changeGiven = newChangeGiven,
            paymentMethod = cleanMethod,
            totalAdminProfit = newTotalAdminProfit,
            totalSellerShare = newTotalSellerShare
        )
        dao.updateTransaction(updatedTrx)

        Result.success(
            TransactionEditResult(
                transaction = updatedTrx,
                items = finalItems,
                affectedSellerIds = affectedSellerIds
            )
        )
    }

    // Transactions list & items
    val allTransactions: Flow<List<LapakTransaction>> = dao.getAllTransactionsFlow()

    val allTransactionItems: Flow<List<TransactionItem>> = dao.getAllTransactionItemsFlow()

    fun getItemsForTransaction(transactionId: Long): Flow<List<TransactionItem>> =
        dao.getItemsForTransactionFlow(transactionId)

    suspend fun getTransactionById(transactionId: Long): LapakTransaction? = withContext(Dispatchers.IO) {
        dao.getTransactionById(transactionId)
    }

    suspend fun getItemsForTransactionDirect(transactionId: Long): List<TransactionItem> = withContext(Dispatchers.IO) {
        dao.getItemsForTransaction(transactionId)
    }

    suspend fun getSoldItemsForSeller(sellerId: Long): List<TransactionItem> = withContext(Dispatchers.IO) {
        dao.getSoldItemsForSeller(sellerId)
    }

    fun summarizeSoldItems(items: List<TransactionItem>): List<SoldItemSummary> {
        if (items.isEmpty()) return emptyList()
        return items
            .groupBy {
                Triple(
                    it.productName.trim().lowercase(),
                    it.unit.trim().lowercase(),
                    it.sellerSharePerUnit
                )
            }
            .values
            .map { group ->
                val first = group.first()
                SoldItemSummary(
                    productName = first.productName,
                    unit = first.unit,
                    quantity = group.sumOf { it.quantity },
                    sellerSharePerUnit = first.sellerSharePerUnit,
                    totalSellerShare = group.sumOf { it.totalSellerShare }
                )
            }
            .filter { it.quantity > 0 }
            .sortedByDescending { it.quantity }
    }

    /**
     * One-time idempotent migration reconciliation for databases upgraded from v5 -> v6:
     * Marks legacy historical TransactionItems already covered by older SellerPayments (where paymentBatchId IS NULL)
     * as `isPaidToVendor = true` chronologically so old already-paid days never leak into new payout receipts.
     */
    suspend fun reconcileLegacyPaidItemsForSeller(sellerId: Long) = withContext(Dispatchers.IO) {
        val allSellerPayments = dao.getAllSellerPaymentsDirect()
            .filter { it.sellerId == sellerId }
            .sortedBy { it.paymentDate }
        val legacyPayments = allSellerPayments.filter { it.paymentBatchId.isNullOrBlank() }
        if (legacyPayments.isEmpty()) return@withContext

        val trxTimestampById = dao.getAllTransactionsDirect()
            .filter { !it.isCancelled }
            .associate { it.id to it.timestamp }
        val unpaidItems = dao.getUnpaidSoldItemsForSeller(sellerId)
            .sortedBy { trxTimestampById[it.transactionId] ?: 0L }
            .toMutableList()

        for (legacyPay in legacyPayments) {
            val legacyBatchId = "LEGACY-PAY-${legacyPay.id}"
            var budget = legacyPay.amount
            val matchedItemIds = mutableListOf<Long>()
            val iterator = unpaidItems.iterator()
            while (iterator.hasNext() && budget > 0.01) {
                val item = iterator.next()
                val itemTs = trxTimestampById[item.transactionId] ?: 0L
                // Match chronologically up to this legacy payment's date (or oldest unpaid if timestamps match same day)
                if (itemTs <= legacyPay.paymentDate + 60_000L && item.totalSellerShare <= budget + 0.01) {
                    matchedItemIds.add(item.id)
                    budget -= item.totalSellerShare
                    iterator.remove()
                }
            }
            if (matchedItemIds.isNotEmpty()) {
                dao.markTransactionItemsPaid(matchedItemIds, legacyBatchId)
            }
            dao.updatePayment(legacyPay.copy(paymentBatchId = legacyBatchId))
        }
    }

    /**
     * Returns an isolated preview of unpaid items for [sellerId] scoped strictly to the selected sales date:
     * - [SellerPayoutScope.TODAY_ONLY]: ONLY today's WIB valid transactions with `isPaidToVendor = false`
     * - [SellerPayoutScope.YESTERDAY_ONLY]: ONLY yesterday's (H-1) WIB valid transactions with `isPaidToVendor = false`
     * - [SellerPayoutScope.SPECIFIC_DATE]: ONLY the chosen calendar date's WIB valid transactions with `isPaidToVendor = false`
     * - [SellerPayoutScope.ALL_UNPAID]: ALL valid transactions with `isPaidToVendor = false`
     * Guarantees 100% nominal match between `soldItems.sumOf { it.totalSellerShare }` and `totalRightsForScope`.
     */
    suspend fun getSellerUnpaidPayoutPreview(
        sellerId: Long,
        scope: SellerPayoutScope = SellerPayoutScope.TODAY_ONLY,
        selectedDateMillis: Long? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): SellerPayoutPreview = withContext(Dispatchers.IO) {
        reconcileLegacyPaidItemsForSeller(sellerId)

        val todayStr = DailyClosingHelper.todayDateString(nowMillis)
        val (todayStart, todayEnd) = DailyClosingHelper.dayBoundsWib(todayStr)
        val yesterdayStr = DailyClosingHelper.yesterdayDateString(nowMillis)
        val (yesterdayStart, yesterdayEnd) = DailyClosingHelper.dayBoundsWib(yesterdayStr)

        val specificStr = if (selectedDateMillis != null) {
            DailyClosingHelper.dateStringFromMillis(selectedDateMillis)
        } else {
            yesterdayStr
        }
        val (specificStart, specificEnd) = DailyClosingHelper.dayBoundsWib(specificStr)

        val todayUnpaid = dao.getUnpaidSoldItemsForSellerInRange(sellerId, todayStart, todayEnd)
        val yesterdayUnpaid = dao.getUnpaidSoldItemsForSellerInRange(sellerId, yesterdayStart, yesterdayEnd)
        val allUnpaid = dao.getUnpaidSoldItemsForSeller(sellerId)

        val selectedRaw = when (scope) {
            SellerPayoutScope.TODAY_ONLY -> todayUnpaid
            SellerPayoutScope.YESTERDAY_ONLY -> yesterdayUnpaid
            SellerPayoutScope.SPECIFIC_DATE -> dao.getUnpaidSoldItemsForSellerInRange(sellerId, specificStart, specificEnd)
            SellerPayoutScope.ALL_UNPAID -> allUnpaid
        }

        val summarized = summarizeSoldItems(selectedRaw)
        val todayTotal = todayUnpaid.sumOf { it.totalSellerShare }
        val yesterdayTotal = yesterdayUnpaid.sumOf { it.totalSellerShare }
        val allTotal = allUnpaid.sumOf { it.totalSellerShare }
        val prevDaysTotal = (allTotal - todayTotal).coerceAtLeast(0.0)
        val scopeTotal = summarized.sumOf { it.totalSellerShare }

        val todayDisplay = DailyClosingHelper.formatDisplayDate(todayStr)
        val yesterdayDisplay = DailyClosingHelper.formatDisplayDate(yesterdayStr)
        val specificDisplay = DailyClosingHelper.formatDisplayDate(specificStr)

        val periodLabel = when (scope) {
            SellerPayoutScope.TODAY_ONLY -> "Hari Ini ($todayDisplay)"
            SellerPayoutScope.YESTERDAY_ONLY -> "Kemarin ($yesterdayDisplay)"
            SellerPayoutScope.SPECIFIC_DATE -> specificDisplay
            SellerPayoutScope.ALL_UNPAID -> "Semua Belum Dibayar (s.d. $todayDisplay)"
        }
        val salesDateLabel = when (scope) {
            SellerPayoutScope.TODAY_ONLY -> "$todayDisplay (Hari Ini)"
            SellerPayoutScope.YESTERDAY_ONLY -> "$yesterdayDisplay (Kemarin)"
            SellerPayoutScope.SPECIFIC_DATE -> specificDisplay
            SellerPayoutScope.ALL_UNPAID -> "Semua Belum Dibayar (s.d. $todayDisplay)"
        }

        SellerPayoutPreview(
            scope = scope,
            periodLabel = periodLabel,
            salesDateLabel = salesDateLabel,
            selectedDateMillis = if (scope == SellerPayoutScope.SPECIFIC_DATE) specificStart else null,
            soldItems = summarized,
            itemIds = selectedRaw.map { it.id },
            affectedTransactionIds = selectedRaw.map { it.transactionId }.toSet(),
            totalRightsForScope = scopeTotal,
            todayUnpaidTotal = todayTotal,
            yesterdayUnpaidTotal = yesterdayTotal,
            yesterdayDateLabel = yesterdayDisplay,
            allUnpaidTotal = allTotal,
            previousDaysUnpaidTotal = prevDaysTotal
        )
    }

    /**
     * Records a seller payout and atomically marks ONLY the TransactionItems belonging to the selected
     * sales date/scope as `isPaidToVendor = true` with a unique `paymentBatchId`.
     */
    suspend fun recordSellerPaymentWithBatch(
        sellerId: Long,
        amount: Double,
        notes: String,
        method: String,
        scope: SellerPayoutScope = SellerPayoutScope.TODAY_ONLY,
        selectedDateMillis: Long? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): SellerPaymentBatchResult = withContext(Dispatchers.IO) {
        val preview = getSellerUnpaidPayoutPreview(
            sellerId = sellerId,
            scope = scope,
            selectedDateMillis = selectedDateMillis,
            nowMillis = nowMillis
        )
        val batchId = "BATCH-$sellerId-$nowMillis"

        val payment = SellerPayment(
            sellerId = sellerId,
            paymentDate = nowMillis,
            amount = amount,
            notes = notes.trim(),
            paymentMethod = method,
            paymentBatchId = batchId
        )
        val newId = dao.insertPayment(payment)
        val savedPayment = payment.copy(id = newId)

        if (preview.itemIds.isNotEmpty()) {
            dao.markTransactionItemsPaid(preview.itemIds, batchId)
        }

        val remainingUnpaidFromItems = dao.getUnpaidSoldItemsForSeller(sellerId).sumOf { it.totalSellerShare }
        val scopeShortfall = (preview.totalRightsForScope - amount).coerceAtLeast(0.0)
        val remainingBalance = (remainingUnpaidFromItems + scopeShortfall).coerceAtLeast(0.0)

        SellerPaymentBatchResult(
            payment = savedPayment,
            soldItems = preview.soldItems,
            periodLabel = preview.periodLabel,
            salesDateLabel = preview.salesDateLabel,
            remainingBalanceAfterPayment = remainingBalance,
            affectedTransactionIds = preview.affectedTransactionIds
        )
    }

    /**
     * Resolves the exact isolated menu items and Hasil Jualan date label for viewing a saved payout receipt
     * without ever merging already-paid historical transactions from unrelated days.
     */
    suspend fun getSoldItemsForPaymentReceipt(
        sellerId: Long,
        payment: SellerPayment?,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<List<SoldItemSummary>, String> = withContext(Dispatchers.IO) {
        reconcileLegacyPaidItemsForSeller(sellerId)

        if (payment != null && !payment.paymentBatchId.isNullOrBlank()) {
            val batchItems = dao.getSoldItemsByPaymentBatch(sellerId, payment.paymentBatchId)
            val trxMap = dao.getAllTransactionsDirect().associateBy { it.id }
            val distinctDates = batchItems
                .mapNotNull { trxMap[it.transactionId]?.timestamp }
                .map { DailyClosingHelper.dateStringFromMillis(it) }
                .distinct()
                .sorted()
            val salesDateLabel = when {
                distinctDates.size == 1 -> DailyClosingHelper.formatDisplayDate(distinctDates.first())
                distinctDates.size > 1 -> "${DailyClosingHelper.formatDisplayDate(distinctDates.first())} - ${DailyClosingHelper.formatDisplayDate(distinctDates.last())}"
                else -> DailyClosingHelper.formatDisplayDate(DailyClosingHelper.dateStringFromMillis(payment.paymentDate))
            }
            return@withContext summarizeSoldItems(batchItems) to salesDateLabel
        }

        if (payment != null && payment.id > 0L) {
            val payDateStr = DailyClosingHelper.dateStringFromMillis(payment.paymentDate)
            val (start, end) = DailyClosingHelper.dayBoundsWib(payDateStr)
            val sameDayItems = dao.getSoldItemsForSellerInRange(sellerId, start, end)
            return@withContext summarizeSoldItems(sameDayItems) to DailyClosingHelper.formatDisplayDate(payDateStr)
        }

        val todayPreview = getSellerUnpaidPayoutPreview(sellerId, SellerPayoutScope.TODAY_ONLY, null, nowMillis)
        todayPreview.soldItems to todayPreview.salesDateLabel
    }

    /**
     * One-click data maintenance tool for upgrading users:
     * Marks all valid historical unpaid items strictly before today (00:00 WIB) as paid (`isPaidToVendor = true`)
     * without touching today's live unpaid transactions.
     */
    suspend fun markHistoricalUnpaidBeforeTodayAsPaid(
        nowMillis: Long = System.currentTimeMillis()
    ): HistoricalPaidCleanupResult = withContext(Dispatchers.IO) {
        val todayStr = DailyClosingHelper.todayDateString(nowMillis)
        val (todayStart, _) = DailyClosingHelper.dayBoundsWib(todayStr)
        val targetItems = dao.getUnpaidSoldItemsBefore(todayStart)
        if (targetItems.isEmpty()) {
            return@withContext HistoricalPaidCleanupResult(
                markedItemsCount = 0,
                affectedTransactionIds = emptySet(),
                affectedSellerIds = emptySet()
            )
        }
        val batchId = "LEGACY-BULK-PAID-$todayStr-$nowMillis"
        dao.markUnpaidItemsBeforePaid(todayStart, batchId)
        HistoricalPaidCleanupResult(
            markedItemsCount = targetItems.size,
            affectedTransactionIds = targetItems.map { it.transactionId }.toSet(),
            affectedSellerIds = targetItems.map { it.sellerId }.toSet()
        )
    }

    /**
     * Marks ALL currently unpaid valid transaction items (including today) as paid (`isPaidToVendor = true`).
     */
    suspend fun markAllUnpaidAsPaid(
        nowMillis: Long = System.currentTimeMillis()
    ): HistoricalPaidCleanupResult = withContext(Dispatchers.IO) {
        val todayStr = DailyClosingHelper.todayDateString(nowMillis)
        val targetItems = dao.getAllUnpaidSoldItemsDirect()
        if (targetItems.isEmpty()) {
            return@withContext HistoricalPaidCleanupResult(
                markedItemsCount = 0,
                affectedTransactionIds = emptySet(),
                affectedSellerIds = emptySet()
            )
        }
        val batchId = "ALL-PAID-$todayStr-$nowMillis"
        dao.markAllUnpaidItemsAsPaid(batchId)
        HistoricalPaidCleanupResult(
            markedItemsCount = targetItems.size,
            affectedTransactionIds = targetItems.map { it.transactionId }.toSet(),
            affectedSellerIds = targetItems.map { it.sellerId }.toSet()
        )
    }

    /**
     * Builds the full chronological sales list ("List Penjualan Supplier") for a single supplier,
     * filtered by WIB date range and payment status (All / Unpaid / Paid).
     */
    suspend fun getSupplierSalesList(
        sellerId: Long,
        periodFilter: SupplierSalesPeriodFilter = SupplierSalesPeriodFilter.TODAY,
        customDateMillis: Long? = null,
        selectedYear: Int? = null,
        selectedMonth: Int? = null,
        statusFilter: SupplierSalesStatusFilter = SupplierSalesStatusFilter.ALL,
        nowMillis: Long = System.currentTimeMillis()
    ): SupplierSalesListSnapshot? = withContext(Dispatchers.IO) {
        val seller = dao.getAllSellersDirect().firstOrNull { it.id == sellerId } ?: return@withContext null
        reconcileLegacyPaidItemsForSeller(sellerId)

        val todayStr = DailyClosingHelper.todayDateString(nowMillis)
        val (todayStart, todayEnd) = DailyClosingHelper.dayBoundsWib(todayStr)
        val yesterdayStr = DailyClosingHelper.yesterdayDateString(nowMillis)
        val (yesterdayStart, yesterdayEnd) = DailyClosingHelper.dayBoundsWib(yesterdayStr)

        val wibCal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta")).apply {
            timeInMillis = nowMillis
        }
        val effectiveYear = selectedYear ?: wibCal.get(Calendar.YEAR)
        val effectiveMonth = (selectedMonth ?: (wibCal.get(Calendar.MONTH) + 1)).coerceIn(1, 12)

        val monthNames = arrayOf(
            "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
        )

        val (rangeStart, rangeEnd, periodLabel) = when (periodFilter) {
            SupplierSalesPeriodFilter.TODAY -> Triple(
                todayStart,
                todayEnd,
                "Hari Ini (${DailyClosingHelper.formatDisplayDate(todayStr)})"
            )
            SupplierSalesPeriodFilter.YESTERDAY -> Triple(
                yesterdayStart,
                yesterdayEnd,
                "Kemarin (${DailyClosingHelper.formatDisplayDate(yesterdayStr)})"
            )
            SupplierSalesPeriodFilter.LAST_7_DAYS -> {
                val startCal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta")).apply {
                    timeInMillis = todayStart
                    add(Calendar.DAY_OF_YEAR, -6)
                }
                val startStr = DailyClosingHelper.dateStringFromMillis(startCal.timeInMillis)
                Triple(
                    startCal.timeInMillis,
                    todayEnd,
                    "7 Hari Terakhir (${DailyClosingHelper.formatDisplayDate(startStr)} - ${DailyClosingHelper.formatDisplayDate(todayStr)})"
                )
            }
            SupplierSalesPeriodFilter.CUSTOM_DATE -> {
                val dateStr = DailyClosingHelper.dateStringFromMillis(customDateMillis ?: nowMillis)
                val (s, e) = DailyClosingHelper.dayBoundsWib(dateStr)
                Triple(s, e, "Tanggal ${DailyClosingHelper.formatDisplayDate(dateStr)}")
            }
            SupplierSalesPeriodFilter.CUSTOM_MONTH -> {
                val (s, e) = DailyClosingHelper.monthBoundsWib(effectiveYear, effectiveMonth)
                Triple(s, e, "Bulan ${monthNames[effectiveMonth - 1]} $effectiveYear")
            }
        }

        val validTrxById = dao.getAllTransactionsDirect()
            .filter { !it.isCancelled && it.timestamp in rangeStart..rangeEnd }
            .associateBy { it.id }

        val rawItemsInPeriod = dao.getAllTransactionItemsDirect()
            .filter { it.sellerId == sellerId && it.transactionId in validTrxById }

        val filteredItems = when (statusFilter) {
            SupplierSalesStatusFilter.ALL -> rawItemsInPeriod
            SupplierSalesStatusFilter.UNPAID -> rawItemsInPeriod.filter { !it.isPaidToVendor }
            SupplierSalesStatusFilter.PAID -> rawItemsInPeriod.filter { it.isPaidToVendor }
        }

        val entries = filteredItems.mapNotNull { item ->
            val trx = validTrxById[item.transactionId] ?: return@mapNotNull null
            SupplierSaleLineItem(
                transactionId = trx.id,
                transactionItemId = item.id,
                transactionNumber = trx.transactionNumber,
                timestamp = trx.timestamp,
                productName = item.productName,
                quantity = item.quantity,
                unit = item.unit,
                unitPrice = item.unitPrice,
                subtotal = item.subtotal,
                sellerSharePerUnit = item.sellerSharePerUnit,
                totalSellerShare = item.totalSellerShare,
                totalAdminProfit = item.totalAdminProfit,
                paymentMethod = trx.paymentMethod,
                isPaidToVendor = item.isPaidToVendor,
                paymentBatchId = item.paymentBatchId
            )
        }.sortedWith(compareByDescending<SupplierSaleLineItem> { it.timestamp }.thenByDescending { it.transactionItemId })

        val statusLabel = when (statusFilter) {
            SupplierSalesStatusFilter.ALL -> "Semua Status"
            SupplierSalesStatusFilter.UNPAID -> "Belum Dibayar"
            SupplierSalesStatusFilter.PAID -> "Sudah Lunas"
        }

        SupplierSalesListSnapshot(
            seller = seller,
            periodFilter = periodFilter,
            statusFilter = statusFilter,
            periodLabel = periodLabel,
            statusLabel = statusLabel,
            totalQtySold = entries.sumOf { it.quantity },
            totalGrossOmzet = entries.sumOf { it.subtotal },
            totalCommission = entries.sumOf { it.totalAdminProfit },
            totalSellerShare = entries.sumOf { it.totalSellerShare },
            unpaidSellerShare = entries.filter { !it.isPaidToVendor }.sumOf { it.totalSellerShare },
            paidSellerShare = entries.filter { it.isPaidToVendor }.sumOf { it.totalSellerShare },
            entries = entries,
            generatedAtMillis = nowMillis
        )
    }

    /**
     * Fetches chronological valid sales transaction history for a specific product (for "Cek Riwayat Transaksi Item").
     */
    suspend fun getProductSaleHistory(
        sellerId: Long,
        productId: Long,
        productName: String
    ): List<ProductSaleHistoryEntry> = withContext(Dispatchers.IO) {
        val validTransactions = dao.getAllTransactionsDirect()
            .filter { !it.isCancelled }
            .associateBy { it.id }
        val normalizedTarget = productName.trim().lowercase()

        dao.getAllTransactionItemsDirect()
            .filter { item ->
                item.transactionId in validTransactions &&
                    item.sellerId == sellerId &&
                    (item.productId == productId ||
                        (item.productId == 0L && item.productName.trim().lowercase() == normalizedTarget))
            }
            .mapNotNull { item ->
                val trx = validTransactions[item.transactionId] ?: return@mapNotNull null
                ProductSaleHistoryEntry(
                    transactionId = trx.id,
                    transactionItemId = item.id,
                    transactionNumber = trx.transactionNumber,
                    timestamp = trx.timestamp,
                    quantity = item.quantity,
                    unit = item.unit,
                    unitPrice = item.unitPrice,
                    sellerSharePerUnit = item.sellerSharePerUnit,
                    totalSellerShare = item.totalSellerShare,
                    subtotal = item.subtotal,
                    paymentMethod = trx.paymentMethod,
                    isPaidToVendor = item.isPaidToVendor,
                    paymentBatchId = item.paymentBatchId
                )
            }
            .sortedBy { it.timestamp }
    }

    /**
     * Owner-only sold count correction: reconciles directly against the `transactions` & `transaction_items`
     * tables so `SUM(TransactionItem.quantity)` remains the 100% single source of truth (never drifts or
     * gets overwritten by cloud sync). Optionally syncs remaining stock in `stock_lots`.
     */
    suspend fun correctProductSoldCount(
        sellerId: Long,
        productId: Long,
        targetSoldCount: Int,
        todayOnly: Boolean = true,
        adjustStock: Boolean = true,
        reason: String = "",
        nowMillis: Long = System.currentTimeMillis()
    ): Result<ProductSoldCorrectionResult> = withContext(Dispatchers.IO) {
        if (targetSoldCount < 0) {
            return@withContext Result.failure(IllegalArgumentException("Jumlah terjual tidak boleh negatif"))
        }
        val seller = dao.getSellerById(sellerId)
            ?: return@withContext Result.failure(Exception("Penyetor tidak ditemukan"))
        val product = dao.getProductById(productId)
            ?: return@withContext Result.failure(Exception("Produk tidak ditemukan"))
        if (product.sellerId != seller.id) {
            return@withContext Result.failure(Exception("Produk tidak sesuai dengan penyetor"))
        }

        val validTransactions = dao.getAllTransactionsDirect()
            .filter { !it.isCancelled }
            .associateBy { it.id }
        val (todayStart, todayEnd) = DailyClosingHelper.dayBoundsWib(DailyClosingHelper.todayDateString(nowMillis))

        val matchingItems = dao.getAllTransactionItemsDirect()
            .filter { item ->
                val trx = validTransactions[item.transactionId] ?: return@filter false
                matchesProduct(item, product) && (!todayOnly || trx.timestamp in todayStart..todayEnd)
            }

        val currentSold = matchingItems.sumOf { it.quantity }
        val delta = targetSoldCount - currentSold
        if (delta == 0) {
            return@withContext Result.success(
                ProductSoldCorrectionResult(
                    productId = productId,
                    previousSoldCount = currentSold,
                    newSoldCount = targetSoldCount,
                    delta = 0,
                    affectedTransactionIds = emptySet()
                )
            )
        }

        val cleanReason = reason.trim().ifBlank { "Koreksi jumlah terjual oleh Owner" }
        val affectedTrxIds = mutableSetOf<Long>()

        if (delta > 0) {
            // Add an audited Owner correction transaction so SUM(TransactionItem.quantity) increases cleanly
            val safePrice = product.sellingPrice.coerceAtLeast(0.0)
            val safeShare = product.sellerShare.coerceIn(0.0, safePrice)
            val safeProfit = (safePrice - safeShare).coerceAtLeast(0.0)
            val subtotal = delta * safePrice
            val totalShare = delta * safeShare
            val totalProfit = delta * safeProfit
            val trxNumber = "TRX-KOR-${nowMillis}"

            val trxId = dao.insertTransaction(
                LapakTransaction(
                    transactionNumber = trxNumber,
                    timestamp = nowMillis,
                    totalAmount = subtotal,
                    totalItemsCount = delta,
                    cashReceived = subtotal,
                    changeGiven = 0.0,
                    paymentMethod = "Koreksi Owner",
                    totalAdminProfit = totalProfit,
                    totalSellerShare = totalShare
                )
            )
            dao.insertTransactionItems(
                listOf(
                    TransactionItem(
                        transactionId = trxId,
                        productId = product.id,
                        sellerId = seller.id,
                        stockLotId = null,
                        productName = product.name,
                        sellerName = seller.name,
                        unit = product.unit,
                        unitPrice = safePrice,
                        sellerSharePerUnit = safeShare,
                        adminProfitPerUnit = safeProfit,
                        quantity = delta,
                        subtotal = subtotal,
                        totalSellerShare = totalShare,
                        totalAdminProfit = totalProfit,
                        isPaidToVendor = false,
                        paymentBatchId = null
                    )
                )
            )
            affectedTrxIds.add(trxId)

            if (adjustStock) {
                var toDeduct = delta
                val activeLots = dao.getActiveStockLotsForProduct(product.id)
                for (lot in activeLots) {
                    if (toDeduct <= 0) break
                    val take = minOf(lot.currentQty, toDeduct)
                    dao.updateStockLot(lot.copy(currentQty = (lot.currentQty - take).coerceAtLeast(0)))
                    toDeduct -= take
                }
                val deducted = delta - toDeduct
                if (deducted > 0) {
                    val finalStock = dao.getProductTotalStock(product.id)
                    dao.insertMovement(
                        StockMovement(
                            productId = product.id,
                            sellerId = seller.id,
                            type = StockMovementType.KOREKSI,
                            quantityChange = -deducted,
                            finalStock = finalStock,
                            reasonOrNote = "Koreksi terjual (+$delta ${product.unit}): $cleanReason",
                            timestamp = nowMillis
                        )
                    )
                }
            }
        } else {
            // Reduce over-counted sales directly from unpaid items first (newest first), then paid if necessary
            var toReduce = -delta
            val sortedCandidates = matchingItems.sortedWith(
                compareBy<TransactionItem> { it.isPaidToVendor } // false (unpaid) first
                    .thenByDescending { validTransactions[it.transactionId]?.timestamp ?: 0L }
                    .thenByDescending { it.id }
            )

            for (item in sortedCandidates) {
                if (toReduce <= 0) break
                val reduceHere = minOf(item.quantity, toReduce)
                val newQty = item.quantity - reduceHere
                affectedTrxIds.add(item.transactionId)

                if (newQty > 0) {
                    dao.updateTransactionItem(
                        item.copy(
                            quantity = newQty,
                            subtotal = newQty * item.unitPrice,
                            totalSellerShare = newQty * item.sellerSharePerUnit,
                            totalAdminProfit = newQty * item.adminProfitPerUnit
                        )
                    )
                } else {
                    dao.deleteTransactionItem(item)
                }
                toReduce -= reduceHere
            }

            // Recalculate parent transaction totals or cancel if all items were removed
            for (trxId in affectedTrxIds) {
                val trx = dao.getTransactionById(trxId) ?: continue
                val remainingItems = dao.getItemsForTransaction(trxId)
                if (remainingItems.isEmpty()) {
                    dao.updateTransaction(
                        trx.copy(
                            isCancelled = true,
                            cancellationReason = "Koreksi Jumlah Terjual: $cleanReason",
                            cancelledAt = nowMillis
                        )
                    )
                } else {
                    val newTotalAmount = remainingItems.sumOf { it.subtotal }
                    val newTotalItems = remainingItems.sumOf { it.quantity }
                    val newTotalShare = remainingItems.sumOf { it.totalSellerShare }
                    val newTotalProfit = remainingItems.sumOf { it.totalAdminProfit }
                    val adjustedCash = if (trx.cashReceived >= newTotalAmount) trx.cashReceived else newTotalAmount
                    dao.updateTransaction(
                        trx.copy(
                            totalAmount = newTotalAmount,
                            totalItemsCount = newTotalItems,
                            totalSellerShare = newTotalShare,
                            totalAdminProfit = newTotalProfit,
                            cashReceived = adjustedCash,
                            changeGiven = (adjustedCash - newTotalAmount).coerceAtLeast(0.0)
                        )
                    )
                }
            }

            if (adjustStock) {
                val restoreQty = -delta
                val existingLots = dao.getAllStockLotsDirect()
                    .filter { it.productId == product.id }
                    .sortedByDescending { it.depositDate }
                if (existingLots.isNotEmpty()) {
                    val latestLot = existingLots.first()
                    dao.updateStockLot(latestLot.copy(currentQty = latestLot.currentQty + restoreQty))
                } else {
                    dao.insertStockLot(
                        StockLot(
                            productId = product.id,
                            sellerId = seller.id,
                            initialQty = restoreQty,
                            currentQty = restoreQty,
                            unit = product.unit,
                            sellingPrice = product.sellingPrice,
                            sellerShare = product.sellerShare,
                            notes = "Pengembalian stok dari koreksi terjual",
                            depositDate = nowMillis
                        )
                    )
                }
                val finalStock = dao.getProductTotalStock(product.id)
                dao.insertMovement(
                    StockMovement(
                        productId = product.id,
                        sellerId = seller.id,
                        type = StockMovementType.KOREKSI,
                        quantityChange = restoreQty,
                        finalStock = finalStock,
                        reasonOrNote = "Koreksi terjual ($delta ${product.unit}): $cleanReason",
                        timestamp = nowMillis
                    )
                )
            }
        }

        Result.success(
            ProductSoldCorrectionResult(
                productId = productId,
                previousSoldCount = currentSold,
                newSoldCount = targetSoldCount,
                delta = delta,
                affectedTransactionIds = affectedTrxIds
            )
        )
    }

    // Seller Payments
    val allPayments: Flow<List<SellerPayment>> = dao.getAllPaymentsFlow()

    suspend fun recordSellerPayment(payment: SellerPayment): Long = withContext(Dispatchers.IO) {
        dao.insertPayment(payment)
    }

    suspend fun deleteSellerPayment(payment: SellerPayment) = withContext(Dispatchers.IO) {
        dao.deletePayment(payment)
    }

    // Operating Expenses
    val allExpenses: Flow<List<OperatingExpense>> = dao.getAllExpensesFlow()

    suspend fun addExpense(expense: OperatingExpense): Long = withContext(Dispatchers.IO) {
        dao.insertExpense(expense)
    }

    suspend fun deleteExpense(expense: OperatingExpense) = withContext(Dispatchers.IO) {
        dao.deleteExpense(expense)
    }

    // Stock Movements
    val allMovements: Flow<List<StockMovement>> = dao.getAllMovementsFlow()

    // Dashboard calculations based on selected timeframe
    fun getDashboardSummary(timeframe: String, customStart: Long? = null, customEnd: Long? = null): Flow<DashboardSummary> {
        return combine(
            inventoryData,
            financialData
        ) { inv, fin ->
            val now = System.currentTimeMillis()
            val cal = Calendar.getInstance()

            val startTime: Long = when (timeframe) {
                "TODAY" -> {
                    cal.set(Calendar.HOUR_OF_DAY, 0)
                    cal.set(Calendar.MINUTE, 0)
                    cal.set(Calendar.SECOND, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    cal.timeInMillis
                }
                "7_DAYS" -> now - (7 * 24 * 60 * 60 * 1000L)
                "THIS_MONTH" -> {
                    cal.set(Calendar.DAY_OF_MONTH, 1)
                    cal.set(Calendar.HOUR_OF_DAY, 0)
                    cal.set(Calendar.MINUTE, 0)
                    cal.set(Calendar.SECOND, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    cal.timeInMillis
                }
                "CUSTOM" -> customStart ?: 0L
                else -> 0L // "ALL"
            }

            val endTime: Long = when (timeframe) {
                "CUSTOM" -> customEnd ?: now
                else -> Long.MAX_VALUE
            }

            // Filter non-cancelled transactions in range
            val periodTrx = fin.transactions.filter {
                !it.isCancelled && it.timestamp in startTime..endTime
            }
            val periodTrxIds = periodTrx.map { it.id }.toSet()
            val periodItems = fin.items.filter { it.transactionId in periodTrxIds }

            val totalOmzet = periodTrx.sumOf { it.totalAmount }
            val totalSellerShare = periodTrx.sumOf { it.totalSellerShare }
            val grossAdminProfit = periodTrx.sumOf { it.totalAdminProfit }
            val totalItemsSold = periodTrx.sumOf { it.totalItemsCount }

            val periodExpenses = fin.expenses.filter { it.expenseDate in startTime..endTime }.sumOf { it.amount }
            val netAdminProfit = grossAdminProfit - periodExpenses

            val activeSellers = inv.sellers.count { it.status == SellerStatus.AKTIF }
            val leaveSellers = inv.sellers.count { it.status == SellerStatus.LIBUR }
            val availableStock = inv.lots.sumOf { it.currentQty }

            // All-time unpaid rights
            val allValidTrxIds = fin.transactions.filter { !it.isCancelled }.map { it.id }.toSet()
            val allValidItems = fin.items.filter { it.transactionId in allValidTrxIds }
            val totalAllSellerRights = allValidItems.sumOf { it.totalSellerShare }
            val totalAllPayments = fin.payments.sumOf { it.amount }
            val totalUnpaid = (totalAllSellerRights - totalAllPayments).coerceAtLeast(0.0)

            // Top selling products
            val topMap = periodItems.groupBy { it.productId to it.productName }
                .map { (key, itemList) ->
                    TopProductSummary(
                        productName = key.second,
                        sellerName = itemList.firstOrNull()?.sellerName ?: "-",
                        soldQty = itemList.sumOf { it.quantity },
                        revenue = itemList.sumOf { it.subtotal },
                        adminProfit = itemList.sumOf { it.totalAdminProfit }
                    )
                }
                .sortedByDescending { it.soldQty }
                .take(5)

            // Low stock warning (stock <= 5)
            val lotsByProd = inv.lots.groupBy { it.productId }
            val sellerMap = inv.sellers.associateBy { it.id }

            val lowStock = inv.products.mapNotNull { prod ->
                val stock = lotsByProd[prod.id]?.sumOf { it.currentQty } ?: 0
                if (stock <= 5) {
                    LowStockItem(
                        product = prod,
                        sellerName = sellerMap[prod.sellerId]?.name ?: "-",
                        currentStock = stock
                    )
                } else null
            }.sortedBy { it.currentStock }.take(5)

            // Daily metric trend (last 7 days)
            val dayFormat = SimpleDateFormat("dd/MM", Locale.getDefault())
            val dailyMap = mutableMapOf<String, DailyMetric>()

            for (i in 6 downTo 0) {
                val d = Calendar.getInstance()
                d.timeInMillis = now - (i * 24 * 60 * 60 * 1000L)
                val label = dayFormat.format(d.time)
                dailyMap[label] = DailyMetric(label, 0.0, 0.0, 0)
            }

            for (trx in periodTrx) {
                val label = dayFormat.format(Date(trx.timestamp))
                if (dailyMap.containsKey(label)) {
                    val curr = dailyMap[label]!!
                    dailyMap[label] = curr.copy(
                        revenue = curr.revenue + trx.totalAmount,
                        adminProfit = curr.adminProfit + trx.totalAdminProfit,
                        itemsCount = curr.itemsCount + trx.totalItemsCount
                    )
                }
            }

            DashboardSummary(
                totalOmzet = totalOmzet,
                totalSellerShare = totalSellerShare,
                grossAdminProfit = grossAdminProfit,
                operatingExpenses = periodExpenses,
                netAdminProfit = netAdminProfit,
                totalItemsSold = totalItemsSold,
                activeSellersCount = activeSellers,
                leaveSellersCount = leaveSellers,
                availableStockCount = availableStock,
                totalUnpaidSellerPayables = totalUnpaid,
                topSellingProducts = topMap,
                lowStockProducts = lowStock,
                dailyTrend = dailyMap.values.toList()
            )
        }
    }

    // Full JSON Backup Export & Import
    suspend fun exportFullBackupJson(): String = withContext(Dispatchers.IO) {
        val root = JSONObject()
        root.put("version", 1)
        root.put("appName", "Lapak Kita")
        root.put("exportedAt", System.currentTimeMillis())

        // Shop Profile
        val profile = dao.getShopProfile() ?: ShopProfile()
        val profObj = JSONObject()
        profObj.put("shopName", profile.shopName)
        profObj.put("ownerName", profile.ownerName)
        profObj.put("whatsappNumber", profile.whatsappNumber)
        profObj.put("address", profile.address)
        profObj.put("footerMessage", profile.footerMessage)
        root.put("shopProfile", profObj)

        // Sellers
        val sellers = dao.getAllSellersDirect()
        val sellersArr = JSONArray()
        for (s in sellers) {
            val o = JSONObject()
            o.put("id", s.id)
            o.put("name", s.name)
            o.put("whatsappNumber", s.whatsappNumber)
            o.put("address", s.address)
            o.put("notes", s.notes)
            o.put("status", s.status.name)
            o.put("leaveStartDate", s.leaveStartDate ?: JSONObject.NULL)
            o.put("leaveEndDate", s.leaveEndDate ?: JSONObject.NULL)
            o.put("leaveReason", s.leaveReason ?: JSONObject.NULL)
            o.put("vendorCode", s.vendorCode)
            o.put("writeToken", s.writeToken)
            o.put("customAdminFeeType", s.customAdminFeeType ?: JSONObject.NULL)
            o.put("customAdminFeeValue", s.customAdminFeeValue ?: JSONObject.NULL)
            o.put("bankName", s.bankName)
            o.put("bankAccountNumber", s.bankAccountNumber)
            o.put("bankAccountHolder", s.bankAccountHolder)
            o.put("ewalletType", s.ewalletType)
            o.put("ewalletNumber", s.ewalletNumber)
            o.put("ewalletHolder", s.ewalletHolder)
            sellersArr.put(o)
        }
        root.put("sellers", sellersArr)

        // App Settings (Admin fee & theme)
        val settings = dao.getAppSettings() ?: AppSettings()
        val settingsObj = JSONObject()
        settingsObj.put("themeMode", settings.themeMode)
        settingsObj.put("language", settings.language)
        settingsObj.put("adminFeeType", settings.adminFeeType)
        settingsObj.put("adminFeeValue", settings.adminFeeValue)
        settingsObj.put("webPortalBaseUrl", settings.webPortalBaseUrl)
        root.put("appSettings", settingsObj)

        // Products
        val products = dao.getAllProductsDirect()
        val prodArr = JSONArray()
        for (p in products) {
            val o = JSONObject()
            o.put("id", p.id)
            o.put("sellerId", p.sellerId)
            o.put("name", p.name)
            o.put("category", p.category)
            o.put("unit", p.unit)
            o.put("sellingPrice", p.sellingPrice)
            o.put("sellerShare", p.sellerShare)
            o.put("adminProfitPerUnit", p.adminProfitPerUnit)
            o.put("isActive", p.isActive)
            prodArr.put(o)
        }
        root.put("products", prodArr)

        // Stock Lots
        val lots = dao.getAllStockLotsDirect()
        val lotArr = JSONArray()
        for (l in lots) {
            val o = JSONObject()
            o.put("id", l.id)
            o.put("productId", l.productId)
            o.put("sellerId", l.sellerId)
            o.put("initialQty", l.initialQty)
            o.put("currentQty", l.currentQty)
            o.put("unit", l.unit)
            o.put("sellingPrice", l.sellingPrice)
            o.put("sellerShare", l.sellerShare)
            o.put("notes", l.notes)
            o.put("depositDate", l.depositDate)
            lotArr.put(o)
        }
        root.put("stockLots", lotArr)

        // Transactions
        val trxs = dao.getAllTransactionsDirect()
        val trxArr = JSONArray()
        for (t in trxs) {
            val o = JSONObject()
            o.put("id", t.id)
            o.put("transactionNumber", t.transactionNumber)
            o.put("timestamp", t.timestamp)
            o.put("totalAmount", t.totalAmount)
            o.put("totalItemsCount", t.totalItemsCount)
            o.put("cashReceived", t.cashReceived)
            o.put("changeGiven", t.changeGiven)
            o.put("paymentMethod", t.paymentMethod)
            o.put("totalAdminProfit", t.totalAdminProfit)
            o.put("totalSellerShare", t.totalSellerShare)
            o.put("isCancelled", t.isCancelled)
            o.put("cancellationReason", t.cancellationReason ?: JSONObject.NULL)
            trxArr.put(o)
        }
        root.put("transactions", trxArr)

        // Transaction Items
        val items = dao.getAllTransactionItemsDirect()
        val itemArr = JSONArray()
        for (it in items) {
            val o = JSONObject()
            o.put("id", it.id)
            o.put("transactionId", it.transactionId)
            o.put("productId", it.productId)
            o.put("sellerId", it.sellerId)
            o.put("productName", it.productName)
            o.put("sellerName", it.sellerName)
            o.put("unit", it.unit)
            o.put("unitPrice", it.unitPrice)
            o.put("sellerSharePerUnit", it.sellerSharePerUnit)
            o.put("adminProfitPerUnit", it.adminProfitPerUnit)
            o.put("quantity", it.quantity)
            o.put("subtotal", it.subtotal)
            o.put("totalSellerShare", it.totalSellerShare)
            o.put("totalAdminProfit", it.totalAdminProfit)
            o.put("isPaidToVendor", it.isPaidToVendor)
            o.put("paymentBatchId", it.paymentBatchId ?: JSONObject.NULL)
            itemArr.put(o)
        }
        root.put("transactionItems", itemArr)

        // Payments
        val payments = dao.getAllSellerPaymentsDirect()
        val payArr = JSONArray()
        for (p in payments) {
            val o = JSONObject()
            o.put("id", p.id)
            o.put("sellerId", p.sellerId)
            o.put("paymentDate", p.paymentDate)
            o.put("amount", p.amount)
            o.put("notes", p.notes)
            o.put("paymentMethod", p.paymentMethod)
            o.put("paymentBatchId", p.paymentBatchId ?: JSONObject.NULL)
            payArr.put(o)
        }
        root.put("sellerPayments", payArr)

        // Operating Expenses
        val expenses = dao.getAllOperatingExpensesDirect()
        val expArr = JSONArray()
        for (e in expenses) {
            val o = JSONObject()
            o.put("id", e.id)
            o.put("title", e.title)
            o.put("amount", e.amount)
            o.put("expenseDate", e.expenseDate)
            o.put("notes", e.notes)
            expArr.put(o)
        }
        root.put("operatingExpenses", expArr)

        root.toString(2)
    }

    suspend fun importFullBackupJson(jsonString: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val root = JSONObject(jsonString)
            if (!root.has("sellers") || !root.has("products")) {
                return@withContext Result.failure(Exception("Format file cadangan tidak valid!"))
            }

            // Restore Shop Profile
            if (root.has("shopProfile")) {
                val pObj = root.getJSONObject("shopProfile")
                dao.insertOrUpdateShopProfile(
                    ShopProfile(
                        id = 1,
                        shopName = pObj.optString("shopName", "Lapak Kita"),
                        ownerName = pObj.optString("ownerName", "Rafline Dev"),
                        whatsappNumber = pObj.optString("whatsappNumber", ""),
                        address = pObj.optString("address", ""),
                        footerMessage = pObj.optString("footerMessage", "")
                    )
                )
            }

            // Clear old data safely
            dao.clearTransactionItems()
            dao.clearTransactions()
            dao.clearStockMovements()
            dao.clearStockLots()
            dao.clearProcessedWebDeliveries()
            dao.clearProducts()
            dao.clearSellerPayments()
            dao.clearSellerStatusHistory()
            dao.clearOperatingExpenses()
            dao.clearSellers()

            // Insert Sellers
            val sellersArr = root.getJSONArray("sellers")
            for (i in 0 until sellersArr.length()) {
                val o = sellersArr.getJSONObject(i)
                dao.insertSeller(
                    Seller(
                        id = o.getLong("id"),
                        name = o.getString("name"),
                        whatsappNumber = o.getString("whatsappNumber"),
                        address = o.optString("address", ""),
                        notes = o.optString("notes", ""),
                        status = SellerStatus.valueOf(o.optString("status", "AKTIF")),
                        leaveStartDate = if (o.isNull("leaveStartDate")) null else o.optLong("leaveStartDate"),
                        leaveEndDate = if (o.isNull("leaveEndDate")) null else o.optLong("leaveEndDate"),
                        leaveReason = if (o.isNull("leaveReason")) null else o.optString("leaveReason"),
                        vendorCode = o.optString("vendorCode", "").takeIf { VendorCodeGenerator.isValidVendorCode(it) }
                            ?: VendorCodeGenerator.generateVendorCode(),
                        writeToken = o.optString("writeToken", "").takeIf { VendorCodeGenerator.isValidWriteToken(it) }
                            ?: VendorCodeGenerator.generateWriteToken(),
                        customAdminFeeType = if (o.isNull("customAdminFeeType")) null else o.optString("customAdminFeeType"),
                        customAdminFeeValue = if (o.isNull("customAdminFeeValue")) null else o.optDouble("customAdminFeeValue"),
                        bankName = o.optString("bankName", ""),
                        bankAccountNumber = o.optString("bankAccountNumber", ""),
                        bankAccountHolder = o.optString("bankAccountHolder", ""),
                        ewalletType = o.optString("ewalletType", ""),
                        ewalletNumber = o.optString("ewalletNumber", ""),
                        ewalletHolder = o.optString("ewalletHolder", "")
                    )
                )
            }

            if (root.has("appSettings")) {
                val sObj = root.getJSONObject("appSettings")
                val curr = dao.getAppSettings() ?: AppSettings()
                dao.insertOrUpdateAppSettings(
                    curr.copy(
                        themeMode = sObj.optString("themeMode", curr.themeMode),
                        language = sObj.optString("language", curr.language),
                        adminFeeType = sObj.optString("adminFeeType", curr.adminFeeType),
                        adminFeeValue = sObj.optDouble("adminFeeValue", curr.adminFeeValue),
                        webPortalBaseUrl = sObj.optString("webPortalBaseUrl", curr.webPortalBaseUrl)
                    )
                )
            }

            // Insert Products
            val prodArr = root.getJSONArray("products")
            for (i in 0 until prodArr.length()) {
                val o = prodArr.getJSONObject(i)
                dao.insertProduct(
                    Product(
                        id = o.getLong("id"),
                        sellerId = o.getLong("sellerId"),
                        name = o.getString("name"),
                        category = o.optString("category", "Makanan"),
                        unit = o.optString("unit", "pcs"),
                        sellingPrice = o.getDouble("sellingPrice"),
                        sellerShare = o.getDouble("sellerShare"),
                        adminProfitPerUnit = o.optDouble("adminProfitPerUnit", o.getDouble("sellingPrice") - o.getDouble("sellerShare")),
                        isActive = o.optBoolean("isActive", true)
                    )
                )
            }

            // Insert Stock Lots
            if (root.has("stockLots")) {
                val lotArr = root.getJSONArray("stockLots")
                for (i in 0 until lotArr.length()) {
                    val o = lotArr.getJSONObject(i)
                    dao.insertStockLot(
                        StockLot(
                            id = o.getLong("id"),
                            productId = o.getLong("productId"),
                            sellerId = o.getLong("sellerId"),
                            initialQty = o.getInt("initialQty"),
                            currentQty = o.getInt("currentQty"),
                            unit = o.optString("unit", "pcs"),
                            sellingPrice = o.getDouble("sellingPrice"),
                            sellerShare = o.getDouble("sellerShare"),
                            notes = o.optString("notes", ""),
                            depositDate = o.optLong("depositDate", System.currentTimeMillis())
                        )
                    )
                }
            }

            // Insert Transactions & Items
            if (root.has("transactions")) {
                val trxArr = root.getJSONArray("transactions")
                for (i in 0 until trxArr.length()) {
                    val o = trxArr.getJSONObject(i)
                    dao.insertTransaction(
                        LapakTransaction(
                            id = o.getLong("id"),
                            transactionNumber = o.getString("transactionNumber"),
                            timestamp = o.getLong("timestamp"),
                            totalAmount = o.getDouble("totalAmount"),
                            totalItemsCount = o.getInt("totalItemsCount"),
                            cashReceived = o.getDouble("cashReceived"),
                            changeGiven = o.getDouble("changeGiven"),
                            paymentMethod = o.optString("paymentMethod", "Tunai"),
                            totalAdminProfit = o.getDouble("totalAdminProfit"),
                            totalSellerShare = o.getDouble("totalSellerShare"),
                            isCancelled = o.optBoolean("isCancelled", false),
                            cancellationReason = if (o.isNull("cancellationReason")) null else o.optString("cancellationReason")
                        )
                    )
                }
            }

            if (root.has("transactionItems")) {
                val itemArr = root.getJSONArray("transactionItems")
                val itemList = mutableListOf<TransactionItem>()
                for (i in 0 until itemArr.length()) {
                    val o = itemArr.getJSONObject(i)
                    itemList.add(
                        TransactionItem(
                            id = o.getLong("id"),
                            transactionId = o.getLong("transactionId"),
                            productId = o.getLong("productId"),
                            sellerId = o.getLong("sellerId"),
                            productName = o.getString("productName"),
                            sellerName = o.getString("sellerName"),
                            unit = o.optString("unit", "pcs"),
                            unitPrice = o.getDouble("unitPrice"),
                            sellerSharePerUnit = o.getDouble("sellerSharePerUnit"),
                            adminProfitPerUnit = o.getDouble("adminProfitPerUnit"),
                            quantity = o.getInt("quantity"),
                            subtotal = o.getDouble("subtotal"),
                            totalSellerShare = o.getDouble("totalSellerShare"),
                            totalAdminProfit = o.getDouble("totalAdminProfit"),
                            isPaidToVendor = o.optBoolean("isPaidToVendor", false),
                            paymentBatchId = if (o.isNull("paymentBatchId")) null else o.optString("paymentBatchId").ifBlank { null }
                        )
                    )
                }
                dao.insertTransactionItems(itemList)
            }

            // Insert Payments
            if (root.has("sellerPayments")) {
                val payArr = root.getJSONArray("sellerPayments")
                for (i in 0 until payArr.length()) {
                    val o = payArr.getJSONObject(i)
                    dao.insertPayment(
                        SellerPayment(
                            id = o.getLong("id"),
                            sellerId = o.getLong("sellerId"),
                            paymentDate = o.getLong("paymentDate"),
                            amount = o.getDouble("amount"),
                            notes = o.optString("notes", ""),
                            paymentMethod = o.optString("paymentMethod", "Tunai"),
                            paymentBatchId = if (o.isNull("paymentBatchId")) null else o.optString("paymentBatchId").ifBlank { null }
                        )
                    )
                }
            }

            // Insert Operating Expenses
            if (root.has("operatingExpenses")) {
                val expArr = root.getJSONArray("operatingExpenses")
                for (i in 0 until expArr.length()) {
                    val o = expArr.getJSONObject(i)
                    dao.insertExpense(
                        OperatingExpense(
                            id = o.getLong("id"),
                            title = o.getString("title"),
                            amount = o.getDouble("amount"),
                            expenseDate = o.optLong("expenseDate", System.currentTimeMillis()),
                            notes = o.optString("notes", "")
                        )
                    )
                }
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Cloud Financial Sync Snapshot & Cross-Device Merge
    suspend fun getFinancialSyncSnapshot(): LocalFinancialSyncSnapshot = withContext(Dispatchers.IO) {
        val sellers = dao.getAllSellersDirect()
        val transactions = dao.getAllTransactionsDirect().sortedBy { it.timestamp }
        val itemsByTrx = dao.getAllTransactionItemsDirect().groupBy { it.transactionId }
        val expenses = dao.getAllOperatingExpensesDirect().sortedBy { it.expenseDate }
        val payments = dao.getAllSellerPaymentsDirect().sortedBy { it.paymentDate }
        LocalFinancialSyncSnapshot(
            sellers = sellers,
            transactions = transactions,
            itemsByTransactionId = itemsByTrx,
            expenses = expenses,
            payments = payments
        )
    }

    private val cloudMergeMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Real-time 2-HP merge for sellers, products, and live consignment stock from `users/{uid}/vendors`.
     * Skips self-echo writes from `currentDeviceId` when the local device already holds the same state,
     * and synchronizes sellers, product metadata, and target stock quantities cleanly onto the companion phone.
     */
    suspend fun mergeCloudVendorsCatalog(
        vendors: List<com.example.data.firebase.CloudVendorCatalogRecord>,
        currentDeviceId: String,
        ignoreSourceDeviceCheck: Boolean = false,
        authoritativeCloudProductIds: Set<String> = emptySet(),
        ignoredVendorCodes: Set<String> = emptySet(),
        ignoredSellerNames: Set<String> = emptySet()
    ): Int = withContext(Dispatchers.IO) {
        cloudMergeMutex.lock()
        try {
            var updatedCount = 0
            val existingSellers = dao.getAllSellersDirect().toMutableList()
            val sellerByCode = existingSellers
                .filter { it.vendorCode.isNotBlank() }
                .associateBy { it.vendorCode.trim().uppercase() }
                .toMutableMap()
            val sellerByName = existingSellers
                .associateBy { it.name.trim().lowercase() }
                .toMutableMap()

            for (cv in vendors) {
                val cleanCode = cv.vendorCode.trim().uppercase()
                val normName = cv.sellerName.trim().lowercase()
                // Skip locally-deleted (tombstoned) sellers so stale cloud docs never resurrect them
                if (cleanCode in ignoredVendorCodes || (normName.isNotEmpty() && normName in ignoredSellerNames)) {
                    continue
                }
                val parsedStatus = runCatching { SellerStatus.valueOf(cv.sellerStatus.uppercase()) }
                    .getOrDefault(SellerStatus.AKTIF)

                val matchedSeller = sellerByCode[cleanCode] ?: sellerByName[normName]
                // Only skip self-echo when this vendor already exists locally; always restore missing vendors
                // (e.g. after app update, legacy cache cleanup, or re-login on the same phone).
                if (!ignoreSourceDeviceCheck && matchedSeller != null &&
                    cv.sourceDeviceId.isNotBlank() && cv.sourceDeviceId == currentDeviceId
                ) {
                    continue
                }
                val targetSeller = if (matchedSeller == null) {
                    val created = Seller(
                        name = cv.sellerName,
                        whatsappNumber = cv.whatsappNumber,
                        address = cv.address,
                        notes = cv.notes,
                        status = parsedStatus,
                        vendorCode = cleanCode,
                        writeToken = cv.writeToken.takeIf { VendorCodeGenerator.isValidWriteToken(it) }
                            ?: VendorCodeGenerator.generateWriteToken(),
                        customAdminFeeType = cv.customAdminFeeType,
                        customAdminFeeValue = cv.customAdminFeeValue
                    )
                    val newId = dao.insertSeller(created)
                    val saved = created.copy(id = newId)
                    sellerByCode[cleanCode] = saved
                    sellerByName[saved.name.trim().lowercase()] = saved
                    updatedCount++
                    saved
                } else {
                    val needsUpdate = matchedSeller.name != cv.sellerName ||
                        matchedSeller.whatsappNumber != cv.whatsappNumber ||
                        matchedSeller.address != cv.address ||
                        matchedSeller.notes != cv.notes ||
                        matchedSeller.status != parsedStatus ||
                        matchedSeller.vendorCode != cleanCode ||
                        (cv.writeToken.isNotBlank() && matchedSeller.writeToken != cv.writeToken) ||
                        matchedSeller.customAdminFeeType != cv.customAdminFeeType ||
                        matchedSeller.customAdminFeeValue != cv.customAdminFeeValue
                    if (needsUpdate) {
                        val updated = matchedSeller.copy(
                            name = cv.sellerName,
                            whatsappNumber = cv.whatsappNumber,
                            address = cv.address,
                            notes = cv.notes,
                            status = parsedStatus,
                            vendorCode = cleanCode,
                            writeToken = cv.writeToken.takeIf { VendorCodeGenerator.isValidWriteToken(it) }
                                ?: matchedSeller.writeToken,
                            customAdminFeeType = cv.customAdminFeeType,
                            customAdminFeeValue = cv.customAdminFeeValue
                        )
                        dao.updateSeller(updated)
                        if (matchedSeller.name != updated.name) {
                            dao.updateSellerNameInTransactionItems(updated.id, updated.name)
                        }
                        sellerByCode[cleanCode] = updated
                        sellerByName[updated.name.trim().lowercase()] = updated
                        updatedCount++
                        updated
                    } else {
                        matchedSeller
                    }
                }

                // Sync products & live stock levels for this seller (match by localProductId first to support renames without duplicates!)
                val sellerLocalProducts = dao.getProductsBySellerDirect(targetSeller.id)
                val existingProductsById = sellerLocalProducts.associateBy { it.id }.toMutableMap()
                val existingProductsByName = sellerLocalProducts
                    .associateBy { it.name.trim().lowercase() }
                    .toMutableMap()

                for (cp in cv.products) {
                    val normName = cp.name.trim().lowercase()
                    val existingProd = (if (cp.localProductId > 0L) existingProductsById[cp.localProductId] else null)
                        ?: existingProductsByName[normName]
                    val targetProd = if (existingProd == null) {
                        val newProd = Product(
                            sellerId = targetSeller.id,
                            name = cp.name,
                            category = cp.category,
                            unit = cp.unit,
                            sellingPrice = cp.sellingPrice,
                            sellerShare = cp.sellerShare,
                            adminProfitPerUnit = cp.adminProfitPerUnit,
                            isActive = cp.isActive
                        )
                        val newProdId = dao.insertProduct(newProd)
                        val savedProd = newProd.copy(id = newProdId)
                        existingProductsById[savedProd.id] = savedProd
                        existingProductsByName[normName] = savedProd
                        updatedCount++
                        savedProd
                    } else {
                        val prodChanged = existingProd.name != cp.name ||
                            existingProd.category != cp.category ||
                            existingProd.unit != cp.unit ||
                            existingProd.sellingPrice != cp.sellingPrice ||
                            existingProd.sellerShare != cp.sellerShare ||
                            existingProd.adminProfitPerUnit != cp.adminProfitPerUnit ||
                            existingProd.isActive != cp.isActive
                        if (prodChanged) {
                            val oldNormName = existingProd.name.trim().lowercase()
                            val updatedProd = existingProd.copy(
                                name = cp.name,
                                category = cp.category,
                                unit = cp.unit,
                                sellingPrice = cp.sellingPrice,
                                sellerShare = cp.sellerShare,
                                adminProfitPerUnit = cp.adminProfitPerUnit,
                                isActive = cp.isActive
                            )
                            dao.updateProduct(updatedProd)
                            // Keep active stock lots aligned with cloud price/share/unit updates
                            val activeLotsForProd = dao.getActiveStockLotsForProduct(updatedProd.id)
                            for (lot in activeLotsForProd) {
                                if (lot.sellingPrice != updatedProd.sellingPrice ||
                                    lot.sellerShare != updatedProd.sellerShare ||
                                    lot.unit != updatedProd.unit
                                ) {
                                    dao.updateStockLot(
                                        lot.copy(
                                            unit = updatedProd.unit,
                                            sellingPrice = updatedProd.sellingPrice,
                                            sellerShare = updatedProd.sellerShare
                                        )
                                    )
                                }
                            }
                            if (existingProd.name != updatedProd.name || existingProd.unit != updatedProd.unit) {
                                dao.updateProductMetadataInTransactionItems(updatedProd.id, updatedProd.name, updatedProd.unit)
                            }
                            existingProductsById[updatedProd.id] = updatedProd
                            if (oldNormName != normName) {
                                existingProductsByName.remove(oldNormName)
                            }
                            existingProductsByName[normName] = updatedProd
                            updatedCount++
                            updatedProd
                        } else {
                            existingProd
                        }
                    }

                    // Reconcile live stock quantity ONLY if this product is not already governed
                    // by the authoritative `owners/{ownerUid}/products/{productId}` real-time stream.
                    val cloudProdId = com.example.data.firebase.VendorSyncRepository.buildCloudProductId(cleanCode, targetProd.id)
                    if (cloudProdId !in authoritativeCloudProductIds) {
                        val currentLocalStock = dao.getProductTotalStock(targetProd.id)
                        val targetStock = cp.currentStock.coerceAtLeast(0)
                        if (currentLocalStock != targetStock) {
                            reconcileSingleProductLocalStockLocked(
                                product = targetProd,
                                sellerId = targetSeller.id,
                                targetStock = targetStock,
                                lotNote = "Sinkronisasi real-time antar HP"
                            )
                            updatedCount++
                        }
                    }
                }
            }
            updatedCount
        } finally {
            cloudMergeMutex.unlock()
        }
    }

    private suspend fun reconcileSingleProductLocalStockLocked(
        product: Product,
        sellerId: Long,
        targetStock: Int,
        lotNote: String
    ): Boolean {
        val safeTarget = targetStock.coerceAtLeast(0)
        val currentLocalStock = dao.getProductTotalStock(product.id)
        if (currentLocalStock == safeTarget) return false
        val activeLots = dao.getActiveStockLotsForProduct(product.id)
        if (safeTarget == 0) {
            for (lot in activeLots) {
                dao.updateStockLot(lot.copy(currentQty = 0))
            }
        } else if (safeTarget > currentLocalStock) {
            val diff = safeTarget - currentLocalStock
            dao.insertStockLot(
                StockLot(
                    productId = product.id,
                    sellerId = sellerId,
                    initialQty = diff,
                    currentQty = diff,
                    unit = product.unit,
                    sellingPrice = product.sellingPrice,
                    sellerShare = product.sellerShare,
                    notes = lotNote
                )
            )
        } else {
            var toDeduct = currentLocalStock - safeTarget
            for (lot in activeLots) {
                if (toDeduct <= 0) break
                val take = minOf(lot.currentQty, toDeduct)
                dao.updateStockLot(lot.copy(currentQty = (lot.currentQty - take).coerceAtLeast(0)))
                toDeduct -= take
            }
        }
        return true
    }

    /**
     * Reconciles local Room stock lots directly from the authoritative Cloud Firestore
     * `owners/{ownerUid}/products/{productId}` real-time snapshots so supplier Web Portal
     * atomic increments and cashier atomic decrements are always reflected accurately.
     */
    suspend fun reconcileOwnerProductStocksFromCloud(
        cloudProducts: List<com.example.data.firebase.CloudOwnerProductRecord>
    ): Int = withContext(Dispatchers.IO) {
        if (cloudProducts.isEmpty()) return@withContext 0
        cloudMergeMutex.lock()
        try {
            var updatedCount = 0
            val sellers = dao.getAllSellersDirect()
            val sellerByCode = sellers
                .filter { it.vendorCode.isNotBlank() }
                .associateBy { it.vendorCode.trim().uppercase() }
            val productsBySellerId = dao.getAllProductsDirect().groupBy { it.sellerId }

            for (cp in cloudProducts) {
                val cleanCode = cp.vendorCode.trim().uppercase()
                val seller = sellerByCode[cleanCode] ?: continue
                val sellerProducts = productsBySellerId[seller.id].orEmpty()
                val targetProd = (if (cp.localProductId > 0L) sellerProducts.firstOrNull { it.id == cp.localProductId } else null)
                    ?: sellerProducts.firstOrNull { it.name.trim().equals(cp.name.trim(), ignoreCase = true) }
                    ?: continue

                val changed = reconcileSingleProductLocalStockLocked(
                    product = targetProd,
                    sellerId = seller.id,
                    targetStock = cp.stock.coerceAtLeast(0),
                    lotNote = "Sinkronisasi stok real-time server"
                )
                if (changed) updatedCount++
            }
            updatedCount
        } finally {
            cloudMergeMutex.unlock()
        }
    }

    /**
     * Emergency Stock Recovery from Web Supplier History:
     * Reads all supplier stock deposits in the active operational cycle from `supplier_logs`
     * (plus legacy non-atomic `lapak_vendor_submissions` for backward compatibility), subtracts
     * total sold quantities from active cashier transactions in the same cycle, and updates
     * each product's stock to the recovered value.
     */
    suspend fun computeAndApplyWebSupplierStockRecovery(
        supplierLogs: List<com.example.data.firebase.CloudSupplierLogRecord>,
        vendorSubmissions: List<com.example.data.firebase.VendorSubmissionRemote>
    ): WebStockRecoveryResult = withContext(Dispatchers.IO) {
        cloudMergeMutex.lock()
        try {
            val settings = dao.getAppSettings() ?: AppSettings()
            val archives = dao.getAllDailyClosingArchivesDirect()
            val nowMillis = System.currentTimeMillis()
            val cycleStartMillis = computeCurrentCycleStartMillis(settings, archives, nowMillis)
            val cutoffHour = settings.autoResetHour.coerceIn(0, 23)
            val activeCycleDate = OperationalCycleHelper.getOperationalCycleDate(cutoffHour, nowMillis)
            val (activeBoundsStart, _) = OperationalCycleHelper.operationalCycleBoundsWib(activeCycleDate, cutoffHour)
            val hasClosedCurrentCycle = cycleStartMillis > activeBoundsStart

            val sellers = dao.getAllSellersDirect()
            val sellerByCode = sellers
                .filter { it.vendorCode.isNotBlank() }
                .associateBy { it.vendorCode.trim().uppercase() }
            val allProducts = dao.getAllProductsDirect()
            val productsBySellerId = allProducts.groupBy { it.sellerId }
            val productById = allProducts.associateBy { it.id }

            // Aggregate total supplied qty per local product ID for the active cycle
            val suppliedByProductId = mutableMapOf<Long, Int>()
            val seenLogIds = mutableSetOf<String>()

            fun resolveLocalProduct(vendorCode: String, localProductId: Long, productName: String): Product? {
                val seller = sellerByCode[vendorCode.trim().uppercase()] ?: return null
                val list = productsBySellerId[seller.id].orEmpty()
                return (if (localProductId > 0L) list.firstOrNull { it.id == localProductId } else null)
                    ?: list.firstOrNull { productName.isNotBlank() && it.name.trim().equals(productName.trim(), ignoreCase = true) }
            }

            // 1. Primary source: immutable `supplier_logs`
            for (log in supplierLogs) {
                if (!seenLogIds.add(log.logId)) continue
                val inActiveCycle = if (hasClosedCurrentCycle) {
                    log.timestampMillis >= cycleStartMillis
                } else {
                    log.timestampMillis >= cycleStartMillis ||
                        (log.cycleDate.isNotBlank() && log.cycleDate == activeCycleDate)
                }
                if (!inActiveCycle || log.qty <= 0) continue
                val prod = resolveLocalProduct(log.vendorCode, log.localProductId, log.productName) ?: continue
                suppliedByProductId[prod.id] = (suppliedByProductId[prod.id] ?: 0) + log.qty
            }

            // 2. Backward-compatible fallback: `lapak_vendor_submissions` in active cycle
            //    - Include `newProducts` initialStock (always created via submission)
            //    - Include `stockAdditions` ONLY if their deliveryId was NOT already counted from `supplier_logs`
            for (sub in vendorSubmissions) {
                if (sub.status == "REJECTED") continue
                if (sub.createdAtMillis < cycleStartMillis) continue

                for (np in sub.newProducts) {
                    if (np.initialStock <= 0) continue
                    val prod = resolveLocalProduct(sub.vendorCode, 0L, np.name) ?: continue
                    val newKey = np.clientItemId.trim().ifBlank { "new_${sub.submissionId}_${np.name.trim().lowercase()}" }
                    if (seenLogIds.add(newKey)) {
                        suppliedByProductId[prod.id] = (suppliedByProductId[prod.id] ?: 0) + np.initialStock
                    }
                }
                for (sa in sub.stockAdditions) {
                    if (sa.addedQty <= 0) continue
                    val deliveryKey = sa.deliveryId.trim().ifBlank { "log_${sub.submissionId}_${sa.localProductId}" }
                    if (!seenLogIds.add(deliveryKey)) continue
                    if (!sub.stockAppliedAtomically) {
                        val prod = resolveLocalProduct(sub.vendorCode, sa.localProductId, sa.productName) ?: continue
                        suppliedByProductId[prod.id] = (suppliedByProductId[prod.id] ?: 0) + sa.addedQty
                    }
                }
            }

            // 3. Offline-resilient fallback: Room `processed_web_deliveries` in active cycle not in cloud logs
            val localWebDeliveries = dao.getProcessedWebDeliveriesSince(cycleStartMillis)
            for (wd in localWebDeliveries) {
                if (wd.qty <= 0) continue
                if (!seenLogIds.add(wd.deliveryKey)) continue
                val prod = resolveLocalProduct(wd.vendorCode, wd.productId, wd.productName) ?: continue
                suppliedByProductId[prod.id] = (suppliedByProductId[prod.id] ?: 0) + wd.qty
            }

            if (suppliedByProductId.isEmpty()) {
                return@withContext WebStockRecoveryResult(
                    restoredProductsCount = 0,
                    totalSuppliedQty = 0,
                    totalSoldQty = 0,
                    totalRecoveredStock = 0,
                    recoveredItems = emptyList()
                )
            }

            // 3. Aggregate valid sold qty per product from active cashier transactions in this cycle
            val activeTrxIds = dao.getAllTransactionsDirect()
                .filter { !it.isCancelled && it.timestamp >= cycleStartMillis }
                .map { it.id }
                .toSet()
            val allTxItems = dao.getAllTransactionItemsDirect()
                .filter { it.transactionId in activeTrxIds }

            val soldByProductId = mutableMapOf<Long, Int>()
            for ((prodId, _) in suppliedByProductId) {
                val prod = productById[prodId] ?: continue
                val soldQty = allTxItems
                    .filter { matchesProduct(it, prod) }
                    .sumOf { it.quantity.coerceAtLeast(0) }
                soldByProductId[prodId] = soldQty
            }

            // 4. Recompute & apply recovered stock locally for every product in the active cycle
            val sellerById = sellers.associateBy { it.id }
            val recoveredItems = mutableListOf<WebStockRecoveryItem>()
            var totalSupplied = 0
            var totalSold = 0
            var totalRecovered = 0

            for ((prodId, suppliedQty) in suppliedByProductId) {
                val prod = productById[prodId] ?: continue
                val seller = sellerById[prod.sellerId] ?: continue
                val soldQty = soldByProductId[prodId] ?: 0
                val recoveredStock = (suppliedQty - soldQty).coerceAtLeast(0)
                val previousStock = dao.getProductTotalStock(prod.id)

                reconcileSingleProductLocalStockLocked(
                    product = prod,
                    sellerId = seller.id,
                    targetStock = recoveredStock,
                    lotNote = "Pemulihan Stok dari Riwayat Web Supplier (Setor: $suppliedQty, Terjual: $soldQty)"
                )

                if (previousStock != recoveredStock) {
                    dao.insertMovement(
                        StockMovement(
                            productId = prod.id,
                            sellerId = seller.id,
                            type = StockMovementType.KOREKSI,
                            quantityChange = recoveredStock - previousStock,
                            finalStock = recoveredStock,
                            reasonOrNote = "Pemulihan Stok Web Supplier (Setor: $suppliedQty, Terjual: $soldQty → Sisa: $recoveredStock)"
                        )
                    )
                }

                recoveredItems.add(
                    WebStockRecoveryItem(
                        seller = seller,
                        product = prod,
                        suppliedQty = suppliedQty,
                        soldQty = soldQty,
                        previousStock = previousStock,
                        recoveredStock = recoveredStock
                    )
                )
                totalSupplied += suppliedQty
                totalSold += soldQty
                totalRecovered += recoveredStock
            }

            WebStockRecoveryResult(
                restoredProductsCount = recoveredItems.size,
                totalSuppliedQty = totalSupplied,
                totalSoldQty = totalSold,
                totalRecoveredStock = totalRecovered,
                recoveredItems = recoveredItems
            )
        } finally {
            cloudMergeMutex.unlock()
        }
    }

    suspend fun mergeCloudTransactions(
        transactions: List<com.example.data.firebase.CloudTransactionRecord>,
        ignoredVendorCodes: Set<String> = emptySet(),
        ignoredSellerNames: Set<String> = emptySet(),
        ignoredTransactionNumbers: Set<String> = emptySet()
    ): Int = mergeCloudFinancialData(
        bundle = com.example.data.firebase.CloudFinancialBundle(
            transactions = transactions,
            expenses = emptyList(),
            settlements = emptyList()
        ),
        ignoredVendorCodes = ignoredVendorCodes,
        ignoredSellerNames = ignoredSellerNames,
        ignoredTransactionNumbers = ignoredTransactionNumbers
    )

    suspend fun mergeCloudExpenses(
        expenses: List<com.example.data.firebase.CloudExpenseRecord>
    ): Int = mergeCloudFinancialData(
        com.example.data.firebase.CloudFinancialBundle(
            transactions = emptyList(),
            expenses = expenses,
            settlements = emptyList()
        )
    )

    suspend fun mergeCloudSettlements(
        settlements: List<com.example.data.firebase.CloudSettlementRecord>,
        ignoredVendorCodes: Set<String> = emptySet(),
        ignoredSellerNames: Set<String> = emptySet()
    ): Int = mergeCloudFinancialData(
        bundle = com.example.data.firebase.CloudFinancialBundle(
            transactions = emptyList(),
            expenses = emptyList(),
            settlements = settlements
        ),
        ignoredVendorCodes = ignoredVendorCodes,
        ignoredSellerNames = ignoredSellerNames
    )

    /**
     * Merges financial records pulled from Firebase Firestore into local Room DB without duplicating
     * existing records. Skips tombstoned (locally deleted) sellers and transactions so stale cloud
     * docs can never resurrect deleted suppliers or unpaid balances.
     */
    suspend fun mergeCloudFinancialData(
        bundle: com.example.data.firebase.CloudFinancialBundle,
        ignoredVendorCodes: Set<String> = emptySet(),
        ignoredSellerNames: Set<String> = emptySet(),
        ignoredTransactionNumbers: Set<String> = emptySet()
    ): Int = withContext(Dispatchers.IO) {
        cloudMergeMutex.lock()
        try {
            var importedCount = 0

            val sellers = dao.getAllSellersDirect().toMutableList()
            val sellerByCode = sellers.filter { it.vendorCode.isNotBlank() }
                .associateBy { it.vendorCode.trim().uppercase() }
                .toMutableMap()
            val sellerByName = sellers.associateBy { it.name.trim().lowercase() }.toMutableMap()

            suspend fun resolveOrCreateSellerId(sellerName: String, vendorCode: String = ""): Long? {
                val cleanCode = vendorCode.trim().uppercase()
                if (cleanCode.isNotBlank()) {
                    sellerByCode[cleanCode]?.let { return it.id }
                    if (cleanCode in ignoredVendorCodes) return null
                }
                val cleanName = sellerName.trim().ifEmpty { "Penyetor" }
                val normName = cleanName.lowercase()
                sellerByName[normName]?.let { return it.id }
                if (normName in ignoredSellerNames) return null

                val newSeller = Seller(
                    name = cleanName,
                    whatsappNumber = "",
                    status = SellerStatus.AKTIF,
                    vendorCode = cleanCode.takeIf { VendorCodeGenerator.isValidVendorCode(it) }
                        ?: VendorCodeGenerator.generateVendorCode(),
                    writeToken = VendorCodeGenerator.generateWriteToken()
                )
                val newId = dao.insertSeller(newSeller)
                val saved = newSeller.copy(id = newId)
                sellers.add(saved)
                sellerByCode[saved.vendorCode.uppercase()] = saved
                sellerByName[normName] = saved
                return newId
            }

            // 1. Merge Transactions chronologically
            val allLocalProducts = dao.getAllProductsDirect()
            val productIdBySellerAndName = allLocalProducts.associate {
                (it.sellerId to it.name.trim().lowercase()) to it.id
            }

            val existingTrxByNumber = dao.getAllTransactionsDirect()
                .associateBy { it.transactionNumber.trim() }
                .toMutableMap()

            for (cloudTrx in bundle.transactions.sortedBy { it.timestampMillis }) {
                val cleanTrxNum = cloudTrx.transactionNumber.trim()
                if (cleanTrxNum in ignoredTransactionNumbers) continue
                val existing = existingTrxByNumber[cleanTrxNum]
                if (existing == null) {
                    val resolvedItemsWithSeller = cloudTrx.items.mapNotNull { ci ->
                        val resolvedSellerId = resolveOrCreateSellerId(ci.sellerName) ?: return@mapNotNull null
                        ci to resolvedSellerId
                    }
                    // If every item belonged to deleted/tombstoned sellers, skip inserting the ghost transaction
                    if (cloudTrx.items.isNotEmpty() && resolvedItemsWithSeller.isEmpty()) continue
                    val insertedTrxId = dao.insertTransaction(
                        LapakTransaction(
                            transactionNumber = cloudTrx.transactionNumber,
                            timestamp = cloudTrx.timestampMillis,
                            totalAmount = cloudTrx.totalAmount,
                            totalItemsCount = cloudTrx.totalItemsCount,
                            cashReceived = cloudTrx.cashReceived,
                            changeGiven = cloudTrx.changeGiven,
                            paymentMethod = cloudTrx.paymentMethod,
                            totalAdminProfit = cloudTrx.totalAdminProfit,
                            totalSellerShare = cloudTrx.totalSellerShare,
                            isCancelled = cloudTrx.cancelled,
                            cancellationReason = cloudTrx.cancellationReason.ifBlank { null }
                        )
                    )
                    if (resolvedItemsWithSeller.isNotEmpty()) {
                        val localItems = resolvedItemsWithSeller.map { (ci, resolvedSellerId) ->
                            val resolvedProductId = productIdBySellerAndName[
                                resolvedSellerId to ci.productName.trim().lowercase()
                            ] ?: 0L
                            TransactionItem(
                                transactionId = insertedTrxId,
                                productId = resolvedProductId,
                                sellerId = resolvedSellerId,
                                stockLotId = 0L,
                                productName = ci.productName,
                                sellerName = ci.sellerName,
                                unit = ci.unit,
                                unitPrice = ci.unitPrice,
                                sellerSharePerUnit = ci.sellerSharePerUnit,
                                adminProfitPerUnit = ci.adminProfitPerUnit,
                                quantity = ci.quantity,
                                subtotal = ci.subtotal,
                                totalSellerShare = ci.totalSellerShare,
                                totalAdminProfit = ci.totalAdminProfit,
                                isPaidToVendor = ci.isPaidToVendor,
                                paymentBatchId = ci.paymentBatchId
                            )
                        }
                        dao.insertTransactionItems(localItems)
                    }
                    importedCount++
                } else {
                    val trxChanged = (!existing.isCancelled && cloudTrx.cancelled) ||
                        existing.paymentMethod != cloudTrx.paymentMethod ||
                        existing.totalAmount != cloudTrx.totalAmount ||
                        existing.totalItemsCount != cloudTrx.totalItemsCount ||
                        existing.cashReceived != cloudTrx.cashReceived ||
                        existing.changeGiven != cloudTrx.changeGiven ||
                        existing.totalAdminProfit != cloudTrx.totalAdminProfit ||
                        existing.totalSellerShare != cloudTrx.totalSellerShare
                    if (trxChanged) {
                        dao.updateTransaction(
                            existing.copy(
                                isCancelled = existing.isCancelled || cloudTrx.cancelled,
                                cancellationReason = cloudTrx.cancellationReason.ifBlank { existing.cancellationReason },
                                paymentMethod = cloudTrx.paymentMethod,
                                totalAmount = cloudTrx.totalAmount,
                                totalItemsCount = cloudTrx.totalItemsCount,
                                cashReceived = cloudTrx.cashReceived,
                                changeGiven = cloudTrx.changeGiven,
                                totalAdminProfit = cloudTrx.totalAdminProfit,
                                totalSellerShare = cloudTrx.totalSellerShare
                            )
                        )
                        importedCount++
                    }

                    // Propagate cloud item edits (quantity, payment status, name, removals) in-place
                    if (cloudTrx.items.isNotEmpty()) {
                        val localItems = dao.getItemsForTransaction(existing.id)
                        val updatedItems = mutableListOf<TransactionItem>()
                        val matchedCloudIndices = mutableSetOf<Int>()
                        for (localItem in localItems) {
                            val matchIdx = cloudTrx.items.indexOfFirst { ci ->
                                (ci.productId > 0L && ci.productId == localItem.productId) ||
                                    (ci.productName.trim().equals(localItem.productName.trim(), ignoreCase = true) &&
                                        ci.sellerName.trim().equals(localItem.sellerName.trim(), ignoreCase = true))
                            }
                            if (matchIdx < 0) {
                                // Item was removed during an edit on companion device
                                dao.deleteTransactionItem(localItem)
                                importedCount++
                                continue
                            }
                            matchedCloudIndices.add(matchIdx)
                            val matchingCloud = cloudTrx.items[matchIdx]
                            val paidChanged = !localItem.isPaidToVendor && matchingCloud.isPaidToVendor
                            val batchChanged = localItem.paymentBatchId.isNullOrBlank() && !matchingCloud.paymentBatchId.isNullOrBlank()
                            val qtyChanged = localItem.quantity != matchingCloud.quantity && matchingCloud.quantity > 0
                            val metaChanged = localItem.productName != matchingCloud.productName ||
                                localItem.sellerName != matchingCloud.sellerName ||
                                localItem.unit != matchingCloud.unit
                            if (paidChanged || batchChanged || qtyChanged || metaChanged) {
                                updatedItems.add(
                                    localItem.copy(
                                        productName = matchingCloud.productName,
                                        sellerName = matchingCloud.sellerName,
                                        unit = matchingCloud.unit,
                                        quantity = if (qtyChanged) matchingCloud.quantity else localItem.quantity,
                                        subtotal = if (qtyChanged) matchingCloud.subtotal else localItem.subtotal,
                                        totalSellerShare = if (qtyChanged) matchingCloud.totalSellerShare else localItem.totalSellerShare,
                                        totalAdminProfit = if (qtyChanged) matchingCloud.totalAdminProfit else localItem.totalAdminProfit,
                                        isPaidToVendor = localItem.isPaidToVendor || matchingCloud.isPaidToVendor,
                                        paymentBatchId = localItem.paymentBatchId ?: matchingCloud.paymentBatchId
                                    )
                                )
                            }
                        }
                        if (updatedItems.isNotEmpty()) {
                            dao.updateTransactionItems(updatedItems)
                            importedCount++
                        }
                        val newCloudItems = cloudTrx.items.mapIndexedNotNull { idx, ci ->
                            if (idx in matchedCloudIndices) return@mapIndexedNotNull null
                            val resolvedSellerId = resolveOrCreateSellerId(ci.sellerName) ?: return@mapIndexedNotNull null
                            val resolvedProductId = ci.productId.takeIf { it > 0L }
                                ?: productIdBySellerAndName[resolvedSellerId to ci.productName.trim().lowercase()]
                                ?: 0L
                            TransactionItem(
                                transactionId = existing.id,
                                productId = resolvedProductId,
                                sellerId = resolvedSellerId,
                                stockLotId = 0L,
                                productName = ci.productName,
                                sellerName = ci.sellerName,
                                unit = ci.unit,
                                unitPrice = ci.unitPrice,
                                sellerSharePerUnit = ci.sellerSharePerUnit,
                                adminProfitPerUnit = ci.adminProfitPerUnit,
                                quantity = ci.quantity,
                                subtotal = ci.subtotal,
                                totalSellerShare = ci.totalSellerShare,
                                totalAdminProfit = ci.totalAdminProfit,
                                isPaidToVendor = ci.isPaidToVendor,
                                paymentBatchId = ci.paymentBatchId
                            )
                        }
                        if (newCloudItems.isNotEmpty()) {
                            dao.insertTransactionItems(newCloudItems)
                            importedCount++
                        }
                    }
                }
            }

            // 2. Merge Operating Expenses chronologically
            val existingExpenseKeys = dao.getAllOperatingExpensesDirect()
                .map { "${it.expenseDate}|${it.title.trim().lowercase()}|${it.amount.toLong()}" }
                .toMutableSet()

            for (cloudExp in bundle.expenses.sortedBy { it.expenseDateMillis }) {
                val key = "${cloudExp.expenseDateMillis}|${cloudExp.title.trim().lowercase()}|${cloudExp.amount.toLong()}"
                if (existingExpenseKeys.add(key)) {
                    dao.insertExpense(
                        OperatingExpense(
                            title = cloudExp.title,
                            amount = cloudExp.amount,
                            expenseDate = cloudExp.expenseDateMillis,
                            notes = cloudExp.notes
                        )
                    )
                    importedCount++
                }
            }

            // 3. Merge Seller Payout Settlements chronologically
            val existingPaymentKeys = dao.getAllSellerPaymentsDirect()
                .map { "${it.paymentDate}|${it.sellerId}|${it.amount.toLong()}" }
                .toMutableSet()

            for (cloudPay in bundle.settlements.sortedBy { it.paymentDateMillis }) {
                val resolvedSellerId = resolveOrCreateSellerId(cloudPay.sellerName, cloudPay.vendorCode) ?: continue
                val key = "${cloudPay.paymentDateMillis}|$resolvedSellerId|${cloudPay.amount.toLong()}"
                if (existingPaymentKeys.add(key)) {
                    dao.insertPayment(
                        SellerPayment(
                            sellerId = resolvedSellerId,
                            paymentDate = cloudPay.paymentDateMillis,
                            amount = cloudPay.amount,
                            notes = cloudPay.notes,
                            paymentMethod = cloudPay.paymentMethod
                        )
                    )
                    importedCount++
                }
            }

            importedCount
        } finally {
            cloudMergeMutex.unlock()
        }
    }

    // --- DAILY CLOSING ARCHIVES (AUTO & MANUAL TUTUP BUKU) & USER CUSTOMIZATION SETTINGS ---

    val allDailyClosingArchives: Flow<List<DailyClosingArchive>> = dao.getAllDailyClosingArchivesFlow()

    private val dailyClosingMutex = kotlinx.coroutines.sync.Mutex()

    suspend fun getDailyClosingArchiveByDate(closingDate: String): DailyClosingArchive? = withContext(Dispatchers.IO) {
        dao.getDailyClosingArchiveByDate(closingDate)
    }

    suspend fun updateAutoClosingSettings(
        enabled: Boolean,
        hour: Int,
        minute: Int,
        leftoverMode: String
    ): AppSettings = withContext(Dispatchers.IO) {
        val curr = dao.getAppSettings() ?: AppSettings()
        val safeMode = when (leftoverMode.uppercase()) {
            AutoClosingLeftoverMode.CARRY_OVER -> AutoClosingLeftoverMode.CARRY_OVER
            else -> AutoClosingLeftoverMode.RESET_ZERO
        }
        val updated = curr.copy(
            autoClosingEnabled = enabled,
            autoClosingHour = hour.coerceIn(0, 23),
            autoClosingMinute = minute.coerceIn(0, 59),
            autoClosingLeftoverMode = safeMode,
            autoResetStockEnabled = if (enabled) false else curr.autoResetStockEnabled
        )
        dao.insertOrUpdateAppSettings(updated)
        updated
    }

    suspend fun updateCashierVisibilitySettings(
        showOmzet: Boolean,
        showProfit: Boolean,
        showExpenses: Boolean
    ): AppSettings = withContext(Dispatchers.IO) {
        val curr = dao.getAppSettings() ?: AppSettings()
        val updated = curr.copy(
            cashierShowOmzet = showOmzet,
            cashierShowProfit = showProfit,
            cashierShowExpenses = showExpenses
        )
        dao.insertOrUpdateAppSettings(updated)
        updated
    }

    suspend fun updatePrinterSettings(
        printerName: String,
        printerAddress: String,
        paperSize: String
    ): AppSettings = withContext(Dispatchers.IO) {
        val curr = dao.getAppSettings() ?: AppSettings()
        val safePaper = when (paperSize.uppercase()) {
            PrinterPaperSize.MM_80 -> PrinterPaperSize.MM_80
            PrinterPaperSize.A4 -> PrinterPaperSize.A4
            else -> PrinterPaperSize.MM_58
        }
        val updated = curr.copy(
            printerName = printerName.trim(),
            printerAddress = printerAddress.trim(),
            printerPaperSize = safePaper
        )
        dao.insertOrUpdateAppSettings(updated)
        updated
    }

    suspend fun applyCloudUserSettings(
        cloud: com.example.data.firebase.CloudUserSettingsDoc
    ): AppSettings = withContext(Dispatchers.IO) {
        val curr = dao.getAppSettings() ?: AppSettings()
        val mergedLastClosed = listOf(curr.lastClosedDate, cloud.lastClosedDate.orEmpty())
            .filter { it.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) }
            .maxOrNull()
            .orEmpty()
        val updated = curr.copy(
            autoClosingEnabled = cloud.autoClosingEnabled ?: curr.autoClosingEnabled,
            autoClosingHour = cloud.autoClosingHour?.coerceIn(0, 23) ?: curr.autoClosingHour,
            autoClosingMinute = cloud.autoClosingMinute?.coerceIn(0, 59) ?: curr.autoClosingMinute,
            autoClosingLeftoverMode = cloud.autoClosingLeftoverMode
                ?.takeIf { it == AutoClosingLeftoverMode.RESET_ZERO || it == AutoClosingLeftoverMode.CARRY_OVER }
                ?: curr.autoClosingLeftoverMode,
            lastClosedDate = mergedLastClosed,
            cashierShowOmzet = cloud.cashierShowOmzet ?: curr.cashierShowOmzet,
            cashierShowProfit = cloud.cashierShowProfit ?: curr.cashierShowProfit,
            cashierShowExpenses = cloud.cashierShowExpenses ?: curr.cashierShowExpenses
        )
        if (updated != curr) {
            dao.insertOrUpdateAppSettings(updated)
        }
        val remoteShopName = cloud.businessName?.trim().orEmpty()
        if (remoteShopName.isNotEmpty()) {
            val currentProfile = dao.getShopProfile() ?: ShopProfile()
            if (currentProfile.shopName != remoteShopName) {
                dao.insertOrUpdateShopProfile(currentProfile.copy(shopName = remoteShopName))
            }
        }
        updated
    }

    suspend fun mergeCloudDailyClosings(
        cloudClosings: List<com.example.data.firebase.CloudDailyClosingRecord>
    ): Int = withContext(Dispatchers.IO) {
        cloudMergeMutex.lock()
        try {
            var mergedCount = 0
            val existingByDate = dao.getAllDailyClosingArchivesDirect().associateBy { it.closingDate }
            var latestClosedDate = (dao.getAppSettings() ?: AppSettings()).lastClosedDate

            for (cc in cloudClosings) {
                val existing = existingByDate[cc.closingDate]
                if (existing == null || cc.closedAtMillis > existing.closedAtMillis) {
                    val archive = DailyClosingArchive(
                        closingDate = cc.closingDate,
                        closedAtMillis = cc.closedAtMillis,
                        triggerType = cc.triggerType,
                        leftoverMode = cc.leftoverMode,
                        totalTransactions = cc.totalTransactions,
                        totalItemsIn = cc.totalItemsIn,
                        totalItemsSold = cc.totalItemsSold,
                        totalItemsLeftover = cc.totalItemsLeftover,
                        totalOmzet = cc.totalOmzet,
                        totalSellerShare = cc.totalSellerShare,
                        totalAdminProfit = cc.totalAdminProfit,
                        totalOperatingExpenses = cc.totalOperatingExpenses,
                        netProfit = cc.netProfit,
                        itemsBreakdownJson = encodeClosingItemsJson(cc.itemsBreakdown)
                    )
                    dao.insertOrUpdateDailyClosingArchive(archive)
                    mergedCount++
                }
                if (cc.closingDate > latestClosedDate) {
                    latestClosedDate = cc.closingDate
                }
            }

            val currSettings = dao.getAppSettings() ?: AppSettings()
            if (latestClosedDate.isNotBlank() && latestClosedDate > currSettings.lastClosedDate) {
                dao.insertOrUpdateAppSettings(currSettings.copy(lastClosedDate = latestClosedDate))
            }
            mergedCount
        } finally {
            cloudMergeMutex.unlock()
        }
    }

    suspend fun performDailyClosing(
        targetDateWib: String,
        triggerType: String,
        leftoverModeOverride: String? = null,
        applyStockLeftoverRule: Boolean = true,
        includeActiveCurrentStock: Boolean = true,
        forceIfEmpty: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<DailyClosingArchive> = withContext(Dispatchers.IO) {
        dailyClosingMutex.lock()
        try {
            val cleanDate = targetDateWib.trim()
            if (!cleanDate.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) {
                return@withContext Result.failure(IllegalArgumentException("Format tanggal tidak valid: $cleanDate"))
            }

            if (dao.getDailyClosingArchiveByDate(cleanDate) != null) {
                return@withContext Result.failure(
                    IllegalStateException("Tutup buku tanggal ${DailyClosingHelper.formatDisplayDate(cleanDate)} sudah pernah dicatat.")
                )
            }

            val settings = dao.getAppSettings() ?: AppSettings()
            val effectiveMode = when ((leftoverModeOverride ?: settings.autoClosingLeftoverMode).uppercase()) {
                AutoClosingLeftoverMode.CARRY_OVER -> AutoClosingLeftoverMode.CARRY_OVER
                else -> AutoClosingLeftoverMode.RESET_ZERO
            }
            val effectiveTrigger = when (triggerType.uppercase()) {
                DailyClosingTriggerType.MANUAL -> DailyClosingTriggerType.MANUAL
                else -> DailyClosingTriggerType.AUTO
            }

            val cutoffHour = settings.autoResetHour.coerceIn(0, 23)
            val useOperationalBounds = OperationalCycleHelper.isOperationalCutoffClosing(
                settings.autoClosingHour,
                settings.autoClosingMinute,
                cutoffHour
            )
            val (dayStart, dayEnd) = if (useOperationalBounds) {
                OperationalCycleHelper.operationalCycleBoundsWib(cleanDate, cutoffHour)
            } else {
                DailyClosingHelper.dayBoundsWib(cleanDate)
            }

            val sellers = dao.getAllSellersDirect()
            val sellerById = sellers.associateBy { it.id }
            val products = dao.getAllProductsDirect()
            val allLots = dao.getAllStockLotsDirect()
            val allTransactions = dao.getAllTransactionsDirect()
            val allTransactionItems = dao.getAllTransactionItemsDirect()
            val allExpenses = dao.getAllOperatingExpensesDirect()

            val dayTransactions = allTransactions.filter {
                !it.isCancelled && it.timestamp in dayStart..dayEnd
            }
            val dayTrxIds = dayTransactions.map { it.id }.toSet()
            val dayItems = allTransactionItems.filter { it.transactionId in dayTrxIds }
            val dayExpenses = allExpenses.filter { it.expenseDate in dayStart..dayEnd }

            val breakdown = mutableListOf<DailyClosingItemRecord>()
            val matchedDayItemIds = mutableSetOf<Long>()

            // Build per-product Masuk / Terjual / Sisa records for known catalog products
            // Never include or wipe evening lots belonging to a newer operational cycle (> cleanDate).
            for (product in products) {
                val sellerName = sellerById[product.sellerId]?.name ?: "Penyetor"
                val normProd = product.name.trim().lowercase()
                val normSeller = sellerName.trim().lowercase()

                val prodSales = dayItems.filter { item ->
                    (item.productId > 0L && item.productId == product.id) ||
                        (item.productId == 0L &&
                            item.productName.trim().lowercase() == normProd &&
                            item.sellerName.trim().lowercase() == normSeller)
                }
                prodSales.forEach { matchedDayItemIds.add(it.id) }

                val prodLots = allLots.filter { it.productId == product.id }
                val eligibleLotsForCycle = prodLots.filter {
                    OperationalCycleHelper.getOperationalCycleDate(cutoffHour, it.depositDate) <= cleanDate
                }
                val depositedTodayQty = prodLots
                    .filter { it.depositDate in dayStart..dayEnd }
                    .sumOf { it.initialQty.coerceAtLeast(0) }
                val qtySold = prodSales.sumOf { it.quantity.coerceAtLeast(0) }
                val qtyLeftover = if (includeActiveCurrentStock) {
                    eligibleLotsForCycle.sumOf { it.currentQty.coerceAtLeast(0) }
                } else {
                    prodLots.filter { it.depositDate in dayStart..dayEnd }
                        .sumOf { it.currentQty.coerceAtLeast(0) }
                }

                if (qtySold == 0 && qtyLeftover == 0 && depositedTodayQty == 0) continue

                val qtyIn = maxOf(depositedTodayQty, qtySold + qtyLeftover)
                breakdown.add(
                    DailyClosingItemRecord(
                        productId = product.id,
                        productName = product.name,
                        sellerName = sellerName,
                        unit = product.unit,
                        qtyIn = qtyIn,
                        qtySold = qtySold,
                        qtyLeftover = qtyLeftover,
                        omzet = prodSales.sumOf { it.subtotal },
                        sellerShare = prodSales.sumOf { it.totalSellerShare },
                        adminProfit = prodSales.sumOf { it.totalAdminProfit }
                    )
                )
            }

            // Include any historical / deleted-product transaction items not matched to current catalog
            val unmatchedItems = dayItems.filter { it.id !in matchedDayItemIds }
            val unmatchedGroups = unmatchedItems.groupBy {
                "${it.sellerName.trim().lowercase()}|${it.productName.trim().lowercase()}"
            }
            for ((_, group) in unmatchedGroups) {
                val first = group.first()
                val qtySold = group.sumOf { it.quantity.coerceAtLeast(0) }
                breakdown.add(
                    DailyClosingItemRecord(
                        productId = first.productId,
                        productName = first.productName,
                        sellerName = first.sellerName,
                        unit = first.unit,
                        qtyIn = qtySold,
                        qtySold = qtySold,
                        qtyLeftover = 0,
                        omzet = group.sumOf { it.subtotal },
                        sellerShare = group.sumOf { it.totalSellerShare },
                        adminProfit = group.sumOf { it.totalAdminProfit }
                    )
                )
            }

            val sortedBreakdown = breakdown.sortedWith(
                compareBy<DailyClosingItemRecord> { it.sellerName.lowercase() }
                    .thenBy { it.productName.lowercase() }
            )

            val totalItemsIn = sortedBreakdown.sumOf { it.qtyIn }
            val totalItemsSold = sortedBreakdown.sumOf { it.qtySold }
            val totalItemsLeftover = sortedBreakdown.sumOf { it.qtyLeftover }
            val totalOmzet = dayTransactions.sumOf { it.totalAmount }
            val totalSellerShare = dayTransactions.sumOf { it.totalSellerShare }
            val totalAdminProfit = dayTransactions.sumOf { it.totalAdminProfit }
            val totalExpenses = dayExpenses.sumOf { it.amount }
            val netProfit = totalAdminProfit - totalExpenses

            if (!forceIfEmpty && dayTransactions.isEmpty() && totalItemsLeftover == 0 && totalItemsIn == 0) {
                return@withContext Result.failure(
                    IllegalStateException("Belum ada transaksi atau stok aktif untuk ditutup pada tanggal ${DailyClosingHelper.formatDisplayDate(cleanDate)}.")
                )
            }

            // Apply leftover stock policy ONLY to lots belonging to this or earlier cycles (<= cleanDate)
            if (applyStockLeftoverRule && effectiveMode == AutoClosingLeftoverMode.RESET_ZERO) {
                val activeLots = allLots.filter {
                    it.currentQty > 0 &&
                        OperationalCycleHelper.getOperationalCycleDate(cutoffHour, it.depositDate) <= cleanDate
                }
                val lotsByProduct = activeLots.groupBy { it.productId }
                val triggerLabel = if (effectiveTrigger == DailyClosingTriggerType.AUTO) "Auto" else "Manual"
                for ((productId, lots) in lotsByProduct) {
                    val sumRemaining = lots.sumOf { it.currentQty }
                    if (sumRemaining <= 0) continue
                    val firstLot = lots.first()
                    for (lot in lots) {
                        dao.updateStockLot(lot.copy(currentQty = 0))
                    }
                    dao.insertMovement(
                        StockMovement(
                            productId = productId,
                            sellerId = firstLot.sellerId,
                            stockLotId = firstLot.id,
                            type = StockMovementType.PENGEMBALIAN,
                            quantityChange = -sumRemaining,
                            finalStock = 0,
                            reasonOrNote = "Tutup Buku $triggerLabel ($cleanDate): retur sisa $sumRemaining ${firstLot.unit} ke penyetor"
                        )
                    )
                }
            }

            val archive = DailyClosingArchive(
                closingDate = cleanDate,
                closedAtMillis = nowMillis,
                triggerType = effectiveTrigger,
                leftoverMode = effectiveMode,
                totalTransactions = dayTransactions.size,
                totalItemsIn = totalItemsIn,
                totalItemsSold = totalItemsSold,
                totalItemsLeftover = totalItemsLeftover,
                totalOmzet = totalOmzet,
                totalSellerShare = totalSellerShare,
                totalAdminProfit = totalAdminProfit,
                totalOperatingExpenses = totalExpenses,
                netProfit = netProfit,
                itemsBreakdownJson = encodeClosingItemsJson(sortedBreakdown)
            )
            dao.insertOrUpdateDailyClosingArchive(archive)

            val activeCycleNow = if (useOperationalBounds) {
                OperationalCycleHelper.getOperationalCycleDate(cutoffHour, nowMillis)
            } else {
                DailyClosingHelper.todayDateString(nowMillis)
            }
            val updatedLastClosed = if (cleanDate > settings.lastClosedDate) cleanDate else settings.lastClosedDate
            val updatedCycleReset = if (cleanDate >= activeCycleNow) {
                maxOf(settings.lastCycleResetAtMillis, nowMillis)
            } else {
                settings.lastCycleResetAtMillis
            }
            dao.insertOrUpdateAppSettings(
                settings.copy(
                    lastClosedDate = updatedLastClosed,
                    lastCycleResetAtMillis = updatedCycleReset
                )
            )

            Result.success(archive)
        } finally {
            dailyClosingMutex.unlock()
        }
    }

    /**
     * Checks and runs Auto Tutup Buku using the operational schedule (default 17:00 WIB -> 16:59 WIB next day):
     * - Stock deposited at >= 17:00 WIB belongs to tomorrow's operational cycle and NEVER gets wiped at 00:00 WIB.
     * - Past unarchived operational cycles (< activeCycleDate) are caught up automatically on reopen without
     *   touching active newer-cycle stock.
     * - Active operational cycle closes ONLY AFTER passing the configured closing timestamp on `activeCycleDate`.
     */
    suspend fun checkAndRunAutoClosing(
        nowMillis: Long = System.currentTimeMillis()
    ): List<DailyClosingArchive> = withContext(Dispatchers.IO) {
        val settings = dao.getAppSettings() ?: AppSettings()
        if (!settings.autoClosingEnabled) return@withContext emptyList()

        val cutoffHour = settings.autoResetHour.coerceIn(0, 23)
        val useOperationalBounds = OperationalCycleHelper.isOperationalCutoffClosing(
            settings.autoClosingHour,
            settings.autoClosingMinute,
            cutoffHour
        )
        val activeCycleDate = if (useOperationalBounds) {
            OperationalCycleHelper.getOperationalCycleDate(cutoffHour, nowMillis)
        } else {
            DailyClosingHelper.todayDateString(nowMillis)
        }
        val existingDates = dao.getAllDailyClosingArchivesDirect().map { it.closingDate }.toSet()

        val validTransactions = dao.getAllTransactionsDirect().filter { !it.isCancelled }
        val activeLots = dao.getAllStockLotsDirect().filter { it.currentQty > 0 }

        val txDates = validTransactions.map {
            if (useOperationalBounds) {
                OperationalCycleHelper.getOperationalCycleDate(cutoffHour, it.timestamp)
            } else {
                DailyClosingHelper.dateStringFromMillis(it.timestamp)
            }
        }.toSet()
        val lotDates = activeLots.map {
            OperationalCycleHelper.getOperationalCycleDate(cutoffHour, it.depositDate)
        }.toSet()
        val allActivityDates = (txDates + lotDates).sorted()

        val pastEligibleDates = allActivityDates.filter { date ->
            date < activeCycleDate &&
                date !in existingDates &&
                (settings.lastClosedDate.isBlank() || date > settings.lastClosedDate || date in txDates)
        }

        val activeCycleHasPassedTime = OperationalCycleHelper.hasPassedOperationalClosingTime(
            cycleDateStr = activeCycleDate,
            closingHour = settings.autoClosingHour,
            closingMinute = settings.autoClosingMinute,
            nowMillis = nowMillis
        )
        val activeEligibleLots = activeLots.filter {
            OperationalCycleHelper.getOperationalCycleDate(cutoffHour, it.depositDate) <= activeCycleDate
        }
        val activeCycleHasAnyActivity = activeCycleDate in txDates ||
            activeCycleDate in lotDates ||
            activeEligibleLots.isNotEmpty()
        val shouldCloseActiveCycle = activeCycleHasPassedTime &&
            activeCycleHasAnyActivity &&
            activeCycleDate !in existingDates &&
            settings.lastClosedDate != activeCycleDate

        val activeCycleAlreadyActive = activeCycleDate in txDates || activeCycleDate in lotDates
        val createdArchives = mutableListOf<DailyClosingArchive>()

        pastEligibleDates.forEachIndexed { idx, pastDate ->
            val hasNewerCycleLots = activeLots.any {
                OperationalCycleHelper.getOperationalCycleDate(cutoffHour, it.depositDate) > pastDate
            }
            val isLatestPastWithoutNewActivity =
                !shouldCloseActiveCycle &&
                    !activeCycleAlreadyActive &&
                    !hasNewerCycleLots &&
                    idx == pastEligibleDates.lastIndex
            val res = performDailyClosing(
                targetDateWib = pastDate,
                triggerType = DailyClosingTriggerType.AUTO,
                leftoverModeOverride = settings.autoClosingLeftoverMode,
                applyStockLeftoverRule = isLatestPastWithoutNewActivity,
                includeActiveCurrentStock = isLatestPastWithoutNewActivity,
                forceIfEmpty = false,
                nowMillis = nowMillis
            )
            res.getOrNull()?.let { createdArchives.add(it) }
        }

        if (shouldCloseActiveCycle) {
            val res = performDailyClosing(
                targetDateWib = activeCycleDate,
                triggerType = DailyClosingTriggerType.AUTO,
                leftoverModeOverride = settings.autoClosingLeftoverMode,
                applyStockLeftoverRule = true,
                includeActiveCurrentStock = true,
                forceIfEmpty = false,
                nowMillis = nowMillis
            )
            res.getOrNull()?.let { createdArchives.add(it) }
        }

        createdArchives
    }

    companion object {
        fun encodeClosingItemsJson(items: List<DailyClosingItemRecord>): String {
            val arr = JSONArray()
            items.forEach { rec ->
                arr.put(
                    JSONObject().apply {
                        put("productId", rec.productId)
                        put("productName", rec.productName)
                        put("sellerName", rec.sellerName)
                        put("unit", rec.unit)
                        put("qtyIn", rec.qtyIn)
                        put("qtySold", rec.qtySold)
                        put("qtyLeftover", rec.qtyLeftover)
                        put("omzet", rec.omzet)
                        put("sellerShare", rec.sellerShare)
                        put("adminProfit", rec.adminProfit)
                    }
                )
            }
            return arr.toString()
        }

        fun decodeClosingItemsJson(rawJson: String): List<DailyClosingItemRecord> {
            if (rawJson.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(rawJson)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        add(
                            DailyClosingItemRecord(
                                productId = obj.optLong("productId", 0L),
                                productName = obj.optString("productName", "Produk"),
                                sellerName = obj.optString("sellerName", "Penyetor"),
                                unit = obj.optString("unit", "pcs"),
                                qtyIn = obj.optInt("qtyIn", 0).coerceAtLeast(0),
                                qtySold = obj.optInt("qtySold", 0).coerceAtLeast(0),
                                qtyLeftover = obj.optInt("qtyLeftover", 0).coerceAtLeast(0),
                                omzet = obj.optDouble("omzet", 0.0).coerceAtLeast(0.0),
                                sellerShare = obj.optDouble("sellerShare", 0.0).coerceAtLeast(0.0),
                                adminProfit = obj.optDouble("adminProfit", 0.0).coerceAtLeast(0.0)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}
