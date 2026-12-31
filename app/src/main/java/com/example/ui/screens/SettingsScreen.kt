package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.config.LicenseStorage
import com.example.data.model.*
import com.example.i18n.AppStrings
import com.example.ui.auth.GoogleAuthHelper
import com.example.ui.components.*
import com.example.ui.viewmodel.AppScreen
import com.example.ui.viewmodel.LapakViewModel
import com.example.util.GoogleDriveBackupHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun SettingsScreen(
    viewModel: LapakViewModel,
    activeLicenseCode: String? = null,
    onSignedOut: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val safeUidKey = remember(viewModel.currentUserId) {
        LicenseStorage.sanitizeUidForStorageKey(viewModel.currentUserId)
    }

    val registeredLicenseCode = remember(activeLicenseCode, viewModel.currentUserId) {
        activeLicenseCode ?: LicenseStorage(context).getActivatedLicenseCode(viewModel.currentUserId)
    }

    val lang by viewModel.currentLanguage.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val appSettings by viewModel.appSettings.collectAsState()
    val shopProfile by viewModel.shopProfile.collectAsState()
    val expenses by viewModel.allExpenses.collectAsState()
    val products by viewModel.productsWithDetails.collectAsState()
    val isSyncingCloud by viewModel.isSyncingCloud.collectAsState()
    val lastCloudSyncAt by viewModel.lastCloudSyncAt.collectAsState()
    val isOnline by viewModel.isOnline.collectAsState()
    val pendingSync by viewModel.pendingSync.collectAsState()
    val autoBackupEnabled by viewModel.autoBackupEnabled.collectAsState()
    val connectedDevicesCount by viewModel.connectedDevicesCount.collectAsState()
    val isOwner by viewModel.isOwner.collectAsState()
    val isCloudLoaded by viewModel.isCloudLoaded.collectAsState()
    val isTodayClosed by viewModel.isTodayClosed.collectAsState()
    val isRestoringFromCloud by viewModel.isRestoringFromCloud.collectAsState()
    val canAccessExpenses = isOwner || appSettings.cashierShowExpenses

    // Dedicated full-screen sub-page navigation (null = main Pengaturan card list)
    var activeSubPage by remember { mutableStateOf<SettingsSubPage?>(null) }
    var isBackingUpDrive by remember { mutableStateOf(false) }

    LaunchedEffect(isOwner, canAccessExpenses, activeSubPage) {
        val blocked = mutableSetOf<SettingsSubPage>()
        if (!isOwner) {
            blocked.add(SettingsSubPage.BIAYA_ADMIN)
            blocked.add(SettingsSubPage.CADANGAN)
            blocked.add(SettingsSubPage.AUTO_CLOSING)
            blocked.add(SettingsSubPage.KUSTOMISASI_PENGGUNA)
            blocked.add(SettingsSubPage.NOTIFIKASI)
        }
        if (!canAccessExpenses) {
            blocked.add(SettingsSubPage.BIAYA_OPERASIONAL)
        }
        if (activeSubPage in blocked) {
            activeSubPage = null
        }
    }

    // 1. Profil Lapak Form State
    var shopName by remember(shopProfile) { mutableStateOf(shopProfile.shopName) }
    var ownerName by remember(shopProfile) { mutableStateOf(shopProfile.ownerName) }
    var waNumber by remember(shopProfile) { mutableStateOf(shopProfile.whatsappNumber) }
    var address by remember(shopProfile) { mutableStateOf(shopProfile.address) }
    var footerNote by remember(shopProfile) { mutableStateOf(shopProfile.footerMessage) }
    var selectedIconKey by remember(shopProfile.shopIconKey) { mutableStateOf(shopProfile.shopIconKey) }
    var selectedHeaderBgKey by remember(shopProfile.headerBgColorKey) { mutableStateOf(shopProfile.headerBgColorKey) }
    var localLogoPath by remember(shopProfile.logoUri) { mutableStateOf(shopProfile.logoUri) }

    // 2. Biaya Admin Form State
    var selectedFeeType by remember(appSettings.adminFeeType) { mutableStateOf(appSettings.adminFeeType) }
    var feeValueText by remember(appSettings.adminFeeValue, appSettings.adminFeeType) {
        mutableStateOf(
            if (appSettings.adminFeeValue % 1.0 == 0.0) appSettings.adminFeeValue.toLong().toString()
            else appSettings.adminFeeValue.toString()
        )
    }
    val parsedFeeVal = feeValueText.toDoubleOrNull() ?: 0.0
    val previewCalc = remember(selectedFeeType, parsedFeeVal) {
        AdminFeeCalculator.calculate(10_000.0, selectedFeeType, parsedFeeVal)
    }

    // 3. Portal Web Penyetor State
    var webBaseUrlText by remember(appSettings.webPortalBaseUrl) { mutableStateOf(appSettings.webPortalBaseUrl) }
    var connectionTestMessage by remember { mutableStateOf<String?>(null) }
    var connectionTestOk by remember { mutableStateOf<Boolean?>(null) }

    // 4. Kustomisasi Promosi State
    var promoTemplate by remember(appSettings.posterTemplate) { mutableStateOf(appSettings.posterTemplate) }
    var promoIntro by remember(appSettings.posterIntroText) { mutableStateOf(appSettings.posterIntroText) }
    var promoOutro by remember(appSettings.posterOutroText) { mutableStateOf(appSettings.posterOutroText) }
    var promoShowLogo by remember(appSettings.posterShowLogo) { mutableStateOf(appSettings.posterShowLogo) }
    var promoShowShopName by remember(appSettings.posterShowShopName) { mutableStateOf(appSettings.posterShowShopName) }
    var promoShowContact by remember(appSettings.posterShowContact) { mutableStateOf(appSettings.posterShowContact) }
    var promoCustomBgPath by remember(appSettings.posterCustomBgUri) { mutableStateOf(appSettings.posterCustomBgUri) }

    // 5. Reset Stok Harian State
    var autoResetEnabled by remember(appSettings.autoResetStockEnabled) { mutableStateOf(appSettings.autoResetStockEnabled) }
    var autoResetHour by remember(appSettings.autoResetHour) { mutableStateOf(appSettings.autoResetHour) }
    var showConfirmResetStockDialog by remember { mutableStateOf(false) }
    var isResettingStock by remember { mutableStateOf(false) }

    // 6. Auto Tutup Buku Harian State
    var autoClosingEnabled by remember(appSettings.autoClosingEnabled) { mutableStateOf(appSettings.autoClosingEnabled) }
    var autoClosingHour by remember(appSettings.autoClosingHour) { mutableStateOf(appSettings.autoClosingHour) }
    var autoClosingMinute by remember(appSettings.autoClosingMinute) { mutableStateOf(appSettings.autoClosingMinute) }
    var autoClosingLeftoverMode by remember(appSettings.autoClosingLeftoverMode) { mutableStateOf(appSettings.autoClosingLeftoverMode) }
    var showManualClosingDialog by remember { mutableStateOf(false) }
    var isRunningManualClosing by remember { mutableStateOf(false) }

    // 7. Kustomisasi Pengguna (HP Kasir) State
    var cashierShowOmzet by remember(appSettings.cashierShowOmzet) { mutableStateOf(appSettings.cashierShowOmzet) }
    var cashierShowProfit by remember(appSettings.cashierShowProfit) { mutableStateOf(appSettings.cashierShowProfit) }
    var cashierShowExpenses by remember(appSettings.cashierShowExpenses) { mutableStateOf(appSettings.cashierShowExpenses) }

    // 8. Kustomisasi Print & Printer Bluetooth State
    var printerName by remember(appSettings.printerName) { mutableStateOf(appSettings.printerName) }
    var printerAddress by remember(appSettings.printerAddress) { mutableStateOf(appSettings.printerAddress) }
    var printerPaperSize by remember(appSettings.printerPaperSize) { mutableStateOf(appSettings.printerPaperSize) }

    // Zero-permission Photo Picker for Shop Logo (strictly UID-scoped file name)
    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val saved = copyPickedImageToInternal(context, uri, "lapakkita_${safeUidKey}_shop_logo.jpg")
                withContext(Dispatchers.Main) {
                    if (saved != null) {
                        localLogoPath = saved
                        selectedIconKey = ShopIconKey.CUSTOM_PHOTO
                        Toast.makeText(context, "Foto logo dipilih! Tekan Simpan Profil.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Gagal memuat foto logo", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    // Zero-permission Photo Picker for Default Poster Background (strictly UID-scoped file name)
    val posterBgPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val saved = copyPickedImageToInternal(context, uri, "lapakkita_${safeUidKey}_poster_default_bg.jpg")
                withContext(Dispatchers.Main) {
                    if (saved != null) {
                        promoCustomBgPath = saved
                        promoTemplate = PosterTemplate.CUSTOM_IMAGE
                        Toast.makeText(context, "Background poster dipilih! Tekan Simpan.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Gagal memuat gambar galeri", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    // Dialog states
    var showAddExpenseDialog by remember { mutableStateOf(false) }
    var showPromoPreviewDialog by remember { mutableStateOf(false) }
    var showTutorialDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showRestorePrompt by remember { mutableStateOf(false) }
    var jsonInputForRestore by remember { mutableStateOf("") }
    var showConfirmMarkHistoricalPaid by remember { mutableStateOf(false) }
    var isMarkingHistoricalPaid by remember { mutableStateOf(false) }
    var showConfirmRestoreFirestore by remember { mutableStateOf(false) }
    var showSellerCleanupDialog by remember { mutableStateOf(false) }
    var sellerCleanupSummaries by remember { mutableStateOf<List<com.example.data.repository.LapakRepository.SellerCleanupSummary>>(emptyList()) }
    var isDeletingSellersBulk by remember { mutableStateOf(false) }
    var showConfirmPushLocalAuthoritative by remember { mutableStateOf(false) }
    var showConfirmMarkAllPaid by remember { mutableStateOf(false) }
    var showConfirmClearFirestoreData by remember { mutableStateOf(false) }
    val needsSyncBaselineChoice by viewModel.needsSyncBaselineChoice.collectAsState()

    val signedInEmail = remember(viewModel.currentUserId) {
        Firebase.auth.currentUser?.email ?: "Admin Lapak"
    }
    val syncTimeFormatter = remember { SimpleDateFormat("dd MMM HH:mm:ss", Locale("id", "ID")) }

    // Google Drive Backup (SAF CreateDocument — zero storage permissions, natively saves to Google Drive)
    val saveToDriveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            isBackingUpDrive = true
            viewModel.exportBackup { json ->
                scope.launch {
                    val res = GoogleDriveBackupHelper.writeJsonToUri(context, uri, json)
                    isBackingUpDrive = false
                    res.fold(
                        onSuccess = {
                            viewModel.recordGoogleDriveBackupSuccess(signedInEmail)
                            Toast.makeText(
                                context,
                                "Cadangan berhasil disimpan ke Google Drive!",
                                Toast.LENGTH_LONG
                            ).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(
                                context,
                                err.message ?: "Gagal menyimpan cadangan ke Google Drive",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            }
        }
    }

    // Google Drive Restore (SAF OpenDocument — natively opens JSON backup from Google Drive)
    val restoreFromDriveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            isBackingUpDrive = true
            scope.launch {
                val res = GoogleDriveBackupHelper.readJsonFromUri(context, uri)
                res.fold(
                    onSuccess = { json ->
                        viewModel.importBackup(json) { _, msg ->
                            isBackingUpDrive = false
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    onFailure = { err ->
                        isBackingUpDrive = false
                        Toast.makeText(
                            context,
                            err.message ?: "Gagal membaca file cadangan Google Drive",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                )
            }
        }
    }

    BackHandler {
        if (activeSubPage != null) {
            activeSubPage = null
        } else {
            viewModel.navigateTo(AppScreen.DASHBOARD)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.navigationBars,
        topBar = {
            val currentSub = activeSubPage
            LapakTopHeader(
                title = currentSub?.headerTitle ?: AppStrings.get("settings_title", lang),
                subtitle = currentSub?.headerSubtitle ?: "Profil lapak, komisi, promosi & backup",
                paletteKey = shopProfile.headerBgColorKey,
                showBackButton = true,
                onBackClick = {
                    if (activeSubPage != null) {
                        activeSubPage = null
                    } else {
                        viewModel.navigateTo(AppScreen.DASHBOARD)
                    }
                },
                roleBadgeIsOwner = isOwner,
                onRoleBadgeClick = { viewModel.openRoleSwitchDialog() }
            )
        },
        modifier = modifier
    ) { paddingValues ->
        AnimatedContent(
            targetState = activeSubPage,
            transitionSpec = {
                val forward = targetState != null
                if (forward) {
                    (slideInHorizontally(animationSpec = tween(220)) { it / 3 } + fadeIn(tween(180)))
                        .togetherWith(slideOutHorizontally(animationSpec = tween(200)) { -it / 6 } + fadeOut(tween(160)))
                } else {
                    (slideInHorizontally(animationSpec = tween(220)) { -it / 3 } + fadeIn(tween(180)))
                        .togetherWith(slideOutHorizontally(animationSpec = tween(200)) { it / 6 } + fadeOut(tween(160)))
                }
            },
            label = "SettingsSubPageTransition",
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) { subPage ->
            if (subPage == null) {
                // =====================================================================
                // MAIN PENGATURAN MENU LIST (COMPACT NEUMORPHIC CARDS WITH `>` ARROW)
                // =====================================================================
                val selectedPalette = LapakHeaderPalettes.resolve(selectedHeaderBgKey)
                val activeTariffLabel = AdminFeeCalculator.formatTariffLabel(appSettings.adminFeeType, appSettings.adminFeeValue)
                val activeTemplateLabel = if (appSettings.posterTemplate == PosterTemplate.CUSTOM_IMAGE) {
                    "Gambar Galeri"
                } else {
                    PromoPosterStyles.resolve(appSettings.posterTemplate).label
                }
                val formattedResetHour = OperationalCycleHelper.formatResetHour(autoResetHour)
                val resetCardSubtitle = if (autoResetEnabled) {
                    "Aktif • Otomatis pukul $formattedResetHour WIB"
                } else {
                    "Nonaktif • Reset dilakukan manual"
                }
                val totalExpenses = remember(expenses) { expenses.sumOf { it.amount } }
                val themeLabel = when (themeMode) {
                    ThemeMode.LIGHT -> "Mode Terang Soft"
                    ThemeMode.DARK -> "Mode Gelap Soft"
                    else -> "Ikuti Sistem"
                }
                val langLabel = if (lang == "en") "English" else "Bahasa Indonesia"

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Safe Upgrade Gate Notice Banner (Owner only, when upgrading with existing local data)
                    if (isOwner && needsSyncBaselineChoice) {
                        item {
                            SettingsSubPageCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.SyncProblem,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Samakan Data Cloud Sebelum Sinkron Real-Time",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        Text(
                                            text = "Data lama di cloud ditahan agar tidak menimpa data HP ini. Ketuk Sinkronisasi Real-Time 2 HP untuk menyamakan.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = { activeSubPage = SettingsSubPage.AKUN_CLOUD },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Atur Sinkronisasi Sekarang", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // 1. Profil Lapak
                    item {
                        SettingsMenuRowCard(
                            title = "Profil Lapak",
                            subtitle = "${shopProfile.shopName} • ${selectedPalette.label}",
                            icon = Icons.Default.Storefront,
                            onClick = { activeSubPage = SettingsSubPage.PROFIL_LAPAK },
                            testTag = "menu_profil_lapak"
                        )
                    }

                    // 2. Biaya Admin / Komisi Lapak (Owner only)
                    if (isOwner) {
                        item {
                            SettingsMenuRowCard(
                                title = "Biaya Admin / Komisi Lapak",
                                subtitle = "Tarif aktif: $activeTariffLabel",
                                icon = Icons.Default.Percent,
                                onClick = { activeSubPage = SettingsSubPage.BIAYA_ADMIN },
                                testTag = "menu_biaya_admin"
                            )
                        }
                    }

                    // 3. Kustomisasi Promosi
                    item {
                        SettingsMenuRowCard(
                            title = "Kustomisasi Promosi",
                            subtitle = "Template: $activeTemplateLabel",
                            icon = Icons.Default.AutoAwesome,
                            onClick = { activeSubPage = SettingsSubPage.PROMOSI },
                            testTag = "menu_kustomisasi_promosi"
                        )
                    }

                    // 5. Auto Tutup Buku Harian (Owner only)
                    if (isOwner) {
                        item {
                            val timeLabel = DailyClosingHelper.formatTime(
                                appSettings.autoClosingHour,
                                appSettings.autoClosingMinute
                            )
                            val autoClosingSub = if (appSettings.autoClosingEnabled) {
                                "Aktif • $timeLabel WIB • ${AutoClosingLeftoverMode.shortLabel(appSettings.autoClosingLeftoverMode)}"
                            } else {
                                "Nonaktif • Tutup buku dilakukan manual"
                            }
                            SettingsMenuRowCard(
                                title = "Auto Tutup Buku Harian",
                                subtitle = autoClosingSub,
                                icon = Icons.Default.EventRepeat,
                                onClick = { activeSubPage = SettingsSubPage.AUTO_CLOSING },
                                testTag = "menu_auto_closing"
                            )
                        }
                    }

                    // 6. Kustomisasi Pengguna (HP Kasir / Karyawan — Owner only)
                    if (isOwner) {
                        item {
                            val enabledModules = buildList {
                                if (appSettings.cashierShowOmzet) add("Omset")
                                if (appSettings.cashierShowProfit) add("Untung")
                                if (appSettings.cashierShowExpenses) add("Operasional")
                            }
                            val cashierSub = if (enabledModules.isEmpty()) {
                                "Kasir: Omset, Untung & Operasional disembunyikan"
                            } else {
                                "Tampil di Kasir: ${enabledModules.joinToString(", ")}"
                            }
                            SettingsMenuRowCard(
                                title = "Kustomisasi Pengguna (Kasir)",
                                subtitle = cashierSub,
                                icon = Icons.Default.ManageAccounts,
                                onClick = { activeSubPage = SettingsSubPage.KUSTOMISASI_PENGGUNA },
                                testTag = "menu_kustomisasi_pengguna"
                            )
                        }

                        item {
                            val activeSoundLabel = remember(activeSubPage, viewModel.currentUserId) {
                                com.example.util.OwnerNotificationHelper.resolveDisplaySoundName(context, viewModel.currentUserId)
                            }
                            val notifActive = remember(activeSubPage, viewModel.currentUserId) {
                                com.example.util.OwnerNotificationPrefs.isNotificationsEnabled(context, viewModel.currentUserId)
                            }
                            SettingsMenuRowCard(
                                title = "Notifikasi Penjualan & Nada",
                                subtitle = if (notifActive) "Aktif • Nada: $activeSoundLabel" else "Nonaktif • Ketuk untuk mengatur",
                                icon = Icons.Default.NotificationsActive,
                                onClick = { activeSubPage = SettingsSubPage.NOTIFIKASI },
                                testTag = "menu_notifikasi_owner"
                            )
                        }
                    }

                    // 7. Kustomisasi Print & Printer Bluetooth (Owner & Kasir)
                    item {
                        val activePrinterLabel = appSettings.printerName.ifBlank { "Printer Sistem / PDF" }
                        SettingsMenuRowCard(
                            title = "Kustomisasi Print & Printer",
                            subtitle = "$activePrinterLabel • ${PrinterPaperSize.label(appSettings.printerPaperSize)}",
                            icon = Icons.Default.Print,
                            onClick = { activeSubPage = SettingsSubPage.PRINTER_SETTINGS },
                            testTag = "menu_printer_settings"
                        )
                    }

                    // 8. Reset Stok Harian
                    item {
                        SettingsMenuRowCard(
                            title = "Reset Stok Harian",
                            subtitle = resetCardSubtitle,
                            icon = Icons.Default.Schedule,
                            onClick = { activeSubPage = SettingsSubPage.RESET_STOK },
                            testTag = "menu_reset_stok_harian"
                        )
                    }

                    // 9. Biaya Operasional (Owner or Cashier when enabled)
                    if (canAccessExpenses) {
                        item {
                            SettingsMenuRowCard(
                                title = "Biaya Operasional",
                                subtitle = "${expenses.size} catatan • Total ${LapakViewModel.formatRupiah(totalExpenses)}",
                                icon = Icons.Default.ReceiptLong,
                                onClick = { activeSubPage = SettingsSubPage.BIAYA_OPERASIONAL },
                                testTag = "menu_biaya_operasional"
                            )
                        }
                    }

                    // 10. Cadangan & Pemulihan (Owner only — Google Drive & JSON)
                    if (isOwner) {
                        item {
                            SettingsMenuRowCard(
                                title = "Cadangan & Pemulihan",
                                subtitle = "Cadangkan & pulihkan via Google Drive atau file JSON",
                                icon = Icons.Default.CloudUpload,
                                onClick = { activeSubPage = SettingsSubPage.CADANGAN },
                                testTag = "menu_backup_restore"
                            )
                        }

                        // Pemeliharaan Data (1-klik Tandai Riwayat Lama Sudah Lunas)
                        item {
                            SettingsSubPageCard {
                                Text(
                                    text = "Pemeliharaan Data",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Rapikan transaksi lama sebelum hari ini yang sudah dibayar sebelumnya dalam 1 klik agar tidak ikut terhitung di tagihan baru.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(
                                    onClick = { showConfirmMarkHistoricalPaid = true },
                                    enabled = !isMarkingHistoricalPaid,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_mark_historical_paid_main")
                                ) {
                                    if (isMarkingHistoricalPaid) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Memproses...", fontWeight = FontWeight.Bold)
                                    } else {
                                        Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Tandai Riwayat Lama Sudah Lunas (Sebelum Hari Ini)",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 8. Tema & Bahasa
                    item {
                        SettingsMenuRowCard(
                            title = "Tema & Bahasa",
                            subtitle = "$themeLabel • $langLabel",
                            icon = Icons.Default.Palette,
                            onClick = { activeSubPage = SettingsSubPage.TEMA_BAHASA },
                            testTag = "menu_tema_bahasa"
                        )
                    }

                    // 9. Tutorial & Panduan Penggunaan
                    item {
                        SettingsMenuRowCard(
                            title = "Tutorial & Panduan Penggunaan",
                            subtitle = "4 alur lengkap dari persiapan hingga bayar setoran",
                            icon = Icons.Default.MenuBook,
                            onClick = { activeSubPage = SettingsSubPage.TUTORIAL },
                            testTag = "menu_tutorial_panduan"
                        )
                    }

                    // 10. Sinkronisasi Real-Time 2 HP
                    item {
                        val shortTimeFmt = remember { SimpleDateFormat("HH:mm", Locale("id", "ID")) }
                        val cloudSyncRowLabel = when {
                            !autoBackupEnabled -> if (pendingSync) "Auto Backup OFF • Belum dibackup" else "Auto Backup OFF • Mode lokal"
                            !isOnline -> "Offline • Data tersimpan lokal"
                            pendingSync -> "Menyinkronkan ke HP lain..."
                            lastCloudSyncAt != null -> "Tersinkron: ${shortTimeFmt.format(Date(lastCloudSyncAt!!))}"
                            else -> "Aktif • Sinkron otomatis 2 HP"
                        }
                        SettingsMenuRowCard(
                            title = "Sinkronisasi Real-Time 2 HP",
                            subtitle = "$signedInEmail • $cloudSyncRowLabel",
                            icon = Icons.Default.Sync,
                            onClick = { activeSubPage = SettingsSubPage.AKUN_CLOUD },
                            testTag = "menu_status_akun_cloud"
                        )
                    }

                    // Compact About Application row
                    item {
                        SettingsMenuRowCard(
                            title = AppStrings.get("settings_about_title", lang),
                            subtitle = "Lapak Kita • ${AppStrings.get("settings_version", lang)}",
                            icon = Icons.Default.Info,
                            onClick = { showAboutDialog = true },
                            testTag = "menu_tentang_aplikasi"
                        )
                    }
                }
            } else {
                // =====================================================================
                // DEDICATED FULL-SCREEN SUB-PAGE CONTENT
                // =====================================================================
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        when (subPage) {
                            SettingsSubPage.PROFIL_LAPAK -> {
                                ProfilLapakSubPage(
                                    lang = lang,
                                    shopName = shopName,
                                    onShopNameChange = { shopName = it },
                                    ownerName = ownerName,
                                    onOwnerNameChange = { ownerName = it },
                                    waNumber = waNumber,
                                    onWaNumberChange = { waNumber = it },
                                    address = address,
                                    onAddressChange = { address = it },
                                    footerNote = footerNote,
                                    onFooterNoteChange = { footerNote = it },
                                    selectedIconKey = selectedIconKey,
                                    onSelectedIconKeyChange = { selectedIconKey = it },
                                    selectedHeaderBgKey = selectedHeaderBgKey,
                                    onSelectedHeaderBgKeyChange = { selectedHeaderBgKey = it },
                                    localLogoPath = localLogoPath,
                                    onPickLogoPhoto = {
                                        logoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onSaveProfile = {
                                        viewModel.updateProfile(
                                            name = shopName,
                                            owner = ownerName,
                                            wa = waNumber,
                                            address = address,
                                            footer = footerNote,
                                            shopIconKey = selectedIconKey,
                                            headerBgColorKey = selectedHeaderBgKey,
                                            logoUri = localLogoPath,
                                            onDone = {
                                                activeSubPage = null
                                                Toast.makeText(context, "Perubahan berhasil disimpan", Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    }
                                )
                            }

                            SettingsSubPage.BIAYA_ADMIN -> {
                                BiayaAdminSubPage(
                                    selectedFeeType = selectedFeeType,
                                    onSelectFeeType = { type ->
                                        selectedFeeType = type
                                        if (type == AdminFeeType.FIXED && parsedFeeVal <= 100.0) {
                                            feeValueText = "2000"
                                        } else if (type == AdminFeeType.PERCENTAGE && parsedFeeVal > 100.0) {
                                            feeValueText = "15"
                                        }
                                    },
                                    feeValueText = feeValueText,
                                    onFeeValueTextChange = { feeValueText = it },
                                    previewCalc = previewCalc,
                                    onSaveAdminFee = {
                                        val value = feeValueText.toDoubleOrNull()
                                        if (value == null || value < 0 || (selectedFeeType == AdminFeeType.PERCENTAGE && value > 100)) {
                                            Toast.makeText(context, "Masukkan nominal/persentase tarif yang valid", Toast.LENGTH_SHORT).show()
                                        } else {
                                            viewModel.updateAdminFeeSettings(selectedFeeType, value, appSettings.webPortalBaseUrl) {
                                                activeSubPage = null
                                                Toast.makeText(context, "Perubahan berhasil disimpan", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                            }

                            SettingsSubPage.WEB_PORTAL -> {
                                WebPortalSubPage(
                                    isSyncingCloud = isSyncingCloud,
                                    lastCloudSyncAt = lastCloudSyncAt,
                                    syncTimeFormatter = syncTimeFormatter,
                                    webBaseUrlText = webBaseUrlText,
                                    onWebBaseUrlChange = { webBaseUrlText = it },
                                    connectionTestMessage = connectionTestMessage,
                                    connectionTestOk = connectionTestOk,
                                    onSaveUrl = {
                                        viewModel.updateWebPortalBaseUrl(webBaseUrlText) { savedUrl ->
                                            webBaseUrlText = savedUrl
                                            Toast.makeText(context, "Perubahan berhasil disimpan", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onSyncAllVendors = {
                                        viewModel.syncAllVendorsToCloud { ok, msg ->
                                            connectionTestOk = ok
                                            connectionTestMessage = msg
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onTestConnection = {
                                        viewModel.testCloudConnection { ok, msg ->
                                            connectionTestOk = ok
                                            connectionTestMessage = msg
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }

                            SettingsSubPage.PROMOSI -> {
                                PromosiSubPage(
                                    promoTemplate = promoTemplate,
                                    onPromoTemplateChange = { promoTemplate = it },
                                    onPickPosterBg = {
                                        posterBgPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    promoIntro = promoIntro,
                                    onPromoIntroChange = { promoIntro = it },
                                    promoOutro = promoOutro,
                                    onPromoOutroChange = { promoOutro = it },
                                    promoShowLogo = promoShowLogo,
                                    onPromoShowLogoChange = { promoShowLogo = it },
                                    promoShowShopName = promoShowShopName,
                                    onPromoShowShopNameChange = { promoShowShopName = it },
                                    promoShowContact = promoShowContact,
                                    onPromoShowContactChange = { promoShowContact = it },
                                    onSavePromo = {
                                        viewModel.updatePromoSettings(
                                            template = promoTemplate,
                                            introText = promoIntro,
                                            outroText = promoOutro,
                                            showLogo = promoShowLogo,
                                            showShopName = promoShowShopName,
                                            showContact = promoShowContact,
                                            customBgUri = promoCustomBgPath
                                        ) {
                                            Toast.makeText(context, "Perubahan berhasil disimpan", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onPreviewPromo = {
                                        viewModel.updatePromoSettings(
                                            template = promoTemplate,
                                            introText = promoIntro,
                                            outroText = promoOutro,
                                            showLogo = promoShowLogo,
                                            showShopName = promoShowShopName,
                                            showContact = promoShowContact,
                                            customBgUri = promoCustomBgPath
                                        ) {
                                            showPromoPreviewDialog = true
                                        }
                                    }
                                )
                            }

                            SettingsSubPage.AUTO_CLOSING -> {
                                AutoClosingSubPage(
                                    enabled = autoClosingEnabled,
                                    onEnabledChange = { autoClosingEnabled = it },
                                    hour = autoClosingHour,
                                    minute = autoClosingMinute,
                                    onTimeChange = { h, m ->
                                        autoClosingHour = h
                                        autoClosingMinute = m
                                    },
                                    leftoverMode = autoClosingLeftoverMode,
                                    onLeftoverModeChange = { autoClosingLeftoverMode = it },
                                    lastClosedDate = appSettings.lastClosedDate,
                                    isTodayClosed = isTodayClosed,
                                    onSave = {
                                        viewModel.updateAutoClosingSettings(
                                            enabled = autoClosingEnabled,
                                            hour = autoClosingHour,
                                            minute = autoClosingMinute,
                                            leftoverMode = autoClosingLeftoverMode
                                        ) { _, msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    onRequestManualCloseToday = {
                                        showManualClosingDialog = true
                                    }
                                )
                            }

                            SettingsSubPage.KUSTOMISASI_PENGGUNA -> {
                                CashierCustomizationSubPage(
                                    showOmzet = cashierShowOmzet,
                                    onShowOmzetChange = { cashierShowOmzet = it },
                                    showProfit = cashierShowProfit,
                                    onShowProfitChange = { cashierShowProfit = it },
                                    showExpenses = cashierShowExpenses,
                                    onShowExpensesChange = { cashierShowExpenses = it },
                                    onSave = {
                                        viewModel.updateCashierVisibilitySettings(
                                            showOmzet = cashierShowOmzet,
                                            showProfit = cashierShowProfit,
                                            showExpenses = cashierShowExpenses
                                        ) { _, msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                )
                            }

                            SettingsSubPage.NOTIFIKASI -> {
                                OwnerNotificationSettingsSubPage(
                                    currentUserId = viewModel.currentUserId
                                )
                            }

                            SettingsSubPage.PRINTER_SETTINGS -> {
                                PrinterSettingsSubPage(
                                    selectedPrinterName = printerName,
                                    selectedPrinterAddress = printerAddress,
                                    selectedPaperSize = printerPaperSize,
                                    onSelectPrinter = { name, addr ->
                                        printerName = name
                                        printerAddress = addr
                                    },
                                    onSelectPaperSize = { size ->
                                        printerPaperSize = size
                                    },
                                    onSave = {
                                        viewModel.updatePrinterSettings(
                                            printerName = printerName,
                                            printerAddress = printerAddress,
                                            paperSize = printerPaperSize
                                        ) { _, msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onTestPrint = { onFinished ->
                                        viewModel.testPrintReceipt(
                                            context = context,
                                            printerName = printerName,
                                            printerAddress = printerAddress,
                                            paperSize = printerPaperSize,
                                            onResult = onFinished
                                        )
                                    }
                                )
                            }

                            SettingsSubPage.RESET_STOK -> {
                                val totalActiveProductsCount = remember(products) { products.count { it.currentStock > 0 } }
                                val totalActiveStockQty = remember(products) { products.sumOf { it.currentStock } }
                                ResetStokSubPage(
                                    autoResetEnabled = autoResetEnabled,
                                    onToggleAutoReset = { checked ->
                                        autoResetEnabled = checked
                                        val formattedHour = OperationalCycleHelper.formatResetHour(autoResetHour)
                                        viewModel.updateDailyStockResetSettings(
                                            enabled = checked,
                                            resetHour = autoResetHour
                                        ) {
                                            Toast.makeText(
                                                context,
                                                if (checked) "Auto-Reset Stok Harian pukul $formattedHour WIB diaktifkan"
                                                else "Auto-Reset Stok Harian dinonaktifkan",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    autoResetHour = autoResetHour,
                                    onChangeResetHour = { newHour ->
                                        autoResetHour = newHour
                                        viewModel.updateDailyStockResetSettings(autoResetEnabled, newHour) {
                                            Toast.makeText(
                                                context,
                                                "Jam reset diatur ke ${OperationalCycleHelper.formatResetHour(newHour)} WIB",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    totalActiveProductsCount = totalActiveProductsCount,
                                    totalActiveStockQty = totalActiveStockQty,
                                    isResettingStock = isResettingStock,
                                    onRequestManualReset = { showConfirmResetStockDialog = true }
                                )
                            }

                            SettingsSubPage.BIAYA_OPERASIONAL -> {
                                BiayaOperasionalSubPage(
                                    expenses = expenses,
                                    onAddExpenseClick = { showAddExpenseDialog = true },
                                    onDeleteExpense = { viewModel.deleteExpense(it) }
                                )
                            }

                            SettingsSubPage.CADANGAN -> {
                                CadanganSubPage(
                                    lastBackupDate = appSettings.lastBackupDate,
                                    driveAccountEmail = appSettings.driveAccountEmail ?: signedInEmail,
                                    isBackingUpDrive = isBackingUpDrive,
                                    syncTimeFormatter = syncTimeFormatter,
                                    onSaveToGoogleDrive = {
                                        saveToDriveLauncher.launch(
                                            GoogleDriveBackupHelper.defaultBackupFileName(shopProfile.shopName)
                                        )
                                    },
                                    onQuickUploadToDrive = {
                                        isBackingUpDrive = true
                                        viewModel.exportBackup { json ->
                                            scope.launch {
                                                val res = GoogleDriveBackupHelper.shareBackupFileToGoogleDrive(
                                                    context = context,
                                                    json = json,
                                                    shopName = shopProfile.shopName
                                                )
                                                isBackingUpDrive = false
                                                res.fold(
                                                    onSuccess = { fileName ->
                                                        viewModel.recordGoogleDriveBackupSuccess(signedInEmail)
                                                        Toast.makeText(
                                                            context,
                                                            "Membuka Google Drive untuk menyimpan $fileName",
                                                            Toast.LENGTH_LONG
                                                        ).show()
                                                    },
                                                    onFailure = { err ->
                                                        Toast.makeText(
                                                            context,
                                                            err.message ?: "Gagal membuka aplikasi Google Drive",
                                                            Toast.LENGTH_LONG
                                                        ).show()
                                                    }
                                                )
                                            }
                                        }
                                    },
                                    onRestoreFromGoogleDrive = {
                                        restoreFromDriveLauncher.launch(
                                            arrayOf("application/json", "text/plain", "*/*")
                                        )
                                    },
                                    onCopyJson = {
                                        viewModel.exportBackup { json ->
                                            viewModel.copyToClipboard(context, json)
                                            Toast.makeText(context, "Cadangan JSON disalin ke clipboard!", Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    onShareToWhatsApp = {
                                        viewModel.exportBackup { json ->
                                            viewModel.shareTextToWhatsApp(context, json)
                                        }
                                    },
                                    onOpenRestoreDialog = { showRestorePrompt = true },
                                    isMarkingHistoricalPaid = isMarkingHistoricalPaid,
                                    onRequestMarkHistoricalPaid = { showConfirmMarkHistoricalPaid = true }
                                )
                            }

                            SettingsSubPage.TEMA_BAHASA -> {
                                TemaBahasaSubPage(
                                    themeMode = themeMode,
                                    onSelectTheme = { viewModel.setThemeMode(it) },
                                    lang = lang,
                                    onSelectLanguage = { viewModel.setLanguage(it) }
                                )
                            }

                            SettingsSubPage.TUTORIAL -> {
                                TutorialSubPage(
                                    onOpenTutorialGuide = { showTutorialDialog = true }
                                )
                            }

                            SettingsSubPage.AKUN_CLOUD -> {
                                AccountCloudSyncSubPage(
                                    signedInEmail = signedInEmail,
                                    registeredLicenseCode = registeredLicenseCode,
                                    connectedDevicesCount = connectedDevicesCount,
                                    isOwner = isOwner,
                                    isCloudLoaded = isCloudLoaded,
                                    isSyncingCloud = isSyncingCloud,
                                    isOnline = isOnline,
                                    pendingSync = pendingSync,
                                    autoBackupEnabled = autoBackupEnabled,
                                    lastCloudSyncAt = lastCloudSyncAt,
                                    syncTimeFormatter = syncTimeFormatter,
                                    onToggleAutoBackup = { enabled ->
                                        viewModel.setAutoBackupEnabled(enabled)
                                        val msg = if (enabled) {
                                            "Auto Backup Firestore diaktifkan."
                                        } else {
                                            "Auto Backup dimatikan. Data tetap tersimpan lokal."
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    },
                                    onSyncNowClick = {
                                        viewModel.flushPendingCloudBackup { _, msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onRestoreFromFirestoreClick = if (isOwner) {
                                        { showConfirmRestoreFirestore = true }
                                    } else null,
                                    onOpenSellerCleanupClick = if (isOwner) {
                                        {
                                            viewModel.loadSellerCleanupSummaries { list ->
                                                sellerCleanupSummaries = list
                                                showSellerCleanupDialog = true
                                            }
                                        }
                                    } else null,
                                    onPushLocalAuthoritativeClick = if (isOwner) {
                                        { showConfirmPushLocalAuthoritative = true }
                                    } else null,
                                    onMarkAllUnpaidPaidClick = if (isOwner) {
                                        { showConfirmMarkAllPaid = true }
                                    } else null,
                                    onClearAllFirestoreDataClick = if (isOwner) {
                                        { showConfirmClearFirestoreData = true }
                                    } else null,
                                    onSignOutClick = {
                                        onSignedOut()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // =========================================================================
    // DIALOGS
    // =========================================================================
    if (showTutorialDialog) {
        TutorialGuideDialog(onDismiss = { showTutorialDialog = false })
    }

    if (showPromoPreviewDialog) {
        PromoPosterDialog(
            shopProfile = shopProfile,
            appSettings = appSettings,
            productsWithDetails = products,
            onDismiss = { showPromoPreviewDialog = false }
        )
    }

    if (showManualClosingDialog) {
        ManualDailyClosingDialog(
            defaultLeftoverMode = autoClosingLeftoverMode,
            isProcessing = isRunningManualClosing,
            onConfirm = { chosenMode ->
                isRunningManualClosing = true
                viewModel.runManualDailyClosing(leftoverModeOverride = chosenMode) { _, msg ->
                    isRunningManualClosing = false
                    showManualClosingDialog = false
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = { showManualClosingDialog = false }
        )
    }

    if (showConfirmResetStockDialog) {
        val activeProdCount = products.count { it.currentStock > 0 }
        val activeQtySum = products.sumOf { it.currentStock }
        AlertDialog(
            onDismissRequest = { if (!isResettingStock) showConfirmResetStockDialog = false },
            icon = {
                Icon(
                    Icons.Default.RestartAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    text = "Reset Semua Stok ke 0?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (activeProdCount > 0) {
                        "Sebanyak $activeProdCount produk ($activeQtySum total sisa stok) akan diarsipkan ke riwayat harian lalu direset menjadi 0 di database lokal perangkat. Data transaksi penjualan & setoran tidak akan terhapus."
                    } else {
                        "Semua stok produk saat ini sudah 0. Tetap jalankan proses arsip & reset stok?"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        isResettingStock = true
                        viewModel.resetAllStocksManually { result ->
                            isResettingStock = false
                            showConfirmResetStockDialog = false
                            val msg = if (result.resetProductsCount > 0) {
                                "Berhasil! ${result.resetProductsCount} produk (${result.totalArchivedQty} stok) diarsipkan & direset ke 0."
                            } else {
                                "Semua stok produk sudah 0."
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    enabled = !isResettingStock,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_manual_reset_stock_button")
                ) {
                    Text(if (isResettingStock) "Mereset..." else "Ya, Reset ke 0", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmResetStockDialog = false },
                    enabled = !isResettingStock
                ) {
                    Text("Batal")
                }
            }
        )
    }

    if (showConfirmMarkHistoricalPaid) {
        AlertDialog(
            onDismissRequest = { if (!isMarkingHistoricalPaid) showConfirmMarkHistoricalPaid = false },
            icon = {
                Icon(
                    Icons.Default.DoneAll,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = "Tandai Riwayat Lama Sudah Lunas?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Seluruh item transaksi penjualan sebelum hari ini (sebelum pukul 00:00 WIB hari ini) yang masih berstatus Belum Dibayar akan ditandai Sudah Lunas. Transaksi hari ini TIDAK akan diubah dan tetap terhitung normal.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        isMarkingHistoricalPaid = true
                        viewModel.markHistoricalUnpaidBeforeTodayAsPaid { _, msg ->
                            isMarkingHistoricalPaid = false
                            showConfirmMarkHistoricalPaid = false
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    enabled = !isMarkingHistoricalPaid,
                    modifier = Modifier.testTag("confirm_mark_historical_paid_button")
                ) {
                    Text(if (isMarkingHistoricalPaid) "Memproses..." else "Ya, Tandai Lunas", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmMarkHistoricalPaid = false },
                    enabled = !isMarkingHistoricalPaid
                ) {
                    Text("Batal")
                }
            }
        )
    }

    if (showConfirmRestoreFirestore) {
        AlertDialog(
            onDismissRequest = { if (!isRestoringFromCloud) showConfirmRestoreFirestore = false },
            icon = {
                Icon(
                    Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = "Pulihkan dari Backup Firestore?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Data lokal di perangkat ini (penyetor, produk, transaksi, biaya operasional, pembayaran, dan arsip tutup buku) akan digabungkan/diperbarui dari cadangan otomatis Firestore akun Anda.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.restoreFromFirestoreBackup { _, msg ->
                            showConfirmRestoreFirestore = false
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    enabled = !isRestoringFromCloud,
                    modifier = Modifier.testTag("confirm_restore_firestore_backup_button")
                ) {
                    Text(if (isRestoringFromCloud) "Memulihkan..." else "Ya, Pulihkan Data", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmRestoreFirestore = false },
                    enabled = !isRestoringFromCloud
                ) {
                    Text("Batal")
                }
            }
        )
    }

    if (showAddExpenseDialog) {
        AddExpenseDialog(
            lang = lang,
            onConfirm = { title, amt, notes ->
                viewModel.addExpense(title, amt, notes) {
                    showAddExpenseDialog = false
                    Toast.makeText(context, "Biaya operasional berhasil dicatat!", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showAddExpenseDialog = false }
        )
    }

    if (showRestorePrompt) {
        AlertDialog(
            onDismissRequest = { showRestorePrompt = false },
            title = { Text(AppStrings.get("settings_restore_btn", lang), fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        text = "Tempelkan teks JSON cadangan untuk memulihkan seluruh data lapak:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = jsonInputForRestore,
                        onValueChange = { jsonInputForRestore = it },
                        placeholder = { Text("{\"version\":1, \"shopProfile\":...}") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.importBackup(jsonInputForRestore) { _, msg ->
                            showRestorePrompt = false
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Pulihkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestorePrompt = false }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = {
                Text(
                    text = "Lapak Kita",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("about_lapak_kita_title")
                )
            },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_lapak_logo),
                        contentDescription = "Logo Lapak Kita",
                        modifier = Modifier
                            .size(110.dp)
                            .clip(RoundedCornerShape(22.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = AppStrings.get("settings_about_desc", lang),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = AppStrings.get("settings_version", lang),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("about_app_version_badge")
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "By Rafline Dev",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    if (!registeredLicenseCode.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Lisensi Aktif: $registeredLicenseCode",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showAboutDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Tutup")
                }
            }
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

    if (showConfirmPushLocalAuthoritative) {
        AlertDialog(
            onDismissRequest = { showConfirmPushLocalAuthoritative = false },
            icon = {
                Icon(Icons.Default.SyncLock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            },
            title = { Text("Samakan Cloud ke Data HP Ini?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Semua penyetor, transaksi, atau data lama di Firestore yang tidak ada di HP ini akan dihapus permanen. Data di HP ini akan menjadi patokan utama untuk sinkronisasi real-time kedua HP.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmPushLocalAuthoritative = false
                        viewModel.pushLocalAsAuthoritativeCloudSnapshot { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                ) {
                    Text("Ya, Samakan Sekarang", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmPushLocalAuthoritative = false }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showConfirmMarkAllPaid) {
        AlertDialog(
            onDismissRequest = { showConfirmMarkAllPaid = false },
            icon = {
                Icon(Icons.Default.DoneAll, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            },
            title = { Text("Tandai Semua Setoran LUNAS?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Seluruh item penjualan yang saat ini masih berstatus belum dibayar (termasuk hari ini) akan diubah menjadi LUNAS dan langsung disinkronkan ke cloud.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmMarkAllPaid = false
                        viewModel.markAllUnpaidAsPaidNow { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                ) {
                    Text("Ya, Tandai Lunas", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmMarkAllPaid = false }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showConfirmClearFirestoreData) {
        AlertDialog(
            onDismissRequest = { showConfirmClearFirestoreData = false },
            icon = {
                Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            },
            title = { Text("Hapus Semua File Backup di Firestore?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Semua data simpanan otomatis di Firestore (penyetor, produk, transaksi, biaya, pembayaran & arsip tutup buku) akan dihapus permanen.\n\nData di HP ini dan file cadangan Google Drive TIDAK ikut terhapus. Fitur Auto Backup tetap ada dan hanya dijeda sementara (bisa diaktifkan lagi kapan saja setelah data rapi).",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    onClick = {
                        showConfirmClearFirestoreData = false
                        viewModel.clearAllCloudAutoBackupData { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                ) {
                    Text("Ya, Hapus Data Cloud", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmClearFirestoreData = false }) {
                    Text("Batal")
                }
            }
        )
    }
}
