package com.example.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.*
import com.example.data.repository.ProductDetailItem
import com.example.data.repository.SellerDetailItem
import com.example.i18n.AppStrings
import com.example.ui.theme.*
import com.example.ui.viewmodel.LapakViewModel
import java.text.SimpleDateFormat
import java.util.*

import com.example.util.ReceiptPrinter
import com.example.util.SellerPaymentReceiptImageGenerator
import com.example.util.rememberPhoneContactPickerLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 1. NOTA PELANGGAN (STRICT PRIVACY: NO SELLER NAME APPEARS ANYWHERE!)
@Composable
fun ReceiptCustomerDialog(
    transaction: LapakTransaction,
    items: List<TransactionItem>,
    shopProfile: ShopProfile,
    lang: String,
    onDismiss: () -> Unit,
    onPrint: () -> Unit,
    onShareWhatsApp: (String) -> Unit,
    onShareGeneral: (String) -> Unit,
    onCopy: (String) -> Unit
) {
    val context = LocalContext.current
    val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
    val dateStr = sdf.format(Date(transaction.timestamp))

    val receiptText = remember(transaction, items, shopProfile) {
        val sb = StringBuilder()
        sb.append("================================\n")
        sb.append("${shopProfile.shopName.uppercase()}\n")
        sb.append("${shopProfile.address}\n")
        if (shopProfile.whatsappNumber.isNotEmpty()) {
            sb.append("WA: ${shopProfile.whatsappNumber}\n")
        }
        sb.append("================================\n")
        sb.append("No. TRX : ${transaction.transactionNumber}\n")
        sb.append("Waktu   : $dateStr\n")
        sb.append("Metode  : ${transaction.paymentMethod}\n")
        sb.append("--------------------------------\n")
        for (item in items) {
            sb.append("${item.productName}\n")
            sb.append("  ${item.quantity} x ${LapakViewModel.formatRupiah(item.unitPrice)} = ${LapakViewModel.formatRupiah(item.subtotal)}\n")
        }
        sb.append("--------------------------------\n")
        sb.append("TOTAL   : ${LapakViewModel.formatRupiah(transaction.totalAmount)}\n")
        sb.append("BAYAR   : ${LapakViewModel.formatRupiah(transaction.cashReceived)}\n")
        sb.append("KEMBALI : ${LapakViewModel.formatRupiah(transaction.changeGiven)}\n")
        sb.append("================================\n")
        sb.append("${shopProfile.footerMessage}\n")
        sb.append("================================\n")
        sb.toString()
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AppStrings.get("receipt_customer_title", lang),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Paper receipt visual card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = shopProfile.shopName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = shopProfile.address,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (shopProfile.whatsappNumber.isNotEmpty()) {
                            Text(
                                text = "WhatsApp: ${shopProfile.whatsappNumber}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = "No. TRX", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(text = transaction.transactionNumber, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = "Waktu", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(text = dateStr, style = MaterialTheme.typography.labelSmall)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = "Metode", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(text = transaction.paymentMethod, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = EmeraldPrimary)
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        )

                        // Items list (Strictly NO seller name)
                        items.forEach { itm ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = itm.productName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "${itm.quantity} x ${LapakViewModel.formatRupiah(itm.unitPrice)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = LapakViewModel.formatRupiah(itm.subtotal),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = "TOTAL", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(text = LapakViewModel.formatRupiah(transaction.totalAmount), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = EmeraldPrimary)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = "Uang Bayar", style = MaterialTheme.typography.bodySmall)
                            Text(text = LapakViewModel.formatRupiah(transaction.cashReceived), style = MaterialTheme.typography.bodySmall)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = "Kembalian", style = MaterialTheme.typography.bodySmall)
                            Text(text = LapakViewModel.formatRupiah(transaction.changeGiven), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        }

                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = shopProfile.footerMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Action buttons: Print Struk, Bagikan ke WhatsApp, Lainnya, Salin
                Button(
                    onClick = onPrint,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
                ) {
                    Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Print Struk Pembelian")
                }

                Spacer(Modifier.height(8.dp))

                OutlinedButton(
                    onClick = { onShareWhatsApp(receiptText) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Bagikan Struk ke WhatsApp")
                }

                Spacer(Modifier.height(8.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onShareGeneral(receiptText) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Aplikasi Lain", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onCopy(receiptText) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Salin", maxLines = 1)
                    }
                }
            }
        }
    }
}

// 1.5. BUKTI PEMBAYARAN HAK PENYETOR (SELLER PAYOUT RECEIPT MODAL: PRINT & SHARE)
@Composable
fun SellerPaymentReceiptDialog(
    payment: SellerPayment,
    seller: Seller,
    remainingBalance: Double,
    shopProfile: ShopProfile,
    lang: String,
    soldItems: List<com.example.data.model.SoldItemSummary> = emptyList(),
    periodLabel: String = "",
    onPrint: () -> Unit,
    onShareWhatsApp: (String) -> Unit,
    onShareGeneral: (String) -> Unit,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sdf = SimpleDateFormat("dd MMMM yyyy HH:mm", Locale("id", "ID"))
    val payDateStr = sdf.format(Date(payment.paymentDate))
    val effectiveSalesDate = periodLabel.ifBlank {
        SimpleDateFormat("dd MMMM yyyy", Locale("id", "ID")).format(Date(payment.paymentDate))
    }
    val totalSoldRights = remember(soldItems) { soldItems.sumOf { it.totalSellerShare } }
    val totalRightsTitle = when {
        effectiveSalesDate.startsWith("Semua", ignoreCase = true) -> "TOTAL HAK PERIODE"
        effectiveSalesDate.contains("Hari Ini", ignoreCase = true) -> "TOTAL HAK HARI INI"
        else -> "TOTAL HAK PENJUALAN"
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showShareOptionsDialog by remember { mutableStateOf(false) }
    var isExportingImage by remember { mutableStateOf(false) }

    val receiptText = remember(payment, seller, shopProfile, remainingBalance, soldItems, periodLabel) {
        ReceiptPrinter.formatSellerPayoutReceiptText(
            payment = payment,
            seller = seller,
            shopProfile = shopProfile,
            remainingBalance = remainingBalance,
            soldItems = soldItems,
            periodLabel = periodLabel
        )
    }

    if (showShareOptionsDialog) {
        AlertDialog(
            onDismissRequest = { if (!isExportingImage) showShareOptionsDialog = false },
            title = {
                Text(
                    text = "Bagikan & Unduh Struk",
                    fontWeight = FontWeight.Bold,
                    color = EmeraldPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isExportingImage) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Menyiapkan gambar struk...", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    // 1. Download PNG Image to Gallery
                    Surface(
                        onClick = {
                            if (isExportingImage) return@Surface
                            isExportingImage = true
                            scope.launch {
                                val result = withContext(Dispatchers.Default) {
                                    val bmp = SellerPaymentReceiptImageGenerator.generateReceiptBitmap(
                                        payment = payment,
                                        seller = seller,
                                        remainingBalance = remainingBalance,
                                        shopProfile = shopProfile,
                                        soldItems = soldItems,
                                        periodLabel = periodLabel
                                    )
                                    val saveRes = SellerPaymentReceiptImageGenerator.saveReceiptImageToGallery(
                                        context = context,
                                        bitmap = bmp,
                                        paymentId = payment.id
                                    )
                                    bmp.recycle()
                                    saveRes
                                }
                                isExportingImage = false
                                showShareOptionsDialog = false
                                result.onSuccess { fileName ->
                                    android.widget.Toast.makeText(
                                        context,
                                        "Gambar struk tersimpan di Galeri ($fileName)",
                                        android.widget.Toast.LENGTH_LONG
                                    ).show()
                                }.onFailure { err ->
                                    android.widget.Toast.makeText(
                                        context,
                                        "Gagal menyimpan gambar: ${err.message}",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = EmeraldContainer.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("receipt_download_image_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, tint = EmeraldDark, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Download Gambar Struk", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = EmeraldDark)
                                Text("Simpan PNG ke Galeri HP", style = MaterialTheme.typography.labelSmall, color = EmeraldDark.copy(alpha = 0.8f))
                            }
                        }
                    }

                    // 2. Share PNG Image to WhatsApp
                    Surface(
                        onClick = {
                            if (isExportingImage) return@Surface
                            isExportingImage = true
                            scope.launch {
                                val err = withContext(Dispatchers.Default) {
                                    runCatching {
                                        val bmp = SellerPaymentReceiptImageGenerator.generateReceiptBitmap(
                                            payment = payment,
                                            seller = seller,
                                            remainingBalance = remainingBalance,
                                            shopProfile = shopProfile,
                                            soldItems = soldItems,
                                            periodLabel = periodLabel
                                        )
                                        SellerPaymentReceiptImageGenerator.shareReceiptImage(
                                            context = context,
                                            bitmap = bmp,
                                            paymentId = payment.id,
                                            caption = "Bukti Pembayaran Hak Penyetor - ${seller.name}",
                                            targetPackage = "com.whatsapp"
                                        )
                                        bmp.recycle()
                                    }.exceptionOrNull()
                                }
                                isExportingImage = false
                                showShareOptionsDialog = false
                                if (err != null) {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Gagal membagikan gambar: ${err.message}",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("receipt_share_image_wa_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Kirim Gambar ke WhatsApp", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Kirim struk versi gambar PNG", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    // 3. Share PNG Image to Other Apps
                    Surface(
                        onClick = {
                            if (isExportingImage) return@Surface
                            isExportingImage = true
                            scope.launch {
                                val err = withContext(Dispatchers.Default) {
                                    runCatching {
                                        val bmp = SellerPaymentReceiptImageGenerator.generateReceiptBitmap(
                                            payment = payment,
                                            seller = seller,
                                            remainingBalance = remainingBalance,
                                            shopProfile = shopProfile,
                                            soldItems = soldItems,
                                            periodLabel = periodLabel
                                        )
                                        SellerPaymentReceiptImageGenerator.shareReceiptImage(
                                            context = context,
                                            bitmap = bmp,
                                            paymentId = payment.id,
                                            caption = "Bukti Pembayaran Hak Penyetor - ${seller.name}",
                                            targetPackage = null
                                        )
                                        bmp.recycle()
                                    }.exceptionOrNull()
                                }
                                isExportingImage = false
                                showShareOptionsDialog = false
                                if (err != null) {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Gagal membagikan gambar: ${err.message}",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("receipt_share_image_other_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Bagikan Gambar ke App Lain", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Telegram, Email, Drive, dll", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    // 4. Share Text to Other Apps
                    Surface(
                        onClick = {
                            showShareOptionsDialog = false
                            onShareGeneral(receiptText)
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("receipt_share_text_other_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Bagikan Teks Struk", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Format teks biasa ke aplikasi lain", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { showShareOptionsDialog = false },
                    enabled = !isExportingImage
                ) {
                    Text("Tutup")
                }
            }
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Bukti Bayar Penyetor",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldPrimary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Paper voucher visual card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = shopProfile.shopName.uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = shopProfile.address,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (shopProfile.whatsappNumber.isNotEmpty()) {
                            Text(
                                text = "WhatsApp Lapak: ${shopProfile.whatsappNumber}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        )

                        Text(
                            text = "BUKTI PEMBAYARAN HAK PENYETOR",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "No: PAY-${payment.id}-${payment.paymentDate % 10000}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = "Tgl. Bayar", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(text = payDateStr, style = MaterialTheme.typography.labelSmall)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = "Hasil Jualan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = effectiveSalesDate,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = "Penyetor", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(text = seller.name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = EmeraldPrimary)
                        }
                        if (seller.whatsappNumber.isNotEmpty()) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(text = "No. WhatsApp", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(text = seller.whatsappNumber, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = "Metode Payout", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(text = payment.paymentMethod, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                        if (payment.notes.isNotEmpty()) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(text = "Catatan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(text = payment.notes, style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        )

                        // Sold Items Section (strictly isolated to the settled day / batch)
                        if (soldItems.isNotEmpty()) {
                            Text(
                                text = "RINCIAN MENU TERJUAL ($effectiveSalesDate):",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                            )
                            soldItems.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = item.productName,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "${item.quantity} ${item.unit} x ${LapakViewModel.formatRupiah(item.sellerSharePerUnit)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = LapakViewModel.formatRupiah(item.totalSellerShare),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = totalRightsTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = LapakViewModel.formatRupiah(totalSoldRights),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = EmeraldDark
                                )
                            }
                        }

                        // Highlight Amount Paid
                        Card(
                            colors = CardDefaults.cardColors(containerColor = EmeraldContainer),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "JUMLAH DIBAYARKAN",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldDark
                                )
                                Text(
                                    text = LapakViewModel.formatRupiah(payment.amount),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = EmeraldDark
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = "Sisa Hak Belum Dibayar:", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = LapakViewModel.formatRupiah(remainingBalance),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = if (remainingBalance <= 0) EmeraldPrimary else TealSecondary
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        )

                        // Signatures
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Penerima (Penyetor),", style = MaterialTheme.typography.labelSmall)
                                Spacer(Modifier.height(28.dp))
                                Text("( ${seller.name} )", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Admin Lapak,", style = MaterialTheme.typography.labelSmall)
                                Spacer(Modifier.height(28.dp))
                                Text("( ${shopProfile.ownerName} )", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Action buttons: Print Struk, Share WA, Aplikasi Lain (includes Download Image), Salin
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPrint,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Print Struk", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }

                    Button(
                        onClick = { onShareWhatsApp(receiptText) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldDark)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share WA", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showShareOptionsDialog = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1.2f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("receipt_other_apps_btn")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Aplikasi Lain", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { onCopy(receiptText) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(0.9f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Salin", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(Modifier.height(8.dp))

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Tutup")
                }
            }
        }
    }
}

// 2. DETAIL TRANSAKSI INTERNAL KHUSUS ADMIN (SHOWS SELLER NAME, SELLER SHARE, ADMIN PROFIT)
@Composable
fun TransactionAdminDetailDialog(
    transaction: LapakTransaction,
    items: List<TransactionItem>,
    lang: String,
    onDismiss: () -> Unit
) {
    val sdf = SimpleDateFormat("dd MMMM yyyy HH:mm:ss", Locale.getDefault())

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AppStrings.get("admin_detail_title", lang),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = AmberContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = OnAmberContainer, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = AppStrings.get("admin_detail_notice", lang),
                            style = MaterialTheme.typography.labelSmall,
                            color = OnAmberContainer
                        )
                    }
                }

                Text(
                    text = "No. Transaksi: ${transaction.transactionNumber}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Waktu: ${sdf.format(Date(transaction.timestamp))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Metode Pembayaran: ${transaction.paymentMethod}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (transaction.isCancelled) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "STATUS: DIBATALKAN (${transaction.cancellationReason ?: "-"})",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                Text(
                    text = "Rincian Item & Hak Penyetor:",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(Modifier.height(8.dp))

                items.forEach { itm ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = itm.productName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    softWrap = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                )
                                Text(
                                    text = "${itm.quantity} ${itm.unit}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // Internal Seller Name Tag
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                Icon(Icons.Default.Person, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Penyetor: ${itm.sellerName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Harga Jual:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${LapakViewModel.formatRupiah(itm.unitPrice)} (${LapakViewModel.formatRupiah(itm.subtotal)})", style = MaterialTheme.typography.labelSmall)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Hak Penyetor:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${LapakViewModel.formatRupiah(itm.sellerSharePerUnit)} x ${itm.quantity} = ${LapakViewModel.formatRupiah(itm.totalSellerShare)}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Laba Admin:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${LapakViewModel.formatRupiah(itm.adminProfitPerUnit)} x ${itm.quantity} = ${LapakViewModel.formatRupiah(itm.totalAdminProfit)}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = TealSecondary)
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                // Summary Totals
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total Omzet Transaksi:", style = MaterialTheme.typography.bodyMedium)
                    Text(LapakViewModel.formatRupiah(transaction.totalAmount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total Hak Penyetor:", style = MaterialTheme.typography.bodyMedium)
                    Text(LapakViewModel.formatRupiah(transaction.totalSellerShare), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = TealSecondary)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total Laba Admin:", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                    Text(LapakViewModel.formatRupiah(transaction.totalAdminProfit), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = EmeraldPrimary)
                }

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Tutup Detail")
                }
            }
        }
    }
}

// 3. INFO STOK KE PENYETOR MODAL (2 TAB SEIMBANG: SEMUA DAPUR vs PER PENYETOR)
@Composable
fun ShareStockReportDialog(
    sellers: List<Seller>,
    viewModel: LapakViewModel,
    lang: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lapakColors = LocalLapakColors.current
    var isAllSellers by remember { mutableStateOf(true) }
    var selectedSellerId by remember { mutableStateOf(sellers.firstOrNull()?.id) }

    val reportText = remember(isAllSellers, selectedSellerId, sellers) {
        viewModel.generateStockReportText(isAllSellers, selectedSellerId)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, lapakColors.cardBorder),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Info Stok ke Penyetor",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Dikelompokkan per Nama Dapur untuk grup WA penjual",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                Spacer(Modifier.height(14.dp))

                // 2 Balanced Full-Width Side-by-Side Tab Buttons (No text wrapping/clipping)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, lapakColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            onClick = { isAllSellers = true },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isAllSellers) MaterialTheme.colorScheme.primary else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .testTag("tab_info_semua_dapur")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "Semua Dapur",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isAllSellers) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isAllSellers) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            onClick = { isAllSellers = false },
                            shape = RoundedCornerShape(10.dp),
                            color = if (!isAllSellers) MaterialTheme.colorScheme.primary else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .testTag("tab_info_per_penyetor")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "Per Penyetor",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (!isAllSellers) FontWeight.Bold else FontWeight.Medium,
                                    color = if (!isAllSellers) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // If Per Penyetor is selected, show seller dropdown / picker
                if (!isAllSellers) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = AppStrings.get("share_select_seller", lang),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))

                    var expanded by remember { mutableStateOf(false) }
                    val currentSellerName = sellers.firstOrNull { it.id == selectedSellerId }?.name ?: "Pilih Penyetor"

                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { expanded = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = currentSellerName,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Start,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }

                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false }
                        ) {
                            sellers.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s.name) },
                                    onClick = {
                                        selectedSellerId = s.id
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Message preview
                Text(
                    text = AppStrings.get("share_preview_label", lang),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(Modifier.height(6.dp))

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, lapakColors.cardBorder, RoundedCornerShape(12.dp))
                ) {
                    Text(
                        text = reportText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                Spacer(Modifier.height(16.dp))

                // Action buttons: WhatsApp, General share, Copy
                Button(
                    onClick = {
                        val targetSellerWa = if (!isAllSellers) {
                            sellers.firstOrNull { it.id == selectedSellerId }?.whatsappNumber
                        } else null
                        viewModel.shareTextToWhatsApp(context, reportText, targetSellerWa)
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_send_info_wa"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = AppStrings.get("share_to_whatsapp", lang),
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(8.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.shareTextGeneral(context, reportText) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(AppStrings.get("share_via_other", lang), maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = { viewModel.copyToClipboard(context, reportText) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(AppStrings.get("share_copy_text", lang), maxLines = 1)
                    }
                }
            }
        }
    }
}

// 4. BATALKAN TRANSAKSI MODAL
@Composable
fun CancelTransactionDialog(
    transaction: LapakTransaction,
    lang: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(AppStrings.get("history_cancel_dialog_title", lang), fontWeight = FontWeight.Bold)
        },
        text = {
            Column {
                Text(
                    text = AppStrings.get("history_cancel_dialog_desc", lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = reason,
                    onValueChange = {
                        reason = it
                        if (it.isNotEmpty()) error = null
                    },
                    label = { Text("Alasan Pembatalan") },
                    placeholder = { Text(AppStrings.get("history_cancel_reason_hint", lang)) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = error != null
                )
                if (error != null) {
                    Text(
                        text = error!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (reason.isBlank()) {
                        error = "Harap masukkan alasan pembatalan"
                    } else {
                        onConfirm(reason)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Batalkan & Pulihkan Stok")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

// 5. ATUR STATUS LIBUR PENYETOR
@Composable
fun SellerLeaveDialog(
    seller: Seller,
    lang: String,
    onConfirm: (Long?, Long?, String?) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by remember { mutableStateOf(seller.leaveReason ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(AppStrings.get("sellers_dialog_leave_title", lang), fontWeight = FontWeight.Bold)
        },
        text = {
            Column {
                Text(
                    text = "Penyetor: ${seller.name}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Ketika status LIBUR aktif, setoran baru secara default akan ditolak, namun stok lama tetap dapat dijual di kasir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Alasan / Catatan Libur (Opsional)") },
                    placeholder = { Text(AppStrings.get("sellers_leave_reason_hint", lang)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val now = System.currentTimeMillis()
                    onConfirm(now, null, reason.ifBlank { null })
                },
                colors = ButtonDefaults.buttonColors(containerColor = AmberTertiary)
            ) {
                Text("Set Status Libur")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        }
    )
}

// 6. CATAT PEMBAYARAN HAK KE PENYETOR (PEMILIH TANGGAL PENJUALAN: HARI INI / KEMARIN / KALENDER / SEMUA BELUM DIBAYAR)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SellerPaymentDialog(
    sellerDetail: SellerDetailItem,
    lang: String,
    soldItems: List<com.example.data.model.SoldItemSummary> = emptyList(),
    payoutPreview: com.example.data.model.SellerPayoutPreview? = null,
    selectedScope: com.example.data.model.SellerPayoutScope = com.example.data.model.SellerPayoutScope.TODAY_ONLY,
    selectedDateMillis: Long? = null,
    onScopeChange: (com.example.data.model.SellerPayoutScope) -> Unit = {},
    onSpecificDateSelected: (Long) -> Unit = {},
    onConfirm: (Double, String, String, com.example.data.model.SellerPayoutScope, Long?) -> Unit,
    onSavePaymentAccount: ((String, String, String, String, String, String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val activeSoldItems = payoutPreview?.soldItems ?: soldItems
    val activeScopeTotal = payoutPreview?.totalRightsForScope
        ?: if (activeSoldItems.isNotEmpty()) activeSoldItems.sumOf { it.totalSellerShare } else sellerDetail.remainingBalance

    var currentSeller by remember(sellerDetail.seller.id, sellerDetail.seller) {
        mutableStateOf(sellerDetail.seller)
    }
    var amountText by remember(sellerDetail.seller.id, selectedScope, selectedDateMillis, activeScopeTotal) {
        mutableStateOf(activeScopeTotal.toLong().toString())
    }
    var method by remember { mutableStateOf("Tunai") }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showPaymentAccountEditor by remember { mutableStateOf(false) }

    val selectedDateDisplay = remember(selectedDateMillis, payoutPreview) {
        if (selectedScope == SellerPayoutScope.SPECIFIC_DATE && selectedDateMillis != null) {
            DailyClosingHelper.formatDisplayDate(DailyClosingHelper.dateStringFromMillis(selectedDateMillis))
        } else {
            "Pilih Tanggal"
        }
    }

    val totalRightsTitle = when (selectedScope) {
        SellerPayoutScope.TODAY_ONLY -> "TOTAL HAK HARI INI"
        SellerPayoutScope.YESTERDAY_ONLY -> "TOTAL HAK KEMARIN"
        SellerPayoutScope.SPECIFIC_DATE -> "TOTAL HAK PENJUALAN"
        SellerPayoutScope.ALL_UNPAID -> "TOTAL HAK PERIODE"
    }

    if (showDatePicker) {
        val initialUtcMillis = remember(selectedDateMillis) {
            val baseStr = if (selectedDateMillis != null) {
                DailyClosingHelper.dateStringFromMillis(selectedDateMillis)
            } else {
                DailyClosingHelper.yesterdayDateString()
            }
            DailyClosingHelper.wibDateStringToUtcPickerMillis(baseStr)
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val pickedUtc = datePickerState.selectedDateMillis
                        if (pickedUtc != null) {
                            val wibDateStr = DailyClosingHelper.utcPickerMillisToWibDateString(pickedUtc)
                            val wibStartMillis = DailyClosingHelper.dayBoundsWib(wibDateStr).first
                            onSpecificDateSelected(wibStartMillis)
                            onScopeChange(SellerPayoutScope.SPECIFIC_DATE)
                            error = null
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Pilih Tanggal", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Batal")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showPaymentAccountEditor) {
        SellerPaymentAccountEditorDialog(
            seller = currentSeller,
            onSave = { bankName, bankNumber, bankHolder, ewalletType, ewalletNumber, ewalletHolder ->
                val updated = currentSeller.copy(
                    bankName = bankName,
                    bankAccountNumber = bankNumber,
                    bankAccountHolder = bankHolder,
                    ewalletType = ewalletType,
                    ewalletNumber = ewalletNumber,
                    ewalletHolder = ewalletHolder
                )
                currentSeller = updated
                onSavePaymentAccount?.invoke(
                    bankName,
                    bankNumber,
                    bankHolder,
                    ewalletType,
                    ewalletNumber,
                    ewalletHolder
                )
                showPaymentAccountEditor = false
            },
            onDismiss = { showPaymentAccountEditor = false }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(AppStrings.get("sellers_dialog_payment_title", lang), fontWeight = FontWeight.Bold)
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "Penyetor: ${sellerDetail.seller.name}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Hasil Jualan: ${payoutPreview?.salesDateLabel ?: "Hari Ini"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Tagihan Belum Dibayar: ${LapakViewModel.formatRupiah(activeScopeTotal)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (activeScopeTotal > 0.0) Color(0xFFD32F2F) else EmeraldDark,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(10.dp))

                // 4-Option Sales Date Picker
                Text(
                    text = "Tanggal Penjualan yang Dibayarkan:",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedScope == SellerPayoutScope.TODAY_ONLY,
                        onClick = {
                            onScopeChange(SellerPayoutScope.TODAY_ONLY)
                            error = null
                        },
                        label = {
                            Text(
                                text = "Hari Ini",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("payout_scope_today_only")
                    )
                    val yesterdayHasUnpaid = (payoutPreview?.yesterdayUnpaidTotal ?: 0.0) > 0.0
                    FilterChip(
                        selected = selectedScope == SellerPayoutScope.YESTERDAY_ONLY,
                        onClick = {
                            onScopeChange(SellerPayoutScope.YESTERDAY_ONLY)
                            error = null
                        },
                        label = {
                            Text(
                                text = if (yesterdayHasUnpaid) "Kemarin •" else "Kemarin",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (yesterdayHasUnpaid) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("payout_scope_yesterday_only")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedScope == SellerPayoutScope.SPECIFIC_DATE,
                        onClick = { showDatePicker = true },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.CalendarMonth,
                                contentDescription = "Pilih Tanggal Kalender",
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = selectedDateDisplay,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("payout_scope_specific_date")
                    )
                    FilterChip(
                        selected = selectedScope == SellerPayoutScope.ALL_UNPAID,
                        onClick = {
                            onScopeChange(SellerPayoutScope.ALL_UNPAID)
                            error = null
                        },
                        label = {
                            Text(
                                text = "Semua Belum Bayar",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("payout_scope_all_unpaid")
                    )
                }

                if (selectedScope == SellerPayoutScope.TODAY_ONLY &&
                    (payoutPreview?.yesterdayUnpaidTotal ?: 0.0) > 0.0
                ) {
                    Spacer(Modifier.height(4.dp))
                    Surface(
                        color = Color(0xFFFFF3E0),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onScopeChange(SellerPayoutScope.YESTERDAY_ONLY)
                                error = null
                            }
                    ) {
                        Text(
                            text = "Terdeteksi setoran Kemarin (${payoutPreview!!.yesterdayDateLabel}) belum dibayar: ${LapakViewModel.formatRupiah(payoutPreview.yesterdayUnpaidTotal)}. Ketuk untuk bayar hasil jualan kemarin.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE65100),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                } else if (selectedScope == SellerPayoutScope.TODAY_ONLY &&
                    (payoutPreview?.previousDaysUnpaidTotal ?: 0.0) > 0.0
                ) {
                    Spacer(Modifier.height(4.dp))
                    Surface(
                        color = Color(0xFFFFF3E0),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Info: Masih ada tunggakan hari sebelumnya sebesar ${LapakViewModel.formatRupiah(payoutPreview!!.previousDaysUnpaidTotal)}. Pilih tanggal kalender atau 'Semua Belum Bayar'.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE65100),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Rincian Menu Terjual (${payoutPreview?.salesDateLabel ?: "Hari Ini"}):",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                if (activeSoldItems.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = EmeraldContainer.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            activeSoldItems.forEach { item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "• ${item.productName} (${item.quantity} ${item.unit})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                        maxLines = 2
                                    )
                                    Text(
                                        text = LapakViewModel.formatRupiah(item.totalSellerShare),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = EmeraldDark,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            HorizontalDivider(
                                color = EmeraldDark.copy(alpha = 0.2f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = totalRightsTitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = EmeraldDark
                                )
                                Text(
                                    text = LapakViewModel.formatRupiah(activeScopeTotal),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = EmeraldDark
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = when (selectedScope) {
                                SellerPayoutScope.TODAY_ONLY -> "Tidak ada transaksi belum dibayar untuk hari ini (semua sudah lunas atau belum ada penjualan hari ini)."
                                SellerPayoutScope.YESTERDAY_ONLY -> "Tidak ada transaksi belum dibayar untuk penjualan kemarin."
                                SellerPayoutScope.SPECIFIC_DATE -> "Tidak ada transaksi belum dibayar pada tanggal yang dipilih."
                                SellerPayoutScope.ALL_UNPAID -> "Seluruh transaksi penyetor ini sudah berstatus lunas."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it.filter { char -> char.isDigit() }
                        error = null
                    },
                    label = { Text("Jumlah Pembayaran (Rp)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("payout_amount_input"),
                    isError = error != null
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }

                Spacer(Modifier.height(10.dp))
                Text("Metode Pembayaran:", style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        Triple("Tunai", "Tunai", "payout_method_tunai"),
                        Triple("Transfer Bank", "Transfer", "payout_method_transfer"),
                        Triple("E-Wallet", "E-Wallet", "payout_method_ewallet")
                    ).forEach { (value, displayLabel, tag) ->
                        val selected = method == value
                        Surface(
                            onClick = { method = value },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) EmeraldContainer else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag(tag)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = EmeraldDark,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(3.dp))
                                }
                                Text(
                                    text = displayLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) EmeraldDark else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                SellerPaymentAccountCopyCard(
                    seller = currentSeller,
                    activeMethod = method,
                    onEditClick = { showPaymentAccountEditor = true }
                )

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan / Keterangan Pembayaran") },
                    placeholder = { Text("Misal: Setoran hasil jualan kemarin") },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = EmeraldContainer.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, tint = EmeraldDark, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Hanya transaksi pada tanggal Hasil Jualan di atas yang ditandai LUNAS setelah disimpan.",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldDark
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = amountText.toDoubleOrNull() ?: 0.0
                    if (amt <= 0) {
                        error = "Masukkan jumlah pembayaran yang valid"
                    } else {
                        val resolvedMethod = when (method) {
                            "Transfer Bank" -> {
                                val bank = currentSeller.bankName.trim()
                                if (bank.isNotEmpty()) "Transfer $bank".take(40) else "Transfer Bank"
                            }
                            "E-Wallet" -> {
                                val wallet = currentSeller.ewalletType.trim()
                                if (wallet.isNotEmpty()) "E-Wallet ($wallet)".take(40) else "E-Wallet"
                            }
                            else -> "Tunai"
                        }
                        onConfirm(
                            amt,
                            notes,
                            resolvedMethod,
                            selectedScope,
                            if (selectedScope == SellerPayoutScope.SPECIFIC_DATE) selectedDateMillis else null
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                modifier = Modifier.testTag("payout_confirm_btn")
            ) {
                Text("Simpan Pembayaran")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

// 7. TAMBAH MASTER PRODUK BARU (DENGAN KALKULASI OTOMATIS TARIF BIAYA ADMIN)
@Composable
fun AddProductDialog(
    sellers: List<Seller>,
    preselectedSellerId: Long?,
    appSettings: AppSettings = AppSettings(),
    lang: String,
    onConfirm: (Long, String, String, String, Double, Double, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val lapakColors = LocalLapakColors.current
    var selectedSellerId by remember { mutableStateOf(preselectedSellerId ?: sellers.firstOrNull()?.id ?: 0L) }
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Makanan") }
    var unit by remember { mutableStateOf("pcs") }
    var sellingPriceText by remember { mutableStateOf("") }
    var sellerShareText by remember { mutableStateOf("") }
    var commissionText by remember { mutableStateOf("") }
    var isPricingManual by remember { mutableStateOf(false) }
    var initialStockText by remember { mutableStateOf("10") }
    var error by remember { mutableStateOf<String?>(null) }

    val selectedSeller = sellers.firstOrNull { it.id == selectedSellerId }
    val (activeFeeType, activeFeeValue) = remember(selectedSeller, appSettings) {
        AdminFeeCalculator.resolveEffectiveFee(selectedSeller, appSettings)
    }

    val sellingPrice = sellingPriceText.toDoubleOrNull() ?: 0.0
    val autoBreakdown = remember(sellingPrice, activeFeeType, activeFeeValue) {
        AdminFeeCalculator.calculate(sellingPrice, activeFeeType, activeFeeValue)
    }

    LaunchedEffect(sellingPrice, activeFeeType, activeFeeValue, isPricingManual) {
        if (!isPricingManual) {
            if (sellingPrice > 0) {
                sellerShareText = autoBreakdown.sellerShare.toLong().toString()
                commissionText = autoBreakdown.adminFee.toLong().toString()
            } else {
                sellerShareText = ""
                commissionText = ""
            }
        }
    }

    val sellerShare = sellerShareText.toDoubleOrNull() ?: 0.0
    val adminProfit = (sellingPrice - sellerShare).coerceAtLeast(0.0)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(AppStrings.get("prod_add_new", lang), fontWeight = FontWeight.Bold)
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                // Seller Selector
                Text("Pilih Penyetor:", style = MaterialTheme.typography.labelSmall)
                var exp by remember { mutableStateOf(false) }
                val currentSellerName = selectedSeller?.name ?: "Pilih Penyetor"

                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { exp = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(currentSellerName, modifier = Modifier.weight(1f), textAlign = TextAlign.Start)
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = exp, onDismissRequest = { exp = false }) {
                        sellers.forEach { s ->
                            DropdownMenuItem(
                                text = { Text(s.name) },
                                onClick = {
                                    selectedSellerId = s.id
                                    isPricingManual = false
                                    exp = false
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = lapakColors.omzetCardBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Tarif Biaya Admin aktif: ${AdminFeeCalculator.formatTariffLabel(activeFeeType, activeFeeValue)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = lapakColors.omzetCardAccent,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Produk") },
                    placeholder = { Text("Contoh: Risoles Rogout Sapi") },
                    modifier = Modifier.fillMaxWidth().testTag("add_product_name_input"),
                    shape = RoundedCornerShape(10.dp)
                )

                Spacer(Modifier.height(8.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("Kategori") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("Satuan") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = sellingPriceText,
                    onValueChange = { newVal ->
                        val digits = newVal.filter { c -> c.isDigit() }
                        sellingPriceText = digits
                        if (isPricingManual) {
                            val sp = digits.toDoubleOrNull() ?: 0.0
                            val curComm = (commissionText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, sp)
                            sellerShareText = if (sp > 0) (sp - curComm).toLong().toString() else ""
                        }
                    },
                    label = { Text("Harga Jual ke Pembeli (Rp)") },
                    modifier = Modifier.fillMaxWidth().testTag("add_product_selling_price_input"),
                    shape = RoundedCornerShape(10.dp)
                )

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = sellerShareText,
                    onValueChange = { newVal ->
                        val digits = newVal.filter { c -> c.isDigit() }
                        sellerShareText = digits
                        isPricingManual = true
                        val share = digits.toDoubleOrNull() ?: 0.0
                        commissionText = if (sellingPrice > 0) {
                            (sellingPrice - share).coerceAtLeast(0.0).toLong().toString()
                        } else ""
                    },
                    label = { Text("Hak Bersih Penyetor per Unit (Rp)") },
                    supportingText = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (isPricingManual) "Komisi / hak khusus per item" else "Otomatis dari tarif admin")
                            if (isPricingManual && sellingPrice > 0) {
                                Text(
                                    text = "Hitung Ulang",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { isPricingManual = false }
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("add_product_seller_share_input"),
                    shape = RoundedCornerShape(10.dp)
                )

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = commissionText,
                    onValueChange = { newVal ->
                        val digits = newVal.filter { c -> c.isDigit() }
                        commissionText = digits
                        isPricingManual = true
                        val comm = digits.toDoubleOrNull() ?: 0.0
                        if (sellingPrice > 0) {
                            sellerShareText = (sellingPrice - comm).coerceAtLeast(0.0).toLong().toString()
                        }
                    },
                    label = { Text("Komisi / Laba Admin per Unit (Rp)") },
                    supportingText = {
                        Text("Ubah langsung untuk atur komisi khusus produk ini")
                    },
                    modifier = Modifier.fillMaxWidth().testTag("add_product_commission_input"),
                    shape = RoundedCornerShape(10.dp)
                )

                if (sellingPrice > 0 || sellerShare > 0) {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        color = lapakColors.profitCardBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Laba Admin / Untung Lapak:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = LapakViewModel.formatRupiah(adminProfit),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (sellingPrice >= sellerShare) lapakColors.profitCardAccent else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = initialStockText,
                    onValueChange = { initialStockText = it.filter { c -> c.isDigit() } },
                    label = { Text("Jumlah Stok Awal Dititipkan") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (selectedSellerId == 0L) {
                        error = "Pilih penyetor terlebih dahulu"
                    } else if (name.isBlank()) {
                        error = "Nama produk tidak boleh kosong"
                    } else if (sellingPrice <= 0) {
                        error = "Harga jual harus lebih dari 0"
                    } else if (sellerShare < 0 || sellerShare > sellingPrice) {
                        error = "Hak penyetor tidak valid (maksimal sebesar harga jual)"
                    } else {
                        val initStock = initialStockText.toIntOrNull() ?: 0
                        onConfirm(selectedSellerId, name.trim(), category.trim().ifEmpty { "Makanan" }, unit.trim().ifEmpty { "pcs" }, sellingPrice, sellerShare, initStock)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("Simpan Produk")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

// 8. SETOR STOK BARU (CONSIGNMENT DEPOSIT)
@Composable
fun DepositStockDialog(
    productDetail: ProductDetailItem,
    lang: String,
    onConfirm: (Int, Double, Double, String) -> Unit,
    onDismiss: () -> Unit
) {
    var qtyText by remember(productDetail.product.id) { mutableStateOf("10") }
    var sellingPriceText by remember(productDetail.product.id, productDetail.product.sellingPrice) {
        mutableStateOf(productDetail.product.sellingPrice.toLong().toString())
    }
    var sellerShareText by remember(productDetail.product.id, productDetail.product.sellerShare) {
        mutableStateOf(productDetail.product.sellerShare.toLong().toString())
    }
    var notes by remember(productDetail.product.id) { mutableStateOf("") }
    var error by remember(productDetail.product.id) { mutableStateOf<String?>(null) }

    val isSellerLeave = productDetail.seller.status == SellerStatus.LIBUR
    var allowLeaveDeposit by remember(productDetail.product.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Setoran Stok Produk", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = productDetail.product.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Penyetor: ${productDetail.seller.name}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Stok saat ini: ${productDetail.currentStock} ${productDetail.product.unit}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = EmeraldPrimary
                )

                if (isSellerLeave) {
                    Spacer(Modifier.height(8.dp))
                    Card(
                        colors = CardDefaults.cardColors(containerColor = AmberContainer)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = AppStrings.get("sellers_leave_warning_deposit", lang),
                                style = MaterialTheme.typography.labelSmall,
                                color = OnAmberContainer
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = allowLeaveDeposit,
                                    onCheckedChange = { allowLeaveDeposit = it }
                                )
                                Text("Izinkan setoran khusus ini", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it.filter { c -> c.isDigit() } },
                    label = { Text("Jumlah Tambahan Setoran (${productDetail.product.unit})") },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = sellingPriceText,
                    onValueChange = { sellingPriceText = it.filter { c -> c.isDigit() } },
                    label = { Text("Harga Jual (Rp)") },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = sellerShareText,
                    onValueChange = { sellerShareText = it.filter { c -> c.isDigit() } },
                    label = { Text("Hak Penyetor per Unit (Rp)") },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan Setoran") },
                    placeholder = { Text("Contoh: Titipan sore fresh") },
                    modifier = Modifier.fillMaxWidth()
                )

                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isSellerLeave && !allowLeaveDeposit) {
                        error = "Penyetor sedang libur. Centang persetujuan setoran khusus untuk melanjutkan."
                        return@Button
                    }
                    val qty = qtyText.toIntOrNull() ?: 0
                    val sp = sellingPriceText.toDoubleOrNull() ?: 0.0
                    val ss = sellerShareText.toDoubleOrNull() ?: 0.0
                    if (qty <= 0) {
                        error = "Jumlah setoran harus lebih dari 0"
                    } else if (sp <= 0 || ss <= 0) {
                        error = "Harga jual dan hak penyetor harus valid"
                    } else {
                        onConfirm(qty, sp, ss, notes)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
            ) {
                Text("Simpan Setoran")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

// 9. DIALOG PEMILIHAN PENYETOR KETIKA PRODUK DENGAN NAMA SAMA ADA DARI BEBERAPA PENYETOR
@Composable
fun SelectSellerLotDialog(
    matchingProducts: List<ProductDetailItem>,
    lang: String,
    onSelect: (ProductDetailItem) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = AppStrings.get("cashier_select_seller_lot", lang),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = EmeraldPrimary
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = AppStrings.get("cashier_shared_product_notice", lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(14.dp))

                matchingProducts.forEach { item ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { onSelect(item) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.seller.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Harga: ${LapakViewModel.formatRupiah(item.product.sellingPrice)} (Hak: ${LapakViewModel.formatRupiah(item.product.sellerShare)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Stok Tersedia: ${item.currentStock} ${item.product.unit}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (item.currentStock > 0) EmeraldPrimary else MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = EmeraldPrimary)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Batal")
                }
            }
        }
    }
}

// 10. TAMBAH BIAYA OPERASIONAL
@Composable
fun AddExpenseDialog(
    lang: String,
    onConfirm: (String, Double, String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Tambah Biaya Operasional", fontWeight = FontWeight.Bold)
        },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Jenis Biaya / Keperluan") },
                    placeholder = { Text("Contoh: Kantong Kresek, Es Batu, Listrik") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { c -> c.isDigit() } },
                    label = { Text("Nominal Biaya (Rp)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan / Keterangan (Opsional)") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = amountText.toDoubleOrNull() ?: 0.0
                    if (title.isBlank()) {
                        error = "Keperluan biaya tidak boleh kosong"
                    } else if (amt <= 0) {
                        error = "Nominal biaya harus lebih dari 0"
                    } else {
                        onConfirm(title, amt, notes)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
            ) {
                Text("Simpan Biaya")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

// 11. EDIT DATA PENYETOR (TERMASUK TARIF KHUSUS PENYETOR)
@Composable
fun EditSellerDialog(
    seller: Seller,
    appSettings: AppSettings = AppSettings(),
    lang: String,
    onConfirm: (Seller) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(seller.id, seller.name) { mutableStateOf(seller.name) }
    var wa by remember(seller.id, seller.whatsappNumber) { mutableStateOf(seller.whatsappNumber) }
    var address by remember(seller.id, seller.address) { mutableStateOf(seller.address) }
    var notes by remember(seller.id, seller.notes) { mutableStateOf(seller.notes) }
    var useCustomFee by remember(seller.id, seller.customAdminFeeType) {
        mutableStateOf(seller.customAdminFeeType != null)
    }
    var customFeeType by remember(seller.id, seller.customAdminFeeType, appSettings.adminFeeType) {
        mutableStateOf(seller.customAdminFeeType ?: appSettings.adminFeeType)
    }
    var customFeeValueText by remember(seller.id, seller.customAdminFeeValue, appSettings.adminFeeValue) {
        mutableStateOf(
            (seller.customAdminFeeValue ?: appSettings.adminFeeValue).let {
                if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
            }
        )
    }
    var bankName by remember(seller.id, seller.bankName) { mutableStateOf(seller.bankName) }
    var bankAccountNumber by remember(seller.id, seller.bankAccountNumber) { mutableStateOf(seller.bankAccountNumber) }
    var bankAccountHolder by remember(seller.id, seller.bankAccountHolder) { mutableStateOf(seller.bankAccountHolder) }
    var ewalletType by remember(seller.id, seller.ewalletType) { mutableStateOf(seller.ewalletType) }
    var ewalletNumber by remember(seller.id, seller.ewalletNumber) { mutableStateOf(seller.ewalletNumber) }
    var ewalletHolder by remember(seller.id, seller.ewalletHolder) { mutableStateOf(seller.ewalletHolder) }
    var showPaymentFields by remember(seller.id) { mutableStateOf(seller.hasAnyPaymentAccount()) }
    var error by remember(seller.id) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val pickContact = rememberPhoneContactPickerLauncher(
        onContactPicked = { picked ->
            wa = picked.phoneNumber
            val label = if (picked.displayName.isNotBlank()) "${picked.displayName} (${picked.phoneNumber})" else picked.phoneNumber
            Toast.makeText(context, "Nomor diambil: $label", Toast.LENGTH_SHORT).show()
        },
        onError = { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Edit Data Penyetor", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Penyetor / Penjual *") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = wa,
                    onValueChange = { wa = it.filter { c -> c.isDigit() || c == '+' } },
                    label = { Text("Nomor WhatsApp *") },
                    placeholder = { Text("08123456789") },
                    trailingIcon = {
                        IconButton(
                            onClick = pickContact,
                            modifier = Modifier.testTag("edit_seller_pick_contact_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Contacts,
                                contentDescription = "Pilih dari Kontak HP",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                TextButton(
                    onClick = pickContact,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("edit_seller_pick_contact_text_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Contacts,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Ambil dari Kontak HP", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Alamat (Opsional)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan Tambahan (Opsional)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Tarif Biaya Admin Khusus", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (useCustomFee) "Menggunakan tarif khusus untuk penyetor ini"
                            else "Ikuti tarif global (${AdminFeeCalculator.formatTariffLabel(appSettings.adminFeeType, appSettings.adminFeeValue)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = useCustomFee, onCheckedChange = { useCustomFee = it })
                }

                if (useCustomFee) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = customFeeType == AdminFeeType.FIXED,
                            onClick = { customFeeType = AdminFeeType.FIXED },
                            label = { Text("Nominal (Rp)") }
                        )
                        FilterChip(
                            selected = customFeeType == AdminFeeType.PERCENTAGE,
                            onClick = { customFeeType = AdminFeeType.PERCENTAGE },
                            label = { Text("Persen (%)") }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = customFeeValueText,
                        onValueChange = { customFeeValueText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = {
                            Text(if (customFeeType == AdminFeeType.PERCENTAGE) "Persentase Komisi (%)" else "Potongan per Item (Rp)")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { showPaymentFields = !showPaymentFields },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Rekening Bank & E-Wallet",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (bankAccountNumber.isNotBlank() || ewalletNumber.isNotBlank()) {
                                "Tersimpan — ketuk untuk ${if (showPaymentFields) "sembunyikan" else "ubah"}"
                            } else {
                                "Opsional: simpan agar tinggal salin saat bayar"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (showPaymentFields) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (showPaymentFields) "Sembunyikan rekening dan e-wallet" else "Tampilkan rekening dan e-wallet"
                    )
                }

                if (showPaymentFields) {
                    Spacer(Modifier.height(8.dp))
                    SellerPaymentAccountFormFields(
                        bankName = bankName,
                        onBankNameChange = { bankName = it },
                        bankAccountNumber = bankAccountNumber,
                        onBankAccountNumberChange = { bankAccountNumber = it },
                        bankAccountHolder = bankAccountHolder,
                        onBankAccountHolderChange = { bankAccountHolder = it },
                        ewalletType = ewalletType,
                        onEwalletTypeChange = { ewalletType = it },
                        ewalletNumber = ewalletNumber,
                        onEwalletNumberChange = { ewalletNumber = it },
                        ewalletHolder = ewalletHolder,
                        onEwalletHolderChange = { ewalletHolder = it }
                    )
                }

                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedFee = customFeeValueText.toDoubleOrNull()
                    if (name.isBlank()) {
                        error = "Nama penyetor tidak boleh kosong"
                    } else if (wa.isBlank()) {
                        error = "Nomor WhatsApp wajib diisi"
                    } else if (useCustomFee && (parsedFee == null || parsedFee < 0 || (customFeeType == AdminFeeType.PERCENTAGE && parsedFee > 100))) {
                        error = "Masukkan tarif biaya admin yang valid"
                    } else {
                        onConfirm(
                            seller.copy(
                                name = name.trim(),
                                whatsappNumber = wa.trim(),
                                address = address.trim(),
                                notes = notes.trim(),
                                customAdminFeeType = if (useCustomFee) customFeeType else null,
                                customAdminFeeValue = if (useCustomFee) parsedFee else null,
                                bankName = bankName.trim(),
                                bankAccountNumber = bankAccountNumber.trim(),
                                bankAccountHolder = bankAccountHolder.trim(),
                                ewalletType = if (ewalletNumber.isNotBlank() && ewalletType.isBlank()) "DANA" else ewalletType.trim(),
                                ewalletNumber = ewalletNumber.trim(),
                                ewalletHolder = ewalletHolder.trim()
                            )
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("Simpan Perubahan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

// 12. EDIT DATA PRODUK (DENGAN OPSI HITUNG OTOMATIS TARIF ADMIN)
@Composable
fun EditProductDialog(
    product: Product,
    seller: Seller? = null,
    appSettings: AppSettings = AppSettings(),
    lang: String,
    onConfirm: (Product) -> Unit,
    onDismiss: () -> Unit
) {
    val lapakColors = LocalLapakColors.current
    var name by remember(product.id, product.name) { mutableStateOf(product.name) }
    var category by remember(product.id, product.category) { mutableStateOf(product.category) }
    var unit by remember(product.id, product.unit) { mutableStateOf(product.unit) }
    var sellingPriceText by remember(product.id, product.sellingPrice) {
        mutableStateOf(product.sellingPrice.toLong().toString())
    }
    var sellerShareText by remember(product.id, product.sellerShare) {
        mutableStateOf(product.sellerShare.toLong().toString())
    }
    var commissionText by remember(product.id, product.sellingPrice, product.sellerShare) {
        mutableStateOf((product.sellingPrice - product.sellerShare).coerceAtLeast(0.0).toLong().toString())
    }
    var autoRecalcOnPriceChange by remember(product.id) { mutableStateOf(false) }
    var error by remember(product.id) { mutableStateOf<String?>(null) }

    val (activeFeeType, activeFeeValue) = remember(seller, appSettings) {
        AdminFeeCalculator.resolveEffectiveFee(seller, appSettings)
    }

    val sellingPrice = sellingPriceText.toDoubleOrNull() ?: 0.0
    val sellerShare = sellerShareText.toDoubleOrNull() ?: 0.0
    val adminProfit = (sellingPrice - sellerShare).coerceAtLeast(0.0)
    val defaultBreakdown = remember(sellingPrice, activeFeeType, activeFeeValue) {
        AdminFeeCalculator.calculate(sellingPrice, activeFeeType, activeFeeValue)
    }
    val hasCustomItemCommission = sellingPrice > 0 && kotlin.math.abs(adminProfit - defaultBreakdown.adminFee) >= 1.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Edit Data Produk", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Produk / Menu *") },
                    modifier = Modifier.fillMaxWidth().testTag("edit_product_name_input"),
                    shape = RoundedCornerShape(10.dp)
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("Kategori") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("Satuan") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = sellingPriceText,
                    onValueChange = { newText ->
                        val digits = newText.filter { c -> c.isDigit() }
                        sellingPriceText = digits
                        val sp = digits.toDoubleOrNull() ?: 0.0
                        if (autoRecalcOnPriceChange) {
                            val calc = AdminFeeCalculator.calculate(sp, activeFeeType, activeFeeValue)
                            sellerShareText = if (sp > 0) calc.sellerShare.toLong().toString() else ""
                            commissionText = if (sp > 0) calc.adminFee.toLong().toString() else ""
                        } else {
                            val currentComm = (commissionText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, sp)
                            sellerShareText = if (sp > 0) (sp - currentComm).toLong().toString() else ""
                        }
                    },
                    label = { Text("Harga Jual Konsumen (Rp) *") },
                    modifier = Modifier.fillMaxWidth().testTag("edit_product_selling_price_input"),
                    shape = RoundedCornerShape(10.dp)
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = sellerShareText,
                    onValueChange = { newText ->
                        val digits = newText.filter { c -> c.isDigit() }
                        sellerShareText = digits
                        autoRecalcOnPriceChange = false
                        val share = digits.toDoubleOrNull() ?: 0.0
                        commissionText = if (sellingPrice > 0) {
                            (sellingPrice - share).coerceAtLeast(0.0).toLong().toString()
                        } else ""
                    },
                    label = { Text("Hak / Harga Bersih Penyetor (Rp) *") },
                    modifier = Modifier.fillMaxWidth().testTag("edit_product_seller_share_input"),
                    shape = RoundedCornerShape(10.dp)
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = commissionText,
                    onValueChange = { newText ->
                        val digits = newText.filter { c -> c.isDigit() }
                        commissionText = digits
                        autoRecalcOnPriceChange = false
                        val comm = digits.toDoubleOrNull() ?: 0.0
                        if (sellingPrice > 0) {
                            sellerShareText = (sellingPrice - comm).coerceAtLeast(0.0).toLong().toString()
                        }
                    },
                    label = { Text("Komisi / Laba Admin per Item (Rp)") },
                    supportingText = {
                        Text(
                            if (hasCustomItemCommission) "Komisi khusus per item • Tersimpan otomatis lokal"
                            else "Sesuai tarif aktif • Ubah untuk komisi khusus item ini"
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag("edit_product_commission_input"),
                    shape = RoundedCornerShape(10.dp)
                )
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        autoRecalcOnPriceChange = true
                        val calc = AdminFeeCalculator.calculate(sellingPrice, activeFeeType, activeFeeValue)
                        sellerShareText = calc.sellerShare.toLong().toString()
                        commissionText = calc.adminFee.toLong().toString()
                    },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Hitung Otomatis (${AdminFeeCalculator.formatTariffLabel(activeFeeType, activeFeeValue)})",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = lapakColors.profitCardBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "Untung Lapak / Unit: ${LapakViewModel.formatRupiah(adminProfit)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = lapakColors.profitCardAccent
                        )
                        Text(
                            text = "Uang Bersih Penjual: ${LapakViewModel.formatRupiah(sellerShare)} / ${unit.ifBlank { "pcs" }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val commVal = commissionText.toDoubleOrNull() ?: adminProfit
                    if (name.isBlank()) {
                        error = "Nama produk tidak boleh kosong"
                    } else if (sellingPrice <= 0) {
                        error = "Harga jual harus lebih dari 0"
                    } else if (sellerShare < 0) {
                        error = "Hak penyetor harus valid"
                    } else if (sellerShare > sellingPrice || commVal > sellingPrice) {
                        error = "Hak penyetor atau komisi tidak boleh melebihi harga jual"
                    } else {
                        onConfirm(
                            product.copy(
                                name = name.trim(),
                                category = category.trim().ifEmpty { "Umum" },
                                unit = unit.trim().ifEmpty { "pcs" },
                                sellingPrice = sellingPrice,
                                sellerShare = sellerShare,
                                adminProfitPerUnit = (sellingPrice - sellerShare).coerceAtLeast(0.0)
                            )
                        )
                    }
                },
                modifier = Modifier.testTag("edit_product_save_button"),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("Simpan Perubahan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

// 13. DIALOG KONFIRMASI HAPUS
@Composable
fun DeleteConfirmDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(32.dp))
        },
        title = {
            Text(title, fontWeight = FontWeight.Bold)
        },
        text = {
            Text(message, style = MaterialTheme.typography.bodyMedium)
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Hapus", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun SellerStockDetailDialog(
    sellerDetail: SellerDetailItem,
    productsWithStock: List<ProductDetailItem>,
    lang: String,
    isOwner: Boolean = true,
    onEditStock: ((ProductDetailItem) -> Unit)? = null,
    onEditProduct: ((ProductDetailItem) -> Unit)? = null,
    onDeleteProduct: ((ProductDetailItem) -> Unit)? = null,
    onViewSaleHistory: ((ProductDetailItem) -> Unit)? = null,
    onCorrectSoldCount: ((ProductDetailItem) -> Unit)? = null,
    onAddProduct: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = EmeraldContainer,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Inventory2,
                                    contentDescription = null,
                                    tint = EmeraldDark,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Daftar Menu & Stok",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldPrimary
                            )
                            Text(
                                text = "Penyetor: ${sellerDetail.seller.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Tutup",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Summary Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = EmeraldContainer.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Total Stok Aktif",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldDark
                            )
                            Text(
                                text = "${sellerDetail.totalStock} item",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldDark
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Jumlah Menu",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldDark
                            )
                            Text(
                                text = "${productsWithStock.size} menu",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldDark
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Rincian Menu & Harga:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (onAddProduct != null) {
                        TextButton(
                            onClick = onAddProduct,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tambah Menu", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                if (productsWithStock.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Belum ada menu yang didaftarkan untuk penyetor ini.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        productsWithStock.forEach { prodItem ->
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (prodItem.currentStock > 0)
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    else
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(
                                                text = prodItem.product.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = "Harga Jual: ${LapakViewModel.formatRupiah(prodItem.product.sellingPrice)} / ${prodItem.product.unit}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (isOwner) {
                                                Text(
                                                    text = "Hak Penyetor: ${LapakViewModel.formatRupiah(prodItem.product.sellerShare)} | Laba: ${LapakViewModel.formatRupiah(prodItem.product.adminProfitPerUnit)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TealSecondary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = "Terjual Hari Ini: ${prodItem.todaySoldCount} ${prodItem.product.unit} • Total: ${prodItem.soldCount} ${prodItem.product.unit}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = EmeraldDark
                                            )
                                        }

                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            // Stock pill badge (clickable to edit/correct stock)
                                            Surface(
                                                color = if (prodItem.currentStock > 0) EmeraldContainer else MaterialTheme.colorScheme.surfaceVariant,
                                                shape = RoundedCornerShape(8.dp),
                                                border = androidx.compose.foundation.BorderStroke(
                                                    1.dp,
                                                    if (prodItem.currentStock > 0) EmeraldLight.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                                ),
                                                modifier = Modifier
                                                    .then(
                                                        if (onEditStock != null) {
                                                            Modifier
                                                                .clickable { onEditStock(prodItem) }
                                                                .testTag("seller_detail_edit_stock_${prodItem.product.id}")
                                                        } else {
                                                            Modifier
                                                        }
                                                    )
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally
                                                ) {
                                                    Text(
                                                        text = if (prodItem.currentStock > 0) "${prodItem.currentStock}" else "0",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (prodItem.currentStock > 0) EmeraldDark else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Text(
                                                        text = if (onEditStock != null) "Ubah" else if (prodItem.currentStock > 0) prodItem.product.unit else "Habis",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (prodItem.currentStock > 0) EmeraldDark else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            if (onEditProduct != null) {
                                                IconButton(
                                                    onClick = { onEditProduct(prodItem) },
                                                    modifier = Modifier.size(36.dp).testTag("seller_detail_edit_product_${prodItem.product.id}")
                                                ) {
                                                    Icon(
                                                        Icons.Default.Edit,
                                                        contentDescription = "Edit Produk ${prodItem.product.name}",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            if (onDeleteProduct != null) {
                                                IconButton(
                                                    onClick = { onDeleteProduct(prodItem) },
                                                    modifier = Modifier.size(36.dp).testTag("seller_detail_delete_product_${prodItem.product.id}")
                                                ) {
                                                    Icon(
                                                        Icons.Default.DeleteOutline,
                                                        contentDescription = "Hapus Produk ${prodItem.product.name}",
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (onViewSaleHistory != null || (isOwner && onCorrectSoldCount != null)) {
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (onViewSaleHistory != null) {
                                                FilledTonalButton(
                                                    onClick = { onViewSaleHistory(prodItem) },
                                                    shape = RoundedCornerShape(8.dp),
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 40.dp)
                                                        .testTag("seller_detail_history_${prodItem.product.id}")
                                                ) {
                                                    Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(15.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        text = "Cek Riwayat Transaksi",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            if (isOwner && onCorrectSoldCount != null) {
                                                OutlinedButton(
                                                    onClick = { onCorrectSoldCount(prodItem) },
                                                    shape = RoundedCornerShape(8.dp),
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 40.dp)
                                                        .testTag("seller_detail_correct_sold_${prodItem.product.id}")
                                                ) {
                                                    Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(15.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        text = "Koreksi Terjual",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (onAddProduct != null) {
                    OutlinedButton(
                        onClick = onAddProduct,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("seller_detail_add_product_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Tambah Produk Baru", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Tutup", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// 14. EDIT TRANSAKSI KASIR (METODE BAYAR, UANG DITERIMA, & KUANTITAS ITEM)
@Composable
fun EditTransactionDialog(
    transaction: LapakTransaction,
    items: List<TransactionItem>,
    allProductsWithDetails: List<ProductDetailItem>,
    onConfirm: (paymentMethod: String, cashReceived: Double, updatedQuantities: Map<Long, Int>) -> Unit,
    onDismiss: () -> Unit
) {
    val lapakColors = LocalLapakColors.current
    val itemsKey = remember(items) { items.map { it.id to it.quantity } }

    var paymentMethod by remember(transaction.id, transaction.paymentMethod) {
        mutableStateOf(transaction.paymentMethod.ifBlank { "Tunai" })
    }
    var quantitiesMap by remember(transaction.id, itemsKey) {
        mutableStateOf(items.associate { it.id to it.quantity })
    }
    var cashReceivedText by remember(transaction.id, transaction.cashReceived) {
        mutableStateOf(transaction.cashReceived.toLong().toString())
    }
    var error by remember(transaction.id) { mutableStateOf<String?>(null) }

    val availableStockByProductId = remember(allProductsWithDetails) {
        allProductsWithDetails.associate { it.product.id to it.currentStock }
    }

    val newTotalAmount = items.sumOf { item ->
        val qty = quantitiesMap[item.id] ?: item.quantity
        qty * item.unitPrice
    }
    val newTotalItemsCount = items.sumOf { item ->
        quantitiesMap[item.id] ?: item.quantity
    }
    val parsedCash = cashReceivedText.toDoubleOrNull() ?: 0.0
    val effectiveCash = if (paymentMethod == "Tunai") parsedCash else newTotalAmount
    val projectedChange = (effectiveCash - newTotalAmount).coerceAtLeast(0.0)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Edit Transaksi Kasir",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = transaction.transactionNumber,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Metode Pembayaran",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Tunai", "QRIS", "Transfer").forEach { method ->
                        FilterChip(
                            selected = paymentMethod == method,
                            onClick = {
                                paymentMethod = method
                                error = null
                            },
                            label = { Text(method, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.testTag("edit_trx_method_$method")
                        )
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Item Transaksi (Stok Otomatis Disesuaikan)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )

                if (items.isEmpty()) {
                    Text(
                        text = "Memuat daftar item...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    items.forEach { item ->
                        val currentQty = quantitiesMap[item.id] ?: item.quantity
                        val extraAvailable = availableStockByProductId[item.productId] ?: 0
                        val maxAllowedQty = if (item.productId > 0L) item.quantity + extraAvailable else item.quantity + 999

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, lapakColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = item.productName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (currentQty == 0) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${item.sellerName} • ${LapakViewModel.formatRupiah(item.unitPrice)}/${item.unit}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = if (currentQty == 0) "Akan dihapus dari transaksi"
                                        else "Subtotal: ${LapakViewModel.formatRupiah(currentQty * item.unitPrice)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (currentQty == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            if (currentQty > 0) {
                                                quantitiesMap = quantitiesMap.toMutableMap().apply {
                                                    put(item.id, currentQty - 1)
                                                }
                                                error = null
                                            }
                                        },
                                        enabled = currentQty > 0,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("edit_trx_qty_minus_${item.id}")
                                    ) {
                                        Icon(
                                            Icons.Default.RemoveCircleOutline,
                                            contentDescription = "Kurangi Qty",
                                            tint = if (currentQty > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
                                        )
                                    }

                                    Text(
                                        text = "$currentQty",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.widthIn(min = 24.dp),
                                        textAlign = TextAlign.Center
                                    )

                                    IconButton(
                                        onClick = {
                                            if (currentQty < maxAllowedQty) {
                                                quantitiesMap = quantitiesMap.toMutableMap().apply {
                                                    put(item.id, currentQty + 1)
                                                }
                                                error = null
                                            } else {
                                                error = "Stok maksimal untuk ${item.productName} sudah tercapai"
                                            }
                                        },
                                        enabled = currentQty < maxAllowedQty,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("edit_trx_qty_plus_${item.id}")
                                    ) {
                                        Icon(
                                            Icons.Default.AddCircleOutline,
                                            contentDescription = "Tambah Qty",
                                            tint = if (currentQty < maxAllowedQty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (paymentMethod == "Tunai") {
                    OutlinedTextField(
                        value = cashReceivedText,
                        onValueChange = { newVal ->
                            cashReceivedText = newVal.filter { it.isDigit() }
                            error = null
                        },
                        label = { Text("Uang Diterima (Rp)") },
                        trailingIcon = {
                            TextButton(
                                onClick = {
                                    cashReceivedText = newTotalAmount.toLong().toString()
                                    error = null
                                }
                            ) {
                                Text("Pas", fontWeight = FontWeight.Bold)
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_trx_cash_input"),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                Surface(
                    color = lapakColors.omzetCardBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, lapakColors.omzetCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Total Baru ($newTotalItemsCount item)", style = MaterialTheme.typography.labelMedium)
                            Text(
                                text = LapakViewModel.formatRupiah(newTotalAmount),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = lapakColors.omzetCardAccent
                            )
                        }
                        if (paymentMethod == "Tunai") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Kembalian", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = LapakViewModel.formatRupiah(projectedChange),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (parsedCash < newTotalAmount) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                if (error != null) {
                    Text(
                        text = error!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (items.isEmpty()) {
                        error = "Item transaksi belum selesai dimuat"
                        return@Button
                    }
                    if (newTotalItemsCount <= 0) {
                        error = "Minimal 1 item harus tersisa. Gunakan tombol Batalkan untuk membatalkan transaksi."
                        return@Button
                    }
                    if (paymentMethod == "Tunai" && parsedCash < newTotalAmount) {
                        error = "Uang diterima kurang dari total baru (${LapakViewModel.formatRupiah(newTotalAmount)})"
                        return@Button
                    }
                    onConfirm(
                        paymentMethod,
                        if (paymentMethod == "Tunai") parsedCash else newTotalAmount,
                        quantitiesMap
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.testTag("edit_transaction_save_button")
            ) {
                Text("Simpan Perubahan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}


