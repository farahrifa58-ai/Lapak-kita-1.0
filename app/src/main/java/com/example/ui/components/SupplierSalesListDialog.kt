package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.*
import com.example.ui.theme.LocalLapakColors
import com.example.ui.viewmodel.LapakViewModel
import com.example.util.SellerReportExporter
import com.example.util.SupplierSalesExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

/**
 * Full-featured "List Penjualan Supplier" dialog/sheet showing chronological transactions
 * for a single supplier with WIB period & payment status filters, compact summary,
 * WhatsApp share, and PDF/Excel export.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierSalesListDialog(
    seller: Seller,
    shopProfile: ShopProfile,
    viewModel: LapakViewModel,
    isOwner: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lapakColors = LocalLapakColors.current

    val wibCal = remember {
        Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta"))
    }
    var periodFilter by remember(seller.id) { mutableStateOf(SupplierSalesPeriodFilter.TODAY) }
    var statusFilter by remember(seller.id) { mutableStateOf(SupplierSalesStatusFilter.ALL) }
    var customDateMillis by remember(seller.id) { mutableStateOf<Long?>(null) }
    var selectedYear by remember(seller.id) { mutableStateOf(wibCal.get(Calendar.YEAR)) }
    var selectedMonth by remember(seller.id) { mutableStateOf(wibCal.get(Calendar.MONTH) + 1) }

    var snapshot by remember(seller.id) { mutableStateOf<SupplierSalesListSnapshot?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    // Calendar chooser / pickers
    var showCalendarMenu by remember { mutableStateOf(false) }
    var showSpecificDatePicker by remember { mutableStateOf(false) }
    var showMonthYearPicker by remember { mutableStateOf(false) }

    // Export modal state
    var showExportSheet by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var lastSavedFile by remember { mutableStateOf<SellerReportExporter.SavedReportFile?>(null) }

    val entryDateFmt = remember {
        SimpleDateFormat("dd MMM yyyy • HH:mm", Locale("id", "ID")).apply {
            timeZone = TimeZone.getTimeZone("Asia/Jakarta")
        }
    }

    LaunchedEffect(seller.id, periodFilter, statusFilter, customDateMillis, selectedYear, selectedMonth) {
        isLoading = true
        snapshot = viewModel.getSupplierSalesList(
            sellerId = seller.id,
            periodFilter = periodFilter,
            customDateMillis = customDateMillis,
            selectedYear = selectedYear,
            selectedMonth = selectedMonth,
            statusFilter = statusFilter
        )
        isLoading = false
    }

    // Specific Date Picker (Material 3)
    if (showSpecificDatePicker) {
        val initUtc = remember(customDateMillis) {
            val baseStr = if (customDateMillis != null) {
                DailyClosingHelper.dateStringFromMillis(customDateMillis!!)
            } else {
                DailyClosingHelper.todayDateString()
            }
            DailyClosingHelper.wibDateStringToUtcPickerMillis(baseStr)
        }
        val dpState = rememberDatePickerState(initialSelectedDateMillis = initUtc)
        DatePickerDialog(
            onDismissRequest = { showSpecificDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val pickedUtc = dpState.selectedDateMillis
                        if (pickedUtc != null) {
                            val dateStr = DailyClosingHelper.utcPickerMillisToWibDateString(pickedUtc)
                            customDateMillis = DailyClosingHelper.dayBoundsWib(dateStr).first
                            periodFilter = SupplierSalesPeriodFilter.CUSTOM_DATE
                        }
                        showSpecificDatePicker = false
                    }
                ) {
                    Text("Terapkan", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSpecificDatePicker = false }) {
                    Text("Batal")
                }
            }
        ) {
            DatePicker(state = dpState)
        }
    }

    // Month & Year Picker Dialog
    if (showMonthYearPicker) {
        SupplierMonthYearPickerDialog(
            initialYear = selectedYear,
            initialMonth = selectedMonth,
            onConfirm = { y, m ->
                selectedYear = y
                selectedMonth = m
                periodFilter = SupplierSalesPeriodFilter.CUSTOM_MONTH
                showMonthYearPicker = false
            },
            onDismiss = { showMonthYearPicker = false }
        )
    }

    // PDF / Excel Export Action Dialog
    if (showExportSheet && snapshot != null) {
        val currentSnap = snapshot!!
        AlertDialog(
            onDismissRequest = { if (!isExporting) showExportSheet = false },
            title = {
                Text("Ekspor List Penjualan", fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${seller.name} • ${currentSnap.periodLabel} (${currentSnap.statusLabel})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                isExporting = true
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        SupplierSalesExporter.savePdfWithResult(context, shopProfile, currentSnap)
                                    }
                                    isExporting = false
                                    res.onSuccess { saved ->
                                        lastSavedFile = saved
                                        Toast.makeText(context, "PDF tersimpan di ${saved.displayPath}", Toast.LENGTH_LONG).show()
                                    }.onFailure { err ->
                                        Toast.makeText(context, "Gagal menyimpan PDF: ${err.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            enabled = !isExporting,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("supplier_sales_save_pdf_btn")
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Simpan PDF", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = {
                                isExporting = true
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        SupplierSalesExporter.shareReportFile(context, shopProfile, currentSnap, isExcel = false, preferWhatsApp = true)
                                    }
                                    isExporting = false
                                    res.onFailure { err ->
                                        Toast.makeText(context, "Gagal membagikan PDF: ${err.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            enabled = !isExporting,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("supplier_sales_share_pdf_btn")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Kirim PDF", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                isExporting = true
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        SupplierSalesExporter.saveExcelWithResult(context, shopProfile, currentSnap)
                                    }
                                    isExporting = false
                                    res.onSuccess { saved ->
                                        lastSavedFile = saved
                                        Toast.makeText(context, "Excel tersimpan di ${saved.displayPath}", Toast.LENGTH_LONG).show()
                                    }.onFailure { err ->
                                        Toast.makeText(context, "Gagal menyimpan Excel: ${err.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            enabled = !isExporting,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("supplier_sales_save_excel_btn")
                        ) {
                            Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Simpan Excel", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = {
                                isExporting = true
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        SupplierSalesExporter.shareReportFile(context, shopProfile, currentSnap, isExcel = true, preferWhatsApp = true)
                                    }
                                    isExporting = false
                                    res.onFailure { err ->
                                        Toast.makeText(context, "Gagal membagikan Excel: ${err.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            enabled = !isExporting,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("supplier_sales_share_excel_btn")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Kirim Excel", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    lastSavedFile?.let { saved ->
                        Surface(
                            color = lapakColors.omzetCardBg,
                            border = BorderStroke(1.dp, lapakColors.omzetCardBorder),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Tersimpan: ${saved.displayPath}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = lapakColors.omzetCardAccent
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        onClick = {
                                            SellerReportExporter.openSavedReportFile(context, saved).onFailure { err ->
                                                Toast.makeText(context, err.message ?: "Tidak dapat membuka file", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    ) {
                                        Text("Buka File")
                                    }
                                    TextButton(
                                        onClick = {
                                            SellerReportExporter.shareSavedReportFile(
                                                context = context,
                                                savedFile = saved,
                                                caption = "List Penjualan ${seller.name}",
                                                preferWhatsApp = false
                                            )
                                        }
                                    ) {
                                        Text("Bagikan")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExportSheet = false
                        lastSavedFile = null
                    },
                    enabled = !isExporting
                ) {
                    Text("Tutup")
                }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(0.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = "List Penjualan Supplier",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(seller.name)
                                        if (seller.vendorCode.isNotBlank()) append(" • ${seller.vendorCode}")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("supplier_sales_close_btn")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Tutup List Penjualan")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                },
                bottomBar = {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 3.dp,
                        border = BorderStroke(1.dp, lapakColors.cardBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    val snap = snapshot
                                    if (snap != null) {
                                        val waText = SupplierSalesExporter.buildWhatsAppText(shopProfile, snap)
                                        viewModel.shareTextToWhatsApp(context, waText, seller.whatsappNumber)
                                    }
                                },
                                enabled = snapshot != null && !isLoading,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = lapakColors.whatsappBg,
                                    contentColor = lapakColors.whatsappText
                                ),
                                modifier = Modifier
                                    .weight(1.1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("supplier_sales_send_wa_btn")
                            ) {
                                Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Kirim List ke WA",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Button(
                                onClick = {
                                    lastSavedFile = null
                                    showExportSheet = true
                                },
                                enabled = snapshot != null && !isLoading,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("supplier_sales_export_btn")
                            ) {
                                Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Ekspor PDF/Excel",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 14.dp)
                ) {
                    Spacer(Modifier.height(10.dp))

                    // Period Filter Row: Hari Ini | Kemarin | 7 Hari Terakhir | Kalender (Tanggal / Bulan & Tahun)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = periodFilter == SupplierSalesPeriodFilter.TODAY,
                            onClick = { periodFilter = SupplierSalesPeriodFilter.TODAY },
                            label = { Text("Hari Ini", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("supplier_sales_period_today")
                        )
                        FilterChip(
                            selected = periodFilter == SupplierSalesPeriodFilter.YESTERDAY,
                            onClick = { periodFilter = SupplierSalesPeriodFilter.YESTERDAY },
                            label = { Text("Kemarin", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("supplier_sales_period_yesterday")
                        )
                        FilterChip(
                            selected = periodFilter == SupplierSalesPeriodFilter.LAST_7_DAYS,
                            onClick = { periodFilter = SupplierSalesPeriodFilter.LAST_7_DAYS },
                            label = { Text("7 Hari Terakhir", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("supplier_sales_period_7days")
                        )
                        Box {
                            val isCalendarActive = periodFilter == SupplierSalesPeriodFilter.CUSTOM_DATE ||
                                periodFilter == SupplierSalesPeriodFilter.CUSTOM_MONTH
                            FilterChip(
                                selected = isCalendarActive,
                                onClick = { showCalendarMenu = true },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.CalendarMonth,
                                        contentDescription = "Pilih Tanggal atau Bulan",
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = when (periodFilter) {
                                            SupplierSalesPeriodFilter.CUSTOM_DATE ->
                                                customDateMillis?.let { DailyClosingHelper.formatDisplayDate(DailyClosingHelper.dateStringFromMillis(it)) }
                                                    ?: "Tanggal"
                                            SupplierSalesPeriodFilter.CUSTOM_MONTH -> "$selectedMonth/$selectedYear"
                                            else -> "Kalender"
                                        },
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("supplier_sales_period_calendar")
                            )
                            DropdownMenu(
                                expanded = showCalendarMenu,
                                onDismissRequest = { showCalendarMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Pilih Tanggal Spesifik") },
                                    leadingIcon = { Icon(Icons.Default.Today, contentDescription = null) },
                                    onClick = {
                                        showCalendarMenu = false
                                        showSpecificDatePicker = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Pilih Bulan & Tahun") },
                                    leadingIcon = { Icon(Icons.Default.DateRange, contentDescription = null) },
                                    onClick = {
                                        showCalendarMenu = false
                                        showMonthYearPicker = true
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    // Status Filter Row: Semua | Belum Dibayar | Sudah Lunas
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            SupplierSalesStatusFilter.ALL to "Semua",
                            SupplierSalesStatusFilter.UNPAID to "Belum Dibayar",
                            SupplierSalesStatusFilter.PAID to "Sudah Lunas"
                        ).forEach { (st, label) ->
                            FilterChip(
                                selected = statusFilter == st,
                                onClick = { statusFilter = st },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("supplier_sales_status_${st.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // Compact 4-Metric Summary Card
                    val snap = snapshot
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, lapakColors.cardBorder),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${snap?.periodLabel ?: "Memuat..."} • ${snap?.statusLabel ?: ""}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SummaryMiniTile(
                                    label = "Total Terjual",
                                    value = "${snap?.totalQtySold ?: 0} pcs",
                                    accent = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                SummaryMiniTile(
                                    label = "Omzet Kotor",
                                    value = LapakViewModel.formatRupiah(snap?.totalGrossOmzet ?: 0.0),
                                    accent = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (isOwner) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SummaryMiniTile(
                                        label = "Komisi Lapak",
                                        value = LapakViewModel.formatRupiah(snap?.totalCommission ?: 0.0),
                                        accent = lapakColors.warningText,
                                        modifier = Modifier.weight(1f)
                                    )
                                    SummaryMiniTile(
                                        label = "Total Hak Supplier",
                                        value = LapakViewModel.formatRupiah(snap?.totalSellerShare ?: 0.0),
                                        accent = lapakColors.omzetCardAccent,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            } else {
                                SummaryMiniTile(
                                    label = "Total Hak Supplier",
                                    value = LapakViewModel.formatRupiah(snap?.totalSellerShare ?: 0.0),
                                    accent = lapakColors.omzetCardAccent,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Chronological Transaction List
                    if (isLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    } else if (snap == null || snap.entries.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.ReceiptLong,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Belum ada transaksi penjualan pada periode ini",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(snap.entries, key = { it.transactionItemId }) { entry ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, lapakColors.cardBorder),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${entryDateFmt.format(Date(entry.timestamp))} WIB",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (entry.isPaidToVendor) lapakColors.omzetCardBg else lapakColors.dangerBg,
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (entry.isPaidToVendor) lapakColors.omzetCardBorder else lapakColors.dangerText.copy(alpha = 0.3f)
                                                )
                                            ) {
                                                Text(
                                                    text = if (entry.isPaidToVendor) "Sudah Lunas" else "Belum Dibayar",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (entry.isPaidToVendor) lapakColors.omzetCardAccent else lapakColors.dangerText,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }

                                        Text(
                                            text = "Struk: ${entry.transactionNumber} • ${entry.paymentMethod}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                Text(
                                                    text = "${entry.productName} (${entry.quantity} ${entry.unit})",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = "Omzet: ${LapakViewModel.formatRupiah(entry.subtotal)}" +
                                                        if (isOwner) " • Komisi: ${LapakViewModel.formatRupiah(entry.totalAdminProfit)}" else "",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = "Hak Penyetor",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = LapakViewModel.formatRupiah(entry.totalSellerShare),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = lapakColors.omzetCardAccent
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
        }
    }
}

@Composable
private fun SummaryMiniTile(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SupplierMonthYearPickerDialog(
    initialYear: Int,
    initialMonth: Int,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var year by remember { mutableStateOf(initialYear) }
    var month by remember { mutableStateOf(initialMonth.coerceIn(1, 12)) }
    val monthShort = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pilih Bulan & Tahun", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { year = (year - 1).coerceAtLeast(2020) }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Tahun Sebelumnya")
                    }
                    Text(
                        text = year.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                    IconButton(onClick = { year = (year + 1).coerceAtMost(2035) }) {
                        Icon(Icons.Default.ChevronRight, contentDescription = "Tahun Berikutnya")
                    }
                }
                for (rowIdx in 0 until 4) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (colIdx in 0 until 3) {
                            val m = rowIdx * 3 + colIdx + 1
                            val selected = m == month
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { month = m }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 10.dp)
                                ) {
                                    Text(
                                        text = monthShort[m - 1],
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(year, month) }) {
                Text("Terapkan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
