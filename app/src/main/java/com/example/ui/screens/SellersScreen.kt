package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.example.data.model.*
import com.example.data.repository.ProductDetailItem
import com.example.data.repository.SellerDetailItem
import com.example.i18n.AppStrings
import com.example.ui.components.*
import com.example.ui.theme.LocalLapakColors
import com.example.ui.viewmodel.LapakViewModel
import com.example.util.SellerReportExporter
import com.example.util.rememberPhoneContactPickerLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SellersScreen(
    viewModel: LapakViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lapakColors = LocalLapakColors.current
    val lang by viewModel.currentLanguage.collectAsState()
    val shopProfile by viewModel.shopProfile.collectAsState()
    val appSettings by viewModel.appSettings.collectAsState()
    val sellersWithStats by viewModel.sellersWithStats.collectAsState()
    val rawSellers by viewModel.rawSellers.collectAsState()
    val allProductsWithDetails by viewModel.productsWithDetails.collectAsState()
    val payoutReceiptState by viewModel.lastSellerPaymentReceipt.collectAsState()
    val isSyncingCloud by viewModel.isSyncingCloud.collectAsState()
    val isOwner by viewModel.isOwner.collectAsState()
    val sellerPeriodFilter by viewModel.sellerPeriodFilter.collectAsState()
    val sellerPeriodReport by viewModel.sellerPeriodReport.collectAsState()
    val allSellerPayments by viewModel.allSellerPayments.collectAsState()
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("Semua") }

    // Dialog states
    var showAddSellerDialog by remember { mutableStateOf(false) }
    var leaveTargetSeller by remember { mutableStateOf<Seller?>(null) }
    var paymentTargetSellerDetail by remember { mutableStateOf<SellerDetailItem?>(null) }
    var stockDetailTargetSeller by remember { mutableStateOf<SellerDetailItem?>(null) }
    var addStockTargetSellerId by remember { mutableStateOf<Long?>(null) }
    var editStockTargetProduct by remember { mutableStateOf<ProductDetailItem?>(null) }
    var editTargetSeller by remember { mutableStateOf<Seller?>(null) }
    var deleteTargetSeller by remember { mutableStateOf<Seller?>(null) }
    var addProductTargetSellerId by remember { mutableStateOf<Long?>(null) }
    var editTargetProduct by remember { mutableStateOf<ProductDetailItem?>(null) }
    var deleteTargetProduct by remember { mutableStateOf<ProductDetailItem?>(null) }
    var saleHistoryTargetProduct by remember { mutableStateOf<ProductDetailItem?>(null) }
    var saleHistoryEntries by remember { mutableStateOf<List<ProductSaleHistoryEntry>>(emptyList()) }
    var isLoadingSaleHistory by remember { mutableStateOf(false) }
    var correctSoldTargetProduct by remember { mutableStateOf<ProductDetailItem?>(null) }
    var showSellerMonthPicker by remember { mutableStateOf(false) }
    var showSellerExportDialog by remember { mutableStateOf(false) }
    var exportTargetSellerId by remember { mutableStateOf<Long?>(null) }
    var isExportingSellerReport by remember { mutableStateOf(false) }
    var lastSavedReportFile by remember { mutableStateOf<SellerReportExporter.SavedReportFile?>(null) }
    var supplierSalesListTargetSeller by remember { mutableStateOf<Seller?>(null) }
    var showPayoutHistoryDialog by remember { mutableStateOf(false) }
    var payoutHistoryInitialSellerId by remember { mutableStateOf<Long?>(null) }
    var showSellerCleanupDialog by remember { mutableStateOf(false) }
    var sellerCleanupSummaries by remember { mutableStateOf<List<com.example.data.repository.LapakRepository.SellerCleanupSummary>>(emptyList()) }
    var isDeletingSellersBulk by remember { mutableStateOf(false) }

    val productsBySellerId = remember(allProductsWithDetails) {
        allProductsWithDetails.groupBy { it.product.sellerId }
    }
    val periodSectionBySellerId = remember(sellerPeriodReport) {
        sellerPeriodReport.sections.associateBy { it.sellerId }
    }

    val filteredSellers = remember(sellersWithStats, productsBySellerId, searchQuery, statusFilter) {
        val q = searchQuery.trim()
        sellersWithStats.filter { item ->
            val sellerProducts = productsBySellerId[item.seller.id].orEmpty()
            val matchQuery = q.isEmpty() ||
                item.seller.name.contains(q, ignoreCase = true) ||
                item.seller.whatsappNumber.contains(q, ignoreCase = true) ||
                item.seller.vendorCode.contains(q, ignoreCase = true) ||
                sellerProducts.any { it.product.name.contains(q, ignoreCase = true) }

            val matchStatus = when (statusFilter) {
                "Aktif" -> item.seller.status == SellerStatus.AKTIF
                "Libur" -> item.seller.status == SellerStatus.LIBUR
                "Nonaktif" -> item.seller.status == SellerStatus.NONAKTIF
                else -> true
            }

            matchQuery && matchStatus
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            LapakTopHeader(
                title = AppStrings.get("sellers_title", lang),
                subtitle = "${sellersWithStats.size} penyetor terdaftar • Mode Offline",
                paletteKey = shopProfile.headerBgColorKey,
                roleBadgeIsOwner = isOwner,
                onRoleBadgeClick = { viewModel.openRoleSwitchDialog() }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddSellerDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .size(54.dp)
                    .testTag("add_seller_fab")
            ) {
                Icon(
                    Icons.Default.PersonAdd,
                    contentDescription = AppStrings.get("sellers_btn_add", lang),
                    modifier = Modifier.size(26.dp)
                )
            }
        },
        modifier = modifier
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 116.dp), // Generous bottom space so FAB never covers last card buttons
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Search Bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(AppStrings.get("sellers_search_hint", lang)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = lapakColors.cardBorder
                    ),
                    singleLine = true
                )
            }

            // Status Filter Chips
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Semua", "Aktif", "Libur", "Nonaktif").forEach { status ->
                        FilterChip(
                            selected = statusFilter == status,
                            onClick = { statusFilter = status },
                            label = { Text(status, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }

            // Period Filter Row (Hari Ini | 7 Hari Terakhir | Pilih Bulan & Tahun)
            item {
                val monthChipLabel = remember(sellerPeriodFilter) {
                    if (sellerPeriodFilter.period == FinancialReportPeriod.CUSTOM_MONTH) {
                        val cal = Calendar.getInstance().apply {
                            set(Calendar.YEAR, sellerPeriodFilter.selectedYear)
                            set(Calendar.MONTH, sellerPeriodFilter.selectedMonth.coerceIn(0, 11))
                            set(Calendar.DAY_OF_MONTH, 1)
                        }
                        SimpleDateFormat("MMM yyyy", Locale("id", "ID")).format(cal.time)
                    } else {
                        "Bulan & Tahun"
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(end = 24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            FilterChip(
                                selected = sellerPeriodFilter.period == FinancialReportPeriod.ALL_TIME,
                                onClick = {
                                    viewModel.setSellerPeriodFilter(
                                        sellerPeriodFilter.copy(period = FinancialReportPeriod.ALL_TIME)
                                    )
                                },
                                label = {
                                    Text(
                                        text = "Semua Waktu",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                modifier = Modifier.testTag("seller_period_all_time")
                            )
                        }
                        item {
                            FilterChip(
                                selected = sellerPeriodFilter.period == FinancialReportPeriod.TODAY,
                                onClick = {
                                    viewModel.setSellerPeriodFilter(
                                        sellerPeriodFilter.copy(period = FinancialReportPeriod.TODAY)
                                    )
                                },
                                label = {
                                    Text(
                                        text = "Hari Ini",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                modifier = Modifier.testTag("seller_period_today")
                            )
                        }
                        item {
                            FilterChip(
                                selected = sellerPeriodFilter.period == FinancialReportPeriod.LAST_7_DAYS,
                                onClick = {
                                    viewModel.setSellerPeriodFilter(
                                        sellerPeriodFilter.copy(period = FinancialReportPeriod.LAST_7_DAYS)
                                    )
                                },
                                label = {
                                    Text(
                                        text = "7 Hari Terakhir",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                modifier = Modifier.testTag("seller_period_7days")
                            )
                        }
                        item {
                            FilterChip(
                                selected = sellerPeriodFilter.period == FinancialReportPeriod.CUSTOM_MONTH,
                                onClick = { showSellerMonthPicker = true },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.CalendarMonth,
                                        contentDescription = "Pilih Bulan & Tahun",
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = monthChipLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                modifier = Modifier.testTag("seller_period_month")
                            )
                        }
                    }

                    // Action Row: Riwayat Pembayaran & Ekspor Laporan (PDF / Excel)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isOwner) {
                            FilledTonalButton(
                                onClick = {
                                    payoutHistoryInitialSellerId = null
                                    showPayoutHistoryDialog = true
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_seller_payout_history")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = "Riwayat Pembayaran Penyetor",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Riwayat Bayar",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = {
                                exportTargetSellerId = null
                                lastSavedReportFile = null
                                showSellerExportDialog = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_export_seller_report")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PictureAsPdf,
                                contentDescription = "Ekspor Laporan Penyetor",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Ekspor Laporan",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (isOwner) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                viewModel.loadSellerCleanupSummaries { list ->
                                    sellerCleanupSummaries = list
                                    showSellerCleanupDialog = true
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("btn_sellers_bulk_cleanup")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Hapus Beberapa Penyetor",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Rapikan / Hapus Penyetor Lama atau Ganda",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Sellers List
            if (filteredSellers.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.PeopleOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Tidak ada penyetor yang cocok",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filteredSellers, key = { it.seller.id }) { item ->
                    val sellerProducts = productsBySellerId[item.seller.id].orEmpty()
                    val periodSection = periodSectionBySellerId[item.seller.id]
                    val isAllTimePeriod = sellerPeriodFilter.period == FinancialReportPeriod.ALL_TIME
                    SellerCard(
                        item = item,
                        productsWithStock = sellerProducts,
                        periodSection = periodSection,
                        periodLabel = sellerPeriodReport.periodLabel,
                        isAllTimePeriod = isAllTimePeriod,
                        appSettings = appSettings,
                        lang = lang,
                        isOwner = isOwner,
                        onSetLeave = { leaveTargetSeller = item.seller },
                        onReactivate = {
                            viewModel.reactivateSeller(item.seller.id)
                            Toast.makeText(context, "${item.seller.name} telah diaktifkan kembali!", Toast.LENGTH_SHORT).show()
                        },
                        onRecordPayment = { paymentTargetSellerDetail = item },
                        onAddStock = { addStockTargetSellerId = item.seller.id },
                        onEditStock = { prodItem -> editStockTargetProduct = prodItem },
                        onSendWhatsAppSlip = {
                            val (feeType, feeVal) = AdminFeeCalculator.resolveEffectiveFee(item.seller, appSettings)
                            val sectionForSlip = periodSection ?: SellerPeriodSection(
                                sellerId = item.seller.id,
                                sellerName = item.seller.name,
                                vendorCode = item.seller.vendorCode,
                                whatsappNumber = item.seller.whatsappNumber,
                                sellerStatus = item.seller.status,
                                tariffLabel = AdminFeeCalculator.formatTariffLabel(feeType, feeVal),
                                productRows = emptyList(),
                                totalQtyIn = item.totalStock + item.totalSoldQty,
                                totalQtySold = item.totalSoldQty,
                                totalQtyLeftover = item.totalStock,
                                totalOmzet = 0.0,
                                totalCommission = 0.0,
                                totalSellerShare = item.totalRights,
                                totalPaid = item.totalPaid,
                                remainingBalance = item.remainingBalance,
                                paymentStatus = item.paymentStatus
                            )
                            val slipText = SellerReportExporter.buildSellerWhatsAppSlipText(
                                shopProfile = shopProfile,
                                periodLabel = sellerPeriodReport.periodLabel,
                                section = sectionForSlip
                            )
                            viewModel.shareTextToWhatsApp(context, slipText, item.seller.whatsappNumber)
                        },
                        onViewReceipt = { viewModel.showLatestPaymentReceipt(item) },
                        onViewStock = { stockDetailTargetSeller = item },
                        onEdit = { editTargetSeller = item.seller },
                        onDelete = { deleteTargetSeller = item.seller },
                        onAddProduct = { addProductTargetSellerId = item.seller.id },
                        onEditProduct = { prodItem -> editTargetProduct = prodItem },
                        onDeleteProduct = { prodItem -> deleteTargetProduct = prodItem },
                        onViewSaleHistory = { prodItem -> saleHistoryTargetProduct = prodItem },
                        onCorrectSoldCount = { prodItem -> correctSoldTargetProduct = prodItem },
                        onExportSellerReport = {
                            exportTargetSellerId = item.seller.id
                            lastSavedReportFile = null
                            showSellerExportDialog = true
                        },
                        onOpenSalesList = {
                            supplierSalesListTargetSeller = item.seller
                        },
                        onOpenPayoutHistory = {
                            payoutHistoryInitialSellerId = item.seller.id
                            showPayoutHistoryDialog = true
                        }
                    )
                }
            }
        }
    }

    // Add Seller Dialog (with optional custom admin fee tariff)
    if (showAddSellerDialog) {
        var name by remember { mutableStateOf("") }
        var wa by remember { mutableStateOf("") }
        var address by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        var useCustomFee by remember { mutableStateOf(false) }
        var customFeeType by remember { mutableStateOf(appSettings.adminFeeType) }
        var customFeeValueText by remember {
            mutableStateOf(appSettings.adminFeeValue.toLong().toString())
        }
        var err by remember { mutableStateOf<String?>(null) }
        val pickContact = rememberPhoneContactPickerLauncher(
            onContactPicked = { picked ->
                wa = picked.phoneNumber
                if (name.isBlank() && picked.displayName.isNotBlank()) {
                    name = picked.displayName
                }
                val label = if (picked.displayName.isNotBlank()) "${picked.displayName} (${picked.phoneNumber})" else picked.phoneNumber
                Toast.makeText(context, "Nomor diambil: $label", Toast.LENGTH_SHORT).show()
            },
            onError = { msg ->
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        )

        AlertDialog(
            onDismissRequest = { showAddSellerDialog = false },
            title = { Text(AppStrings.get("sellers_btn_add", lang), fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nama Penyetor") },
                        placeholder = { Text("Contoh: Dapur Mama Farida") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = wa,
                        onValueChange = { wa = it.filter { c -> c.isDigit() || c == '+' } },
                        label = { Text("Nomor WhatsApp") },
                        placeholder = { Text("Contoh: 08123456789") },
                        trailingIcon = {
                            IconButton(
                                onClick = pickContact,
                                modifier = Modifier.testTag("add_seller_pick_contact_btn")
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
                            .testTag("add_seller_pick_contact_text_btn")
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
                        label = { Text("Alamat / Keterangan") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Catatan") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Tarif Admin Khusus", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (useCustomFee) "Atur potongan khusus" else "Ikuti tarif global lapak",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = useCustomFee, onCheckedChange = { useCustomFee = it })
                    }
                    if (useCustomFee) {
                        Spacer(Modifier.height(6.dp))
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
                                Text(if (customFeeType == AdminFeeType.PERCENTAGE) "Persentase (%)" else "Potongan / Item (Rp)")
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                    if (err != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsedFee = customFeeValueText.toDoubleOrNull()
                        if (name.isBlank()) {
                            err = "Nama penyetor tidak boleh kosong"
                        } else if (useCustomFee && (parsedFee == null || parsedFee < 0 || (customFeeType == AdminFeeType.PERCENTAGE && parsedFee > 100))) {
                            err = "Tarif biaya admin khusus tidak valid"
                        } else {
                            viewModel.addSeller(
                                name = name.trim(),
                                wa = wa.trim(),
                                address = address.trim(),
                                notes = notes.trim(),
                                customFeeType = if (useCustomFee) customFeeType else null,
                                customFeeValue = if (useCustomFee) parsedFee else null
                            ) {
                                showAddSellerDialog = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddSellerDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    // Add Stock Dialog preselected for this seller ("Tambah Stok")
    addStockTargetSellerId?.let { sId ->
        QuickDepositDialog(
            sellers = rawSellers,
            productsWithDetails = allProductsWithDetails,
            preselectedSellerId = sId,
            onConfirm = { sellerId, productId, qty, unit, sp, ss, notes ->
                viewModel.depositStock(
                    sellerId = sellerId,
                    productId = productId,
                    quantity = qty,
                    unit = unit,
                    sellingPrice = sp,
                    sellerShare = ss,
                    notes = notes,
                    onSuccess = {
                        addStockTargetSellerId = null
                        Toast.makeText(context, "Stok +$qty $unit berhasil ditambahkan!", Toast.LENGTH_SHORT).show()
                    },
                    onError = { err -> Toast.makeText(context, err, Toast.LENGTH_LONG).show() }
                )
            },
            onDismiss = { addStockTargetSellerId = null }
        )
    }

    // Admin Full Stock Editor Dialog (increase, decrease, or set exact stock)
    editStockTargetProduct?.let { selectedDetail ->
        val prodDetail = remember(allProductsWithDetails, selectedDetail.product.id) {
            allProductsWithDetails.firstOrNull { it.product.id == selectedDetail.product.id } ?: selectedDetail
        }
        EditStockDialog(
            productDetail = prodDetail,
            onConfirm = { newStock, reason ->
                viewModel.adjustProductStock(
                    sellerId = prodDetail.seller.id,
                    productId = prodDetail.product.id,
                    targetStock = newStock,
                    reason = reason,
                    onSuccess = {
                        editStockTargetProduct = null
                        Toast.makeText(
                            context,
                            "Perubahan berhasil disimpan",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onError = { err -> Toast.makeText(context, err, Toast.LENGTH_LONG).show() }
                )
            },
            onDismiss = { editStockTargetProduct = null }
        )
    }

    // Seller Leave Dialog
    leaveTargetSeller?.let { seller ->
        SellerLeaveDialog(
            seller = seller,
            lang = lang,
            onConfirm = { start, end, reason ->
                viewModel.setSellerLeaveStatus(
                    sellerId = seller.id,
                    newStatus = SellerStatus.LIBUR,
                    startDate = start,
                    endDate = end,
                    reason = reason
                )
                leaveTargetSeller = null
                Toast.makeText(context, "${seller.name} telah diatur status LIBUR", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { leaveTargetSeller = null }
        )
    }

    var payoutScope by remember(paymentTargetSellerDetail?.seller?.id) {
        mutableStateOf(SellerPayoutScope.TODAY_ONLY)
    }
    var payoutSelectedDateMillis by remember(paymentTargetSellerDetail?.seller?.id) {
        mutableStateOf<Long?>(null)
    }
    var payoutPreview by remember { mutableStateOf<SellerPayoutPreview?>(null) }

    LaunchedEffect(paymentTargetSellerDetail, payoutScope, payoutSelectedDateMillis) {
        val target = paymentTargetSellerDetail
        payoutPreview = if (target != null) {
            viewModel.getSellerPayoutPreview(
                sellerId = target.seller.id,
                scope = payoutScope,
                selectedDateMillis = payoutSelectedDateMillis
            )
        } else {
            null
        }
    }

    // Payout Settlement Dialog (Hari Ini / Kemarin / Kalender / Semua Belum Dibayar)
    paymentTargetSellerDetail?.let { sellerDetail ->
        SellerPaymentDialog(
            sellerDetail = sellerDetail,
            lang = lang,
            soldItems = payoutPreview?.soldItems.orEmpty(),
            payoutPreview = payoutPreview,
            selectedScope = payoutScope,
            selectedDateMillis = payoutSelectedDateMillis,
            onScopeChange = { payoutScope = it },
            onSpecificDateSelected = { payoutSelectedDateMillis = it },
            onConfirm = { amount, notes, method, scopeSelected, pickedDateMillis ->
                viewModel.recordSellerPayment(
                    sellerId = sellerDetail.seller.id,
                    amount = amount,
                    notes = notes,
                    method = method,
                    scope = scopeSelected,
                    selectedDateMillis = pickedDateMillis
                ) {
                    paymentTargetSellerDetail = null
                    Toast.makeText(context, "Setoran ${LapakViewModel.formatRupiah(amount)} berhasil dicatat!", Toast.LENGTH_SHORT).show()
                }
            },
            onSavePaymentAccount = { bankName, bankNumber, bankHolder, ewalletType, ewalletNumber, ewalletHolder ->
                viewModel.updateSellerPaymentAccount(
                    sellerId = sellerDetail.seller.id,
                    bankName = bankName,
                    bankAccountNumber = bankNumber,
                    bankAccountHolder = bankHolder,
                    ewalletType = ewalletType,
                    ewalletNumber = ewalletNumber,
                    ewalletHolder = ewalletHolder
                ) { updated ->
                    if (updated != null) {
                        paymentTargetSellerDetail = sellerDetail.copy(seller = updated)
                        Toast.makeText(context, "Rekening & e-wallet disimpan!", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { paymentTargetSellerDetail = null }
        )
    }

    // List Penjualan per Supplier Dialog
    supplierSalesListTargetSeller?.let { targetSeller ->
        SupplierSalesListDialog(
            seller = targetSeller,
            shopProfile = shopProfile,
            viewModel = viewModel,
            isOwner = isOwner,
            onDismiss = { supplierSalesListTargetSeller = null }
        )
    }

    // Seller Payment Receipt Dialog
    payoutReceiptState?.let { state ->
        SellerPaymentReceiptDialog(
            payment = state.payment,
            seller = state.seller,
            remainingBalance = state.remainingBalance,
            shopProfile = shopProfile,
            lang = lang,
            soldItems = state.soldItems,
            periodLabel = state.periodLabel,
            onPrint = {
                viewModel.printSellerPayoutReceipt(
                    context = context,
                    payment = state.payment,
                    seller = state.seller,
                    remainingBalance = state.remainingBalance,
                    soldItems = state.soldItems,
                    periodLabel = state.periodLabel
                )
            },
            onShareWhatsApp = { text -> viewModel.shareTextToWhatsApp(context, text, state.seller.whatsappNumber) },
            onShareGeneral = { text -> viewModel.shareTextGeneral(context, text) },
            onCopy = { text -> viewModel.copyToClipboard(context, text) },
            onDismiss = { viewModel.clearSellerPaymentReceipt() }
        )
    }

    // Edit Seller Dialog
    editTargetSeller?.let { selectedSeller ->
        val seller = remember(rawSellers, selectedSeller.id) {
            rawSellers.firstOrNull { it.id == selectedSeller.id } ?: selectedSeller
        }
        EditSellerDialog(
            seller = seller,
            appSettings = appSettings,
            lang = lang,
            onConfirm = { updated ->
                viewModel.updateSeller(updated) {
                    editTargetSeller = null
                    Toast.makeText(context, "Perubahan berhasil disimpan", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { editTargetSeller = null }
        )
    }

    // Delete Seller Dialog
    deleteTargetSeller?.let { seller ->
        DeleteConfirmDialog(
            title = "Hapus Penyetor",
            message = "Apakah Anda yakin ingin menghapus penyetor '${seller.name}'? Produk dan data terkait akan ikut terhapus.",
            onConfirm = {
                viewModel.deleteSeller(seller) {
                    deleteTargetSeller = null
                    Toast.makeText(context, "Penyetor ${seller.name} berhasil dihapus", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { deleteTargetSeller = null }
        )
    }

    // Seller Stock Detail Dialog
    stockDetailTargetSeller?.let { selectedDetail ->
        val freshSellerDetail = remember(sellersWithStats, selectedDetail.seller.id) {
            sellersWithStats.firstOrNull { it.seller.id == selectedDetail.seller.id } ?: selectedDetail
        }
        val sellerProducts = remember(allProductsWithDetails, freshSellerDetail.seller.id) {
            allProductsWithDetails.filter { it.product.sellerId == freshSellerDetail.seller.id }
        }
        SellerStockDetailDialog(
            sellerDetail = freshSellerDetail,
            productsWithStock = sellerProducts,
            lang = lang,
            isOwner = isOwner,
            onEditStock = { prodItem -> editStockTargetProduct = prodItem },
            onEditProduct = { prodItem -> editTargetProduct = prodItem },
            onDeleteProduct = { prodItem -> deleteTargetProduct = prodItem },
            onViewSaleHistory = { prodItem -> saleHistoryTargetProduct = prodItem },
            onCorrectSoldCount = if (isOwner) { prodItem -> correctSoldTargetProduct = prodItem } else null,
            onAddProduct = { addProductTargetSellerId = freshSellerDetail.seller.id },
            onDismiss = { stockDetailTargetSeller = null }
        )
    }

    // Load chronological transaction history whenever a product is selected for audit
    LaunchedEffect(saleHistoryTargetProduct, allProductsWithDetails) {
        val target = saleHistoryTargetProduct
        if (target != null) {
            isLoadingSaleHistory = true
            saleHistoryEntries = viewModel.getProductSaleHistory(
                sellerId = target.seller.id,
                productId = target.product.id,
                productName = target.product.name
            )
            isLoadingSaleHistory = false
        } else {
            saleHistoryEntries = emptyList()
            isLoadingSaleHistory = false
        }
    }

    // Per-Item Transaction History Dialog ("Cek Riwayat Transaksi Item")
    saleHistoryTargetProduct?.let { selectedProd ->
        val freshProd = remember(allProductsWithDetails, selectedProd.product.id) {
            allProductsWithDetails.firstOrNull { it.product.id == selectedProd.product.id } ?: selectedProd
        }
        ProductSaleHistoryDialog(
            productDetail = freshProd,
            historyEntries = saleHistoryEntries,
            isLoading = isLoadingSaleHistory,
            isOwner = isOwner,
            onCorrectSoldCount = if (isOwner) {
                {
                    saleHistoryTargetProduct = null
                    correctSoldTargetProduct = freshProd
                }
            } else null,
            onDismiss = { saleHistoryTargetProduct = null }
        )
    }

    // Owner-Only Sold Count Correction Dialog ("Koreksi Jumlah Terjual")
    correctSoldTargetProduct?.let { selectedProd ->
        val freshProd = remember(allProductsWithDetails, selectedProd.product.id) {
            allProductsWithDetails.firstOrNull { it.product.id == selectedProd.product.id } ?: selectedProd
        }
        CorrectSoldCountDialog(
            productDetail = freshProd,
            onConfirm = { targetSold, todayOnly, adjustStock, reason ->
                viewModel.correctProductSoldCount(
                    sellerId = freshProd.seller.id,
                    productId = freshProd.product.id,
                    targetSoldCount = targetSold,
                    todayOnly = todayOnly,
                    adjustStock = adjustStock,
                    reason = reason,
                    onSuccess = {
                        correctSoldTargetProduct = null
                        Toast.makeText(
                            context,
                            "Perubahan berhasil disimpan",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onError = { err ->
                        Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                    }
                )
            },
            onDismiss = { correctSoldTargetProduct = null }
        )
    }

    // Add Product Dialog directly from SellersScreen
    addProductTargetSellerId?.let { targetSellerId ->
        AddProductDialog(
            sellers = rawSellers,
            preselectedSellerId = targetSellerId,
            appSettings = appSettings,
            lang = lang,
            onConfirm = { sellerId, name, cat, unit, sp, ss, initStock ->
                viewModel.addProduct(sellerId, name, cat, unit, sp, ss, initStock) {
                    addProductTargetSellerId = null
                }
            },
            onDismiss = { addProductTargetSellerId = null }
        )
    }

    // Edit Product Dialog directly from SellersScreen
    editTargetProduct?.let { selectedDetail ->
        val prodDetail = remember(allProductsWithDetails, selectedDetail.product.id) {
            allProductsWithDetails.firstOrNull { it.product.id == selectedDetail.product.id } ?: selectedDetail
        }
        EditProductDialog(
            product = prodDetail.product,
            seller = prodDetail.seller,
            appSettings = appSettings,
            lang = lang,
            onConfirm = { updated ->
                viewModel.updateProduct(updated) {
                    editTargetProduct = null
                    Toast.makeText(context, "Perubahan berhasil disimpan", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { editTargetProduct = null }
        )
    }

    // Delete Product Dialog directly from SellersScreen
    deleteTargetProduct?.let { prodDetail ->
        DeleteConfirmDialog(
            title = "Hapus Produk",
            message = "Apakah Anda yakin ingin menghapus produk '${prodDetail.product.name}' milik ${prodDetail.seller.name}?",
            onConfirm = {
                viewModel.deleteProduct(prodDetail.product) {
                    deleteTargetProduct = null
                }
            },
            onDismiss = { deleteTargetProduct = null }
        )
    }

    // Period Month & Year Picker Dialog for Seller Reports
    if (showSellerMonthPicker) {
        MonthYearPickerDialog(
            initialYear = sellerPeriodFilter.selectedYear,
            initialMonth = sellerPeriodFilter.selectedMonth,
            onDismiss = { showSellerMonthPicker = false },
            onConfirm = { year, month ->
                viewModel.setSellerPeriodFilter(
                    sellerPeriodFilter.copy(
                        period = FinancialReportPeriod.CUSTOM_MONTH,
                        selectedYear = year,
                        selectedMonth = month
                    )
                )
                showSellerMonthPicker = false
            }
        )
    }

    // Export Seller Report Dialog (All Sellers or Individual Seller — PDF & Excel)
    if (showSellerExportDialog) {
        SellerExportReportDialog(
            report = sellerPeriodReport,
            sellers = rawSellers,
            selectedSellerId = exportTargetSellerId,
            isExporting = isExportingSellerReport,
            lastSavedFile = lastSavedReportFile,
            onOpenSavedFile = { saved ->
                SellerReportExporter.openSavedReportFile(context, saved).onFailure { err ->
                    Toast.makeText(context, err.message ?: "Tidak dapat membuka file", Toast.LENGTH_LONG).show()
                }
            },
            onShareSavedFile = { saved ->
                val caption = "Laporan Penyetor ${shopProfile.shopName.ifBlank { "Lapak Kita" }} (${sellerPeriodReport.periodLabel})"
                SellerReportExporter.shareSavedReportFile(
                    context = context,
                    savedFile = saved,
                    caption = caption,
                    preferWhatsApp = false
                ).onFailure { err ->
                    Toast.makeText(context, err.message ?: "Gagal membagikan file", Toast.LENGTH_LONG).show()
                }
            },
            onSelectSeller = {
                exportTargetSellerId = it
                lastSavedReportFile = null
            },
            onSavePdf = { scopedReport ->
                isExportingSellerReport = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        SellerReportExporter.savePdfWithResult(context, shopProfile, scopedReport)
                    }
                    isExportingSellerReport = false
                    result.onSuccess { saved ->
                        lastSavedReportFile = saved
                        Toast.makeText(context, "PDF tersimpan di ${saved.displayPath}", Toast.LENGTH_LONG).show()
                    }.onFailure { err ->
                        Toast.makeText(context, "Gagal menyimpan PDF: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onSharePdfWhatsApp = { scopedReport ->
                isExportingSellerReport = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        SellerReportExporter.shareReportFile(
                            context = context,
                            shopProfile = shopProfile,
                            report = scopedReport,
                            isExcel = false,
                            preferWhatsApp = true
                        )
                    }
                    isExportingSellerReport = false
                    result.onFailure { err ->
                        Toast.makeText(context, "Gagal membagikan PDF: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onSaveExcel = { scopedReport ->
                isExportingSellerReport = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        SellerReportExporter.saveExcelWithResult(context, shopProfile, scopedReport)
                    }
                    isExportingSellerReport = false
                    result.onSuccess { saved ->
                        lastSavedReportFile = saved
                        Toast.makeText(context, "Excel tersimpan di ${saved.displayPath}", Toast.LENGTH_LONG).show()
                    }.onFailure { err ->
                        Toast.makeText(context, "Gagal menyimpan Excel: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onShareExcelWhatsApp = { scopedReport ->
                isExportingSellerReport = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        SellerReportExporter.shareReportFile(
                            context = context,
                            shopProfile = shopProfile,
                            report = scopedReport,
                            isExcel = true,
                            preferWhatsApp = true
                        )
                    }
                    isExportingSellerReport = false
                    result.onFailure { err ->
                        Toast.makeText(context, "Gagal membagikan Excel: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismiss = {
                showSellerExportDialog = false
                lastSavedReportFile = null
            }
        )
    }

    if (showPayoutHistoryDialog) {
        SellerPayoutHistoryDialog(
            payments = allSellerPayments,
            sellers = rawSellers,
            initialSellerId = payoutHistoryInitialSellerId,
            onSelectPayment = { payment ->
                showPayoutHistoryDialog = false
                viewModel.openPaymentReceiptFromHistory(payment)
            },
            onDismiss = { showPayoutHistoryDialog = false }
        )
    }

    if (showSellerCleanupDialog) {
        SellerCleanupDialog(
            summaries = sellerCleanupSummaries,
            isProcessing = isDeletingSellersBulk,
            onDeleteSelected = { sellersToDelete, deleteRecords ->
                isDeletingSellersBulk = true
                viewModel.deleteSellersBulk(sellersToDelete, deleteRecords) { _, msg ->
                    isDeletingSellersBulk = false
                    showSellerCleanupDialog = false
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = { if (!isDeletingSellersBulk) showSellerCleanupDialog = false }
        )
    }
}

@Composable
fun SellerCard(
    item: SellerDetailItem,
    productsWithStock: List<ProductDetailItem>,
    periodSection: SellerPeriodSection? = null,
    periodLabel: String = "Semua Waktu",
    isAllTimePeriod: Boolean = true,
    appSettings: AppSettings,
    lang: String,
    isOwner: Boolean = true,
    onSetLeave: () -> Unit,
    onReactivate: () -> Unit,
    onRecordPayment: () -> Unit,
    onAddStock: () -> Unit,
    onEditStock: (ProductDetailItem) -> Unit,
    onSendWhatsAppSlip: () -> Unit = {},
    onViewReceipt: () -> Unit,
    onViewStock: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAddProduct: () -> Unit,
    onEditProduct: (ProductDetailItem) -> Unit,
    onDeleteProduct: (ProductDetailItem) -> Unit,
    onViewSaleHistory: (ProductDetailItem) -> Unit = {},
    onCorrectSoldCount: (ProductDetailItem) -> Unit = {},
    onExportSellerReport: () -> Unit = {},
    onOpenSalesList: () -> Unit = {},
    onOpenPayoutHistory: () -> Unit = {}
) {
    val lapakColors = LocalLapakColors.current
    var isExpandedInline by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    val (feeType, feeValue) = AdminFeeCalculator.resolveEffectiveFee(item.seller, appSettings)

    // Dynamically display period-filtered metrics when a specific period is active
    val displayedSoldQty = if (!isAllTimePeriod && periodSection != null) periodSection.totalQtySold else item.totalSoldQty
    val displayedRights = if (!isAllTimePeriod && periodSection != null) periodSection.totalSellerShare else item.totalRights
    val displayedPaid = if (!isAllTimePeriod && periodSection != null) periodSection.totalPaid else item.totalPaid
    val displayedRemaining = if (!isAllTimePeriod && periodSection != null) periodSection.remainingBalance else item.remainingBalance
    val displayedPaymentStatus = if (!isAllTimePeriod && periodSection != null) periodSection.paymentStatus else item.paymentStatus

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(
            1.dp,
            if (isOwner && displayedRemaining > 0) lapakColors.warningBorder else lapakColors.cardBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header Row: Seller Name, Vendor Code, Status Badge, Overflow Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                    Text(
                        text = item.seller.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 3.dp)
                    ) {
                        if (item.seller.vendorCode.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = lapakColors.omzetCardBg
                            ) {
                                Text(
                                    text = item.seller.vendorCode,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = lapakColors.omzetCardAccent,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (item.seller.whatsappNumber.isNotEmpty()) {
                            Text(
                                text = item.seller.whatsappNumber,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (isOwner) {
                        Text(
                            text = "Tarif Admin: ${AdminFeeCalculator.formatTariffLabel(feeType, feeValue)}" +
                                if (item.seller.customAdminFeeType != null) " (Khusus)" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusBadge(status = item.seller.status)
                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = "Opsi Penyetor",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("List Penjualan Supplier") },
                                leadingIcon = { Icon(Icons.Default.FormatListBulleted, contentDescription = null) },
                                onClick = { showOverflowMenu = false; onOpenSalesList() }
                            )
                            if (isOwner) {
                                DropdownMenuItem(
                                    text = { Text("Bukti / Struk Setoran") },
                                    leadingIcon = { Icon(Icons.Default.ReceiptLong, contentDescription = null) },
                                    onClick = { showOverflowMenu = false; onViewReceipt() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Riwayat Pembayaran") },
                                    leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                                    onClick = { showOverflowMenu = false; onOpenPayoutHistory() }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Ekspor Laporan (PDF / Excel)") },
                                leadingIcon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null) },
                                onClick = { showOverflowMenu = false; onExportSellerReport() }
                            )
                            DropdownMenuItem(
                                text = { Text(if (item.seller.status == SellerStatus.LIBUR) "Aktifkan Penyetor" else "Atur Status Libur") },
                                leadingIcon = {
                                    Icon(
                                        if (item.seller.status == SellerStatus.LIBUR) Icons.Default.CheckCircle else Icons.Default.EventBusy,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    if (item.seller.status == SellerStatus.LIBUR) onReactivate() else onSetLeave()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Tambah Produk Baru") },
                                leadingIcon = { Icon(Icons.Default.AddCircleOutline, contentDescription = null) },
                                onClick = { showOverflowMenu = false; onAddProduct() }
                            )
                            DropdownMenuItem(
                                text = { Text("Edit Penyetor & Tarif") },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                onClick = { showOverflowMenu = false; onEdit() }
                            )
                            DropdownMenuItem(
                                text = { Text("Hapus Penyetor", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = { showOverflowMenu = false; onDelete() }
                            )
                        }
                    }
                }
            }

            if (item.seller.status == SellerStatus.LIBUR) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = lapakColors.warningBg,
                    border = BorderStroke(1.dp, lapakColors.warningBorder),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Sedang Libur: ${item.seller.leaveReason ?: "Sementara libur titipan"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = lapakColors.warningText,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Metrics Strip: Stok Aktif (or Masuk Periode) | Hak Terjual | Sisa Setoran
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isAllTimePeriod) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Rekap Periode: $periodLabel",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (periodSection != null) {
                            Text(
                                text = "Masuk ${periodSection.totalQtyIn} • Retur ${periodSection.totalQtyLeftover}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onViewStock)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text("Stok Aktif", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "${item.totalStock} item (${item.products.size} menu)",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text("Terjual: $displayedSoldQty", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    if (isOwner) {
                        Column {
                            Text("Total Hak", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = LapakViewModel.formatRupiah(displayedRights),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text("Dibayar: ${LapakViewModel.formatRupiah(displayedPaid)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        val hasUnpaid = displayedRemaining > 0
                        val sisaBg = if (!hasUnpaid) lapakColors.omzetCardBg else if (displayedPaymentStatus == "Belum Dibayar") lapakColors.dangerBg else lapakColors.warningBg
                        val sisaText = if (!hasUnpaid) lapakColors.omzetCardAccent else if (displayedPaymentStatus == "Belum Dibayar") lapakColors.dangerText else lapakColors.warningText

                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(sisaBg)
                                .border(1.dp, sisaText.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text("Sisa Setoran", style = MaterialTheme.typography.labelSmall, color = sisaText, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = LapakViewModel.formatRupiah(displayedRemaining),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = sisaText
                            )
                        }
                    } else {
                        TextButton(onClick = onViewStock) {
                            Text("Kelola Stok >", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Expandable inline preview of seller products (hides profit/commission for Kasir)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { isExpandedInline = !isExpandedInline }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isExpandedInline) {
                        "Sembunyikan Rincian Menu"
                    } else if (isOwner) {
                        "Lihat ${item.products.size} Menu & Bagi Hasil"
                    } else {
                        "Lihat ${item.products.size} Menu & Stok"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (isExpandedInline) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }

            AnimatedVisibility(visible = isExpandedInline) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (productsWithStock.isEmpty()) {
                            Text(
                                text = "Belum ada produk terdaftar.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            productsWithStock.forEach { prodItem ->
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                            Text(
                                                text = prodItem.product.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 3,
                                                softWrap = true,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (isOwner) {
                                                    "Jual ${LapakViewModel.formatRupiah(prodItem.product.sellingPrice)} • Hak ${LapakViewModel.formatRupiah(prodItem.product.sellerShare)} • Komisi ${LapakViewModel.formatRupiah(prodItem.product.adminProfitPerUnit)}"
                                                } else {
                                                    "Harga Jual ${LapakViewModel.formatRupiah(prodItem.product.sellingPrice)} / ${prodItem.product.unit}"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = "Terjual Hari Ini: ${prodItem.todaySoldCount} ${prodItem.product.unit} • Total Sah: ${prodItem.soldCount} ${prodItem.product.unit}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Surface(
                                                onClick = { onEditStock(prodItem) },
                                                color = if (prodItem.currentStock > 0) lapakColors.stockSafeBg else lapakColors.stockEmptyBg,
                                                shape = RoundedCornerShape(6.dp),
                                                modifier = Modifier.testTag("edit_seller_stock_${prodItem.product.id}")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = if (prodItem.currentStock > 0) "${prodItem.currentStock} ${prodItem.product.unit}" else "Habis",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (prodItem.currentStock > 0) lapakColors.stockSafeText else lapakColors.stockEmptyText
                                                    )
                                                    Spacer(Modifier.width(3.dp))
                                                    Icon(
                                                        imageVector = Icons.Default.Tune,
                                                        contentDescription = "Edit Stok ${prodItem.product.name}",
                                                        tint = if (prodItem.currentStock > 0) lapakColors.stockSafeText else lapakColors.stockEmptyText,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = { onEditProduct(prodItem) },
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .testTag("edit_seller_product_${prodItem.product.id}")
                                            ) {
                                                Icon(
                                                    Icons.Default.Edit,
                                                    contentDescription = "Edit Produk ${prodItem.product.name}",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onDeleteProduct(prodItem) },
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .testTag("delete_seller_product_${prodItem.product.id}")
                                            ) {
                                                Icon(
                                                    Icons.Default.DeleteOutline,
                                                    contentDescription = "Hapus Produk ${prodItem.product.name}",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FilledTonalButton(
                                            onClick = { onViewSaleHistory(prodItem) },
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 36.dp)
                                                .testTag("inline_sale_history_${prodItem.product.id}")
                                        ) {
                                            Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = "Cek Riwayat Transaksi Item",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (isOwner) {
                                            OutlinedButton(
                                                onClick = { onCorrectSoldCount(prodItem) },
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 36.dp)
                                                    .testTag("inline_correct_sold_${prodItem.product.id}")
                                            ) {
                                                Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = "Koreksi Terjual",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f),
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        OutlinedButton(
                            onClick = onAddProduct,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 38.dp)
                                .testTag("add_product_for_seller_${item.seller.id}")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Tambah Produk untuk ${item.seller.name}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Primary Action Row: "Bayar Setoran" (Owner only) + "Tambah Stok"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isOwner) {
                    Button(
                        onClick = onRecordPayment,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (item.remainingBalance > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Bayar Setoran",
                            maxLines = 1,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                OutlinedButton(
                    onClick = onAddStock,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.AddBox, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Tambah Stok",
                        maxLines = 1,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Secondary Action Row: "Kirim Slip ke WhatsApp" (Owner only)
            if (isOwner) {
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = onSendWhatsAppSlip,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = lapakColors.whatsappBg,
                        contentColor = lapakColors.whatsappText
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("seller_send_wa_slip_btn_${item.seller.id}")
                ) {
                    Icon(Icons.Default.Send, contentDescription = "Kirim Slip ke WhatsApp", modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Kirim Slip WA",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // Dedicated "List Penjualan" Button per Supplier Card
            OutlinedButton(
                onClick = onOpenSalesList,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .testTag("seller_sales_list_btn_${item.seller.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.FormatListBulleted,
                    contentDescription = "List Penjualan Supplier",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "List Penjualan",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
