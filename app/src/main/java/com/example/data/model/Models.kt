package com.example.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.security.SecureRandom
import kotlin.math.roundToLong

enum class SellerStatus {
    AKTIF,
    LIBUR,
    NONAKTIF
}

enum class StockMovementType {
    SETORAN_AWAL,
    SETORAN_TAMBAHAN,
    PENJUALAN,
    PENGEMBALIAN,
    KOREKSI
}

object AdminFeeType {
    const val FIXED = "FIXED"
    const val PERCENTAGE = "PERCENTAGE"
}

object ThemeMode {
    const val SYSTEM = "SYSTEM"
    const val LIGHT = "LIGHT"
    const val DARK = "DARK"
}

const val DEFAULT_WEB_PORTAL_BASE_URL = "https://lapakkita1.vercel.app"

fun sanitizeWebPortalBaseUrl(rawUrl: String?): String {
    val trimmed = rawUrl?.trim()?.trimEnd('/').orEmpty()
    if (trimmed.isEmpty()) return DEFAULT_WEB_PORTAL_BASE_URL
    val lower = trimmed.lowercase()
    if (lower.contains("ais-pre-") || lower.contains("ais-dev-") || lower.contains(".run.app")) {
        return DEFAULT_WEB_PORTAL_BASE_URL
    }
    return trimmed
}

object PosterTemplate {
    const val SOFT_EMERALD = "SOFT_EMERALD"
    const val WARM_CREAM = "WARM_CREAM"
    const val DARK_GOLD = "DARK_GOLD"
    const val FRESH_TERRACOTTA = "FRESH_TERRACOTTA"
    const val CUSTOM_IMAGE = "CUSTOM_IMAGE"
}

object ShopIconKey {
    const val STORE = "STORE"
    const val BAKERY = "BAKERY"
    const val CAFE = "CAFE"
    const val BASKET = "BASKET"
    const val RESTAURANT = "RESTAURANT"
    const val CUSTOM_PHOTO = "CUSTOM_PHOTO"
}

object HeaderBgColorKey {
    const val SOFT_EMERALD = "SOFT_EMERALD"
    const val OCEAN_TEAL = "OCEAN_TEAL"
    const val WARM_TERRACOTTA = "WARM_TERRACOTTA"
    const val ROYAL_SLATE = "ROYAL_SLATE"
    const val BERRY_PLUM = "BERRY_PLUM"
}

data class AdminFeeBreakdown(
    val sellingPrice: Double,
    val adminFee: Double,
    val sellerShare: Double
)

object AdminFeeCalculator {
    fun resolveEffectiveFee(seller: Seller?, settings: AppSettings): Pair<String, Double> {
        val type = seller?.customAdminFeeType?.takeIf {
            it == AdminFeeType.FIXED || it == AdminFeeType.PERCENTAGE
        } ?: settings.adminFeeType.takeIf {
            it == AdminFeeType.FIXED || it == AdminFeeType.PERCENTAGE
        } ?: AdminFeeType.FIXED

        val rawValue = if (seller?.customAdminFeeType != null && seller.customAdminFeeValue != null) {
            seller.customAdminFeeValue
        } else {
            settings.adminFeeValue
        }

        val clampedValue = when (type) {
            AdminFeeType.PERCENTAGE -> rawValue.coerceIn(0.0, 100.0)
            else -> rawValue.coerceIn(0.0, 10_000_000.0)
        }
        return type to clampedValue
    }

    fun calculate(sellingPrice: Double, feeType: String, feeValue: Double): AdminFeeBreakdown {
        val safePrice = sellingPrice.coerceAtLeast(0.0)
        val fee = when (feeType) {
            AdminFeeType.PERCENTAGE -> {
                val pct = feeValue.coerceIn(0.0, 100.0)
                ((safePrice * pct) / 100.0).roundToLong().toDouble()
            }
            else -> feeValue.coerceAtLeast(0.0)
        }.coerceAtMost(safePrice)

        val sellerShare = (safePrice - fee).coerceAtLeast(0.0)
        return AdminFeeBreakdown(
            sellingPrice = safePrice,
            adminFee = fee,
            sellerShare = sellerShare
        )
    }

    fun formatTariffLabel(feeType: String, feeValue: Double): String {
        return if (feeType == AdminFeeType.PERCENTAGE) {
            val formatted = if (feeValue % 1.0 == 0.0) feeValue.toInt().toString() else "%.1f".format(feeValue)
            "$formatted% dari harga jual"
        } else {
            "Rp ${"%,d".format(feeValue.toLong()).replace(',', '.')} / item"
        }
    }
}

object VendorCodeGenerator {
    private val random = SecureRandom()
    private val codeChars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val tokenChars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
    private val validCodeRegex = Regex("^LPK-[A-Z0-9]{6}$")
    private val validTokenRegex = Regex("^[a-zA-Z0-9_\\-]{12,64}$")

    fun generateVendorCode(): String {
        val suffix = buildString {
            repeat(6) {
                append(codeChars[random.nextInt(codeChars.length)])
            }
        }
        return "LPK-$suffix"
    }

    fun generateWriteToken(): String {
        return buildString {
            repeat(24) {
                append(tokenChars[random.nextInt(tokenChars.length)])
            }
        }
    }

    fun isValidVendorCode(code: String): Boolean = validCodeRegex.matches(code)
    fun isValidWriteToken(token: String): Boolean = validTokenRegex.matches(token)
}

@Entity(tableName = "shop_profiles")
data class ShopProfile(
    @PrimaryKey val id: Int = 1,
    val shopName: String = "Lapak Kita",
    val ownerName: String = "",
    val whatsappNumber: String = "",
    val address: String = "",
    val logoUri: String? = null,
    val footerMessage: String = "Terima kasih atas kunjungan dan kepercayaan Anda!",
    val shopIconKey: String = ShopIconKey.STORE,
    val headerBgColorKey: String = HeaderBgColorKey.SOFT_EMERALD
)

@Entity(tableName = "sellers")
data class Seller(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val whatsappNumber: String,
    val address: String = "",
    val notes: String = "",
    val status: SellerStatus = SellerStatus.AKTIF,
    val leaveStartDate: Long? = null,
    val leaveEndDate: Long? = null,
    val leaveReason: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val vendorCode: String = "",
    val writeToken: String = "",
    val customAdminFeeType: String? = null, // null = follow global setting, else FIXED / PERCENTAGE
    val customAdminFeeValue: Double? = null,
    val bankName: String = "",
    val bankAccountNumber: String = "",
    val bankAccountHolder: String = "",
    val ewalletType: String = "",
    val ewalletNumber: String = "",
    val ewalletHolder: String = ""
) {
    fun hasBankInfo(): Boolean = bankAccountNumber.isNotBlank()
    fun hasEwalletInfo(): Boolean = ewalletNumber.isNotBlank()
    fun hasAnyPaymentAccount(): Boolean = hasBankInfo() || hasEwalletInfo()
}

object SellerPaymentPresets {
    val BANKS = listOf("BCA", "BRI", "Mandiri", "BNI", "BSI", "SeaBank", "Jago", "CIMB")
    val EWALLETS = listOf("DANA", "GoPay", "OVO", "ShopeePay", "LinkAja")
}

@Entity(
    tableName = "products",
    foreignKeys = [
        ForeignKey(
            entity = Seller::class,
            parentColumns = ["id"],
            childColumns = ["sellerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sellerId")]
)
data class Product(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sellerId: Long,
    val name: String,
    val category: String = "Makanan",
    val unit: String = "pcs",
    val sellingPrice: Double,
    val sellerShare: Double,
    val adminProfitPerUnit: Double = sellingPrice - sellerShare,
    val photoUri: String? = null,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "stock_lots",
    foreignKeys = [
        ForeignKey(
            entity = Product::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Seller::class,
            parentColumns = ["id"],
            childColumns = ["sellerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("productId"), Index("sellerId")]
)
data class StockLot(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val sellerId: Long,
    val initialQty: Int,
    val currentQty: Int,
    val unit: String = "pcs",
    val sellingPrice: Double,
    val sellerShare: Double,
    val notes: String = "",
    val depositDate: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "stock_movements",
    foreignKeys = [
        ForeignKey(
            entity = Product::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Seller::class,
            parentColumns = ["id"],
            childColumns = ["sellerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("productId"), Index("sellerId")]
)
data class StockMovement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val sellerId: Long,
    val stockLotId: Long? = null,
    val type: StockMovementType,
    val quantityChange: Int,
    val finalStock: Int,
    val reasonOrNote: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "transactions")
data class LapakTransaction(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionNumber: String,
    val timestamp: Long = System.currentTimeMillis(),
    val totalAmount: Double,
    val totalItemsCount: Int,
    val cashReceived: Double,
    val changeGiven: Double,
    val paymentMethod: String = "Tunai",
    val totalAdminProfit: Double,
    val totalSellerShare: Double,
    val isCancelled: Boolean = false,
    val cancellationReason: String? = null,
    val cancelledAt: Long? = null
)

@Entity(
    tableName = "transaction_items",
    foreignKeys = [
        ForeignKey(
            entity = LapakTransaction::class,
            parentColumns = ["id"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("transactionId")]
)
data class TransactionItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionId: Long,
    val productId: Long,
    val sellerId: Long,
    val stockLotId: Long? = null,
    val productName: String,
    val sellerName: String, // FOR ADMIN INTERNAL AUDIT ONLY - NEVER EXPOSED ON CUSTOMER RECEIPT
    val unit: String = "pcs",
    val unitPrice: Double,
    val sellerSharePerUnit: Double,
    val adminProfitPerUnit: Double,
    val quantity: Int,
    val subtotal: Double,
    val totalSellerShare: Double,
    val totalAdminProfit: Double,
    val isPaidToVendor: Boolean = false,
    val paymentBatchId: String? = null
)

@Entity(
    tableName = "seller_payments",
    foreignKeys = [
        ForeignKey(
            entity = Seller::class,
            parentColumns = ["id"],
            childColumns = ["sellerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sellerId")]
)
data class SellerPayment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sellerId: Long,
    val paymentDate: Long = System.currentTimeMillis(),
    val amount: Double,
    val notes: String = "",
    val paymentMethod: String = "Tunai",
    val paymentBatchId: String? = null
)

@Entity(tableName = "operating_expenses")
data class OperatingExpense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amount: Double,
    val expenseDate: Long = System.currentTimeMillis(),
    val notes: String = ""
)

@Entity(
    tableName = "seller_status_history",
    foreignKeys = [
        ForeignKey(
            entity = Seller::class,
            parentColumns = ["id"],
            childColumns = ["sellerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sellerId")]
)
data class SellerStatusHistory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sellerId: Long,
    val previousStatus: SellerStatus,
    val newStatus: SellerStatus,
    val reason: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

object OperationalCycleHelper {
    private val wibTimeZone: java.util.TimeZone = java.util.TimeZone.getTimeZone("Asia/Jakarta")

    /**
     * Determines the operational sales cycle ID (yyyy-MM-dd) in WIB (Asia/Jakarta).
     * - If local WIB hour >= resetHour (default 17:00): belongs to the NEW cycle (for tomorrow's sales).
     * - If local WIB hour < resetHour (00:00..16:59): stays in the SAME cycle started at yesterday's 17:00,
     *   so evening deliveries are never wiped when passing 00:00 midnight.
     */
    fun getOperationalCycleDate(
        resetHour: Int = 17,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val safeHour = resetHour.coerceIn(0, 23)
        val cal = java.util.Calendar.getInstance(wibTimeZone).apply {
            timeInMillis = nowMillis
        }
        val currentHour = cal.get(java.util.Calendar.HOUR_OF_DAY)
        if (safeHour > 0 && currentHour >= safeHour) {
            cal.add(java.util.Calendar.DAY_OF_MONTH, 1)
        }
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = wibTimeZone
        }
        return sdf.format(cal.time)
    }

    fun operationalCycleBoundsWib(
        cycleDateStr: String,
        resetHour: Int = 17
    ): Pair<Long, Long> {
        val safeHour = resetHour.coerceIn(0, 23)
        if (safeHour == 0) {
            return DailyClosingHelper.dayBoundsWib(cycleDateStr)
        }
        val parser = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = wibTimeZone
        }
        val parsedDate = runCatching { parser.parse(cycleDateStr) }.getOrNull() ?: java.util.Date()
        val startCal = java.util.Calendar.getInstance(wibTimeZone).apply {
            time = parsedDate
            add(java.util.Calendar.DAY_OF_MONTH, -1)
            set(java.util.Calendar.HOUR_OF_DAY, safeHour)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val endCal = java.util.Calendar.getInstance(wibTimeZone).apply {
            time = parsedDate
            set(java.util.Calendar.HOUR_OF_DAY, safeHour - 1)
            set(java.util.Calendar.MINUTE, 59)
            set(java.util.Calendar.SECOND, 59)
            set(java.util.Calendar.MILLISECOND, 999)
        }
        return startCal.timeInMillis to endCal.timeInMillis
    }

    fun isOperationalCutoffClosing(
        autoClosingHour: Int,
        autoClosingMinute: Int,
        autoResetHour: Int = 17
    ): Boolean {
        val safeReset = autoResetHour.coerceIn(0, 23)
        if (safeReset <= 0) return false
        val safeCloseMin = autoClosingHour.coerceIn(0, 23) * 60 + autoClosingMinute.coerceIn(0, 59)
        return safeCloseMin <= safeReset * 60
    }

    fun hasPassedOperationalClosingTime(
        cycleDateStr: String,
        closingHour: Int,
        closingMinute: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val parser = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = wibTimeZone
        }
        val parsed = runCatching { parser.parse(cycleDateStr) }.getOrNull() ?: return false
        val closeCal = java.util.Calendar.getInstance(wibTimeZone).apply {
            time = parsed
            set(java.util.Calendar.HOUR_OF_DAY, closingHour.coerceIn(0, 23))
            set(java.util.Calendar.MINUTE, closingMinute.coerceIn(0, 59))
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        return nowMillis >= closeCal.timeInMillis
    }

    fun formatResetHour(hour: Int): String {
        return String.format(java.util.Locale.US, "%02d:00", hour.coerceIn(0, 23))
    }

    fun formatCutoffMinuteBefore(hour: Int): String {
        val prevHour = (hour.coerceIn(0, 23) + 23) % 24
        return String.format(java.util.Locale.US, "%02d:59", prevHour)
    }
}

object AutoClosingLeftoverMode {
    const val RESET_ZERO = "RESET_ZERO"
    const val CARRY_OVER = "CARRY_OVER"

    fun label(mode: String): String = when (mode.uppercase()) {
        CARRY_OVER -> "Bawa Sisa ke Stok Besok (Carry Over)"
        else -> "Reset Sisa ke 0 (Dikembalikan ke Penyetor)"
    }

    fun shortLabel(mode: String): String = when (mode.uppercase()) {
        CARRY_OVER -> "Bawa ke Besok"
        else -> "Reset ke 0 (Retur)"
    }
}

object DailyClosingTriggerType {
    const val AUTO = "AUTO"
    const val MANUAL = "MANUAL"
}

object PrinterPaperSize {
    const val MM_58 = "58MM"
    const val MM_80 = "80MM"
    const val A4 = "A4"

    fun columnsFor(paperSize: String): Int = when (paperSize.uppercase()) {
        MM_80 -> 48
        A4 -> 64
        else -> 32
    }

    fun labelFor(paperSize: String): String = when (paperSize.uppercase()) {
        MM_80 -> "80 mm (Thermal Lebar)"
        A4 -> "A4 (Printer Biasa / PDF)"
        else -> "58 mm (Thermal Standar)"
    }

    fun label(paperSize: String): String = labelFor(paperSize)
}

object DailyClosingHelper {
    private val wibTimeZone: java.util.TimeZone = java.util.TimeZone.getTimeZone("Asia/Jakarta")

    fun dateStringFromMillis(millis: Long): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = wibTimeZone
        }
        return sdf.format(java.util.Date(millis))
    }

    fun todayDateString(nowMillis: Long = System.currentTimeMillis()): String =
        dateStringFromMillis(nowMillis)

    fun formatDisplayDate(dateStr: String): String {
        return runCatching {
            val parser = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                timeZone = wibTimeZone
            }
            val parsed = parser.parse(dateStr) ?: return dateStr
            val fmt = java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale("id", "ID")).apply {
                timeZone = wibTimeZone
            }
            fmt.format(parsed)
        }.getOrDefault(dateStr)
    }

    fun formatTimeWib(hour: Int, minute: Int): String {
        return String.format(java.util.Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
    }

    fun formatTime(hour: Int, minute: Int): String = formatTimeWib(hour, minute)

    fun currentWibMinutesOfDay(nowMillis: Long = System.currentTimeMillis()): Int {
        val cal = java.util.Calendar.getInstance(wibTimeZone).apply {
            timeInMillis = nowMillis
        }
        return cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
    }

    fun hasPassedScheduledTimeToday(
        scheduledHour: Int,
        scheduledMinute: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val scheduledTotal = scheduledHour.coerceIn(0, 23) * 60 + scheduledMinute.coerceIn(0, 59)
        return currentWibMinutesOfDay(nowMillis) >= scheduledTotal
    }

    fun dayBoundsWib(dateStr: String): Pair<Long, Long> {
        val parser = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = wibTimeZone
        }
        val startCal = java.util.Calendar.getInstance(wibTimeZone).apply {
            time = parser.parse(dateStr) ?: java.util.Date()
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val endCal = java.util.Calendar.getInstance(wibTimeZone).apply {
            timeInMillis = startCal.timeInMillis
            set(java.util.Calendar.HOUR_OF_DAY, 23)
            set(java.util.Calendar.MINUTE, 59)
            set(java.util.Calendar.SECOND, 59)
            set(java.util.Calendar.MILLISECOND, 999)
        }
        return startCal.timeInMillis to endCal.timeInMillis
    }

    fun yesterdayDateString(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = java.util.Calendar.getInstance(wibTimeZone).apply {
            timeInMillis = nowMillis
            add(java.util.Calendar.DAY_OF_YEAR, -1)
        }
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = wibTimeZone
        }
        return fmt.format(cal.time)
    }

    fun utcPickerMillisToWibDateString(utcMillis: Long): String {
        val utcCal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = utcMillis
        }
        val y = utcCal.get(java.util.Calendar.YEAR)
        val m = utcCal.get(java.util.Calendar.MONTH) + 1
        val d = utcCal.get(java.util.Calendar.DAY_OF_MONTH)
        return String.format(java.util.Locale.US, "%04d-%02d-%02d", y, m, d)
    }

    fun wibDateStringToUtcPickerMillis(dateStr: String): Long {
        val parts = dateStr.split("-")
        if (parts.size != 3) return System.currentTimeMillis()
        val y = parts[0].toIntOrNull() ?: return System.currentTimeMillis()
        val m = (parts[1].toIntOrNull() ?: 1) - 1
        val d = parts[2].toIntOrNull() ?: 1
        return java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            set(java.util.Calendar.YEAR, y)
            set(java.util.Calendar.MONTH, m)
            set(java.util.Calendar.DAY_OF_MONTH, d)
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun monthBoundsWib(year: Int, month1Based: Int): Pair<Long, Long> {
        val safeMonth = month1Based.coerceIn(1, 12)
        val startCal = java.util.Calendar.getInstance(wibTimeZone).apply {
            set(java.util.Calendar.YEAR, year)
            set(java.util.Calendar.MONTH, safeMonth - 1)
            set(java.util.Calendar.DAY_OF_MONTH, 1)
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val endCal = java.util.Calendar.getInstance(wibTimeZone).apply {
            timeInMillis = startCal.timeInMillis
            set(java.util.Calendar.DAY_OF_MONTH, getActualMaximum(java.util.Calendar.DAY_OF_MONTH))
            set(java.util.Calendar.HOUR_OF_DAY, 23)
            set(java.util.Calendar.MINUTE, 59)
            set(java.util.Calendar.SECOND, 59)
            set(java.util.Calendar.MILLISECOND, 999)
        }
        return startCal.timeInMillis to endCal.timeInMillis
    }
}

data class DailyClosingItemRecord(
    val sellerId: Long = 0L,
    val sellerName: String = "",
    val vendorCode: String = "",
    val productId: Long = 0L,
    val productName: String = "",
    val unit: String = "pcs",
    val qtyIn: Int = 0,
    val qtySold: Int = 0,
    val qtyLeftover: Int = 0,
    val sellingPrice: Double = 0.0,
    val omzet: Double = 0.0,
    val sellerShare: Double = 0.0,
    val adminProfit: Double = 0.0
)

@Entity(tableName = "daily_closing_archives")
data class DailyClosingArchive(
    @PrimaryKey val closingDate: String, // yyyy-MM-dd in WIB (strictly 1 archive per date)
    val closedAtMillis: Long = System.currentTimeMillis(),
    val triggerType: String = DailyClosingTriggerType.AUTO, // AUTO or MANUAL
    val leftoverMode: String = AutoClosingLeftoverMode.RESET_ZERO, // RESET_ZERO or CARRY_OVER
    val totalTransactions: Int = 0,
    val totalItemsIn: Int = 0,
    val totalItemsSold: Int = 0,
    val totalItemsLeftover: Int = 0,
    val totalOmzet: Double = 0.0,
    val totalSellerShare: Double = 0.0,
    val totalAdminProfit: Double = 0.0,
    val totalOperatingExpenses: Double = 0.0,
    val netProfit: Double = 0.0,
    val itemsBreakdownJson: String = "[]"
)

@Entity(tableName = "processed_web_deliveries")
data class ProcessedWebDelivery(
    @PrimaryKey val deliveryKey: String,
    val submissionId: String = "",
    val vendorCode: String = "",
    val productId: Long = 0L,
    val productName: String = "",
    val qty: Int = 0,
    val source: String = "Web Penyetor",
    val deliveryTimestamp: Long = System.currentTimeMillis(),
    val processedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "app_settings")
data class AppSettings(
    @PrimaryKey val id: Int = 1,
    val themeMode: String = ThemeMode.SYSTEM, // SYSTEM, LIGHT, DARK
    val language: String = "id", // id, en
    val isGoogleDriveConnected: Boolean = false,
    val lastBackupDate: Long? = null,
    val driveAccountEmail: String? = null,
    val adminFeeType: String = AdminFeeType.FIXED, // FIXED, PERCENTAGE
    val adminFeeValue: Double = 2000.0,
    val webPortalBaseUrl: String = DEFAULT_WEB_PORTAL_BASE_URL,
    val posterTemplate: String = PosterTemplate.SOFT_EMERALD,
    val posterIntroText: String = "Menu Fresh & Ready Stok Hari Ini!",
    val posterOutroText: String = "Yuk pesan sekarang sebelum kehabisan!",
    val posterShowLogo: Boolean = true,
    val posterShowShopName: Boolean = true,
    val posterShowContact: Boolean = true,
    val posterCustomBgUri: String? = null,
    val autoResetStockEnabled: Boolean = false,
    val autoResetHour: Int = 17,
    val lastStockResetCycleId: String = "",
    // Auto Tutup Buku Harian (default ON at 16:59 WIB operational cutoff: 17:00 -> 16:59 next day)
    val autoClosingEnabled: Boolean = true,
    val autoClosingHour: Int = 16,
    val autoClosingMinute: Int = 59,
    val autoClosingLeftoverMode: String = AutoClosingLeftoverMode.RESET_ZERO,
    val lastClosedDate: String = "",
    // Kustomisasi Pengguna (Tampilan HP Kasir / Karyawan)
    val cashierShowOmzet: Boolean = false,
    val cashierShowProfit: Boolean = false,
    val cashierShowExpenses: Boolean = false,
    // Kustomisasi Print & Printer Bluetooth
    val printerName: String = "",
    val printerAddress: String = "",
    val printerPaperSize: String = PrinterPaperSize.MM_58,
    // Timestamp terakhir Tutup Buku Harian atau Reset Stok Harian (menjadi batas awal siklus soldCount berjalan)
    val lastCycleResetAtMillis: Long = 0L
)

data class SoldItemSummary(
    val productName: String,
    val unit: String = "pcs",
    val quantity: Int,
    val sellerSharePerUnit: Double,
    val totalSellerShare: Double
)

enum class SellerPayoutScope {
    TODAY_ONLY,
    YESTERDAY_ONLY,
    SPECIFIC_DATE,
    ALL_UNPAID
}

data class SellerPayoutPreview(
    val scope: SellerPayoutScope,
    val periodLabel: String,
    val salesDateLabel: String = periodLabel,
    val selectedDateMillis: Long? = null,
    val soldItems: List<SoldItemSummary>,
    val itemIds: List<Long>,
    val affectedTransactionIds: Set<Long>,
    val totalRightsForScope: Double,
    val todayUnpaidTotal: Double,
    val yesterdayUnpaidTotal: Double = 0.0,
    val yesterdayDateLabel: String = "",
    val allUnpaidTotal: Double,
    val previousDaysUnpaidTotal: Double
)

data class SellerPaymentBatchResult(
    val payment: SellerPayment,
    val soldItems: List<SoldItemSummary>,
    val periodLabel: String,
    val salesDateLabel: String = periodLabel,
    val remainingBalanceAfterPayment: Double,
    val affectedTransactionIds: Set<Long>
)

data class HistoricalPaidCleanupResult(
    val markedItemsCount: Int,
    val affectedTransactionIds: Set<Long>,
    val affectedSellerIds: Set<Long>
)

enum class SupplierSalesPeriodFilter {
    TODAY,
    YESTERDAY,
    LAST_7_DAYS,
    CUSTOM_DATE,
    CUSTOM_MONTH
}

enum class SupplierSalesStatusFilter {
    ALL,
    UNPAID,
    PAID
}

data class SupplierSaleLineItem(
    val transactionId: Long,
    val transactionItemId: Long,
    val transactionNumber: String,
    val timestamp: Long,
    val productName: String,
    val quantity: Int,
    val unit: String,
    val unitPrice: Double,
    val subtotal: Double,
    val sellerSharePerUnit: Double,
    val totalSellerShare: Double,
    val totalAdminProfit: Double,
    val paymentMethod: String,
    val isPaidToVendor: Boolean,
    val paymentBatchId: String? = null
)

data class SupplierSalesListSnapshot(
    val seller: Seller,
    val periodFilter: SupplierSalesPeriodFilter,
    val statusFilter: SupplierSalesStatusFilter,
    val periodLabel: String,
    val statusLabel: String,
    val totalQtySold: Int,
    val totalGrossOmzet: Double,
    val totalCommission: Double,
    val totalSellerShare: Double,
    val unpaidSellerShare: Double,
    val paidSellerShare: Double,
    val entries: List<SupplierSaleLineItem>,
    val generatedAtMillis: Long = System.currentTimeMillis()
)

data class ProductSaleHistoryEntry(
    val transactionId: Long,
    val transactionItemId: Long,
    val transactionNumber: String,
    val timestamp: Long,
    val quantity: Int,
    val unit: String,
    val unitPrice: Double,
    val sellerSharePerUnit: Double,
    val totalSellerShare: Double,
    val subtotal: Double,
    val paymentMethod: String,
    val isPaidToVendor: Boolean,
    val paymentBatchId: String? = null
)

data class ProductSoldCorrectionResult(
    val productId: Long,
    val previousSoldCount: Int,
    val newSoldCount: Int,
    val delta: Int,
    val affectedTransactionIds: Set<Long>
)
