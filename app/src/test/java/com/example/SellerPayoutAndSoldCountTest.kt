package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.LapakDatabase
import com.example.data.model.*
import com.example.data.repository.LapakRepository
import com.example.util.BluetoothThermalPrinter
import com.example.util.ReceiptPrinter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SellerPayoutAndSoldCountTest {

    private val wibTz = TimeZone.getTimeZone("Asia/Jakarta")

    @After
    fun tearDown() {
        LapakDatabase.closeAllDatabases()
    }

    private fun wibMillis(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(wibTz).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun `payout receipt strictly isolates today unpaid transactions and never mixes previously paid days`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LapakDatabase.getDatabaseForUser(context, "uid_payout_isolation_001")
        val dao = db.lapakDao()
        val repo = LapakRepository(dao)

        val sellerId = dao.insertSeller(
            Seller(
                name = "Dapur Mama Rina",
                whatsappNumber = "081234567890",
                status = SellerStatus.AKTIF,
                vendorCode = "LPK-RINA01",
                writeToken = "token_rina_1234567890"
            )
        )
        val seller = dao.getSellerById(sellerId)!!

        val risolesId = dao.insertProduct(
            Product(
                sellerId = sellerId,
                name = "Risoles Mayo",
                unit = "pcs",
                sellingPrice = 5000.0,
                sellerShare = 4000.0,
                adminProfitPerUnit = 1000.0
            )
        )
        val lemperId = dao.insertProduct(
            Product(
                sellerId = sellerId,
                name = "Lemper Ayam",
                unit = "pcs",
                sellingPrice = 4000.0,
                sellerShare = 3000.0,
                adminProfitPerUnit = 1000.0
            )
        )

        // Day 1: 27 Nov 2026 - 5 Risoles sold (seller share = 20.000)
        val day1SaleTime = wibMillis(2026, Calendar.NOVEMBER, 27, 9, 30)
        val day1TrxId = dao.insertTransaction(
            LapakTransaction(
                transactionNumber = "TRX-D1-001",
                timestamp = day1SaleTime,
                totalAmount = 25000.0,
                totalItemsCount = 5,
                cashReceived = 25000.0,
                changeGiven = 0.0,
                totalAdminProfit = 5000.0,
                totalSellerShare = 20000.0
            )
        )
        dao.insertTransactionItems(
            listOf(
                TransactionItem(
                    transactionId = day1TrxId,
                    productId = risolesId,
                    sellerId = sellerId,
                    productName = "Risoles Mayo",
                    sellerName = seller.name,
                    unit = "pcs",
                    unitPrice = 5000.0,
                    sellerSharePerUnit = 4000.0,
                    adminProfitPerUnit = 1000.0,
                    quantity = 5,
                    subtotal = 25000.0,
                    totalSellerShare = 20000.0,
                    totalAdminProfit = 5000.0
                )
            )
        )

        // Settle Day 1 on 27 Nov 2026 at 18:00 WIB
        val day1PayTime = wibMillis(2026, Calendar.NOVEMBER, 27, 18, 0)
        val day1Batch = repo.recordSellerPaymentWithBatch(
            sellerId = sellerId,
            amount = 20000.0,
            notes = "Setoran 27 Nov",
            method = "Tunai",
            scope = SellerPayoutScope.TODAY_ONLY,
            nowMillis = day1PayTime
        )
        assertEquals(20000.0, day1Batch.soldItems.sumOf { it.totalSellerShare }, 0.01)
        assertEquals(0.0, day1Batch.remainingBalanceAfterPayment, 0.01)
        assertTrue(dao.getItemsForTransaction(day1TrxId).all { it.isPaidToVendor && it.paymentBatchId == day1Batch.payment.paymentBatchId })

        // Day 2: 28 Nov 2026 - 4 Lemper sold (seller share = 12.000)
        val day2SaleTime = wibMillis(2026, Calendar.NOVEMBER, 28, 10, 15)
        val day2TrxId = dao.insertTransaction(
            LapakTransaction(
                transactionNumber = "TRX-D2-001",
                timestamp = day2SaleTime,
                totalAmount = 16000.0,
                totalItemsCount = 4,
                cashReceived = 20000.0,
                changeGiven = 4000.0,
                totalAdminProfit = 4000.0,
                totalSellerShare = 12000.0
            )
        )
        dao.insertTransactionItems(
            listOf(
                TransactionItem(
                    transactionId = day2TrxId,
                    productId = lemperId,
                    sellerId = sellerId,
                    productName = "Lemper Ayam",
                    sellerName = seller.name,
                    unit = "pcs",
                    unitPrice = 4000.0,
                    sellerSharePerUnit = 3000.0,
                    adminProfitPerUnit = 1000.0,
                    quantity = 4,
                    subtotal = 16000.0,
                    totalSellerShare = 12000.0,
                    totalAdminProfit = 4000.0
                )
            )
        )

        // Preview on Day 2: MUST contain ONLY Lemper Ayam (12.000), NEVER Day 1's Risoles Mayo!
        val day2PayTime = wibMillis(2026, Calendar.NOVEMBER, 28, 17, 30)
        val day2Preview = repo.getSellerUnpaidPayoutPreview(sellerId, SellerPayoutScope.TODAY_ONLY, day2PayTime)
        assertEquals(1, day2Preview.soldItems.size)
        assertEquals("Lemper Ayam", day2Preview.soldItems.first().productName)
        assertEquals(4, day2Preview.soldItems.first().quantity)
        assertEquals(12000.0, day2Preview.totalRightsForScope, 0.01)
        assertEquals(0.0, day2Preview.previousDaysUnpaidTotal, 0.01)

        // Record Day 2 payment & verify WhatsApp + Thermal receipts match 100%
        val day2Batch = repo.recordSellerPaymentWithBatch(
            sellerId = sellerId,
            amount = 12000.0,
            notes = "Setoran 28 Nov",
            method = "Transfer Bank",
            scope = SellerPayoutScope.TODAY_ONLY,
            nowMillis = day2PayTime
        )
        assertEquals(12000.0, day2Batch.soldItems.sumOf { it.totalSellerShare }, 0.01)
        assertEquals(0.0, day2Batch.remainingBalanceAfterPayment, 0.01)

        val shop = ShopProfile(shopName = "Lapak Kita", ownerName = "Admin")
        val waText = ReceiptPrinter.formatSellerPayoutReceiptText(
            payment = day2Batch.payment,
            seller = seller,
            shopProfile = shop,
            remainingBalance = day2Batch.remainingBalanceAfterPayment,
            soldItems = day2Batch.soldItems,
            periodLabel = day2Batch.periodLabel
        )
        assertTrue(waText.contains("Lemper Ayam"))
        assertFalse("Already-paid Day 1 item must NEVER appear on Day 2 receipt", waText.contains("Risoles Mayo"))
        assertTrue(waText.contains("TOTAL HAK HARI INI"))
        assertTrue(waText.contains("JUMLAH DIBAYARKAN"))
        assertTrue(waText.contains("LUNAS"))

        val escPos = BluetoothThermalPrinter.formatSellerPayoutReceiptEscPos(
            payment = day2Batch.payment,
            seller = seller,
            shopProfile = shop,
            remainingBalance = day2Batch.remainingBalanceAfterPayment,
            soldItems = day2Batch.soldItems,
            periodLabel = day2Batch.periodLabel
        )
        assertTrue(escPos.contains("Lemper Ayam"))
        assertFalse(escPos.contains("Risoles Mayo"))
        assertTrue(escPos.contains("TOTAL HAK HARI INI"))

        // Subsequent preview on Day 2 MUST be empty since Day 2 items are now marked isPaidToVendor = true
        val afterPayPreview = repo.getSellerUnpaidPayoutPreview(sellerId, SellerPayoutScope.TODAY_ONLY, day2PayTime + 60_000L)
        assertTrue(afterPayPreview.soldItems.isEmpty())
        assertEquals(0.0, afterPayPreview.totalRightsForScope, 0.01)
    }

    @Test
    fun `payout scope distinguishes TODAY_ONLY vs ALL_UNPAID when previous day arrears exist`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LapakDatabase.getDatabaseForUser(context, "uid_payout_scope_arrears_002")
        val dao = db.lapakDao()
        val repo = LapakRepository(dao)

        val sellerId = dao.insertSeller(
            Seller(name = "Dapur Pak Budi", whatsappNumber = "0811111111", vendorCode = "LPK-BUDI01", writeToken = "token_budi_1234567890")
        )
        val prodId = dao.insertProduct(
            Product(sellerId = sellerId, name = "Pastel Sayur", unit = "pcs", sellingPrice = 5000.0, sellerShare = 4000.0, adminProfitPerUnit = 1000.0)
        )

        // Day 1 unpaid: 3 pcs = 12.000
        val d1Trx = dao.insertTransaction(
            LapakTransaction(
                transactionNumber = "TRX-AR-1",
                timestamp = wibMillis(2026, Calendar.NOVEMBER, 27, 11, 0),
                totalAmount = 15000.0, totalItemsCount = 3, cashReceived = 15000.0, changeGiven = 0.0,
                totalAdminProfit = 3000.0, totalSellerShare = 12000.0
            )
        )
        dao.insertTransactionItems(
            listOf(
                TransactionItem(
                    transactionId = d1Trx, productId = prodId, sellerId = sellerId,
                    productName = "Pastel Sayur", sellerName = "Dapur Pak Budi", unit = "pcs",
                    unitPrice = 5000.0, sellerSharePerUnit = 4000.0, adminProfitPerUnit = 1000.0,
                    quantity = 3, subtotal = 15000.0, totalSellerShare = 12000.0, totalAdminProfit = 3000.0
                )
            )
        )

        // Day 2 unpaid: 2 pcs = 8.000
        val d2Time = wibMillis(2026, Calendar.NOVEMBER, 28, 9, 0)
        val d2Trx = dao.insertTransaction(
            LapakTransaction(
                transactionNumber = "TRX-AR-2",
                timestamp = d2Time,
                totalAmount = 10000.0, totalItemsCount = 2, cashReceived = 10000.0, changeGiven = 0.0,
                totalAdminProfit = 2000.0, totalSellerShare = 8000.0
            )
        )
        dao.insertTransactionItems(
            listOf(
                TransactionItem(
                    transactionId = d2Trx, productId = prodId, sellerId = sellerId,
                    productName = "Pastel Sayur", sellerName = "Dapur Pak Budi", unit = "pcs",
                    unitPrice = 5000.0, sellerSharePerUnit = 4000.0, adminProfitPerUnit = 1000.0,
                    quantity = 2, subtotal = 10000.0, totalSellerShare = 8000.0, totalAdminProfit = 2000.0
                )
            )
        )

        val todayOnly = repo.getSellerUnpaidPayoutPreview(sellerId, SellerPayoutScope.TODAY_ONLY, d2Time + 3600_000L)
        assertEquals(8000.0, todayOnly.totalRightsForScope, 0.01)
        assertEquals(12000.0, todayOnly.previousDaysUnpaidTotal, 0.01)
        assertEquals(2, todayOnly.soldItems.first().quantity)

        val allUnpaid = repo.getSellerUnpaidPayoutPreview(sellerId, SellerPayoutScope.ALL_UNPAID, d2Time + 3600_000L)
        assertEquals(20000.0, allUnpaid.totalRightsForScope, 0.01)
        assertEquals(5, allUnpaid.soldItems.first().quantity)
    }

    @Test
    fun `soldCount strictly equals SUM of valid TransactionItem quantities and supports item history plus owner correction`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LapakDatabase.getDatabaseForUser(context, "uid_sold_count_accuracy_003")
        val dao = db.lapakDao()
        val repo = LapakRepository(dao)

        val sellerId = dao.insertSeller(
            Seller(name = "Dapur Ibu Wati", whatsappNumber = "0822222222", vendorCode = "LPK-WATI01", writeToken = "token_wati_1234567890")
        )
        val prodId = dao.insertProduct(
            Product(sellerId = sellerId, name = "Kue Lumpur", unit = "pcs", sellingPrice = 4000.0, sellerShare = 3000.0, adminProfitPerUnit = 1000.0)
        )
        repo.depositStock(sellerId, prodId, 20, "pcs", 4000.0, 3000.0, "Setoran pagi")

        val now = System.currentTimeMillis()
        val todayStr = DailyClosingHelper.todayDateString(now)
        val (todayStart, _) = DailyClosingHelper.dayBoundsWib(todayStr)

        // 3 valid sales today: 08:15 (3 pcs), 10:30 (4 pcs), 13:00 (2 pcs) => total = 9 pcs
        val saleTimesAndQtys = listOf(
            (todayStart + 8 * 3600_000L + 15 * 60_000L) to 3,
            (todayStart + 10 * 3600_000L + 30 * 60_000L) to 4,
            (todayStart + 13 * 3600_000L) to 2
        )
        saleTimesAndQtys.forEachIndexed { idx, (ts, qty) ->
            val trxId = dao.insertTransaction(
                LapakTransaction(
                    transactionNumber = "TRX-HIST-$idx",
                    timestamp = ts,
                    totalAmount = qty * 4000.0,
                    totalItemsCount = qty,
                    cashReceived = qty * 4000.0,
                    changeGiven = 0.0,
                    totalAdminProfit = qty * 1000.0,
                    totalSellerShare = qty * 3000.0
                )
            )
            dao.insertTransactionItems(
                listOf(
                    TransactionItem(
                        transactionId = trxId,
                        productId = prodId,
                        sellerId = sellerId,
                        productName = "Kue Lumpur",
                        sellerName = "Dapur Ibu Wati",
                        unit = "pcs",
                        unitPrice = 4000.0,
                        sellerSharePerUnit = 3000.0,
                        adminProfitPerUnit = 1000.0,
                        quantity = qty,
                        subtotal = qty * 4000.0,
                        totalSellerShare = qty * 3000.0,
                        totalAdminProfit = qty * 1000.0
                    )
                )
            )
        }

        // Also add a CANCELLED transaction of 5 pcs — MUST NOT be counted!
        val cancelledTrxId = dao.insertTransaction(
            LapakTransaction(
                transactionNumber = "TRX-CANCEL-1",
                timestamp = todayStart + 14 * 3600_000L,
                totalAmount = 20000.0,
                totalItemsCount = 5,
                cashReceived = 20000.0,
                changeGiven = 0.0,
                totalAdminProfit = 5000.0,
                totalSellerShare = 15000.0,
                isCancelled = true,
                cancellationReason = "Batal"
            )
        )
        dao.insertTransactionItems(
            listOf(
                TransactionItem(
                    transactionId = cancelledTrxId,
                    productId = prodId,
                    sellerId = sellerId,
                    productName = "Kue Lumpur",
                    sellerName = "Dapur Ibu Wati",
                    unit = "pcs",
                    unitPrice = 4000.0,
                    sellerSharePerUnit = 3000.0,
                    adminProfitPerUnit = 1000.0,
                    quantity = 5,
                    subtotal = 20000.0,
                    totalSellerShare = 15000.0,
                    totalAdminProfit = 5000.0
                )
            )
        )

        // Verify strict SUM(TransactionItem.quantity) == 9
        val prodDetail = repo.productsWithDetails.first().first { it.product.id == prodId }
        assertEquals(9, prodDetail.soldCount)
        assertEquals(9, prodDetail.todaySoldCount)
        assertEquals(9, dao.getValidSoldCountForProduct(sellerId, prodId, "Kue Lumpur"))

        // Verify per-item chronological sale history (3 entries: 3, 4, 2)
        val history = repo.getProductSaleHistory(sellerId, prodId, "Kue Lumpur")
        assertEquals(3, history.size)
        assertEquals(listOf(3, 4, 2), history.map { it.quantity })

        // Owner corrects sold count downward: 9 -> 7 (reduces 2 pcs from latest unpaid transaction & restores 2 stock)
        val downRes = repo.correctProductSoldCount(
            sellerId = sellerId,
            productId = prodId,
            targetSoldCount = 7,
            todayOnly = true,
            adjustStock = true,
            reason = "Salah input kasir 2 pcs",
            nowMillis = todayStart + 15 * 3600_000L
        )
        assertTrue(downRes.isSuccess)
        assertEquals(7, dao.getValidSoldCountForProduct(sellerId, prodId, "Kue Lumpur"))
        assertEquals(22, dao.getProductTotalStock(prodId))

        // Owner corrects sold count upward: 7 -> 10 (adds 3 pcs via audited TRX-KOR & deducts 3 stock)
        val upRes = repo.correctProductSoldCount(
            sellerId = sellerId,
            productId = prodId,
            targetSoldCount = 10,
            todayOnly = true,
            adjustStock = true,
            reason = "Penjualan tunai belum terinput",
            nowMillis = todayStart + 16 * 3600_000L
        )
        assertTrue(upRes.isSuccess)
        assertEquals(10, dao.getValidSoldCountForProduct(sellerId, prodId, "Kue Lumpur"))
        assertEquals(19, dao.getProductTotalStock(prodId))
        val updatedProdDetail = repo.productsWithDetails.first().first { it.product.id == prodId }
        assertEquals(10, updatedProdDetail.soldCount)
    }
}
