package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.repository.BundleDiscountMode
import com.example.data.repository.CartBundleConfig
import com.example.data.repository.CartItem
import com.example.ui.theme.LocalLapakColors
import com.example.ui.viewmodel.LapakViewModel
import com.example.util.BundlePreset
import kotlin.math.roundToInt

@Composable
fun CashierBundleDialog(
    cart: List<CartItem>,
    activeBundle: CartBundleConfig?,
    savedPresets: List<BundlePreset>,
    initialTab: Int = 0,
    onApplyBundle: (CartBundleConfig, saveAsPreset: Boolean) -> Unit,
    onClearBundle: () -> Unit,
    onApplyPreset: (BundlePreset) -> Unit,
    onDeletePreset: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val lapakColors = LocalLapakColors.current
    var selectedTab by remember(initialTab, cart.isEmpty()) {
        mutableStateOf(if (cart.isEmpty()) 1 else initialTab)
    }

    // Tab 0 state: configure bundle from current cart items
    var selectedIds by remember(cart, activeBundle) {
        val defaultIds = activeBundle?.bundledProductIds?.intersect(cart.map { it.product.id }.toSet())
            ?.takeIf { it.isNotEmpty() }
            ?: cart.map { it.product.id }.toSet()
        mutableStateOf(defaultIds)
    }
    var bundleName by remember(activeBundle) {
        mutableStateOf(activeBundle?.name ?: "")
    }
    val normalSelectedTotal = remember(cart, selectedIds) {
        cart.filter { it.product.id in selectedIds }.sumOf { it.subtotal }
    }
    var bundlePriceText by remember(activeBundle) {
        mutableStateOf(
            activeBundle?.bundlePrice?.roundToInt()?.toString().orEmpty()
        )
    }
    var discountMode by remember(activeBundle) {
        mutableStateOf(BundleDiscountMode.SELLER_100)
    }
    var saveAsPreset by remember { mutableStateOf(false) }

    val parsedPrice = bundlePriceText.toDoubleOrNull()
    val isPriceValid = parsedPrice != null && parsedPrice >= 0.0 && selectedIds.isNotEmpty() &&
        parsedPrice <= normalSelectedTotal
    val savingsAmount = if (isPriceValid && parsedPrice != null) {
        (normalSelectedTotal - parsedPrice).coerceAtLeast(0.0)
    } else 0.0
    val savingsPct = if (normalSelectedTotal > 0 && savingsAmount > 0) {
        ((savingsAmount / normalSelectedTotal) * 100.0).roundToInt()
    } else 0

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 680.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocalOffer,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Paket Bundling Kasir",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Atur harga paket sendiri atau pakai preset",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                // Segmented Tab Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        label = {
                            Text(
                                "Atur di Keranjang",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tab_bundle_cart"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        label = {
                            Text(
                                "Preset (${savedPresets.size})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Default.Bookmarks, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tab_bundle_presets"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(top = 6.dp),
                    color = lapakColors.cardBorder
                )

                if (selectedTab == 0) {
                    if (cart.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.ShoppingCart,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Keranjang masih kosong",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Tambahkan minimal 1 produk di kasir, atau pilih tab Preset.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            contentPadding = PaddingValues(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                Text(
                                    text = "Pilih Produk dalam Paket:",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            items(cart, key = { "${it.product.id}_${it.stockLot.id}" }) { item ->
                                val isChecked = item.product.id in selectedIds
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isChecked) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isChecked) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                        else lapakColors.cardBorder
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedIds = if (isChecked) {
                                                selectedIds - item.product.id
                                            } else {
                                                selectedIds + item.product.id
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { checked ->
                                                selectedIds = if (checked) {
                                                    selectedIds + item.product.id
                                                } else {
                                                    selectedIds - item.product.id
                                                }
                                            }
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${item.quantity}x ${item.product.name}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = item.seller.name,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                        Text(
                                            text = LapakViewModel.formatRupiah(item.subtotal),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            item {
                                Spacer(Modifier.height(4.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Harga Normal Paket",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = LapakViewModel.formatRupiah(normalSelectedTotal),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            textDecoration = if (isPriceValid) TextDecoration.LineThrough else TextDecoration.None,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            item {
                                OutlinedTextField(
                                    value = bundleName,
                                    onValueChange = { bundleName = it },
                                    label = { Text("Nama Paket (opsional)") },
                                    placeholder = { Text("Contoh: Paket Hemat Toast + Teh") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("bundle_name_input")
                                )
                            }

                            item {
                                OutlinedTextField(
                                    value = bundlePriceText,
                                    onValueChange = { bundlePriceText = it.filter { c -> c.isDigit() } },
                                    label = { Text("Harga Bundling Sendiri (Rp)") },
                                    placeholder = {
                                        val suggested = (normalSelectedTotal * 0.9).roundToInt()
                                        Text("Contoh: $suggested")
                                    },
                                    leadingIcon = {
                                        Text(
                                            "Rp",
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    isError = bundlePriceText.isNotBlank() && !isPriceValid,
                                    supportingText = {
                                        when {
                                            isPriceValid && savingsAmount > 0 -> Text(
                                                "Hemat ${LapakViewModel.formatRupiah(savingsAmount)} ($savingsPct%) • Biaya lapak Rp 0",
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            isPriceValid -> Text(
                                                "Promo bebas biaya lapak • 100% hak penyetor",
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            bundlePriceText.isNotBlank() && selectedIds.isNotEmpty() -> Text(
                                                "Harga bundling tidak boleh melebihi ${LapakViewModel.formatRupiah(normalSelectedTotal)}",
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("bundle_price_input")
                                )
                            }

                            item {
                                Surface(
                                    color = lapakColors.omzetCardBg,
                                    border = BorderStroke(1.dp, lapakColors.omzetCardBorder),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Verified,
                                            contentDescription = null,
                                            tint = lapakColors.omzetCardAccent,
                                            modifier = Modifier
                                                .padding(top = 1.dp)
                                                .size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = "Bebas Biaya Lapak • 100% Hak Penyetor",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = lapakColors.omzetCardAccent
                                            )
                                            Text(
                                                text = if (isPriceValid && parsedPrice != null) {
                                                    "Biaya admin lapak Rp 0. Seluruh pendapatan bundling (${LapakViewModel.formatRupiah(parsedPrice)}) menjadi milik penyetor 100%."
                                                } else {
                                                    "Khusus bundling atau promo tidak dikenakan biaya lapak. Seluruh pendapatan masuk 100% ke penyetor."
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            item {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { saveAsPreset = !saveAsPreset }
                                        .padding(vertical = 2.dp)
                                ) {
                                    Checkbox(
                                        checked = saveAsPreset,
                                        onCheckedChange = { saveAsPreset = it }
                                    )
                                    Text(
                                        text = "Simpan sebagai preset agar bisa dipakai lagi 1 klik",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = lapakColors.cardBorder)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (activeBundle != null) {
                                OutlinedButton(
                                    onClick = {
                                        onClearBundle()
                                        onDismiss()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Hapus", fontWeight = FontWeight.Bold)
                                }
                            }
                            Button(
                                onClick = {
                                    val price = parsedPrice ?: return@Button
                                    val cleanName = bundleName.trim().ifBlank { "Paket Bundling" }
                                    onApplyBundle(
                                        CartBundleConfig(
                                            name = cleanName,
                                            bundledProductIds = selectedIds,
                                            bundlePrice = price,
                                            discountMode = discountMode
                                        ),
                                        saveAsPreset
                                    )
                                    onDismiss()
                                },
                                enabled = isPriceValid,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_apply_bundle")
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isPriceValid && parsedPrice != null) {
                                        "Pakai • ${LapakViewModel.formatRupiah(parsedPrice)}"
                                    } else {
                                        "Terapkan Bundling"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else {
                    // Tab 1: Saved Presets
                    if (savedPresets.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.Bookmarks,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Belum ada preset paket",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Saat mengatur bundling di keranjang, centang \"Simpan sebagai preset\" untuk menyimpannya di sini.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            contentPadding = PaddingValues(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(savedPresets, key = { it.id }) { preset ->
                                val normalPresetTotal = preset.items.sumOf { it.unitPriceSnapshot * it.quantity }
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, lapakColors.cardBorder),
                                    shape = RoundedCornerShape(14.dp),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = preset.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = preset.items.joinToString(" + ") { "${it.quantity}x ${it.productName}" },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            IconButton(
                                                onClick = { onDeletePreset(preset.id) }
                                            ) {
                                                Icon(
                                                    Icons.Default.DeleteOutline,
                                                    contentDescription = "Hapus Preset",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                if (normalPresetTotal > preset.bundlePrice) {
                                                    Text(
                                                        text = LapakViewModel.formatRupiah(normalPresetTotal),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        textDecoration = TextDecoration.LineThrough,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Spacer(Modifier.width(6.dp))
                                                }
                                                Text(
                                                    text = LapakViewModel.formatRupiah(preset.bundlePrice),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Button(
                                                onClick = {
                                                    onApplyPreset(preset)
                                                    onDismiss()
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier.heightIn(min = 40.dp)
                                            ) {
                                                Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(5.dp))
                                                Text("Pakai Paket", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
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
