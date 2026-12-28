package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.data.model.Seller
import com.example.data.model.SellerPayment
import com.example.data.model.ShopProfile
import com.example.data.model.SoldItemSummary
import com.example.ui.viewmodel.LapakViewModel
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SellerPaymentReceiptImageGenerator {

    private const val IMAGE_WIDTH = 1080
    private const val OUTER_MARGIN = 48f
    private const val CARD_PADDING = 56f

    private val COLOR_OUTER_BG = Color.parseColor("#EEF4F1")
    private val COLOR_CARD_BG = Color.parseColor("#FFFFFF")
    private val COLOR_CARD_BORDER = Color.parseColor("#D5E2DC")
    private val COLOR_DIVIDER = Color.parseColor("#E3EAE7")
    private val COLOR_EMERALD_PRIMARY = Color.parseColor("#1B6B50")
    private val COLOR_EMERALD_DARK = Color.parseColor("#0F4A36")
    private val COLOR_EMERALD_MINT_BG = Color.parseColor("#DDF4E9")
    private val COLOR_TEXT_PRIMARY = Color.parseColor("#1A2320")
    private val COLOR_TEXT_SECONDARY = Color.parseColor("#5B6B65")
    private val COLOR_TEXT_ACCENT = Color.parseColor("#B45309")

    fun generateReceiptBitmap(
        payment: SellerPayment,
        seller: Seller,
        remainingBalance: Double,
        shopProfile: ShopProfile,
        soldItems: List<SoldItemSummary>,
        periodLabel: String
    ): Bitmap {
        val idLocale = Locale.forLanguageTag("id-ID")
        val payDateStr = SimpleDateFormat("dd MMMM yyyy HH:mm", idLocale).format(Date(payment.paymentDate))
        val effectiveSalesDate = periodLabel.ifBlank {
            SimpleDateFormat("dd MMMM yyyy", idLocale).format(Date(payment.paymentDate))
        }
        val paymentNumber = "PAY-${payment.id}-${payment.paymentDate % 10000}"
        val totalSoldRights = soldItems.sumOf { it.totalSellerShare }
        val totalRightsTitle = when {
            effectiveSalesDate.startsWith("Semua", ignoreCase = true) -> "TOTAL HAK PERIODE"
            effectiveSalesDate.contains("Hari Ini", ignoreCase = true) -> "TOTAL HAK HARI INI"
            else -> "TOTAL HAK PENJUALAN"
        }

        val contentWidth = (IMAGE_WIDTH - OUTER_MARGIN * 2f - CARD_PADDING * 2f).toInt()

        // Text paints
        val shopNamePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textSize = 42f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val shopSubPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SECONDARY
            textSize = 27f
            typeface = Typeface.DEFAULT
        }
        val sectionTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textSize = 31f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SECONDARY
            textSize = 27f
            typeface = Typeface.DEFAULT
        }
        val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textSize = 27f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val valueBoldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textSize = 27f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valueEmeraldBoldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_EMERALD_PRIMARY
            textSize = 27f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textSize = 29f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemSubPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SECONDARY
            textSize = 25f
            typeface = Typeface.DEFAULT
        }
        val itemTotalPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textSize = 29f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val totalTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val totalValuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_EMERALD_DARK
            textSize = 33f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val paidBoxLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_EMERALD_DARK
            textSize = 25f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val paidBoxAmountPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_EMERALD_DARK
            textSize = 58f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val signLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SECONDARY
            textSize = 26f
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.CENTER
        }
        val signNamePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textSize = 27f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val footerHintPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SECONDARY
            textSize = 22f
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.CENTER
        }

        // Pre-build layouts to calculate exact dynamic height
        val shopNameLayout = buildStaticLayout(
            shopProfile.shopName.ifBlank { "LAPAK KITA" }.uppercase(idLocale),
            shopNamePaint,
            contentWidth,
            Layout.Alignment.ALIGN_CENTER
        )
        val addressLayout = if (shopProfile.address.isNotBlank()) {
            buildStaticLayout(shopProfile.address, shopSubPaint, contentWidth, Layout.Alignment.ALIGN_CENTER)
        } else null
        val waShopLayout = if (shopProfile.whatsappNumber.isNotBlank()) {
            buildStaticLayout("WhatsApp Lapak: ${shopProfile.whatsappNumber}", shopSubPaint, contentWidth, Layout.Alignment.ALIGN_CENTER)
        } else null

        val metaRows = buildList {
            add(Triple("Tgl. Bayar", payDateStr, COLOR_TEXT_PRIMARY))
            add(Triple("Hasil Jualan", effectiveSalesDate, COLOR_EMERALD_PRIMARY))
            add(Triple("Penyetor", seller.name, COLOR_EMERALD_PRIMARY))
            if (seller.whatsappNumber.isNotBlank()) {
                add(Triple("No. WhatsApp", seller.whatsappNumber, COLOR_TEXT_PRIMARY))
            }
            add(Triple("Metode Payout", payment.paymentMethod, COLOR_TEXT_PRIMARY))
            if (payment.notes.isNotBlank()) {
                add(Triple("Catatan", payment.notes, COLOR_TEXT_PRIMARY))
            }
        }
        val metaValueLayouts = metaRows.map { (_, value, _) ->
            buildStaticLayout(value, valuePaint, (contentWidth * 0.62f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
        }

        val itemTitleLayouts = soldItems.map { item ->
            buildStaticLayout(item.productName, itemTitlePaint, (contentWidth * 0.65f).toInt(), Layout.Alignment.ALIGN_NORMAL)
        }

        val itemsHeaderLayout = if (soldItems.isNotEmpty()) {
            buildStaticLayout(
                "RINCIAN MENU TERJUAL ($effectiveSalesDate):",
                valueBoldPaint,
                contentWidth,
                Layout.Alignment.ALIGN_NORMAL
            )
        } else null

        // Calculate total height
        var calcHeight = OUTER_MARGIN + CARD_PADDING
        calcHeight += shopNameLayout.height + 10f
        if (addressLayout != null) calcHeight += addressLayout.height + 6f
        if (waShopLayout != null) calcHeight += waShopLayout.height + 4f
        calcHeight += 32f + 2f + 32f // divider
        calcHeight += 38f + 10f + 32f // receipt title + no
        calcHeight += 30f + 2f + 28f // divider

        metaRows.forEachIndexed { idx, _ ->
            calcHeight += maxOf(34f, metaValueLayouts[idx].height.toFloat()) + 12f
        }
        calcHeight += 24f + 2f + 28f // divider

        if (soldItems.isNotEmpty() && itemsHeaderLayout != null) {
            calcHeight += itemsHeaderLayout.height + 18f
            soldItems.forEachIndexed { idx, _ ->
                val rowH = maxOf(itemTitleLayouts[idx].height + 34f, 66f)
                calcHeight += rowH + 18f
            }
            calcHeight += 12f + 2f + 26f // divider
            calcHeight += 44f + 26f // total rights row
        }

        val paidBoxHeight = 162f
        calcHeight += paidBoxHeight + 28f
        calcHeight += 42f // remaining balance row
        calcHeight += 28f + 2f + 32f // divider
        calcHeight += 34f + 86f + 36f // signature block
        calcHeight += CARD_PADDING + 20f + 34f + OUTER_MARGIN // footer watermark + outer margin

        val bitmap = Bitmap.createBitmap(IMAGE_WIDTH, calcHeight.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Outer soft background
        canvas.drawColor(COLOR_OUTER_BG)

        // Card container
        val cardRect = RectF(
            OUTER_MARGIN,
            OUTER_MARGIN,
            IMAGE_WIDTH - OUTER_MARGIN,
            calcHeight - OUTER_MARGIN - 54f
        )
        val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_CARD_BG }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_CARD_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(cardRect, 36f, 36f, cardFillPaint)
        canvas.drawRoundRect(cardRect, 36f, 36f, cardBorderPaint)

        // Top accent bar inside card
        canvas.save()
        val clipPath = android.graphics.Path().apply {
            addRoundRect(cardRect, 36f, 36f, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clipPath)
        val topAccentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_EMERALD_PRIMARY }
        canvas.drawRect(cardRect.left, cardRect.top, cardRect.right, cardRect.top + 14f, topAccentPaint)
        canvas.restore()

        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_DIVIDER
            strokeWidth = 2.5f
        }
        val leftX = OUTER_MARGIN + CARD_PADDING
        val rightX = IMAGE_WIDTH - OUTER_MARGIN - CARD_PADDING
        var y = OUTER_MARGIN + CARD_PADDING

        // Header
        drawStaticLayout(canvas, shopNameLayout, leftX, y)
        y += shopNameLayout.height + 10f
        if (addressLayout != null) {
            drawStaticLayout(canvas, addressLayout, leftX, y)
            y += addressLayout.height + 6f
        }
        if (waShopLayout != null) {
            drawStaticLayout(canvas, waShopLayout, leftX, y)
            y += waShopLayout.height + 4f
        }

        y += 32f
        canvas.drawLine(leftX, y, rightX, y, dividerPaint)
        y += 34f

        val centerX = IMAGE_WIDTH / 2f
        sectionTitlePaint.textAlign = Paint.Align.CENTER
        canvas.drawText("BUKTI PEMBAYARAN HAK PENYETOR", centerX, y + 26f, sectionTitlePaint)
        y += 40f
        shopSubPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("No: $paymentNumber", centerX, y + 24f, shopSubPaint)
        shopSubPaint.textAlign = Paint.Align.LEFT
        y += 36f

        y += 26f
        canvas.drawLine(leftX, y, rightX, y, dividerPaint)
        y += 28f

        // Metadata rows
        metaRows.forEachIndexed { idx, (label, value, color) ->
            canvas.drawText(label, leftX, y + 25f, labelPaint)
            val valPaint = TextPaint(
                if (label == "Hasil Jualan" || label == "Penyetor" || label == "Metode Payout") valueBoldPaint else valuePaint
            ).apply {
                this.color = color
            }
            val valLayout = buildStaticLayout(value, valPaint, (contentWidth * 0.62f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
            drawStaticLayout(canvas, valLayout, rightX - valLayout.width, y)
            y += maxOf(34f, valLayout.height.toFloat()) + 12f
        }

        y += 20f
        canvas.drawLine(leftX, y, rightX, y, dividerPaint)
        y += 28f

        // Sold items list
        if (soldItems.isNotEmpty() && itemsHeaderLayout != null) {
            drawStaticLayout(canvas, itemsHeaderLayout, leftX, y)
            y += itemsHeaderLayout.height + 18f

            soldItems.forEachIndexed { idx, item ->
                val titleLayout = itemTitleLayouts[idx]
                drawStaticLayout(canvas, titleLayout, leftX, y)
                val subText = "${item.quantity} ${item.unit} x ${LapakViewModel.formatRupiah(item.sellerSharePerUnit)}"
                canvas.drawText(subText, leftX, y + titleLayout.height + 26f, itemSubPaint)
                canvas.drawText(
                    LapakViewModel.formatRupiah(item.totalSellerShare),
                    rightX,
                    y + 30f,
                    itemTotalPaint
                )
                val rowH = maxOf(titleLayout.height + 34f, 66f)
                y += rowH + 18f
            }

            y += 10f
            canvas.drawLine(leftX, y, rightX, y, dividerPaint)
            y += 28f

            canvas.drawText(totalRightsTitle, leftX, y + 28f, totalTitlePaint)
            canvas.drawText(LapakViewModel.formatRupiah(totalSoldRights), rightX, y + 30f, totalValuePaint)
            y += 46f + 22f
        }

        // Highlight Amount Paid Mint Box
        val paidBoxRect = RectF(leftX, y, rightX, y + paidBoxHeight)
        val paidBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_EMERALD_MINT_BG }
        canvas.drawRoundRect(paidBoxRect, 24f, 24f, paidBoxPaint)
        canvas.drawText("JUMLAH DIBAYARKAN", centerX, y + 54f, paidBoxLabelPaint)
        canvas.drawText(LapakViewModel.formatRupiah(payment.amount), centerX, y + 124f, paidBoxAmountPaint)
        y += paidBoxHeight + 28f

        // Remaining balance row
        canvas.drawText("Sisa Hak Belum Dibayar:", leftX, y + 26f, valueBoldPaint)
        val remPaint = TextPaint(valueBoldPaint).apply {
            textAlign = Paint.Align.RIGHT
            color = if (remainingBalance <= 0.0) COLOR_EMERALD_PRIMARY else COLOR_TEXT_ACCENT
        }
        canvas.drawText(LapakViewModel.formatRupiah(remainingBalance), rightX, y + 26f, remPaint)
        y += 44f

        y += 22f
        canvas.drawLine(leftX, y, rightX, y, dividerPaint)
        y += 34f

        // Signature block
        val leftSignX = leftX + contentWidth * 0.25f
        val rightSignX = leftX + contentWidth * 0.75f
        canvas.drawText("Penerima (Penyetor),", leftSignX, y + 24f, signLabelPaint)
        canvas.drawText("Admin Lapak,", rightSignX, y + 24f, signLabelPaint)
        y += 116f
        canvas.drawText("( ${seller.name} )", leftSignX, y, signNamePaint)
        val ownerLabel = shopProfile.ownerName.ifBlank { "Admin" }
        canvas.drawText("( $ownerLabel )", rightSignX, y, signNamePaint)

        // Subtle bottom timestamp/app note outside card
        val footerY = calcHeight - OUTER_MARGIN - 12f
        val footerText = "Dicetak dari Lapak Kita • ${SimpleDateFormat("dd/MM/yyyy HH:mm", idLocale).format(Date())}"
        canvas.drawText(footerText, centerX, footerY, footerHintPaint)

        return bitmap
    }

    private fun buildStaticLayout(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        alignment: Layout.Alignment
    ): StaticLayout {
        val safeWidth = width.coerceAtLeast(10)
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, safeWidth)
            .setAlignment(alignment)
            .setLineSpacing(4f, 1f)
            .setIncludePad(false)
            .build()
    }

    private fun drawStaticLayout(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    fun saveReceiptImageToGallery(
        context: Context,
        bitmap: Bitmap,
        paymentId: Long
    ): Result<String> {
        return try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "LapakKita_Struk_PAY${paymentId}_$timestamp.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Lapak Kita")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return Result.failure(IllegalStateException("Gagal membuat file di Galeri"))

            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: return Result.failure(IllegalStateException("Gagal menulis gambar ke Galeri"))

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            Result.success(fileName)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun shareReceiptImage(
        context: Context,
        bitmap: Bitmap,
        paymentId: Long,
        caption: String,
        targetPackage: String? = null
    ) {
        val cacheFolder = File(context.cacheDir, "reports").apply { mkdirs() }
        val imageFile = File(cacheFolder, "struk_pay_${paymentId}_${System.currentTimeMillis()}.png")
        FileOutputStream(imageFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            imageFile
        )

        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            if (caption.isNotBlank()) {
                putExtra(Intent.EXTRA_TEXT, caption)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (!targetPackage.isNullOrBlank()) {
            val targeted = Intent(baseIntent).apply { setPackage(targetPackage) }
            try {
                context.startActivity(targeted)
                return
            } catch (_: Exception) {
                // Fallback to chooser below
            }
        }
        val chooser = Intent.createChooser(baseIntent, "Bagikan Gambar Struk Pembayaran").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
