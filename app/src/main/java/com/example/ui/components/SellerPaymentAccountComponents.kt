package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Seller
import com.example.data.model.SellerPaymentPresets
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldDark
import com.example.ui.theme.EmeraldPrimary
import kotlinx.coroutines.delay

fun copyPaymentNumberToClipboard(context: Context, label: String, number: String) {
    val cleanNumber = number.trim()
    if (cleanNumber.isEmpty()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, cleanNumber)
    clipboard.setPrimaryClip(clip)
    Toast.makeText(context, "$label ($cleanNumber) disalin!", Toast.LENGTH_SHORT).show()
}

@Composable
fun SellerPaymentAccountCopyCard(
    seller: Seller,
    activeMethod: String,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var copiedKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(copiedKey) {
        if (copiedKey != null) {
            delay(1800)
            copiedKey = null
        }
    }

    val showBank = activeMethod.startsWith("Transfer", ignoreCase = true)
    val showEwallet = activeMethod.startsWith("E-Wallet", ignoreCase = true)

    AnimatedVisibility(visible = showBank || showEwallet) {
        val cardTitle = if (showBank) "Rekening Bank Penyetor" else "Nomor E-Wallet Penyetor"
        val headerIcon = if (showBank) Icons.Default.AccountBalance else Icons.Default.AccountBalanceWallet
        val hasRelevantInfo = if (showBank) seller.hasBankInfo() else seller.hasEwalletInfo()

        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(
                width = 1.dp,
                color = if (hasRelevantInfo) {
                    EmeraldPrimary.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                }
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = headerIcon,
                            contentDescription = null,
                            tint = if (showBank) EmeraldPrimary else Color(0xFF0277BD),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = cardTitle,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = onEditClick,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("payout_edit_account_btn")
                    ) {
                        Icon(
                            imageVector = if (hasRelevantInfo) Icons.Default.Edit else Icons.Default.Add,
                            contentDescription = if (hasRelevantInfo) "Ubah rekening atau e-wallet" else "Tambah rekening atau e-wallet",
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (hasRelevantInfo) "Ubah" else "Tambah",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (showBank) {
                    if (seller.hasBankInfo()) {
                        val bankLabel = seller.bankName.trim().ifEmpty { "Bank" }
                        PaymentAccountCopyRow(
                            icon = Icons.Default.AccountBalance,
                            iconTint = EmeraldDark,
                            iconBg = EmeraldContainer,
                            title = bankLabel,
                            holderName = seller.bankAccountHolder,
                            number = seller.bankAccountNumber,
                            isHighlighted = true,
                            isCopied = copiedKey == "BANK",
                            copyTestTag = "payout_copy_bank_btn",
                            onCopyClick = {
                                copyPaymentNumberToClipboard(
                                    context = context,
                                    label = "No. Rek $bankLabel",
                                    number = seller.bankAccountNumber
                                )
                                copiedKey = "BANK"
                            }
                        )
                    } else {
                        Text(
                            text = "Belum ada rekening bank tersimpan untuk penyetor ini. Ketuk 'Tambah' untuk menyimpan (BCA, BRI, Mandiri, dll).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                } else if (showEwallet) {
                    if (seller.hasEwalletInfo()) {
                        val ewalletLabel = seller.ewalletType.trim().ifEmpty { "E-Wallet" }
                        val isDana = ewalletLabel.equals("DANA", ignoreCase = true)
                        PaymentAccountCopyRow(
                            icon = Icons.Default.AccountBalanceWallet,
                            iconTint = if (isDana) Color(0xFF0277BD) else MaterialTheme.colorScheme.primary,
                            iconBg = if (isDana) Color(0xFFE1F5FE) else MaterialTheme.colorScheme.primaryContainer,
                            title = ewalletLabel,
                            holderName = seller.ewalletHolder,
                            number = seller.ewalletNumber,
                            isHighlighted = true,
                            isCopied = copiedKey == "EWALLET",
                            copyTestTag = "payout_copy_ewallet_btn",
                            onCopyClick = {
                                copyPaymentNumberToClipboard(
                                    context = context,
                                    label = "Nomor $ewalletLabel",
                                    number = seller.ewalletNumber
                                )
                                copiedKey = "EWALLET"
                            }
                        )
                    } else {
                        Text(
                            text = "Belum ada nomor e-wallet tersimpan untuk penyetor ini. Ketuk 'Tambah' untuk menyimpan (DANA, GoPay, OVO, dll).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentAccountCopyRow(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    holderName: String,
    number: String,
    isHighlighted: Boolean,
    isCopied: Boolean,
    copyTestTag: String,
    onCopyClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isHighlighted) 1.5.dp else 1.dp,
            color = if (isHighlighted) EmeraldPrimary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(iconBg, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = number,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (holderName.isNotBlank()) {
                    Text(
                        text = "a.n. $holderName",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            FilledTonalButton(
                onClick = onCopyClick,
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (isCopied) EmeraldPrimary else EmeraldContainer,
                    contentColor = if (isCopied) Color.White else EmeraldDark
                ),
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag(copyTestTag)
            ) {
                Icon(
                    imageVector = if (isCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = "Salin nomor $title",
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (isCopied) "Disalin" else "Salin",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun SellerPaymentAccountEditorDialog(
    seller: Seller,
    onSave: (
        bankName: String,
        bankAccountNumber: String,
        bankAccountHolder: String,
        ewalletType: String,
        ewalletNumber: String,
        ewalletHolder: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var bankName by remember(seller.id, seller.bankName) { mutableStateOf(seller.bankName) }
    var bankAccountNumber by remember(seller.id, seller.bankAccountNumber) { mutableStateOf(seller.bankAccountNumber) }
    var bankAccountHolder by remember(seller.id, seller.bankAccountHolder) { mutableStateOf(seller.bankAccountHolder) }
    var ewalletType by remember(seller.id, seller.ewalletType) { mutableStateOf(seller.ewalletType) }
    var ewalletNumber by remember(seller.id, seller.ewalletNumber) { mutableStateOf(seller.ewalletNumber) }
    var ewalletHolder by remember(seller.id, seller.ewalletHolder) { mutableStateOf(seller.ewalletHolder) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Rekening & E-Wallet",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Penyetor: ${seller.name}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
        },
        confirmButton = {
            Button(
                onClick = {
                    val resolvedBankName = if (bankAccountNumber.isNotBlank()) bankName.trim() else bankName.trim()
                    val resolvedEwalletType = if (ewalletNumber.isNotBlank() && ewalletType.isBlank()) "DANA" else ewalletType.trim()
                    onSave(
                        resolvedBankName,
                        bankAccountNumber.trim(),
                        bankAccountHolder.trim(),
                        resolvedEwalletType,
                        ewalletNumber.trim(),
                        ewalletHolder.trim()
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                modifier = Modifier.testTag("save_payment_account_btn")
            ) {
                Text("Simpan")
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
fun SellerPaymentAccountFormFields(
    bankName: String,
    onBankNameChange: (String) -> Unit,
    bankAccountNumber: String,
    onBankAccountNumberChange: (String) -> Unit,
    bankAccountHolder: String,
    onBankAccountHolderChange: (String) -> Unit,
    ewalletType: String,
    onEwalletTypeChange: (String) -> Unit,
    ewalletNumber: String,
    onEwalletNumberChange: (String) -> Unit,
    ewalletHolder: String,
    onEwalletHolderChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.AccountBalance,
                contentDescription = null,
                tint = EmeraldPrimary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Rekening Bank (Opsional)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SellerPaymentPresets.BANKS.forEach { preset ->
                FilterChip(
                    selected = bankName.equals(preset, ignoreCase = true),
                    onClick = { onBankNameChange(preset) },
                    label = { Text(preset, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }
        }
        OutlinedTextField(
            value = bankName,
            onValueChange = onBankNameChange,
            label = { Text("Nama Bank") },
            placeholder = { Text("Contoh: BCA / BRI / Mandiri") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("bank_name_input"),
            shape = RoundedCornerShape(10.dp)
        )
        OutlinedTextField(
            value = bankAccountNumber,
            onValueChange = { onBankAccountNumberChange(it.filter { c -> c.isDigit() }) },
            label = { Text("Nomor Rekening") },
            placeholder = { Text("Contoh: 1234567890") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("bank_number_input"),
            shape = RoundedCornerShape(10.dp)
        )
        OutlinedTextField(
            value = bankAccountHolder,
            onValueChange = onBankAccountHolderChange,
            label = { Text("Atas Nama Rekening (Opsional)") },
            placeholder = { Text("Contoh: Siti Aminah") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp)
        )

        Spacer(Modifier.height(6.dp))
        HorizontalDivider()
        Spacer(Modifier.height(6.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.AccountBalanceWallet,
                contentDescription = null,
                tint = Color(0xFF0277BD),
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "E-Wallet (Opsional)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SellerPaymentPresets.EWALLETS.forEach { preset ->
                FilterChip(
                    selected = ewalletType.equals(preset, ignoreCase = true),
                    onClick = { onEwalletTypeChange(preset) },
                    label = { Text(preset, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }
        }
        OutlinedTextField(
            value = ewalletType,
            onValueChange = onEwalletTypeChange,
            label = { Text("Jenis E-Wallet") },
            placeholder = { Text("Contoh: DANA / GoPay / OVO") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ewallet_type_input"),
            shape = RoundedCornerShape(10.dp)
        )
        OutlinedTextField(
            value = ewalletNumber,
            onValueChange = { onEwalletNumberChange(it.filter { c -> c.isDigit() }) },
            label = { Text("Nomor E-Wallet / HP") },
            placeholder = { Text("Contoh: 081234567890") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ewallet_number_input"),
            shape = RoundedCornerShape(10.dp)
        )
        AnimatedVisibility(visible = ewalletNumber.isNotBlank() || ewalletHolder.isNotBlank()) {
            OutlinedTextField(
                value = ewalletHolder,
                onValueChange = onEwalletHolderChange,
                label = { Text("Atas Nama E-Wallet (Opsional)") },
                placeholder = { Text("Contoh: Siti Aminah") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                shape = RoundedCornerShape(10.dp)
            )
        }
    }
}
