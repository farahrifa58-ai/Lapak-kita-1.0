package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.model.ShopProfile
import com.example.data.model.SupplierSalesListSnapshot
import com.example.ui.viewmodel.LapakViewModel
import com.example.util.SellerReportExporter.SavedReportFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Dedicated exporter for "List Penjualan Supplier" (WhatsApp text, A4 PDF, and OOXML Excel .xlsx).
 */
object SupplierSalesExporter {

    private const val MIME_PDF = "application/pdf"
    private const val MIME_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    private val wibTimeZone = TimeZone.getTimeZone("Asia/Jakarta")

    private fun formatDateTimeWib(millis: Long): String {
        val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).apply {
            timeZone = wibTimeZone
        }
        return sdf.format(Date(millis))
    }

    private fun formatFileStamp(millis: Long): String {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).apply {
            timeZone = wibTimeZone
        }
        return sdf.format(Date(millis))
    }

    private fun sanitizeFileToken(raw: String): String {
        return raw.trim()
            .replace(Regex("[^a-zA-Z0-9]+"), "_")
            .trim('_')
            .take(36)
            .ifBlank { "Supplier" }
    }

    /**
     * Builds WhatsApp-ready chronological transaction list for a specific supplier.
     */
    fun buildWhatsAppText(
        shopProfile: ShopProfile,
        snapshot: SupplierSalesListSnapshot
    ): String {
        val shopName = shopProfile.shopName.ifBlank { "Lapak Kita" }.uppercase()
        val sb = StringBuilder()
        sb.append("================================\n")
        sb.append("*LIST PENJUALAN SUPPLIER*\n")
        sb.append("*$shopName*\n")
        sb.append("================================\n")
        sb.append("Supplier : ${snapshot.seller.name}")
        if (snapshot.seller.vendorCode.isNotBlank()) {
            sb.append(" [${snapshot.seller.vendorCode}]")
        }
        sb.append("\n")
        sb.append("Periode  : ${snapshot.periodLabel}\n")
        sb.append("Status   : ${snapshot.statusLabel}\n")
        sb.append("--------------------------------\n")
        sb.append("*RINGKASAN:*\n")
        sb.append("• Total Terjual  : ${snapshot.totalQtySold} pcs\n")
        sb.append("• Omzet Kotor    : ${LapakViewModel.formatRupiah(snapshot.totalGrossOmzet)}\n")
        sb.append("• Komisi Lapak   : ${LapakViewModel.formatRupiah(snapshot.totalCommission)}\n")
        sb.append("• Hak Supplier   : *${LapakViewModel.formatRupiah(snapshot.totalSellerShare)}*\n")
        if (snapshot.unpaidSellerShare > 0.0) {
            sb.append("• Belum Dibayar  : ${LapakViewModel.formatRupiah(snapshot.unpaidSellerShare)}\n")
        }
        sb.append("--------------------------------\n")
        sb.append("*RINCIAN TRANSAKSI (${snapshot.entries.size} item):*\n")
        if (snapshot.entries.isEmpty()) {
            sb.append("(Belum ada transaksi penjualan pada periode/status ini)\n")
        } else {
            snapshot.entries.forEachIndexed { idx, entry ->
                val statusTag = if (entry.isPaidToVendor) "LUNAS" else "BELUM DIBAYAR"
                sb.append("${idx + 1}. ${formatDateTimeWib(entry.timestamp)} • ${entry.transactionNumber}\n")
                sb.append("   ${entry.productName} (${entry.quantity} ${entry.unit}) → Hak: ${LapakViewModel.formatRupiah(entry.totalSellerShare)} [$statusTag]\n")
            }
        }
        sb.append("================================\n")
        sb.append("Dicetak: ${formatDateTimeWib(snapshot.generatedAtMillis)} WIB\n")
        sb.append("Admin: ${shopProfile.ownerName} (${shopProfile.shopName})\n")
        return sb.toString()
    }

    fun savePdfWithResult(
        context: Context,
        shopProfile: ShopProfile,
        snapshot: SupplierSalesListSnapshot
    ): Result<SavedReportFile> = runCatching {
        val bytes = generatePdfBytes(shopProfile, snapshot)
        val sellerToken = sanitizeFileToken(snapshot.seller.name)
        val fileName = "List_Penjualan_${sellerToken}_${formatFileStamp(snapshot.generatedAtMillis)}.pdf"
        saveBytesToDownloads(context, fileName, MIME_PDF, isExcel = false, bytes = bytes)
    }

    fun saveExcelWithResult(
        context: Context,
        shopProfile: ShopProfile,
        snapshot: SupplierSalesListSnapshot
    ): Result<SavedReportFile> = runCatching {
        val bytes = generateExcelBytes(shopProfile, snapshot)
        val sellerToken = sanitizeFileToken(snapshot.seller.name)
        val fileName = "List_Penjualan_${sellerToken}_${formatFileStamp(snapshot.generatedAtMillis)}.xlsx"
        saveBytesToDownloads(context, fileName, MIME_XLSX, isExcel = true, bytes = bytes)
    }

    fun shareReportFile(
        context: Context,
        shopProfile: ShopProfile,
        snapshot: SupplierSalesListSnapshot,
        isExcel: Boolean,
        preferWhatsApp: Boolean = false
    ): Result<String> = runCatching {
        val bytes = if (isExcel) generateExcelBytes(shopProfile, snapshot) else generatePdfBytes(shopProfile, snapshot)
        val ext = if (isExcel) "xlsx" else "pdf"
        val mime = if (isExcel) MIME_XLSX else MIME_PDF
        val sellerToken = sanitizeFileToken(snapshot.seller.name)
        val fileName = "List_Penjualan_${sellerToken}_${formatFileStamp(snapshot.generatedAtMillis)}.$ext"

        val exportDir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(exportDir, fileName)
        FileOutputStream(file).use { it.write(bytes) }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val caption = "List Penjualan ${snapshot.seller.name} (${snapshot.periodLabel} • ${snapshot.statusLabel})"
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, caption)
            putExtra(Intent.EXTRA_TEXT, caption)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (preferWhatsApp) setPackage("com.whatsapp")
        }

        try {
            val targetIntent = if (preferWhatsApp) shareIntent else Intent.createChooser(shareIntent, "Bagikan List Penjualan")
            targetIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(targetIntent)
        } catch (_: Exception) {
            val fallback = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, caption)
                    putExtra(Intent.EXTRA_TEXT, caption)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Bagikan List Penjualan"
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(fallback)
        }
        fileName
    }

    private fun saveBytesToDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        isExcel: Boolean,
        bytes: ByteArray
    ): SavedReportFile {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val relPath = "${Environment.DIRECTORY_DOWNLOADS}/LapakKita"
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, relPath)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri: Uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Gagal membuat file di folder Downloads")
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IllegalStateException("Gagal menulis data file laporan")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return SavedReportFile(
                displayPath = "Download/LapakKita/$fileName",
                fileName = fileName,
                contentUri = uri,
                mimeType = mimeType,
                isExcel = isExcel
            )
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir,
                "LapakKita"
            ).apply { mkdirs() }
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { it.write(bytes) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            return SavedReportFile(
                displayPath = "LapakKita/$fileName",
                fileName = fileName,
                contentUri = uri,
                mimeType = mimeType,
                isExcel = isExcel
            )
        }
    }

    // =========================================================================
    // A4 PDF GENERATOR
    // =========================================================================
    private fun generatePdfBytes(
        shopProfile: ShopProfile,
        snapshot: SupplierSalesListSnapshot
    ): ByteArray {
        val pageWidth = 595
        val pageHeight = 842
        val marginX = 32f
        val contentWidth = pageWidth - marginX * 2

        val pdf = PdfDocument()
        var pageNum = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas
        var y = 38f

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#065F46")
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#374151")
            textSize = 9.5f
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 9f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F2937")
            textSize = 8.5f
        }
        val cellRightPaint = Paint(cellPaint).apply { textAlign = Paint.Align.RIGHT }
        val boldRightPaint = Paint(boldPaint).apply { textAlign = Paint.Align.RIGHT }
        val headerBgPaint = Paint().apply { color = Color.parseColor("#059669") }
        val headerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerRightPaint = Paint(headerTextPaint).apply { textAlign = Paint.Align.RIGHT }
        val zebraPaint = Paint().apply { color = Color.parseColor("#F3F4F6") }
        val summaryBgPaint = Paint().apply { color = Color.parseColor("#ECFDF5") }
        val borderPaint = Paint().apply {
            color = Color.parseColor("#D1D5DB")
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }

        val colWidths = floatArrayOf(82f, 70f, 125f, 34f, 68f, 56f, 62f, 34f) // sum = 531
        val colHeaders = listOf("Waktu", "No. Struk", "Menu", "Qty", "Omzet", "Komisi", "Hak", "Status")
        val colAlignRight = booleanArrayOf(false, false, false, true, true, true, true, false)

        fun drawTableHeader() {
            canvas.drawRect(marginX, y, marginX + contentWidth, y + 20f, headerBgPaint)
            var x = marginX
            for (i in colHeaders.indices) {
                val w = colWidths[i]
                if (colAlignRight[i]) {
                    canvas.drawText(colHeaders[i], x + w - 4f, y + 13f, headerRightPaint)
                } else {
                    canvas.drawText(colHeaders[i], x + 4f, y + 13f, headerTextPaint)
                }
                x += w
            }
            y += 20f
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > pageHeight - 40f) {
                pdf.finishPage(page)
                pageNum++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = 36f
                drawTableHeader()
            }
        }

        // Document Header
        canvas.drawText("${shopProfile.shopName.ifBlank { "LAPAK KITA" }.uppercase()} — LIST PENJUALAN SUPPLIER", marginX, y, titlePaint)
        y += 16f
        canvas.drawText("Supplier: ${snapshot.seller.name}${if (snapshot.seller.vendorCode.isNotBlank()) " [${snapshot.seller.vendorCode}]" else ""} • WA: ${snapshot.seller.whatsappNumber.ifBlank { "-" }}", marginX, y, subPaint)
        y += 13f
        canvas.drawText("Periode: ${snapshot.periodLabel} • Filter Status: ${snapshot.statusLabel}", marginX, y, subPaint)
        y += 13f
        canvas.drawText("Dicetak: ${formatDateTimeWib(snapshot.generatedAtMillis)} WIB", marginX, y, subPaint)
        y += 14f

        // Summary Box
        canvas.drawRect(marginX, y, marginX + contentWidth, y + 40f, summaryBgPaint)
        canvas.drawRect(marginX, y, marginX + contentWidth, y + 40f, borderPaint)
        val boxColW = contentWidth / 4f
        val metrics = listOf(
            "Total Terjual" to "${snapshot.totalQtySold} pcs",
            "Omzet Kotor" to LapakViewModel.formatRupiah(snapshot.totalGrossOmzet),
            "Komisi Lapak" to LapakViewModel.formatRupiah(snapshot.totalCommission),
            "Hak Supplier" to LapakViewModel.formatRupiah(snapshot.totalSellerShare)
        )
        metrics.forEachIndexed { idx, (label, value) ->
            val bx = marginX + idx * boxColW + 8f
            canvas.drawText(label, bx, y + 14f, subPaint)
            canvas.drawText(value, bx, y + 30f, boldPaint)
        }
        y += 50f

        drawTableHeader()

        if (snapshot.entries.isEmpty()) {
            canvas.drawText("Belum ada transaksi penjualan pada periode dan filter status ini.", marginX + 6f, y + 16f, subPaint)
            y += 24f
        } else {
            val rowFmt = SimpleDateFormat("dd/MM HH:mm", Locale("id", "ID")).apply { timeZone = wibTimeZone }
            snapshot.entries.forEachIndexed { idx, entry ->
                ensureSpace(18f)
                if (idx % 2 == 1) {
                    canvas.drawRect(marginX, y, marginX + contentWidth, y + 18f, zebraPaint)
                }
                val vals = listOf(
                    rowFmt.format(Date(entry.timestamp)),
                    entry.transactionNumber.take(12),
                    entry.productName.take(24),
                    "${entry.quantity}",
                    LapakViewModel.formatRupiah(entry.subtotal),
                    LapakViewModel.formatRupiah(entry.totalAdminProfit),
                    LapakViewModel.formatRupiah(entry.totalSellerShare),
                    if (entry.isPaidToVendor) "Lunas" else "Belum"
                )
                var x = marginX
                for (i in vals.indices) {
                    val w = colWidths[i]
                    if (colAlignRight[i]) {
                        canvas.drawText(vals[i], x + w - 4f, y + 12f, cellRightPaint)
                    } else {
                        canvas.drawText(vals[i], x + 4f, y + 12f, cellPaint)
                    }
                    x += w
                }
                y += 18f
            }

            ensureSpace(24f)
            canvas.drawRect(marginX, y, marginX + contentWidth, y + 20f, summaryBgPaint)
            canvas.drawRect(marginX, y, marginX + contentWidth, y + 20f, borderPaint)
            canvas.drawText("TOTAL (${snapshot.entries.size} item)", marginX + 4f, y + 13f, boldPaint)
            val xQtyEnd = marginX + colWidths[0] + colWidths[1] + colWidths[2] + colWidths[3]
            val xOmzetEnd = xQtyEnd + colWidths[4]
            val xKomisiEnd = xOmzetEnd + colWidths[5]
            val xHakEnd = xKomisiEnd + colWidths[6]
            canvas.drawText("${snapshot.totalQtySold}", xQtyEnd - 4f, y + 13f, boldRightPaint)
            canvas.drawText(LapakViewModel.formatRupiah(snapshot.totalGrossOmzet), xOmzetEnd - 4f, y + 13f, boldRightPaint)
            canvas.drawText(LapakViewModel.formatRupiah(snapshot.totalCommission), xKomisiEnd - 4f, y + 13f, boldRightPaint)
            canvas.drawText(LapakViewModel.formatRupiah(snapshot.totalSellerShare), xHakEnd - 4f, y + 13f, boldRightPaint)
        }

        pdf.finishPage(page)
        val out = ByteArrayOutputStream()
        pdf.writeTo(out)
        pdf.close()
        return out.toByteArray()
    }

    // =========================================================================
    // OOXML EXCEL (.xlsx) GENERATOR WITH LIVE SUM FORMULAS
    // =========================================================================
    private fun xmlEscape(raw: String): String {
        return raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    private fun generateExcelBytes(
        shopProfile: ShopProfile,
        snapshot: SupplierSalesListSnapshot
    ): ByteArray {
        val sheetXml = buildWorksheetXml(shopProfile, snapshot)
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            fun putEntry(path: String, content: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            putEntry(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""
            )
            putEntry(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )
            putEntry(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="List Penjualan" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""
            )
            putEntry(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""
            )
            putEntry(
                "xl/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="1">
    <numFmt numFmtId="164" formatCode="#,##0"/>
  </numFmts>
  <fonts count="3">
    <font><sz val="10"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FF065F46"/><name val="Calibri"/></font>
  </fonts>
  <fills count="4">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF059669"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFECFDF5"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border/>
    <border><left style="thin"/><right style="thin"/><top style="thin"/><bottom style="thin"/></border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="6">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0"/>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0"/>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0"/>
    <xf numFmtId="164" fontId="2" fillId="3" borderId="1" xfId="0"/>
  </cellXfs>
</styleSheet>"""
            )
            putEntry("xl/worksheets/sheet1.xml", sheetXml)
        }
        return baos.toByteArray()
    }

    private fun buildWorksheetXml(
        shopProfile: ShopProfile,
        snapshot: SupplierSalesListSnapshot
    ): String {
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.appendLine("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.appendLine("""<cols>
  <col min="1" max="1" width="6" customWidth="1"/>
  <col min="2" max="2" width="20" customWidth="1"/>
  <col min="3" max="3" width="18" customWidth="1"/>
  <col min="4" max="4" width="26" customWidth="1"/>
  <col min="5" max="5" width="10" customWidth="1"/>
  <col min="6" max="6" width="16" customWidth="1"/>
  <col min="7" max="7" width="16" customWidth="1"/>
  <col min="8" max="8" width="16" customWidth="1"/>
  <col min="9" max="9" width="16" customWidth="1"/>
</cols>""")
        sb.appendLine("<sheetData>")

        fun strCell(col: String, row: Int, text: String, style: Int = 3) =
            """<c r="$col$row" t="inlineStr" s="$style"><is><t>${xmlEscape(text)}</t></is></c>"""

        fun numCell(col: String, row: Int, value: Long, style: Int = 4) =
            """<c r="$col$row" s="$style"><v>$value</v></c>"""

        fun formulaCell(col: String, row: Int, formula: String, cached: Long, style: Int = 5) =
            """<c r="$col$row" s="$style"><f>${xmlEscape(formula)}</f><v>$cached</v></c>"""

        sb.appendLine("""<row r="1">${strCell("A", 1, "${shopProfile.shopName.ifBlank { "LAPAK KITA" }.uppercase()} — LIST PENJUALAN SUPPLIER", 1)}</row>""")
        sb.appendLine("""<row r="2">${strCell("A", 2, "Supplier: ${snapshot.seller.name} | Periode: ${snapshot.periodLabel} | Status: ${snapshot.statusLabel}", 0)}</row>""")
        sb.appendLine("""<row r="3">${strCell("A", 3, "Dicetak: ${formatDateTimeWib(snapshot.generatedAtMillis)} WIB", 0)}</row>""")

        val headers = listOf("No", "Waktu Transaksi", "No. Struk", "Nama Menu", "Qty", "Omzet Kotor (Rp)", "Komisi Lapak (Rp)", "Hak Supplier (Rp)", "Status Bayar")
        val cols = listOf("A", "B", "C", "D", "E", "F", "G", "H", "I")
        sb.append("""<row r="5">""")
        headers.forEachIndexed { idx, title -> sb.append(strCell(cols[idx], 5, title, 2)) }
        sb.appendLine("</row>")

        val firstDataRow = 6
        var rowNum = firstDataRow
        if (snapshot.entries.isEmpty()) {
            sb.append("""<row r="$rowNum">""")
            sb.append(strCell("A", rowNum, "-", 3))
            sb.append(strCell("B", rowNum, "Belum ada transaksi", 3))
            sb.append(strCell("C", rowNum, "-", 3))
            sb.append(strCell("D", rowNum, "-", 3))
            sb.append(numCell("E", rowNum, 0, 3))
            sb.append(numCell("F", rowNum, 0, 4))
            sb.append(numCell("G", rowNum, 0, 4))
            sb.append(numCell("H", rowNum, 0, 4))
            sb.append(strCell("I", rowNum, "-", 3))
            sb.appendLine("</row>")
            rowNum++
        } else {
            snapshot.entries.forEachIndexed { idx, entry ->
                sb.append("""<row r="$rowNum">""")
                sb.append(numCell("A", rowNum, (idx + 1).toLong(), 3))
                sb.append(strCell("B", rowNum, formatDateTimeWib(entry.timestamp), 3))
                sb.append(strCell("C", rowNum, entry.transactionNumber, 3))
                sb.append(strCell("D", rowNum, "${entry.productName} (${entry.unit})", 3))
                sb.append(numCell("E", rowNum, entry.quantity.toLong(), 3))
                sb.append(numCell("F", rowNum, entry.subtotal.toLong(), 4))
                sb.append(numCell("G", rowNum, entry.totalAdminProfit.toLong(), 4))
                sb.append(numCell("H", rowNum, entry.totalSellerShare.toLong(), 4))
                sb.append(strCell("I", rowNum, if (entry.isPaidToVendor) "Sudah Lunas" else "Belum Dibayar", 3))
                sb.appendLine("</row>")
                rowNum++
            }
        }
        val lastDataRow = (rowNum - 1).coerceAtLeast(firstDataRow)

        sb.append("""<row r="$rowNum">""")
        sb.append(strCell("A", rowNum, "", 1))
        sb.append(strCell("B", rowNum, "TOTAL (${snapshot.entries.size} item)", 1))
        sb.append(strCell("C", rowNum, "", 1))
        sb.append(strCell("D", rowNum, "", 1))
        sb.append(formulaCell("E", rowNum, "SUM(E$firstDataRow:E$lastDataRow)", snapshot.totalQtySold.toLong(), 1))
        sb.append(formulaCell("F", rowNum, "SUM(F$firstDataRow:F$lastDataRow)", snapshot.totalGrossOmzet.toLong(), 5))
        sb.append(formulaCell("G", rowNum, "SUM(G$firstDataRow:G$lastDataRow)", snapshot.totalCommission.toLong(), 5))
        sb.append(formulaCell("H", rowNum, "SUM(H$firstDataRow:H$lastDataRow)", snapshot.totalSellerShare.toLong(), 5))
        sb.append(strCell("I", rowNum, snapshot.statusLabel, 1))
        sb.appendLine("</row>")

        sb.appendLine("</sheetData>")
        sb.append("</worksheet>")
        return sb.toString()
    }
}
