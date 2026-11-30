package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.LapakDatabase
import com.example.data.firebase.CloudTransactionItemRecord
import com.example.data.firebase.CloudTransactionRecord
import com.example.data.firebase.CloudUserSettingsDoc
import com.example.data.firebase.CloudVendorCatalogRecord
import com.example.data.firebase.CloudVendorProductRecord
import com.example.data.model.AdminFeeType
import com.example.data.model.Product
import com.example.data.model.Seller
import com.example.data.model.SellerStatus
import com.example.data.model.ShopProfile
import com.example.data.repository.CartItem
import com.example.data.repository.LapakRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GlobalEditSyncTest {

    @After
    fun tearDown() {
        LapakDatabase.closeAllDatabases()
    }

    private fun newTestRepository(dbSuffix: String): Pair<LapakDatabase, LapakRepository> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LapakDatabase.getDatabaseForUser(context, "test_global_edit_$dbSuffix")
        return db to LapakRepository(db.lapakDao())
    }

    @Test
    fun `updateProduct overwrites in place, aligns active stock lots, and propagates name to transaction items`() = runBlocking {
        val (db, repo) = newTestRepository("product_${System.nanoTime()}")
        val dao = db.lapakDao()

        val sellerId = repo.addSeller(
            Seller(
                name = "Dapur Ibu Sari",
                whatsappNumber = "081234567890",
                status = SellerStatus.AKTIF,
                vendorCode = "LPK-SRI101",
                writeToken = "tok_sri_1001_valid"
            )
        )
        val seller = dao.getSellerById(sellerId)!!

        val prodId = repo.addProduct(
            Product(
                sellerId = sellerId,
                name = "Risoles Ayam",
                category = "Gorengan",
                unit = "pcs",
                sellingPrice = 5000.0,
                sellerShare = 4000.0,
                adminProfitPerUnit = 1000.0
            )
        )
        repo.depositStock(
            sellerId = sellerId,
            productId = prodId,
            quantity = 20,
            unit = "pcs",
            sellingPrice = 5000.0,
            sellerShare = 4000.0,
            notes = "Setoran pagi"
        )

        val prod = dao.getProductById(prodId)!!
        val lot = dao.getActiveStockLotsForProduct(prodId).first()
        val trx = repo.checkout(
            cartItems = listOf(CartItem(prod, seller, lot, quantity = 3)),
            cashReceived = 20000.0,
            paymentMethod = "Tunai"
        ).getOrThrow()

        // Edit product name, unit, sellingPrice, and sellerShare in-place
        repo.updateProduct(
            prod.copy(
                name = "Risoles Mayo Spesial",
                unit = "box",
                sellingPrice = 7000.0,
                sellerShare = 5500.0
            )
        )

        // Verify zero duplicate products and exact ID preserved
        val allProds = dao.getAllProductsDirect()
        assertEquals(1, allProds.size)
        assertEquals(prodId, allProds.first().id)
        assertEquals("Risoles Mayo Spesial", allProds.first().name)
        assertEquals("box", allProds.first().unit)
        assertEquals(7000.0, allProds.first().sellingPrice, 0.01)
        assertEquals(5500.0, allProds.first().sellerShare, 0.01)
        assertEquals(1500.0, allProds.first().adminProfitPerUnit, 0.01)

        // Verify active stock lot price/share/unit aligned
        val updatedLot = dao.getActiveStockLotsForProduct(prodId).first()
        assertEquals(7000.0, updatedLot.sellingPrice, 0.01)
        assertEquals(5500.0, updatedLot.sellerShare, 0.01)
        assertEquals("box", updatedLot.unit)
        assertEquals(17, updatedLot.currentQty)

        // Verify transaction_items reflects updated product display name/unit while preserving historical price/qty
        val trxItems = dao.getItemsForTransaction(trx.id)
        assertEquals(1, trxItems.size)
        assertEquals("Risoles Mayo Spesial", trxItems.first().productName)
        assertEquals("box", trxItems.first().unit)
        assertEquals(5000.0, trxItems.first().unitPrice, 0.01)
        assertEquals(3, trxItems.first().quantity)

        // Verify reactive Flow emits updated details immediately
        val details = repo.productsWithDetails.first()
        assertEquals("Risoles Mayo Spesial", details.first().product.name)
        assertEquals(7000.0, details.first().product.sellingPrice, 0.01)
    }

    @Test
    fun `mergeCloudVendorsCatalog renames product in place by localProductId without duplicating`() = runBlocking {
        val (db, repo) = newTestRepository("cloud_rename_${System.nanoTime()}")
        val dao = db.lapakDao()

        val sellerId = repo.addSeller(
            Seller(
                name = "Dapur Pak Budi",
                whatsappNumber = "081111222333",
                status = SellerStatus.AKTIF,
                vendorCode = "LPK-BUD202",
                writeToken = "tok_bud_2002_valid"
            )
        )
        val prodId = repo.addProduct(
            Product(
                sellerId = sellerId,
                name = "Pastel Sayur",
                category = "Gorengan",
                unit = "pcs",
                sellingPrice = 4000.0,
                sellerShare = 3000.0,
                adminProfitPerUnit = 1000.0
            )
        )
        repo.depositStock(
            sellerId = sellerId,
            productId = prodId,
            quantity = 10,
            unit = "pcs",
            sellingPrice = 4000.0,
            sellerShare = 3000.0,
            notes = "Awal"
        )

        // Companion HP renames product and updates price & stock, pushing cloud catalog with localProductId
        val cloudVendor = CloudVendorCatalogRecord(
            vendorCode = "LPK-BUD202",
            sellerName = "Dapur Pak Budi Jaya",
            whatsappNumber = "081111222333",
            address = "Jl. Pasar Baru",
            notes = "Aktif",
            sellerStatus = "AKTIF",
            writeToken = "tok_bud_2002_valid",
            customAdminFeeType = AdminFeeType.FIXED,
            customAdminFeeValue = 1500.0,
            sourceDeviceId = "DEV-OTHER-HP",
            products = listOf(
                CloudVendorProductRecord(
                    name = "Pastel Telur Spesial",
                    category = "Gorengan",
                    unit = "pcs",
                    sellingPrice = 6000.0,
                    sellerShare = 4500.0,
                    adminProfitPerUnit = 1500.0,
                    currentStock = 14,
                    isActive = true,
                    localProductId = prodId
                )
            ),
            updatedAtMillis = System.currentTimeMillis()
        )

        repo.mergeCloudVendorsCatalog(
            vendors = listOf(cloudVendor),
            currentDeviceId = "DEV-THIS-HP",
            ignoreSourceDeviceCheck = false
        )

        // Must NOT duplicate product or seller
        val sellers = dao.getAllSellersDirect()
        assertEquals(1, sellers.size)
        assertEquals("Dapur Pak Budi Jaya", sellers.first().name)
        assertEquals(1500.0, sellers.first().customAdminFeeValue ?: 0.0, 0.01)

        val products = dao.getProductsBySellerDirect(sellerId)
        assertEquals(1, products.size)
        assertEquals(prodId, products.first().id)
        assertEquals("Pastel Telur Spesial", products.first().name)
        assertEquals(6000.0, products.first().sellingPrice, 0.01)
        assertEquals(4500.0, products.first().sellerShare, 0.01)
        assertEquals(14, dao.getProductTotalStock(prodId))
    }

    @Test
    fun `updateSeller preserves vendorCode and writeToken and propagates seller rename to transaction items`() = runBlocking {
        val (db, repo) = newTestRepository("seller_${System.nanoTime()}")
        val dao = db.lapakDao()

        val sellerId = repo.addSeller(
            Seller(
                name = "Kue Bu Ani",
                whatsappNumber = "082233445566",
                status = SellerStatus.AKTIF,
                vendorCode = "LPK-ANI303",
                writeToken = "tok_ani_3003_valid"
            )
        )
        val seller = dao.getSellerById(sellerId)!!
        val prodId = repo.addProduct(
            Product(
                sellerId = sellerId,
                name = "Lemper Ayam",
                category = "Jajan Pasar",
                unit = "pcs",
                sellingPrice = 5000.0,
                sellerShare = 4000.0,
                adminProfitPerUnit = 1000.0
            )
        )
        repo.depositStock(sellerId, prodId, 15, "pcs", 5000.0, 4000.0, "Setoran")
        val prod = dao.getProductById(prodId)!!
        val lot = dao.getActiveStockLotsForProduct(prodId).first()
        val trx = repo.checkout(listOf(CartItem(prod, seller, lot, 2)), 10000.0, "Tunai").getOrThrow()

        // Edit seller name & custom fee (even if blank vendorCode passed accidentally, existing valid code is preserved)
        repo.updateSeller(
            seller.copy(
                name = "Dapur Kue Ibu Ani Baru",
                vendorCode = "",
                customAdminFeeType = AdminFeeType.PERCENTAGE,
                customAdminFeeValue = 15.0
            )
        )

        val updated = dao.getSellerById(sellerId)!!
        assertEquals("Dapur Kue Ibu Ani Baru", updated.name)
        assertEquals("LPK-ANI303", updated.vendorCode)
        assertEquals("tok_ani_3003_valid", updated.writeToken)
        assertEquals(AdminFeeType.PERCENTAGE, updated.customAdminFeeType)
        assertEquals(15.0, updated.customAdminFeeValue ?: 0.0, 0.01)

        val items = dao.getItemsForTransaction(trx.id)
        assertEquals("Dapur Kue Ibu Ani Baru", items.first().sellerName)
    }

    @Test
    fun `updateTransaction edits items and payment in place with accurate stock reconciliation`() = runBlocking {
        val (db, repo) = newTestRepository("trx_edit_${System.nanoTime()}")
        val dao = db.lapakDao()

        val sellerId = repo.addSeller(
            Seller(
                name = "Dapur Mbak Rina",
                whatsappNumber = "085566778899",
                status = SellerStatus.AKTIF,
                vendorCode = "LPK-RIN404",
                writeToken = "tok_rin_4004_valid"
            )
        )
        val seller = dao.getSellerById(sellerId)!!
        val p1Id = repo.addProduct(
            Product(sellerId = sellerId, name = "Donat Gula", category = "Kue", unit = "pcs", sellingPrice = 5000.0, sellerShare = 4000.0, adminProfitPerUnit = 1000.0)
        )
        val p2Id = repo.addProduct(
            Product(sellerId = sellerId, name = "Kue Lumpur", category = "Kue", unit = "pcs", sellingPrice = 3000.0, sellerShare = 2000.0, adminProfitPerUnit = 1000.0)
        )
        repo.depositStock(sellerId, p1Id, 10, "pcs", 5000.0, 4000.0, "Stok 1")
        repo.depositStock(sellerId, p2Id, 10, "pcs", 3000.0, 2000.0, "Stok 2")

        val p1 = dao.getProductById(p1Id)!!
        val p2 = dao.getProductById(p2Id)!!
        val lot1 = dao.getActiveStockLotsForProduct(p1Id).first()
        val lot2 = dao.getActiveStockLotsForProduct(p2Id).first()

        // Checkout: 2 Donat (10.000) + 3 Kue Lumpur (9.000) = 19.000 Tunai, bayar 20.000
        val trx = repo.checkout(
            cartItems = listOf(CartItem(p1, seller, lot1, 2), CartItem(p2, seller, lot2, 3)),
            cashReceived = 20000.0,
            paymentMethod = "Tunai"
        ).getOrThrow()

        assertEquals(8, dao.getProductTotalStock(p1Id))
        assertEquals(7, dao.getProductTotalStock(p2Id))

        val originalItems = dao.getItemsForTransaction(trx.id)
        val item1 = originalItems.first { it.productId == p1Id }
        val item2 = originalItems.first { it.productId == p2Id }

        // Edit transaction: Donat 2 -> 5 (+3 deducted), Kue Lumpur 3 -> 1 (-2 restored), payment -> QRIS
        val editRes = repo.updateTransaction(
            transactionId = trx.id,
            paymentMethod = "QRIS",
            cashReceived = 28000.0,
            updatedItemQuantities = mapOf(item1.id to 5, item2.id to 1)
        )
        assertTrue(editRes.isSuccess)
        val edited = editRes.getOrThrow().transaction

        // Same ID & transactionNumber (overwrote original, zero duplicate)
        val allTrx = dao.getAllTransactionsDirect()
        assertEquals(1, allTrx.size)
        assertEquals(trx.id, edited.id)
        assertEquals(trx.transactionNumber, edited.transactionNumber)
        assertEquals("QRIS", edited.paymentMethod)
        assertEquals(28000.0, edited.totalAmount, 0.01) // 5*5000 + 1*3000
        assertEquals(6, edited.totalItemsCount)
        assertEquals(22000.0, edited.totalSellerShare, 0.01) // 5*4000 + 1*2000
        assertEquals(6000.0, edited.totalAdminProfit, 0.01) // 5*1000 + 1*1000
        assertEquals(0.0, edited.changeGiven, 0.01)

        // Stock reconciled accurately: p1 was 8 -> 5, p2 was 7 -> 9
        assertEquals(5, dao.getProductTotalStock(p1Id))
        assertEquals(9, dao.getProductTotalStock(p2Id))

        // Remote edit merge via mergeCloudTransactions updates in-place without duplicate
        val remoteEdited = CloudTransactionRecord(
            docId = "trx_${trx.transactionNumber}",
            transactionNumber = trx.transactionNumber,
            timestampMillis = trx.timestamp,
            totalAmount = 25000.0,
            totalItemsCount = 5,
            cashReceived = 30000.0,
            changeGiven = 5000.0,
            paymentMethod = "Tunai",
            totalAdminProfit = 5000.0,
            totalSellerShare = 20000.0,
            cancelled = false,
            cancellationReason = "",
            items = listOf(
                CloudTransactionItemRecord(
                    productId = p1Id,
                    productName = "Donat Gula",
                    sellerName = "Dapur Mbak Rina",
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
        repo.mergeCloudTransactions(listOf(remoteEdited))

        val mergedAllTrx = dao.getAllTransactionsDirect()
        assertEquals(1, mergedAllTrx.size)
        val mergedTrx = mergedAllTrx.first()
        assertEquals("Tunai", mergedTrx.paymentMethod)
        assertEquals(25000.0, mergedTrx.totalAmount, 0.01)
        assertEquals(30000.0, mergedTrx.cashReceived, 0.01)
        assertEquals(5000.0, mergedTrx.changeGiven, 0.01)
        val mergedItems = dao.getItemsForTransaction(mergedTrx.id)
        assertEquals(1, mergedItems.size)
        assertEquals("Donat Gula", mergedItems.first().productName)
    }

    @Test
    fun `applyCloudUserSettings updates shopName when businessName changes in cloud`() = runBlocking {
        val (db, repo) = newTestRepository("profile_sync_${System.nanoTime()}")
        val dao = db.lapakDao()

        dao.insertOrUpdateShopProfile(
            ShopProfile(
                id = 1,
                shopName = "Lapak Lama",
                ownerName = "Ibu Dewi",
                whatsappNumber = "0812345"
            )
        )

        repo.applyCloudUserSettings(
            CloudUserSettingsDoc(
                autoClosingEnabled = true,
                autoClosingHour = 21,
                autoClosingMinute = 0,
                autoClosingLeftoverMode = null,
                lastClosedDate = null,
                cashierShowOmzet = true,
                cashierShowProfit = false,
                cashierShowExpenses = false,
                businessName = "Lapak Kue Berkah Baru"
            )
        )

        val updatedProfile = dao.getShopProfile()
        assertNotNull(updatedProfile)
        assertEquals("Lapak Kue Berkah Baru", updatedProfile!!.shopName)
        assertEquals("Ibu Dewi", updatedProfile.ownerName)
        assertEquals("0812345", updatedProfile.whatsappNumber)
    }
}
