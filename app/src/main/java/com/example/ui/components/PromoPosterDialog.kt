package com.example.ui.components

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AppSettings
import com.example.data.model.PosterTemplate
import com.example.data.model.ShopProfile
import com.example.data.repository.ProductDetailItem
import com.example.ui.theme.LocalLapakColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PromoPosterDialog(
    shopProfile: ShopProfile,
    appSettings: AppSettings,
    productsWithDetails: List<ProductDetailItem>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lapakColors = LocalLapakColors.current

    val readyProducts = remember(productsWithDetails) {
        productsWithDetails
            .filter { it.currentStock > 0 && it.product.isActive }
            .sortedBy { it.product.name.lowercase() }
    }
    val groupedProducts = remember(readyProducts) {
        PromoPosterGenerator.groupReadyProductsByCategory(readyProducts)
    }

    // Live customizable state initialized from Settings -> Kustomisasi Promosi defaults
    var selectedTemplate by remember(appSettings.posterTemplate) { mutableStateOf(appSettings.posterTemplate) }
    var selectedRatio by remember { mutableStateOf(PosterAspectRatio.PORTRAIT_4_5) }
    var showPrice by remember { mutableStateOf(true) }
    var showStock by remember { mutableStateOf(false) }
    var showLogo by remember(appSettings.posterShowLogo) { mutableStateOf(appSettings.posterShowLogo) }
    var showShopName by remember(appSettings.posterShowShopName) { mutableStateOf(appSettings.posterShowShopName) }
    var showContact by remember(appSettings.posterShowContact) { mutableStateOf(appSettings.posterShowContact) }
    var customBgPath by remember(appSettings.posterCustomBgUri) { mutableStateOf(appSettings.posterCustomBgUri) }
    var isExporting by remember { mutableStateOf(false) }

    val colCount = remember(readyProducts.size, selectedRatio, showPrice) {
        PromoPosterGenerator.resolveColumnCount(readyProducts.size, selectedRatio, showPrice)
    }

    // Zero-permission Android Photo Picker for custom gallery background
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val savedPath = copyPickedImageToInternal(context, uri, "poster_custom_bg.jpg")
                withContext(Dispatchers.Main) {
                    if (savedPath != null) {
                        customBgPath = savedPath
                        selectedTemplate = PosterTemplate.CUSTOM_IMAGE
                    } else {
                        Toast.makeText(context, "Gagal memuat gambar galeri", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    val renderConfig = remember(
        selectedTemplate, selectedRatio, appSettings.posterIntroText, appSettings.posterOutroText,
        showLogo, showShopName, showContact, showStock, showPrice, customBgPath
    ) {
        PosterRenderConfig(
            template = selectedTemplate,
            introText = appSettings.posterIntroText,
            outroText = appSettings.posterOutroText,
            showLogo = showLogo,
            showShopName = showShopName,
            showContact = showContact,
            showStock = showStock,
            showPrice = showPrice,
            aspectRatio = selectedRatio,
            customBgPath = customBgPath
        )
    }

    // Exact WYSIWYG preview bitmap (matches exported WhatsApp/Gallery PNG pixel-for-pixel)
    var lastRenderedKey by remember { mutableStateOf<Pair<PosterRenderConfig, Int>?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRenderingPreview by remember { mutableStateOf(true) }

    LaunchedEffect(renderConfig, readyProducts, shopProfile) {
        isRenderingPreview = true
        val bmp = withContext(Dispatchers.Default) {
            PromoPosterGenerator.generatePosterBitmap(context, shopProfile, readyProducts, renderConfig)
        }
        previewBitmap = bmp
        lastRenderedKey = renderConfig to readyProducts.size
        isRenderingPreview = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, lapakColors.cardBorder),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.93f)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Dialog Top Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Poster Promo Pelanggan",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${readyProducts.size} menu ready • ${groupedProducts.size} kategori • $colCount kolom • ${selectedRatio.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                HorizontalDivider(color = lapakColors.cardBorder)

                // Scrollable Body: Live Exact-Ratio Poster Preview + Customization Controls
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 1. LIVE WYSIWYG EXACT-RATIO POSTER PREVIEW
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        val maxPreviewHeight = when (selectedRatio) {
                            PosterAspectRatio.SQUARE_1_1 -> 330.dp
                            PosterAspectRatio.PORTRAIT_4_5 -> 360.dp
                            PosterAspectRatio.STORY_9_16 -> 390.dp
                        }
                        val availW = maxWidth
                        val heightFromW = availW / selectedRatio.ratioFloat
                        val targetW = if (heightFromW <= maxPreviewHeight) {
                            availW
                        } else {
                            maxPreviewHeight * selectedRatio.ratioFloat
                        }
                        val targetH = targetW / selectedRatio.ratioFloat
                        val currentBmp = previewBitmap

                        Box(
                            modifier = Modifier
                                .size(width = targetW, height = targetH)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(1.dp, lapakColors.cardBorder, RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (currentBmp != null) {
                                Image(
                                    bitmap = currentBmp.asImageBitmap(),
                                    contentDescription = "Pratinjau poster promo rasio ${selectedRatio.label}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            if (isRenderingPreview && currentBmp != null) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 1.8.dp,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "Memuat...",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 2. ASPECT RATIO PICKER (1:1, 4:5, 9:16)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Ukuran / Rasio Poster:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${selectedRatio.widthPx} × ${selectedRatio.heightPx} px",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PosterAspectRatio.entries.forEach { ratio ->
                                val isSelected = selectedRatio == ratio
                                val containerColor by animateColorAsState(
                                    targetValue = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    },
                                    label = "ratio_bg"
                                )
                                val tag = when (ratio) {
                                    PosterAspectRatio.SQUARE_1_1 -> "poster_ratio_1_1"
                                    PosterAspectRatio.PORTRAIT_4_5 -> "poster_ratio_4_5"
                                    PosterAspectRatio.STORY_9_16 -> "poster_ratio_9_16"
                                }

                                Surface(
                                    onClick = { selectedRatio = ratio },
                                    shape = RoundedCornerShape(12.dp),
                                    color = containerColor,
                                    border = BorderStroke(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else lapakColors.cardBorder
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 64.dp)
                                        .testTag(tag)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 6.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        // Miniature proportional frame icon
                                        val (iconW, iconH) = when (ratio) {
                                            PosterAspectRatio.SQUARE_1_1 -> 18.dp to 18.dp
                                            PosterAspectRatio.PORTRAIT_4_5 -> 15.dp to 19.dp
                                            PosterAspectRatio.STORY_9_16 -> 12.dp to 21.dp
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(width = iconW, height = iconH)
                                                .clip(RoundedCornerShape(3.dp))
                                                .border(
                                                    width = 1.8.dp,
                                                    color = if (isSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    shape = RoundedCornerShape(3.dp)
                                                )
                                                .background(
                                                    if (isSelected) {
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                    } else {
                                                        Color.Transparent
                                                    }
                                                )
                                        )
                                        Spacer(Modifier.height(5.dp))
                                        Text(
                                            text = ratio.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                        Text(
                                            text = ratio.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 9.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 3. TEMPLATE BACKGROUND PICKER
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Pilih Background Poster:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(PromoPosterStyles.allTemplates) { tpl ->
                                val isSelected = selectedTemplate == tpl.key
                                Surface(
                                    onClick = { selectedTemplate = tpl.key },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    border = BorderStroke(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else lapakColors.cardBorder
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(
                                                    Brush.linearGradient(
                                                        listOf(Color(tpl.bgStart), Color(tpl.bgEnd))
                                                    )
                                                )
                                                .border(1.dp, Color.Black.copy(alpha = 0.15f), RoundedCornerShape(5.dp))
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            text = tpl.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            // Gallery Image option (Zero-permission Photo Picker)
                            item {
                                val isGallery = selectedTemplate == PosterTemplate.CUSTOM_IMAGE
                                Surface(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isGallery) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    border = BorderStroke(
                                        width = if (isGallery) 2.dp else 1.dp,
                                        color = if (isGallery) MaterialTheme.colorScheme.primary else lapakColors.cardBorder
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.PhotoLibrary,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Gambar Galeri",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 4. QUICK ELEMENT TOGGLES (including Tampilkan Harga & Tampilkan Sisa Stok)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                        border = BorderStroke(1.dp, lapakColors.cardBorder),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            PosterToggleRow(
                                label = "Tampilkan Harga",
                                subtitle = if (showPrice) {
                                    "Menampilkan harga jual di sebelah kanan nama menu"
                                } else {
                                    "Harga disembunyikan — hanya nama menu yang tampil"
                                },
                                checked = showPrice,
                                testTag = "poster_toggle_show_price",
                                onCheckedChange = { showPrice = it }
                            )
                            HorizontalDivider(color = lapakColors.cardBorder.copy(alpha = 0.6f))
                            PosterToggleRow(
                                label = "Tampilkan Sisa Stok",
                                subtitle = when {
                                    showStock && showPrice -> "Menampilkan angka stok kecil (14) di sebelah harga"
                                    showStock -> "Menampilkan angka stok kecil (14) di kanan nama menu"
                                    else -> "Super ringkas tanpa stok (muat hingga 100+ produk)"
                                },
                                checked = showStock,
                                testTag = "poster_toggle_show_stock",
                                onCheckedChange = { showStock = it }
                            )
                            HorizontalDivider(color = lapakColors.cardBorder.copy(alpha = 0.6f))
                            PosterToggleRow(
                                label = "Tampilkan Icon / Logo Lapak",
                                checked = showLogo,
                                onCheckedChange = { showLogo = it }
                            )
                            PosterToggleRow(
                                label = "Tampilkan Nama Lapak",
                                checked = showShopName,
                                onCheckedChange = { showShopName = it }
                            )
                            PosterToggleRow(
                                label = "Tampilkan Nomor WA & Alamat",
                                checked = showContact,
                                onCheckedChange = { showContact = it }
                            )
                        }
                    }
                }

                HorizontalDivider(color = lapakColors.cardBorder)

                // Sticky Bottom Action Buttons
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (isExporting) return@Button
                            isExporting = true
                            scope.launch {
                                val cachedBmp = previewBitmap?.takeIf {
                                    lastRenderedKey == (renderConfig to readyProducts.size)
                                }
                                val bmp = cachedBmp ?: withContext(Dispatchers.Default) {
                                    PromoPosterGenerator.generatePosterBitmap(context, shopProfile, readyProducts, renderConfig)
                                }
                                isExporting = false
                                val caption = "${appSettings.posterIntroText} — ${shopProfile.shopName}. ${appSettings.posterOutroText}"
                                PromoPosterGenerator.sharePosterToWhatsApp(context, bmp, caption)
                            }
                        },
                        enabled = !isExporting && readyProducts.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("poster_share_wa_button")
                    ) {
                        if (isExporting) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("Bagikan Gambar ke WhatsApp", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            if (isExporting) return@OutlinedButton
                            isExporting = true
                            scope.launch {
                                val cachedBmp = previewBitmap?.takeIf {
                                    lastRenderedKey == (renderConfig to readyProducts.size)
                                }
                                val result = withContext(Dispatchers.IO) {
                                    val bmp = cachedBmp ?: PromoPosterGenerator.generatePosterBitmap(context, shopProfile, readyProducts, renderConfig)
                                    PromoPosterGenerator.savePosterToGallery(context, bmp)
                                }
                                isExporting = false
                                if (result.isSuccess) {
                                    Toast.makeText(
                                        context,
                                        "Poster ${selectedRatio.label} disimpan ke Galeri (Pictures/Lapak Kita)!",
                                        Toast.LENGTH_LONG
                                    ).show()
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Gagal menyimpan gambar: ${result.exceptionOrNull()?.message}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        },
                        enabled = !isExporting && readyProducts.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("poster_save_gallery_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Simpan Gambar (${selectedRatio.label})", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterToggleRow(
    label: String,
    checked: Boolean,
    subtitle: String? = null,
    testTag: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
