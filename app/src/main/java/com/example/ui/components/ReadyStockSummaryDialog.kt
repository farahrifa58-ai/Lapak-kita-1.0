package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.example.data.repository.ProductDetailItem
import com.example.ui.theme.LocalLapakColors
import com.example.ui.viewmodel.LapakViewModel

private enum class ReadyStockViewMode {
    BY_PRODUCT_NAME,
    TOTAL_OVERALL
}

private data class GroupedProductNameRow(
    val normalizedName: String,
    val displayName: String,
    val totalStock: Int,
    val unitLabel: String,
    val sellerBreakdown: List<Pair<String, Int>>,
    val category: String
)

@Composable
fun ReadyStockSummaryDialog(
    products: List<ProductDetailItem>,
    showMonetaryValues: Boolean,
    onCopyText: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lapakColors = LocalLapakColors.current

    var viewMode by remember { mutableStateOf(ReadyStockViewMode.BY_PRODUCT_NAME) }
    var searchQuery by remember { mutableStateOf("") }
    var sortByHighest by remember { mutableStateOf(false) }

    val readyProducts = remember(products) { products.filter { it.currentStock > 0 } }
    val outOfStockCount = remember(products) { products.count { it.currentStock <= 0 } }
    val totalReadyQty = remember(readyProducts) { readyProducts.sumOf { it.currentStock } }
    val totalReadyValue = remember(readyProducts) {
        readyProducts.sumOf { it.currentStock * it.product.sellingPrice }
    }

    val groupedByName = remember(readyProducts, searchQuery, sortByHighest) {
        val q = searchQuery.trim().lowercase()
        val filtered = if (q.isEmpty()) readyProducts else readyProducts.filter {
            it.product.name.lowercase().contains(q) ||
                it.seller.name.lowercase().contains(q) ||
                it.product.category.lowercase().contains(q)
        }
        val rows = filtered.groupBy { it.product.name.trim().lowercase() }.map { (norm, list) ->
            val first = list.first()
            val distinctUnits = list.map { it.product.unit.trim() }.filter { it.isNotEmpty() }.distinct()
            GroupedProductNameRow(
                normalizedName = norm,
                displayName = first.product.name,
                totalStock = list.sumOf { it.currentStock },
                unitLabel = if (distinctUnits.size == 1) distinctUnits.first() else "pcs",
                sellerBreakdown = list.map { it.seller.name to it.currentStock },
                category = first.product.category
            )
        }
        if (sortByHighest) {
            rows.sortedWith(compareByDescending<GroupedProductNameRow> { it.totalStock }.thenBy { it.displayName.lowercase() })
        } else {
            rows.sortedBy { it.displayName.lowercase() }
        }
    }

    val categoryTotals = remember(readyProducts) {
        readyProducts.groupBy { it.product.category.ifBlank { "Lainnya" } }
            .map { (cat, list) -> Triple(cat, list.sumOf { it.currentStock }, list.size) }
            .sortedByDescending { it.second }
    }

    val sellerTotals = remember(readyProducts) {
        readyProducts.groupBy { it.seller.name.ifBlank { "Penyetor" } }
            .map { (name, list) -> Triple(name, list.sumOf { it.currentStock }, list.size) }
            .sortedByDescending { it.second }
    }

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
                .heightIn(max = 700.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NeuIconBadge(accentColor = MaterialTheme.colorScheme.primary, size = 40.dp) {
                        Icon(
                            imageVector = Icons.Default.Inventory2,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ringkasan Stok Ready",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${readyProducts.size} menu siap jual • $totalReadyQty total stok",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("btn_close_ready_stock_dialog")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                Spacer(Modifier.height(12.dp))

                // 2-option Segmented Selector: Per Nama Produk vs Total Keseluruhan
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ReadyStockModeTab(
                        label = "Nama Produk",
                        icon = Icons.Default.FormatListBulleted,
                        selected = viewMode == ReadyStockViewMode.BY_PRODUCT_NAME,
                        onClick = { viewMode = ReadyStockViewMode.BY_PRODUCT_NAME },
                        testTag = "tab_ready_stock_by_name",
                        modifier = Modifier.weight(1f)
                    )
                    ReadyStockModeTab(
                        label = "Total Keseluruhan",
                        icon = Icons.Default.Summarize,
                        selected = viewMode == ReadyStockViewMode.TOTAL_OVERALL,
                        onClick = { viewMode = ReadyStockViewMode.TOTAL_OVERALL },
                        testTag = "tab_ready_stock_overall",
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(12.dp))

                if (viewMode == ReadyStockViewMode.BY_PRODUCT_NAME) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Cari menu ready...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Bersihkan")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("input_search_ready_stock")
                        )
                        FilledTonalIconButton(
                            onClick = { sortByHighest = !sortByHighest },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_toggle_sort_ready_stock")
                        ) {
                            Icon(
                                imageVector = if (sortByHighest) Icons.Default.ArrowDownward else Icons.Default.SortByAlpha,
                                contentDescription = if (sortByHighest) "Urut stok terbanyak" else "Urut abjad A-Z"
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    if (groupedByName.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Belum ada produk ready stok saat ini.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                        ) {
                            items(groupedByName, key = { it.normalizedName }) { row ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    border = BorderStroke(1.dp, lapakColors.cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = row.displayName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val sellerLine = if (row.sellerBreakdown.size > 1) {
                                                row.sellerBreakdown.joinToString(" • ") { "${it.first}: ${it.second}" }
                                            } else {
                                                "${row.sellerBreakdown.firstOrNull()?.first.orEmpty()} • ${row.category}"
                                            }
                                            Text(
                                                text = sellerLine,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = "${row.totalStock} ${row.unitLabel}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // TOTAL KESELURUHAN VIEW
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                    ) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = lapakColors.omzetCardBg,
                                border = BorderStroke(1.dp, lapakColors.omzetCardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "TOTAL KESELURUHAN STOK READY",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = lapakColors.omzetCardAccent
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "$totalReadyQty Stok",
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly
                                    ) {
                                        MiniStatBadge("Menu Ready", "${readyProducts.size}")
                                        MiniStatBadge("Menu Habis", "$outOfStockCount")
                                        if (showMonetaryValues) {
                                            MiniStatBadge("Nilai Jual", LapakViewModel.formatRupiah(totalReadyValue))
                                        }
                                    }
                                }
                            }
                        }

                        if (categoryTotals.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Berdasarkan Kategori",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            items(categoryTotals, key = { "cat_${it.first}" }) { (cat, qty, count) ->
                                val ratio = if (totalReadyQty > 0) qty.toFloat() / totalReadyQty.toFloat() else 0f
                                StockBreakdownBarRow(
                                    label = cat,
                                    subLabel = "$count menu ready",
                                    qtyText = "$qty stok",
                                    progress = ratio
                                )
                            }
                        }

                        if (sellerTotals.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Berdasarkan Dapur / Penyetor",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            items(sellerTotals, key = { "sel_${it.first}" }) { (sellerName, qty, count) ->
                                val ratio = if (totalReadyQty > 0) qty.toFloat() / totalReadyQty.toFloat() else 0f
                                StockBreakdownBarRow(
                                    label = sellerName,
                                    subLabel = "$count menu ready",
                                    qtyText = "$qty stok",
                                    progress = ratio
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val sb = StringBuilder()
                            sb.append("*RINGKASAN STOK READY*\n")
                            sb.append("Total Keseluruhan: *$totalReadyQty stok* (${readyProducts.size} menu)\n\n")
                            if (viewMode == ReadyStockViewMode.BY_PRODUCT_NAME) {
                                groupedByName.forEach { r ->
                                    sb.append("- ${r.displayName}: *${r.totalStock} ${r.unitLabel}*\n")
                                }
                            } else {
                                sb.append("*Per Kategori:*\n")
                                categoryTotals.forEach { (cat, qty, count) ->
                                    sb.append("- $cat: *$qty stok* ($count menu)\n")
                                }
                                sb.append("\n*Per Dapur:*\n")
                                sellerTotals.forEach { (name, qty, count) ->
                                    sb.append("- $name: *$qty stok* ($count menu)\n")
                                }
                            }
                            onCopyText(sb.toString().trim())
                            Toast.makeText(context, "Ringkasan stok ready disalin!", Toast.LENGTH_SHORT).show()
                        },
                        enabled = readyProducts.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_copy_ready_stock_summary")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Salin Ringkasan", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Tutup", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadyStockModeTab(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .heightIn(min = 44.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MiniStatBadge(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StockBreakdownBarRow(
    label: String,
    subLabel: String,
    qtyText: String,
    progress: Float
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = qtyText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0.03f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
    }
}
