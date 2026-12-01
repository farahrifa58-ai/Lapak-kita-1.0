package com.example.data.firebase

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import com.google.firebase.firestore.snapshots

data class UserProfileDoc(
    val userId: String,
    val email: String,
    val businessName: String,
    val licenseCode: String = "",
    val registeredDeviceId: String = "",
    val registeredDeviceIds: List<String> = listOfNotNull(registeredDeviceId.takeIf { it.isNotBlank() }),
    val active: Boolean = true
) {
    val connectedDevicesCount: Int
        get() = registeredDeviceIds.distinct().size.coerceAtLeast(1)

    /**
     * Device 1 (first registered device) is the Owner with full financial & operational visibility.
     * Secondary registered devices default to Kasir / Karyawan unless manually switched.
     * When no device list is pinned, defaults to full Owner access.
     */
    fun isOwnerDevice(deviceId: String): Boolean {
        val clean = deviceId.trim()
        if (registeredDeviceIds.isEmpty() || clean.isBlank()) return true
        return registeredDeviceIds.first() == clean
    }
}

sealed class EmailAuthResult {
    data class Success(
        val uid: String,
        val email: String,
        val displayName: String
    ) : EmailAuthResult()
    data class Error(val message: String) : EmailAuthResult()
}

/**
 * Handles Firebase Authentication (Email/Password & Password Reset) and automatic
 * `users/{uid}` business profile provisioning with open multi-device access
 * (`active = true`, `isActivated = true` — no license code or 2-device lock).
 */
class ActivationAuthRepository(
    private val db: FirebaseFirestore,
    @Suppress("UNUSED_PARAMETER") fallbackDbs: List<FirebaseFirestore> = emptyList(),
    private val authProvider: () -> FirebaseAuth = { Firebase.auth }
) {
    private val usersCollection = db.collection("users")

    private fun isValidEmailFormat(email: String): Boolean {
        return email.length in 5..160 && EMAIL_REGEX.matches(email)
    }

    /**
     * Signs in an existing owner/user using Firebase Email & Password authentication
     * (does not depend on Android APK SHA-1 fingerprint).
     */
    suspend fun signInWithEmailAndPassword(
        rawEmail: String,
        rawPassword: String
    ): EmailAuthResult {
        val email = rawEmail.trim()
        val password = rawPassword

        if (email.isBlank() || !isValidEmailFormat(email)) {
            return EmailAuthResult.Error("Masukkan alamat email yang valid (contoh: nama@email.com).")
        }
        if (password.isEmpty()) {
            return EmailAuthResult.Error("Silakan masukkan password akun Anda.")
        }

        return try {
            val firebaseAuth = authProvider()
            val result = firebaseAuth.signInWithEmailAndPassword(email, password).await()
            val user = result.user ?: firebaseAuth.currentUser
                ?: return EmailAuthResult.Error(
                    "[Firebase Auth] Login berhasil namun sesi pengguna kosong. Silakan coba lagi."
                )
            EmailAuthResult.Success(
                uid = user.uid,
                email = user.email?.trim().orEmpty().ifBlank { email },
                displayName = user.displayName?.trim().orEmpty()
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseNetworkException) {
            Log.e(TAG, "Email sign-in network error", e)
            EmailAuthResult.Error(
                "[Koneksi Bermasalah] Tidak dapat terhubung ke server Firebase. Periksa koneksi internet Anda lalu coba lagi."
            )
        } catch (e: FirebaseAuthException) {
            Log.e(TAG, "Email sign-in failed (${e.errorCode}): ${e.message}", e)
            val msg = when (e.errorCode) {
                "ERROR_INVALID_CREDENTIAL",
                "ERROR_WRONG_PASSWORD",
                "ERROR_USER_NOT_FOUND" ->
                    "Email atau password salah, atau akun belum terdaftar. Periksa kembali data Anda atau tekan 'Daftar Akun Baru'."
                "ERROR_INVALID_EMAIL" ->
                    "Format alamat email tidak valid."
                "ERROR_USER_DISABLED" ->
                    "Akun ini sedang dinonaktifkan. Hubungi admin Lapak Kita."
                "ERROR_TOO_MANY_REQUESTS" ->
                    "Terlalu banyak percobaan login gagal. Tunggu beberapa menit lalu coba lagi."
                "ERROR_OPERATION_NOT_ALLOWED" ->
                    "[Firebase Auth — ERROR_OPERATION_NOT_ALLOWED] Metode masuk Email/Password belum diaktifkan di Firebase Console > Authentication > Sign-in method."
                else ->
                    "[Firebase Auth — ${e.errorCode}] ${e.localizedMessage ?: "Gagal masuk dengan email & password."}"
            }
            EmailAuthResult.Error(msg)
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected email sign-in error", e)
            EmailAuthResult.Error(
                "[Login Email — ${e.javaClass.simpleName}] ${e.localizedMessage ?: "Gagal masuk dengan email."}"
            )
        }
    }

    /**
     * Registers a brand-new user account using Firebase Email & Password authentication.
     * Upon success, the caller immediately provisions `users/{uid}` (`active = true`, `isActivated = true`)
     * and opens the main Dashboard directly.
     */
    suspend fun createUserWithEmailAndPassword(
        rawEmail: String,
        rawPassword: String
    ): EmailAuthResult {
        val email = rawEmail.trim()
        val password = rawPassword

        if (email.isBlank() || !isValidEmailFormat(email)) {
            return EmailAuthResult.Error("Masukkan alamat email yang valid untuk mendaftar akun baru.")
        }
        if (password.length < 6) {
            return EmailAuthResult.Error("Password minimal harus terdiri dari 6 karakter.")
        }

        return try {
            val firebaseAuth = authProvider()
            val result = firebaseAuth.createUserWithEmailAndPassword(email, password).await()
            val user = result.user ?: firebaseAuth.currentUser
                ?: return EmailAuthResult.Error(
                    "[Firebase Auth] Pendaftaran selesai namun sesi pengguna tidak tersedia. Silakan coba masuk."
                )
            EmailAuthResult.Success(
                uid = user.uid,
                email = user.email?.trim().orEmpty().ifBlank { email },
                displayName = user.displayName?.trim().orEmpty()
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseNetworkException) {
            Log.e(TAG, "Email registration network error", e)
            EmailAuthResult.Error(
                "[Koneksi Bermasalah] Tidak dapat terhubung ke server Firebase. Periksa koneksi internet Anda lalu coba lagi."
            )
        } catch (e: FirebaseAuthException) {
            Log.e(TAG, "Email registration failed (${e.errorCode}): ${e.message}", e)
            val msg = when (e.errorCode) {
                "ERROR_EMAIL_ALREADY_IN_USE" ->
                    "Email $email sudah terdaftar. Silakan tekan 'Masuk dengan Email' atau gunakan 'Lupa Password?'."
                "ERROR_WEAK_PASSWORD" ->
                    "Password terlalu lemah. Gunakan minimal 6 karakter kombinasi huruf/angka."
                "ERROR_INVALID_EMAIL" ->
                    "Format alamat email tidak valid."
                "ERROR_OPERATION_NOT_ALLOWED" ->
                    "[Firebase Auth — ERROR_OPERATION_NOT_ALLOWED] Pendaftaran Email/Password belum diaktifkan di Firebase Console > Authentication > Sign-in method."
                else ->
                    "[Firebase Auth — ${e.errorCode}] ${e.localizedMessage ?: "Gagal mendaftarkan akun baru."}"
            }
            EmailAuthResult.Error(msg)
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected email registration error", e)
            EmailAuthResult.Error(
                "[Daftar Email — ${e.javaClass.simpleName}] ${e.localizedMessage ?: "Gagal mendaftarkan akun baru."}"
            )
        }
    }

    /**
     * Sends a Firebase password reset link to the specified email address.
     */
    suspend fun sendPasswordResetEmail(rawEmail: String): Result<String> {
        val email = rawEmail.trim()
        if (email.isBlank() || !isValidEmailFormat(email)) {
            return Result.failure(
                IllegalArgumentException("Isi alamat email akun Anda di kolom Email terlebih dahulu untuk reset password.")
            )
        }

        return try {
            authProvider().sendPasswordResetEmail(email).await()
            Result.success(
                "Link reset password telah dikirim ke $email. Silakan periksa kotak masuk atau folder Spam Anda."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseNetworkException) {
            Log.e(TAG, "Password reset network error", e)
            Result.failure(
                IllegalStateException("Tidak dapat terhubung ke server. Periksa koneksi internet Anda lalu coba lagi.")
            )
        } catch (e: FirebaseAuthException) {
            Log.e(TAG, "Password reset failed (${e.errorCode}): ${e.message}", e)
            val msg = when (e.errorCode) {
                "ERROR_INVALID_EMAIL" -> "Format alamat email tidak valid."
                "ERROR_USER_NOT_FOUND" -> "Email $email belum terdaftar di Lapak Kita."
                "ERROR_TOO_MANY_REQUESTS" -> "Terlalu banyak permintaan reset password. Tunggu beberapa saat lalu coba lagi."
                else -> "[Firebase Auth — ${e.errorCode}] ${e.localizedMessage ?: "Gagal mengirim email reset password."}"
            }
            Result.failure(IllegalStateException(msg))
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected password reset error", e)
            Result.failure(
                IllegalStateException(e.localizedMessage ?: "Gagal mengirim email reset password.")
            )
        }
    }

    /**
     * Automatically loads or creates the user's business profile in `users/{uid}` with
     * `active = true` and `isActivated = true`, without requiring any license code
     * or imposing any 2-device limit.
     */
    suspend fun ensureAndLoadUserProfile(
        uid: String,
        email: String,
        displayName: String = ""
    ): UserProfileDoc {
        val cleanUid = uid.trim()
        val cleanEmail = email.trim().ifEmpty { "$cleanUid@lapakkita.local" }.take(160)
        val fallbackBizName = displayName.trim()
            .ifEmpty {
                cleanEmail.substringBefore("@")
                    .replace('.', ' ')
                    .replace('_', ' ')
                    .trim()
                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
            .ifBlank { "Lapak Kita" }
            .take(120)

        val userRef = usersCollection.document(cleanUid)

        return try {
            val snap = userRef.get().await()
            if (snap.exists()) {
                val existingBiz = snap.getString("businessName")?.trim().orEmpty().ifBlank { fallbackBizName }
                val existingEmail = snap.getString("email")?.trim().orEmpty().ifBlank { cleanEmail }
                val needsActivationFlagUpdate =
                    snap.getBoolean("active") != true || snap.getBoolean("isActivated") != true

                if (needsActivationFlagUpdate) {
                    runCatching {
                        val updates = mutableMapOf<String, Any>(
                            "active" to true,
                            "isActivated" to true,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        if (snap.getString("userId").isNullOrBlank()) {
                            updates["userId"] = cleanUid
                        }
                        if (snap.getString("email").isNullOrBlank()) {
                            updates["email"] = existingEmail
                        }
                        if (snap.getString("businessName").isNullOrBlank()) {
                            updates["businessName"] = existingBiz
                        }
                        userRef.update(updates).await()
                    }.onFailure { err ->
                        Log.w(TAG, "ensureAndLoadUserProfile(users/$cleanUid) update warning: ${err.message}")
                    }
                }

                UserProfileDoc(
                    userId = cleanUid,
                    email = existingEmail,
                    businessName = existingBiz,
                    licenseCode = snap.getString("licenseCode")?.trim().orEmpty(),
                    registeredDeviceId = "",
                    registeredDeviceIds = emptyList(),
                    active = true
                )
            } else {
                val newProfilePayload = mapOf(
                    "userId" to cleanUid,
                    "email" to cleanEmail,
                    "businessName" to fallbackBizName,
                    "active" to true,
                    "isActivated" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                runCatching {
                    userRef.set(newProfilePayload).await()
                }.onFailure { err ->
                    Log.w(TAG, "ensureAndLoadUserProfile(users/$cleanUid) create warning: ${err.message}")
                }

                UserProfileDoc(
                    userId = cleanUid,
                    email = cleanEmail,
                    businessName = fallbackBizName,
                    licenseCode = "",
                    registeredDeviceId = "",
                    registeredDeviceIds = emptyList(),
                    active = true
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "ensureAndLoadUserProfile(users/$cleanUid) offline/transient fallback: ${e.message}")
            UserProfileDoc(
                userId = cleanUid,
                email = cleanEmail,
                businessName = fallbackBizName,
                licenseCode = "",
                registeredDeviceId = "",
                registeredDeviceIds = emptyList(),
                active = true
            )
        }
    }

    private fun extractRegisteredDeviceIds(snap: DocumentSnapshot): List<String> {
        val rawList = snap.get("registeredDeviceIds") as? List<*>
        val result = linkedSetOf<String>()
        rawList?.forEach { entry ->
            val id = (entry as? String)?.trim().orEmpty()
            if (id.isNotEmpty()) result.add(id)
        }
        val legacySingle = snap.getString("registeredDeviceId")?.trim().orEmpty()
        if (legacySingle.isNotEmpty()) {
            result.add(legacySingle)
        }
        return result.toList()
    }

    /**
     * Real-time listener on `users/{uid}` for live business profile sync across devices.
     */
    fun observeUserProfile(uid: String): Flow<UserProfileDoc?> {
        val path = "users/$uid"
        return usersCollection.document(uid)
            .snapshots(MetadataChanges.INCLUDE)
            .map { snap ->
                if (!snap.exists()) return@map null
                val deviceIds = extractRegisteredDeviceIds(snap)
                UserProfileDoc(
                    userId = snap.getString("userId")?.trim().orEmpty().ifBlank { uid },
                    email = snap.getString("email")?.trim().orEmpty(),
                    businessName = snap.getString("businessName")?.trim().orEmpty().ifBlank { "Lapak Kita" },
                    licenseCode = snap.getString("licenseCode")?.trim().orEmpty(),
                    registeredDeviceId = deviceIds.firstOrNull().orEmpty(),
                    registeredDeviceIds = deviceIds,
                    active = true
                )
            }
            .catch { cause ->
                if (cause is CancellationException && cause.cause == null) throw cause
                val rootError = (cause as? CancellationException)?.cause ?: cause
                Log.w(TAG, "observeUserProfile($path) warning: ${rootError.message}")
            }
    }

    companion object {
        private const val TAG = "ActivationAuthRepo"
        private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    }
}
