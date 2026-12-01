package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.LapakDatabase
import com.example.data.firebase.CloudOwnerProductRecord
import com.example.data.firebase.CloudSupplierLogRecord
import com.example.data.firebase.VendorSubmissionRemote
import com.example.data.firebase.WebStockAdditionPayload
import com.example.data.model.AppSettings
import com.example.data.model.AutoClosingLeftoverMode
import com.example.data.model.OperationalCycleHelper
import com.example.data.model.Product
import com.example.data.model.Seller
import com.example.data.model.SellerStatus
import com.example.data.model.StockLot
import com.example.data.model.StockMovementType
import com.example.data.repository.LapakRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WebStockSyncAndCycleTest {

    @After
    fun tearDown() {
        LapakDatabase.closeAllDatabases()
    }

    private fun wibMillis(year: Int, month1Based: Int, day: Int, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta"))
        cal.set(Calendar.YEAR, year)
        cal.set(Calendar.MONTH, month1Based - 1)
        cal.set(Calendar.DAY_OF_MONTH, day)
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun `web penyetor submission deduplicates by deliveryId, writes Room stock & history, and avoids double counting`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LapakDatabase.getDatabaseForUser(context, "uid_web_dedup_room_001")
        val dao = db.lapakDao()
        val repo = LapakRepository(dao)

        val sellerId = dao.insertSeller(
            Seller(
                name = "Dapur Ibu Wati",
                whatsappNumber = "081234567800",
                status = SellerStatus.AKTIF,
                vendorCode = "LPK-WATI",
                writeToken = "tok_wati_123456789012345"
            )
        )
        val prodId = dao.insertProduct(
            Product(
                sellerId = sellerId,
                name = "Nasi Uduk Komplit",
                category = "Makanan",
                unit = "porsi",
                sellingPrice = 15000.0,
                sellerShare = 12000.0,
                adminProfitPerUnit = 3000.0
            )
        )

        val deliveryTime = wibMillis(2026, 7, 10, 18, 15)
        val submission = VendorSubmissionRemote(
            submissionId = "sub_1720600000_abcd",
            ownerUid = "uid_web_dedup_room_001",
            vendorCode = "LPK-WATI",
            status = "PENDING",
            newProducts = emptyList(),
            editedProducts = emptyList(),
            stockAdditions = listOf(
                WebStockAdditionPayload(
                    localProductId = prodId,
                    addedQty = 20,
                    deliveryId = "log_sub_1720600000_abcd_${prodId}",
                    productName = "Nasi Uduk Komplit",
                    unit = "porsi"
                )
            ),
            note = "Kiriman sore",
            createdAtMillis = deliveryTime,
            stockAppliedAtomically = true
        )

        // 1. Apply submission -> persists 20 porsi in Room StockLot + StockMovement ("Web Penyetor")
        val firstRes = repo.applyWebVendorSubmission(submission)
        assertTrue(firstRes.isSuccess)
        assertEquals(20, dao.getProductTotalStock(prodId))

        val movementsAfterFirst = dao.getAllStockMovementsDirect()
            .filter { it.productId == prodId && it.type == StockMovementType.SETORAN_TAMBAHAN }
        assertEquals(1, movementsAfterFirst.size)
        assertTrue(movementsAfterFirst.first().reasonOrNote.contains("Web Penyetor"))
        assertTrue(movementsAfterFirst.first().reasonOrNote.contains("Nasi Uduk Komplit"))
        assertTrue(movementsAfterFirst.first().reasonOrNote.contains("18:15"))
        assertTrue(movementsAfterFirst.first().reasonOrNote.contains("log_sub_1720600000_abcd_${prodId}"))

        // 2. Replay same submission AND matching supplier_log -> strictly deduplicated (still 20, still 1 movement)
        val replayRes = repo.applyWebVendorSubmission(submission)
        assertTrue(replayRes.isSuccess)
        val ingestedLogs = repo.ingestSupplierLogsIntoRoom(
            supplierLogs = listOf(
                CloudSupplierLogRecord(
                    logId = "log_sub_1720600000_abcd_${prodId}",
                    ownerUid = "uid_web_dedup_room_001",
                    vendorCode = "LPK-WATI",
                    productId = "LPK-WATI_$prodId",
                    localProductId = prodId,
                    productName = "Nasi Uduk Komplit",
                    supplierName = "Dapur Ibu Wati",
                    unit = "porsi",
                    qty = 20,
                    note = "Kiriman sore",
                    cycleDate = OperationalCycleHelper.getOperationalCycleDate(17, deliveryTime),
                    timestampMillis = deliveryTime
                )
            ),
            liveStockByCloudId = mapOf("LPK-WATI_$prodId" to 20),
            nowMillis = deliveryTime + 60_000L
        )
        assertEquals(0, ingestedLogs)
        assertEquals(20, dao.getProductTotalStock(prodId))
        assertEquals(1, dao.getAllStockMovementsDirect().count { it.productId == prodId })

        // 3. Authoritative cloud reconcile matches exact 20 -> zero extra lots
        val reconciled = repo.reconcileOwnerProductStocksFromCloud(
            listOf(
                CloudOwnerProductRecord(
                    productId = "LPK-WATI_$prodId",
                    ownerUid = "uid_web_dedup_room_001",
                    vendorCode = "LPK-WATI",
                    localSellerId = sellerId,
                    localProductId = prodId,
                    supplierName = "Dapur Ibu Wati",
                    name = "Nasi Uduk Komplit",
                    category = "Makanan",
                    unit = "porsi",
                    sellingPrice = 15000.0,
                    basePrice = 12000.0,
                    sellerShare = 12000.0,
                    commission = 3000.0,
                    adminProfitPerUnit = 3000.0,
                    stock = 20,
                    isActive = true,
                    updatedAtMillis = deliveryTime
                )
            )
        )
        assertEquals(0, reconciled)
        assertEquals(20, dao.getProductTotalStock(prodId))
    }

    @Test
    fun `operational schedule 17_00 to 16_59 survives midnight 00_00 WIB and closes only after 16_59 WIB`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LapakDatabase.getDatabaseForUser(context, "uid_operational_cycle_17_1659")
        val dao = db.lapakDao()
        val repo = LapakRepository(dao)

        // Default operational cutoff schedule: 16:59 WIB, resetHour = 17
        dao.insertOrUpdateAppSettings(
            AppSettings(
                autoClosingEnabled = true,
                autoClosingHour = 16,
                autoClosingMinute = 59,
                autoClosingLeftoverMode = AutoClosingLeftoverMode.RESET_ZERO,
                autoResetHour = 17
            )
        )

        val sellerId = dao.insertSeller(
            Seller(
                name = "Dapur Pak Jaya",
                whatsappNumber = "081234567801",
                status = SellerStatus.AKTIF,
                vendorCode = "LPK-JAYA",
                writeToken = "tok_jaya_123456789012345"
            )
        )
        val prodId = dao.insertProduct(
            Product(
                sellerId = sellerId,
                name = "Lontong Sayur",
                category = "Makanan",
                unit = "porsi",
                sellingPrice = 12000.0,
                sellerShare = 10000.0,
                adminProfitPerUnit = 2000.0
            )
        )

        // Evening Web Penyetor delivery on 2026-07-10 at 17:30 WIB (belongs to cycle 2026-07-11)
        val eveningDeposit = wibMillis(2026, 7, 10, 17, 30)
        assertEquals("2026-07-11", OperationalCycleHelper.getOperationalCycleDate(17, eveningDeposit))
        dao.insertStockLot(
            StockLot(
                productId = prodId,
                sellerId = sellerId,
                initialQty = 15,
                currentQty = 15,
                unit = "porsi",
                sellingPrice = 12000.0,
                sellerShare = 10000.0,
                notes = "Sumber: Web Penyetor",
                depositDate = eveningDeposit
            )
        )

        // 1. After calendar midnight (2026-07-11 00:05 WIB): MUST NOT close or wipe stock!
        val afterMidnight = wibMillis(2026, 7, 11, 0, 5)
        val midnightArchives = repo.checkAndRunAutoClosing(nowMillis = afterMidnight)
        assertTrue(midnightArchives.isEmpty())
        assertEquals(15, dao.getProductTotalStock(prodId))

        // 2. Just before cutoff (2026-07-11 16:58 WIB): MUST still remain active!
        val beforeCutoff = wibMillis(2026, 7, 11, 16, 58)
        val beforeCutoffArchives = repo.checkAndRunAutoClosing(nowMillis = beforeCutoff)
        assertTrue(beforeCutoffArchives.isEmpty())
        assertEquals(15, dao.getProductTotalStock(prodId))

        // 3. Past cutoff (2026-07-11 16:59 WIB): NOW auto-closing executes & archives cycle 2026-07-11
        val atCutoff = wibMillis(2026, 7, 11, 16, 59)
        val closedArchives = repo.checkAndRunAutoClosing(nowMillis = atCutoff)
        assertEquals(1, closedArchives.size)
        assertEquals("2026-07-11", closedArchives.first().closingDate)
        assertEquals(15, closedArchives.first().totalItemsIn)
        assertEquals(15, closedArchives.first().totalItemsLeftover)
        assertEquals(0, dao.getProductTotalStock(prodId))
    }

    @Test
    fun `emergency web stock recovery restores stock from Room and supplier logs across midnight`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LapakDatabase.getDatabaseForUser(context, "uid_web_recovery_midnight")
        val dao = db.lapakDao()
        val repo = LapakRepository(dao)

        dao.insertOrUpdateAppSettings(
            AppSettings(
                autoClosingEnabled = true,
                autoClosingHour = 16,
                autoClosingMinute = 59,
                autoClosingLeftoverMode = AutoClosingLeftoverMode.RESET_ZERO,
                autoResetHour = 17
            )
        )

        val sellerId = dao.insertSeller(
            Seller(
                name = "Dapur Bu Rina",
                whatsappNumber = "081234567802",
                status = SellerStatus.AKTIF,
                vendorCode = "LPK-RINA",
                writeToken = "tok_rina_123456789012345"
            )
        )
        val prodId = dao.insertProduct(
            Product(
                sellerId = sellerId,
                name = "Soto Ayam",
                category = "Makanan",
                unit = "mangkok",
                sellingPrice = 18000.0,
                sellerShare = 15000.0,
                adminProfitPerUnit = 3000.0
            )
        )

        // Delivery received via Web Penyetor at 18:00 yesterday (same operational cycle)
        val deliveryMillis = System.currentTimeMillis() - 60_000L
        val logId = "log_sub_rec_001_$prodId"
        val res = repo.applyWebVendorSubmission(
            VendorSubmissionRemote(
                submissionId = "sub_rec_001",
                ownerUid = "uid_web_recovery_midnight",
                vendorCode = "LPK-RINA",
                status = "PENDING",
                newProducts = emptyList(),
                editedProducts = emptyList(),
                stockAdditions = listOf(
                    WebStockAdditionPayload(
                        localProductId = prodId,
                        addedQty = 25,
                        deliveryId = logId,
                        productName = "Soto Ayam",
                        unit = "mangkok"
                    )
                ),
                note = "Setor malam",
                createdAtMillis = deliveryMillis,
                stockAppliedAtomically = true
            )
        )
        assertTrue(res.isSuccess)
        assertEquals(25, dao.getProductTotalStock(prodId))

        // Simulate accidental wipe of stock_lots locally
        dao.clearStockLots()
        assertEquals(0, dao.getProductTotalStock(prodId))

        // Pulihkan Stok detects processed_web_deliveries / supplier_logs and restores 25 mangkok
        val recovery = repo.computeAndApplyWebSupplierStockRecovery(
            supplierLogs = emptyList(),
            vendorSubmissions = emptyList()
        )
        assertEquals(1, recovery.restoredProductsCount)
        assertEquals(25, recovery.totalRecoveredStock)
        assertEquals(25, dao.getProductTotalStock(prodId))
    }
}
