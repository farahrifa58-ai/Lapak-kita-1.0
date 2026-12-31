package com.example.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

data class PickedContact(
    val displayName: String,
    val phoneNumber: String
)

/**
 * Normalizes a picked phone number to a clean Indonesian WhatsApp/phone format (e.g. +62 812-3456 -> 08123456).
 */
fun normalizePhoneNumberForWhatsapp(raw: String): String {
    val cleaned = raw.replace(Regex("[^+0-9]"), "")
    return when {
        cleaned.startsWith("+62") -> "0" + cleaned.removePrefix("+62")
        cleaned.startsWith("62") && cleaned.length >= 10 -> "0" + cleaned.removePrefix("62")
        else -> cleaned.replace("+", "")
    }
}

private fun readPickedPhoneContact(context: Context, contactUri: Uri): PickedContact? {
    val projection = arrayOf(
        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
        ContactsContract.CommonDataKinds.Phone.NUMBER
    )
    return context.contentResolver.query(contactUri, projection, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
            val rawNum = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().trim() else ""
            val normalized = normalizePhoneNumberForWhatsapp(rawNum)
            if (normalized.isNotBlank()) PickedContact(name, normalized) else null
        } else {
            null
        }
    }
}

/**
 * Zero-permission system contact picker launcher using ACTION_PICK on Phone.CONTENT_URI
 * (Play Policy compliant — no broad READ_CONTACTS permission required).
 */
@Composable
fun rememberPhoneContactPickerLauncher(
    onContactPicked: (PickedContact) -> Unit,
    onError: (String) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.data ?: run {
            onError("Tidak ada nomor kontak yang dipilih.")
            return@rememberLauncherForActivityResult
        }
        try {
            val picked = readPickedPhoneContact(context, uri)
            if (picked != null) {
                onContactPicked(picked)
            } else {
                onError("Kontak terpilih tidak memiliki nomor telepon.")
            }
        } catch (e: SecurityException) {
            onError("Akses kontak dibatasi oleh perangkat. Silakan ketik nomor secara manual.")
        } catch (e: Exception) {
            onError("Gagal membaca nomor dari kontak HP.")
        }
    }

    return {
        try {
            val intent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
            launcher.launch(intent)
        } catch (e: Exception) {
            onError("Aplikasi kontak tidak ditemukan di perangkat ini.")
        }
    }
}
