package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.repository.ProductDetailItem
import com.example.ui.theme.LocalLapakColors
import com.example.util.SavedStockTemplate
import com.example.util.StockTemplateItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class StockTemplateTab {
    YESTERDAY,
    SAVED
}

@Composable
fun StockTemplateDialog(
    currentProducts: List<ProductDetailItem>,
    yesterdaySourceLabel: String,
    yesterdayItems: List<StockTemplateItem>,
    isLoadingYesterday: Boolean,
    savedTemplates: List<SavedStockTemplate>,
    isApplying: Boolean,
    onSaveCurrentAsTemplate: (name: String) -> Unit,
    onDeleteTemplate: (templateId: String) -> Unit,
    onApplyItems: (items: List<StockTemplateItem>, replaceExact: Boolean, label: String) -> Unit,
    onDismiss: () -> Unit
) {
    val lapakColors = LocalLapakColors.current
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")) }

    var activeTab by remember { mutableStateOf(StockTemplateTab.YESTERDAY) }
    var activeLabel by remember(yesterdaySourceLabel) { mutableStateOf(yesterdaySourceLabel) }
    var editableItems by remember(yesterdayItems) { mutableStateOf(yesterdayItems) }
    var selectedProductIds by remember(yesterdayItems) {
        mutableStateOf(yesterdayItems.map { it.productId }.toSet())
    }
    var replaceExact by remember { mutableStateOf(false) }

    var showSaveNameDialog by remember { mutableStateOf(false) }
    var newTemplateName by remember { mutableStateOf("") }

    val readyTodayCount = remember(currentProducts) { currentProducts.count { it.currentStock > 0 } }
    val selectedItems = remember(editableItems, selectedProductIds) {
        editableItems.filter { it.productId in selectedProductIds && it.quantity > 0 }
    }
    val selectedTotalQty = remember(selectedItems) { selectedItems.sumOf { it.quantity } }

    Dialog(
        onDismissRequest = { if (!isApplying) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .heightIn(max = 720.dp)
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
                            imageVector = Icons.Default.PlaylistAddCheck,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Template Stok Harian",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Pakai ulang stok ready kemarin tanpa isi dari awal",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { if (!isApplying) onDismiss() },
                        modifier = Modifier.testTag("btn_close_stock_template_dialog")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                Spacer(Modifier.height(10.dp))

                // 2 Tabs: Stok Kemarin vs Template Tersimpan
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TemplateTabPill(
                        label = "Stok Kemarin",
                        selected = activeTab == StockTemplateTab.YESTERDAY,
                        onClick = { activeTab = StockTemplateTab.YESTERDAY },
                        testTag = "tab_template_yesterday",
                        modifier = Modifier.weight(1f)
                    )
                    TemplateTabPill(
                        label = "Tersimpan (${savedTemplates.size})",
                        selected = activeTab == StockTemplateTab.SAVED,
                        onClick = { activeTab = StockTemplateTab.SAVED },
                        testTag = "tab_template_saved",
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(10.dp))

                if (activeTab == StockTemplateTab.YESTERDAY) {
                    if (isLoadingYesterday) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    } else if (editableItems.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Inventory,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Belum ada riwayat stok kemarin",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Simpan stok ready hari ini sebagai template agar besok tinggal 1 klik pakai ulang.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (readyTodayCount > 0) {
                                    Spacer(Modifier.height(10.dp))
                                    Button(
                                        onClick = {
                                            newTemplateName = "Template Stok Harian"
                                            showSaveNameDialog = true
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Simpan Stok Hari Ini ($readyTodayCount menu)", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    } else {
                        // Source badge + Select All / Clear
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = activeLabel.ifBlank { "Stok Ready Kemarin" },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    selectedProductIds = if (selectedProductIds.size == editableItems.size) {
                                        emptySet()
                                    } else {
                                        editableItems.map { it.productId }.toSet()
                                    }
                                },
                                modifier = Modifier.testTag("btn_toggle_select_all_template")
                            ) {
                                Text(
                                    if (selectedProductIds.size == editableItems.size) "Kosongkan" else "Pilih Semua",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                        ) {
                            items(editableItems, key = { it.productId }) { item ->
                                val isChecked = item.productId in selectedProductIds
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isChecked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isChecked) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else lapakColors.cardBorder
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedProductIds = if (isChecked) selectedProductIds - item.productId
                                                else selectedProductIds + item.productId
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { checked ->
                                                selectedProductIds = if (checked) selectedProductIds + item.productId
                                                else selectedProductIds - item.productId
                                            }
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.productName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = item.sellerName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        // Stepper for quick qty tweak
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
                                                    editableItems = editableItems.map {
                                                        if (it.productId == item.productId) {
                                                            it.copy(quantity = (it.quantity - 1).coerceAtLeast(1))
                                                        } else it
                                                    }
                                                },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Kurangi jumlah", modifier = Modifier.size(20.dp))
                                            }
                                            Text(
                                                text = "${item.quantity}",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            IconButton(
                                                onClick = {
                                                    editableItems = editableItems.map {
                                                        if (it.productId == item.productId) {
                                                            it.copy(quantity = it.quantity + 1)
                                                        } else it
                                                    }
                                                },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Default.AddCircleOutline, contentDescription = "Tambah jumlah", modifier = Modifier.size(20.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        // Mode toggle: Tambah vs Samakan Persis
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = !replaceExact,
                                onClick = { replaceExact = false },
                                label = { Text("Tambah ke Stok", style = MaterialTheme.typography.labelMedium) },
                                leadingIcon = if (!replaceExact) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("chip_template_mode_add")
                            )
                            FilterChip(
                                selected = replaceExact,
                                onClick = { replaceExact = true },
                                label = { Text("Samakan Persis", style = MaterialTheme.typography.labelMedium) },
                                leadingIcon = if (replaceExact) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("chip_template_mode_exact")
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        Button(
                            onClick = { onApplyItems(selectedItems, replaceExact, activeLabel) },
                            enabled = selectedItems.isNotEmpty() && !isApplying,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("btn_apply_stock_template")
                        ) {
                            if (isApplying) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Menerapkan...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Terapkan (${selectedItems.size} Menu • $selectedTotalQty Stok)",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                } else {
                    // SAVED TEMPLATES TAB
                    FilledTonalButton(
                        onClick = {
                            newTemplateName = "Template Stok Harian"
                            showSaveNameDialog = true
                        },
                        enabled = readyTodayCount > 0,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_save_current_stock_template")
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (readyTodayCount > 0) "Simpan Stok Ready Saat Ini ($readyTodayCount Menu)"
                            else "Belum Ada Stok Ready untuk Disimpan",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    if (savedTemplates.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Belum ada template tersimpan.",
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
                            items(savedTemplates, key = { it.id }) { tpl ->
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
                                                text = tpl.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${tpl.itemCount} menu • ${tpl.totalQty} stok • ${dateFmt.format(Date(tpl.createdAtMillis))}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteTemplate(tpl.id) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                contentDescription = "Hapus template",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                editableItems = tpl.items
                                                selectedProductIds = tpl.items.map { it.productId }.toSet()
                                                activeLabel = "Template: ${tpl.name}"
                                                activeTab = StockTemplateTab.YESTERDAY
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Pakai", fontWeight = FontWeight.Bold)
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

    if (showSaveNameDialog) {
        AlertDialog(
            onDismissRequest = { showSaveNameDialog = false },
            title = { Text("Simpan Template Stok", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newTemplateName,
                    onValueChange = { newTemplateName = it },
                    label = { Text("Nama Template") },
                    placeholder = { Text("Misal: Template Hari Kerja") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveCurrentAsTemplate(newTemplateName.trim().ifBlank { "Template Stok Harian" })
                        showSaveNameDialog = false
                    }
                ) {
                    Text("Simpan", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveNameDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun TemplateTabPill(
    label: String,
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
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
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
