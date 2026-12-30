package com.example.data.dao

import androidx.room.*
import com.example.data.model.*
import kotlinx.coroutines.flow.Flow

@Dao
interface LapakDao {

    // Shop Profile
    @Query("SELECT * FROM shop_profiles WHERE id = 1")
    fun getShopProfileListFlow(): Flow<List<ShopProfile>>

    @Query("SELECT * FROM shop_profiles WHERE id = 1 LIMIT 1")
    suspend fun getShopProfile(): ShopProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateShopProfile(profile: ShopProfile)

    // Sellers
    @Query("SELECT * FROM sellers ORDER BY name ASC")
    fun getAllSellersFlow(): Flow<List<Seller>>

    @Query("SELECT * FROM sellers WHERE id = :id LIMIT 1")
    suspend fun getSellerById(id: Long): Seller?

    @Query("SELECT * FROM sellers WHERE vendorCode = :vendorCode LIMIT 1")
    suspend fun getSellerByVendorCode(vendorCode: String): Seller?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSeller(seller: Seller): Long

    @Update
    suspend fun updateSeller(seller: Seller)

    @Delete
    suspend fun deleteSeller(seller: Seller)

    // Products
    @Query("SELECT * FROM products ORDER BY name ASC")
    fun getAllProductsFlow(): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductById(id: Long): Product?

    @Query("SELECT * FROM products WHERE sellerId = :sellerId ORDER BY name ASC")
    fun getProductsBySellerFlow(sellerId: Long): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE sellerId = :sellerId ORDER BY name ASC")
    suspend fun getProductsBySellerDirect(sellerId: Long): List<Product>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProduct(product: Product): Long

    @Update
    suspend fun updateProduct(product: Product)

    @Delete
    suspend fun deleteProduct(product: Product)

    // Stock Lots
    @Query("SELECT * FROM stock_lots WHERE productId = :productId AND currentQty > 0 ORDER BY depositDate ASC")
    suspend fun getActiveStockLotsForProduct(productId: Long): List<StockLot>

    @Query("SELECT * FROM stock_lots WHERE productId = :productId ORDER BY depositDate DESC")
    fun getAllStockLotsForProductFlow(productId: Long): Flow<List<StockLot>>

    @Query("SELECT * FROM stock_lots ORDER BY depositDate DESC")
    fun getAllStockLotsFlow(): Flow<List<StockLot>>

    @Query("SELECT IFNULL(SUM(currentQty), 0) FROM stock_lots WHERE productId = :productId")
    fun getProductTotalStockFlow(productId: Long): Flow<Int>

    @Query("SELECT IFNULL(SUM(currentQty), 0) FROM stock_lots WHERE productId = :productId")
    suspend fun getProductTotalStock(productId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStockLot(stockLot: StockLot): Long

    @Update
    suspend fun updateStockLot(stockLot: StockLot)

    // Stock Movements
    @Query("SELECT * FROM stock_movements ORDER BY timestamp DESC LIMIT 100")
    fun getAllMovementsFlow(): Flow<List<StockMovement>>

    @Query("SELECT * FROM stock_movements WHERE sellerId = :sellerId ORDER BY timestamp DESC")
    fun getMovementsForSellerFlow(sellerId: Long): Flow<List<StockMovement>>

    @Query("SELECT * FROM stock_movements WHERE type = :type ORDER BY timestamp DESC")
    fun getMovementsByTypeFlow(type: StockMovementType): Flow<List<StockMovement>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMovement(movement: StockMovement): Long

    // Transactions
    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    fun getAllTransactionsFlow(): Flow<List<LapakTransaction>>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: Long): LapakTransaction?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(transaction: LapakTransaction): Long

    @Update
    suspend fun updateTransaction(transaction: LapakTransaction)

    // Transaction Items
    @Query("SELECT * FROM transaction_items WHERE transactionId = :transactionId")
    fun getItemsForTransactionFlow(transactionId: Long): Flow<List<TransactionItem>>

    @Query("SELECT * FROM transaction_items WHERE transactionId = :transactionId")
    suspend fun getItemsForTransaction(transactionId: Long): List<TransactionItem>

    @Query("SELECT * FROM transaction_items ORDER BY id DESC")
    fun getAllTransactionItemsFlow(): Flow<List<TransactionItem>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactionItems(items: List<TransactionItem>)

    @Update
    suspend fun updateTransactionItem(item: TransactionItem)

    @Update
    suspend fun updateTransactionItems(items: List<TransactionItem>)

    @Delete
    suspend fun deleteTransactionItem(item: TransactionItem)

    @Query("DELETE FROM transaction_items WHERE transactionId = :transactionId")
    suspend fun deleteItemsForTransaction(transactionId: Long)

    @Query("UPDATE transaction_items SET productName = :newName, unit = :newUnit WHERE productId = :productId")
    suspend fun updateProductMetadataInTransactionItems(productId: Long, newName: String, newUnit: String)

    @Query("UPDATE transaction_items SET sellerName = :newName WHERE sellerId = :sellerId")
    suspend fun updateSellerNameInTransactionItems(sellerId: Long, newName: String)

    @Query("""
        UPDATE transaction_items 
        SET isPaidToVendor = 1, paymentBatchId = :batchId 
        WHERE id IN (:itemIds)
    """)
    suspend fun markTransactionItemsPaid(itemIds: List<Long>, batchId: String)

    @Query("""
        SELECT ti.* FROM transaction_items ti 
        INNER JOIN transactions t ON ti.transactionId = t.id 
        WHERE ti.sellerId = :sellerId AND t.isCancelled = 0 
        ORDER BY t.timestamp DESC
    """)
    fun getSoldItemsForSellerFlow(sellerId: Long): Flow<List<TransactionItem>>

    @Query("""
        SELECT ti.* FROM transaction_items ti 
        INNER JOIN transactions t ON ti.transactionId = t.id 
        WHERE ti.sellerId = :sellerId AND t.isCancelled = 0 
        ORDER BY t.timestamp DESC
    """)
    suspend fun getSoldItemsForSeller(sellerId: Long): List<TransactionItem>

    @Query("""
        SELECT ti.* FROM transaction_items ti 
        INNER JOIN transactions t ON ti.transactionId = t.id 
        WHERE ti.sellerId = :sellerId AND t.isCancelled = 0 AND ti.isPaidToVendor = 0
        ORDER BY t.timestamp ASC
    """)
    suspend fun getUnpaidSoldItemsForSeller(sellerId: Long): List<TransactionItem>

    @Query("""
        SELECT ti.* FROM transaction_items ti 
        INNER JOIN transactions t ON ti.transactionId = t.id 
        WHERE ti.sellerId = :sellerId AND t.isCancelled = 0 AND ti.isPaidToVendor = 0
          AND t.timestamp >= :startMillis AND t.timestamp <= :endMillis
        ORDER BY t.timestamp ASC
    """)
    suspend fun getUnpaidSoldItemsForSellerInRange(
        sellerId: Long,
        startMillis: Long,
        endMillis: Long
    ): List<TransactionItem>

    @Query("""
        SELECT ti.* FROM transaction_items ti 
        INNER JOIN transactions t ON ti.transactionId = t.id 
        WHERE ti.sellerId = :sellerId AND t.isCancelled = 0 AND ti.paymentBatchId = :batchId
        ORDER BY t.timestamp ASC
    """)
    suspend fun getSoldItemsByPaymentBatch(sellerId: Long, batchId: String): List<TransactionItem>

    @Query("""
        SELECT ti.* FROM transaction_items ti 
        INNER JOIN transactions t ON ti.transactionId = t.id 
        WHERE ti.sellerId = :sellerId AND t.isCancelled = 0
          AND t.timestamp >= :startMillis AND t.timestamp <= :endMillis
        ORDER BY t.timestamp ASC
    """)
    suspend fun getSoldItemsForSellerInRange(
        sellerId: Long,
        startMillis: Long,
        endMillis: Long
    ): List<TransactionItem>

    @Query("""
        SELECT IFNULL(SUM(ti.quantity), 0) FROM transaction_items ti
        INNER JOIN transactions t ON ti.transactionId = t.id
        WHERE t.isCancelled = 0
          AND ti.sellerId = :sellerId
          AND (ti.productId = :productId OR (ti.productId = 0 AND LOWER(TRIM(ti.productName)) = LOWER(TRIM(:productName))))
    """)
    suspend fun getValidSoldCountForProduct(
        sellerId: Long,
        productId: Long,
        productName: String
    ): Int

    @Query("""
        SELECT ti.* FROM transaction_items ti
        INNER JOIN transactions t ON ti.transactionId = t.id
        WHERE t.isCancelled = 0 AND ti.isPaidToVendor = 0 AND t.timestamp < :cutoffMillis
        ORDER BY t.timestamp ASC
    """)
    suspend fun getUnpaidSoldItemsBefore(cutoffMillis: Long): List<TransactionItem>

    @Query("""
        UPDATE transaction_items
        SET isPaidToVendor = 1, paymentBatchId = :batchId
        WHERE isPaidToVendor = 0
          AND transactionId IN (
              SELECT id FROM transactions WHERE isCancelled = 0 AND timestamp < :cutoffMillis
          )
    """)
    suspend fun markUnpaidItemsBeforePaid(cutoffMillis: Long, batchId: String): Int

    // Seller Payments
    @Query("SELECT * FROM seller_payments ORDER BY paymentDate DESC")
    fun getAllPaymentsFlow(): Flow<List<SellerPayment>>

    @Query("SELECT * FROM seller_payments WHERE sellerId = :sellerId ORDER BY paymentDate DESC")
    fun getPaymentsForSellerFlow(sellerId: Long): Flow<List<SellerPayment>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayment(payment: SellerPayment): Long

    @Update
    suspend fun updatePayment(payment: SellerPayment)

    @Delete
    suspend fun deletePayment(payment: SellerPayment)

    // Operating Expenses
    @Query("SELECT * FROM operating_expenses ORDER BY expenseDate DESC")
    fun getAllExpensesFlow(): Flow<List<OperatingExpense>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpense(expense: OperatingExpense): Long

    @Update
    suspend fun updateExpense(expense: OperatingExpense)

    @Delete
    suspend fun deleteExpense(expense: OperatingExpense)

    // Seller Status History
    @Query("SELECT * FROM seller_status_history WHERE sellerId = :sellerId ORDER BY timestamp DESC")
    fun getStatusHistoryForSellerFlow(sellerId: Long): Flow<List<SellerStatusHistory>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStatusHistory(history: SellerStatusHistory): Long

    // App Settings
    @Query("SELECT * FROM app_settings WHERE id = 1")
    fun getAppSettingsListFlow(): Flow<List<AppSettings>>

    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    suspend fun getAppSettings(): AppSettings?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateAppSettings(settings: AppSettings)

    // Daily Closing Archives (Tutup Buku Permanen)
    @Query("SELECT * FROM daily_closing_archives ORDER BY closingDate DESC")
    fun getAllDailyClosingArchivesFlow(): Flow<List<DailyClosingArchive>>

    @Query("SELECT * FROM daily_closing_archives ORDER BY closingDate DESC")
    suspend fun getAllDailyClosingArchivesDirect(): List<DailyClosingArchive>

    @Query("SELECT * FROM daily_closing_archives WHERE closingDate = :closingDate LIMIT 1")
    suspend fun getDailyClosingArchiveByDate(closingDate: String): DailyClosingArchive?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateDailyClosingArchive(archive: DailyClosingArchive)

    @Query("DELETE FROM daily_closing_archives")
    suspend fun clearDailyClosingArchives()

    // Deduplicated Web Penyetor Deliveries
    @Query("SELECT * FROM processed_web_deliveries WHERE deliveryKey = :deliveryKey LIMIT 1")
    suspend fun getProcessedWebDelivery(deliveryKey: String): ProcessedWebDelivery?

    @Query("SELECT * FROM processed_web_deliveries WHERE deliveryTimestamp >= :sinceMillis ORDER BY deliveryTimestamp ASC")
    suspend fun getProcessedWebDeliveriesSince(sinceMillis: Long): List<ProcessedWebDelivery>

    @Query("SELECT * FROM processed_web_deliveries ORDER BY deliveryTimestamp DESC")
    suspend fun getAllProcessedWebDeliveriesDirect(): List<ProcessedWebDelivery>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertProcessedWebDelivery(entry: ProcessedWebDelivery): Long

    @Query("DELETE FROM processed_web_deliveries")
    suspend fun clearProcessedWebDeliveries()

    // Backup & Restore
    @Query("SELECT * FROM shop_profiles")
    suspend fun getAllShopProfiles(): List<ShopProfile>

    @Query("SELECT * FROM sellers")
    suspend fun getAllSellersDirect(): List<Seller>

    @Query("SELECT * FROM products")
    suspend fun getAllProductsDirect(): List<Product>

    @Query("SELECT * FROM stock_lots")
    suspend fun getAllStockLotsDirect(): List<StockLot>

    @Query("SELECT * FROM stock_movements")
    suspend fun getAllStockMovementsDirect(): List<StockMovement>

    @Query("SELECT * FROM transactions")
    suspend fun getAllTransactionsDirect(): List<LapakTransaction>

    @Query("SELECT * FROM transaction_items")
    suspend fun getAllTransactionItemsDirect(): List<TransactionItem>

    @Query("SELECT * FROM seller_payments")
    suspend fun getAllSellerPaymentsDirect(): List<SellerPayment>

    @Query("SELECT * FROM operating_expenses")
    suspend fun getAllOperatingExpensesDirect(): List<OperatingExpense>

    @Query("SELECT * FROM seller_status_history")
    suspend fun getAllSellerStatusHistoryDirect(): List<SellerStatusHistory>

    @Query("DELETE FROM transaction_items")
    suspend fun clearTransactionItems()

    @Query("DELETE FROM transactions")
    suspend fun clearTransactions()

    @Query("DELETE FROM stock_movements")
    suspend fun clearStockMovements()

    @Query("DELETE FROM stock_lots")
    suspend fun clearStockLots()

    @Query("DELETE FROM products")
    suspend fun clearProducts()

    @Query("DELETE FROM seller_payments")
    suspend fun clearSellerPayments()

    @Query("DELETE FROM seller_status_history")
    suspend fun clearSellerStatusHistory()

    @Query("DELETE FROM operating_expenses")
    suspend fun clearOperatingExpenses()

    @Query("DELETE FROM sellers")
    suspend fun clearSellers()

    // Targeted seller & orphan cleanup
    @Query("DELETE FROM transaction_items WHERE sellerId = :sellerId")
    suspend fun deleteTransactionItemsBySeller(sellerId: Long)

    @Query("DELETE FROM stock_movements WHERE sellerId = :sellerId")
    suspend fun deleteStockMovementsBySeller(sellerId: Long)

    @Query("DELETE FROM stock_lots WHERE productId IN (SELECT id FROM products WHERE sellerId = :sellerId)")
    suspend fun deleteStockLotsBySeller(sellerId: Long)

    @Query("DELETE FROM products WHERE sellerId = :sellerId")
    suspend fun deleteProductsBySeller(sellerId: Long)

    @Query("DELETE FROM seller_payments WHERE sellerId = :sellerId")
    suspend fun deleteSellerPaymentsBySeller(sellerId: Long)

    @Query("DELETE FROM seller_status_history WHERE sellerId = :sellerId")
    suspend fun deleteSellerStatusHistoryBySeller(sellerId: Long)

    @Query("SELECT * FROM transactions WHERE id NOT IN (SELECT DISTINCT transactionId FROM transaction_items)")
    suspend fun getEmptyTransactionsDirect(): List<LapakTransaction>

    @Query("DELETE FROM transactions WHERE id IN (:transactionIds)")
    suspend fun deleteTransactionsByIds(transactionIds: List<Long>)

    @Query("UPDATE transactions SET totalAmount = (SELECT IFNULL(SUM(subtotal), 0) FROM transaction_items WHERE transactionId = transactions.id), totalItemsCount = (SELECT IFNULL(SUM(quantity), 0) FROM transaction_items WHERE transactionId = transactions.id), totalAdminProfit = (SELECT IFNULL(SUM(totalAdminProfit), 0) FROM transaction_items WHERE transactionId = transactions.id), totalSellerShare = (SELECT IFNULL(SUM(totalSellerShare), 0) FROM transaction_items WHERE transactionId = transactions.id) WHERE id IN (:transactionIds)")
    suspend fun recomputeTransactionTotalsByIds(transactionIds: List<Long>)

    @Query("SELECT DISTINCT transactionId FROM transaction_items WHERE sellerId = :sellerId")
    suspend fun getTransactionIdsContainingSeller(sellerId: Long): List<Long>

    @Query("""
        SELECT ti.* FROM transaction_items ti
        INNER JOIN transactions t ON ti.transactionId = t.id
        WHERE t.isCancelled = 0 AND ti.isPaidToVendor = 0
    """)
    suspend fun getAllUnpaidSoldItemsDirect(): List<TransactionItem>

    @Query("""
        UPDATE transaction_items
        SET isPaidToVendor = 1, paymentBatchId = :batchId
        WHERE isPaidToVendor = 0
          AND transactionId IN (SELECT id FROM transactions WHERE isCancelled = 0)
    """)
    suspend fun markAllUnpaidItemsAsPaid(batchId: String)
}
