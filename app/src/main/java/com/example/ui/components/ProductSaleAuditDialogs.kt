package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.model.DailyClosingHelper
import com.example.data.model.ProductSaleHistoryEntry
import com.example.data.repository.ProductDetailItem
import com.example.ui.theme.*
import com.example.ui.viewmodel.LapakViewModel
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun ProductSaleHistoryDialog(
    productDetail: ProductDetailItem,
    historyEntries: List<ProductSaleHistoryEntry>,
    isLoading: Boolean,
    isOwner: Boolean,
    onCorrectSoldCount: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var todayOnlyFilter by remember { mutableStateOf(true) }
    val wibTz = remember { TimeZone.getTimeZone("Asia/Jakarta") }
    val todayStr = remember { DailyClosingHelper.todayDateString() }
    val (todayStart, todayEnd) = remember(todayStr) { DailyClosingHelper.dayBoundsWib(todayStr) }

    val timeFormat = remember {
        SimpleDateFormat("HH:mm", Locale("id", "ID")).apply { timeZone = wibTz }
    }
    val dateFormat = remember {
        SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")).apply { timeZone = wibTz }
    }

    val displayedEntries = remember(historyEntries, todayOnlyFilter, todayStart, todayEnd) {
        if (todayOnlyFilter) {
            historyEntries.filter { it.timestamp in todayStart..todayEnd }
        } else {
            historyEntries
        }
    }

    val totalQtyDisplayed = remember(displayedEntries) { displayedEntries.sumOf { it.quantity } }
    val totalShareDisplayed = remember(displayedEntries) { displayedEntries.sumOf { it.totalSellerShare } }
    val todayTotalQty = remember(historyEntries, todayStart, todayEnd) {
        historyEntries.filter { it.timestamp in todayStart..todayEnd }.sumOf { it.quantity }
    }
    val allTimeTotalQty = remember(historyEntries) { historyEntries.sumOf { it.quantity } }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .testTag("product_sale_history_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = EmeraldContainer,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.History,
                                    contentDescription = null,
                                    tint = EmeraldDark,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Riwayat Transaksi Item",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${productDetail.product.name} • ${productDetail.seller.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Scope toggle: Hari Ini vs Semua Waktu
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = todayOnlyFilter,
                        onClick = { todayOnlyFilter = true },
                        label = { Text("Hari Ini ($todayTotalQty)", maxLines = 1) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sale_history_filter_today")
                    )
                    FilterChip(
                        selected = !todayOnlyFilter,
                        onClick = { todayOnlyFilter = false },
                        label = { Text("Semua ($allTimeTotalQty)", maxLines = 1) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sale_history_filter_all")
                    )
                }

                Spacer(Modifier.height(8.dp))

                // Summary Strip (strictly SUM(TransactionItem.quantity))
                Card(
                    colors = CardDefaults.cardColors(containerColor = EmeraldContainer.copy(alpha = 0.5f)),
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
                                text = if (todayOnlyFilter) "Terjual Hari Ini (Sah)" else "Total Terjual (Sah)",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldDark
                            )
                            Text(
                                text = "$totalQtyDisplayed ${productDetail.product.unit}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = EmeraldDark
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${displayedEntries.size} transaksi masuk",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldDark
                            )
                            if (isOwner) {
                                Text(
                                    text = "Hak: ${LapakViewModel.formatRupiah(totalShareDisplayed)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldDark
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                    }
                } else if (displayedEntries.isEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (todayOnlyFilter) {
                                "Belum ada transaksi penjualan sah untuk item ini hari ini."
                            } else {
                                "Belum ada riwayat transaksi penjualan sah untuk item ini."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        displayedEntries.forEach { entry ->
                            val timeStr = timeFormat.format(Date(entry.timestamp))
                            val entryDateStr = dateFormat.format(Date(entry.timestamp))
                            val isToday = entry.timestamp in todayStart..todayEnd

                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                ),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = "$timeStr - ${entry.quantity} ${entry.unit}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = buildString {
                                                if (!isToday) append("$entryDateStr • ")
                                                append(entry.transactionNumber)
                                                append(" • ")
                                                append(entry.paymentMethod)
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        if (isOwner) {
                                            Text(
                                                text = LapakViewModel.formatRupiah(entry.totalSellerShare),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                color = EmeraldDark
                                            )
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (entry.isPaidToVendor) {
                                                EmeraldContainer
                                            } else {
                                                Color(0xFFFFF3E0)
                                            }
                                        ) {
                                            Text(
                                                text = if (entry.isPaidToVendor) "Lunas" else "Belum Dibayar",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (entry.isPaidToVendor) EmeraldDark else Color(0xFFE65100),
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (isOwner && onCorrectSoldCount != null) {
                    OutlinedButton(
                        onClick = onCorrectSoldCount,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_correct_sold_from_history_${productDetail.product.id}")
                    ) {
                        Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Koreksi Jumlah Terjual", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text("Tutup", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun CorrectSoldCountDialog(
    productDetail: ProductDetailItem,
    onConfirm: (targetSoldCount: Int, todayOnly: Boolean, adjustStock: Boolean, reason: String) -> Unit,
    onDismiss: () -> Unit
) {
    var todayOnly by remember { mutableStateOf(true) }
    val currentBaseSold = if (todayOnly) productDetail.todaySoldCount else productDetail.soldCount
    var targetQtyText by remember(todayOnly, currentBaseSold) {
        mutableStateOf(currentBaseSold.toString())
    }
    var adjustStock by remember { mutableStateOf(true) }
    var reason by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val parsedTarget = targetQtyText.toIntOrNull()
    val delta = (parsedTarget ?: currentBaseSold) - currentBaseSold

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.EditNote,
                    contentDescription = null,
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Koreksi Jumlah Terjual", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = productDetail.product.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Penyetor: ${productDetail.seller.name} • Stok aktif: ${productDetail.currentStock} ${productDetail.product.unit}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    text = "Cakupan Koreksi:",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = todayOnly,
                        onClick = { todayOnly = true },
                        label = { Text("Hari Ini (${productDetail.todaySoldCount})", maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = !todayOnly,
                        onClick = { todayOnly = false },
                        label = { Text("Total (${productDetail.soldCount})", maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            val cur = targetQtyText.toIntOrNull() ?: currentBaseSold
                            targetQtyText = (cur - 1).coerceAtLeast(0).toString()
                            error = null
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("correct_sold_minus_btn")
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Kurangi")
                    }
                    OutlinedTextField(
                        value = targetQtyText,
                        onValueChange = {
                            targetQtyText = it.filter { ch -> ch.isDigit() }
                            error = null
                        },
                        label = { Text("Jumlah Terjual Benar (${productDetail.product.unit})") },
                        singleLine = true,
                        isError = error != null,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("correct_sold_input")
                    )
                    FilledTonalIconButton(
                        onClick = {
                            val cur = targetQtyText.toIntOrNull() ?: currentBaseSold
                            targetQtyText = (cur + 1).toString()
                            error = null
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("correct_sold_plus_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Tambah")
                    }
                }

                if (delta != 0 && parsedTarget != null) {
                    Spacer(Modifier.height(6.dp))
                    val deltaLabel = if (delta > 0) {
                        "Penambahan +$delta ${productDetail.product.unit} akan dicatat sebagai transaksi koreksi Owner."
                    } else {
                        "Pengurangan $delta ${productDetail.product.unit} akan mengurangi transaksi belum dibayar terbaru."
                    }
                    Text(
                        text = deltaLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (delta > 0) EmeraldDark else Color(0xFFE65100),
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (error != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = error!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Sesuaikan stok tersisa otomatis",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Selisih terjual otomatis menambah/mengurangi stok lapak",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = adjustStock, onCheckedChange = { adjustStock = it })
                }

                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Alasan Koreksi (Opsional)") },
                    placeholder = { Text("Misal: Salah pencet qty kasir di lapangan") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = targetQtyText.toIntOrNull()
                    if (target == null || target < 0) {
                        error = "Masukkan angka jumlah terjual yang valid (0 atau lebih)."
                    } else {
                        onConfirm(target, todayOnly, adjustStock, reason.trim())
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                modifier = Modifier.testTag("correct_sold_confirm_btn")
            ) {
                Text("Simpan Koreksi")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
