package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

sealed class GoogleSignInOutcome {
    data object Success : GoogleSignInOutcome()
    data class FallbackToLegacySignIn(val primaryDiagnostic: String) : GoogleSignInOutcome()
    data class Cancelled(val diagnosticNote: String? = null) : GoogleSignInOutcome()
    data class Error(val message: String) : GoogleSignInOutcome()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Dual-path Android Google Sign-In helper:
 * 1) Primary: Jetpack Credential Manager (`GetGoogleIdOption` with `setFilterByAuthorizedAccounts(false)`
 *    + `GetSignInWithGoogleOption` fallback) using `R.string.default_web_client_id` from `google-services.json`.
 * 2) Automatic Fallback: Legacy `GoogleSignIn.getClient` (`DEFAULT_SIGN_IN` + `requestIdToken` + `requestEmail`)
 *    whenever Credential Manager is unavailable, returns `NoCredentialException`, fails, or closes immediately
 *    (e.g. unregistered SHA-1 on device), surfacing exact `ApiException` diagnostic codes (10 / 12500 / 7 / etc.).
 */
@Suppress("DEPRECATION")
object GoogleAuthHelper {

    private const val TAG = "GoogleAuthHelper"
    private const val FAST_CANCEL_FLICKER_MS = 1800L

    private fun resolveWebClientId(context: Context): Result<String> {
        val raw = runCatching { context.getString(R.string.default_web_client_id).trim() }
            .getOrElse { err ->
                return Result.failure(
                    IllegalStateException(
                        "[Konfigurasi Client ID] Resource default_web_client_id tidak ditemukan (${err.javaClass.simpleName}). " +
                            "Pastikan app/google-services.json memiliki OAuth Web Client (client_type: 3)."
                    )
                )
            }
        if (raw.isBlank() || !raw.contains(".")) {
            return Result.failure(
                IllegalStateException(
                    "[Konfigurasi Client ID] Nilai default_web_client_id kosong atau tidak valid. " +
                        "Pastikan app/google-services.json sinkron dengan Firebase Console (client_type: 3)."
                )
            )
        }
        return Result.success(raw)
    }

    private fun buildLegacyGso(webClientId: String): GoogleSignInOptions =
        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .build()

    private suspend fun exchangeIdTokenWithFirebase(idToken: String): GoogleSignInOutcome {
        if (idToken.isBlank()) {
            return GoogleSignInOutcome.Error(
                "[ID Token Kosong] Google tidak mengembalikan ID Token.\n\n" +
                    "Kemungkinan penyebab: default_web_client_id (client_type 3) di google-services.json " +
                    "tidak cocok dengan Web Client ID pada Firebase Authentication."
            )
        }
        return try {
            val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
            Firebase.auth.signInWithCredential(firebaseCredential).await()
            val signedInUser = Firebase.auth.currentUser
            if (signedInUser == null) {
                GoogleSignInOutcome.Error(
                    "[Firebase Auth] signInWithCredential selesai namun sesi currentUser kosong. Silakan coba lagi."
                )
            } else {
                GoogleSignInOutcome.Success
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseNetworkException) {
            Log.e(TAG, "FirebaseNetworkException during signInWithCredential", e)
            GoogleSignInOutcome.Error(
                "[Firebase Network Error] Gagal terhubung ke server Firebase Authentication.\n\n" +
                    "Saran: Periksa koneksi internet (Wi-Fi/data seluler) lalu coba lagi."
            )
        } catch (e: FirebaseAuthException) {
            Log.e(TAG, "FirebaseAuthException (${e.errorCode}): ${e.message}", e)
            val hint = when (e.errorCode) {
                "ERROR_INVALID_CREDENTIAL" ->
                    "Token Google ditolak Firebase. Pastikan Web Client ID (default_web_client_id) & SHA-1 cocok dengan proyek Firebase."
                "ERROR_OPERATION_NOT_ALLOWED" ->
                    "Metode masuk Google belum diaktifkan di Firebase Console > Authentication > Sign-in method."
                "ERROR_USER_DISABLED" ->
                    "Akun Google ini dinonaktifkan pada Firebase Authentication."
                else ->
                    "Periksa pengaturan Firebase Authentication dan pastikan Google Sign-In aktif."
            }
            GoogleSignInOutcome.Error(
                "[Firebase Auth — ${e.errorCode}] ${e.localizedMessage ?: "Gagal masuk ke Firebase."}\n\nSaran: $hint"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected Firebase signInWithCredential error", e)
            GoogleSignInOutcome.Error(
                "[Firebase Auth — ${e.javaClass.simpleName}] ${e.localizedMessage ?: "Gagal menyelesaikan login Firebase."}"
            )
        }
    }

    suspend fun attemptAutoSignIn(context: Context): GoogleSignInOutcome {
        val activityContext = context.findActivity() ?: context
        val webClientId = resolveWebClientId(activityContext).getOrElse { err ->
            return GoogleSignInOutcome.Error(err.message ?: "Konfigurasi Google Sign-In belum tersedia.")
        }

        val credentialManager = CredentialManager.create(activityContext)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(true)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        return try {
            val result = credentialManager.getCredential(activityContext, request)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                exchangeIdTokenWithFirebase(googleIdToken)
            } else {
                GoogleSignInOutcome.Cancelled()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoCredentialException) {
            GoogleSignInOutcome.Cancelled()
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Auto sign-in cancelled by user")
            GoogleSignInOutcome.Cancelled()
        } catch (e: Exception) {
            Log.w(TAG, "Auto sign-in skipped: ${e.message}")
            GoogleSignInOutcome.Cancelled()
        }
    }

    /**
     * Primary sign-in flow using Jetpack Credential Manager (`GetGoogleIdOption` with
     * `setFilterByAuthorizedAccounts(false)`). If Credential Manager throws `NoCredentialException`,
     * any `GetCredentialException`, or closes instantaneously (classic symptom of unregistered SHA-1
     * or Play Services Credential Manager rejection), returns [GoogleSignInOutcome.FallbackToLegacySignIn]
     * so `AuthScreen` automatically launches `GoogleSignIn.getClient`.
     */
    suspend fun signInWithGoogle(context: Context): GoogleSignInOutcome {
        val activityContext = context.findActivity() ?: context
        val webClientId = resolveWebClientId(activityContext).getOrElse { err ->
            return GoogleSignInOutcome.Error(err.message ?: "Konfigurasi Google Sign-In tidak ditemukan.")
        }

        val credentialManager = CredentialManager.create(activityContext)

        // Step 1A: GetGoogleIdOption with filterByAuthorizedAccounts(false)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(false)
            .build()
        val primaryRequest = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val primaryStartedAt = SystemClock.elapsedRealtime()
        val primaryOutcome = tryCredentialRequest(credentialManager, activityContext, primaryRequest)
        val primaryElapsedMs = SystemClock.elapsedRealtime() - primaryStartedAt

        when (primaryOutcome) {
            is CredentialAttemptResult.Token -> {
                return exchangeIdTokenWithFirebase(primaryOutcome.idToken)
            }
            is CredentialAttemptResult.Cancelled -> {
                val detail = primaryOutcome.rawMessage.orEmpty()
                Log.w(
                    TAG,
                    "Primary Credential Manager cancelled in ${primaryElapsedMs}ms (msg=$detail)"
                )
                // If bottom sheet vanished immediately (< 1.8s), Play Services likely rejected
                // the request (e.g. SHA-1 not registered). Auto-fallback to GoogleSignIn.getClient
                // so the user either logs in or gets exact ApiException code 10 / 12500!
                if (primaryElapsedMs < FAST_CANCEL_FLICKER_MS) {
                    return GoogleSignInOutcome.FallbackToLegacySignIn(
                        primaryDiagnostic = "Credential Manager tertutup otomatis dalam ${primaryElapsedMs}ms " +
                            "(${primaryOutcome.exceptionName}: ${detail.ifBlank { "dibatalkan sistem" }})."
                    )
                }
                return GoogleSignInOutcome.Cancelled(
                    diagnosticNote = "Pemilihan akun Google dibatalkan. Ketuk tombol masuk lagi untuk mencoba ulang."
                )
            }
            is CredentialAttemptResult.Failed -> {
                Log.w(
                    TAG,
                    "Primary GetGoogleIdOption failed (${primaryOutcome.summary}), trying GetSignInWithGoogleOption..."
                )
                // Step 1B: Try GetSignInWithGoogleOption before falling back to legacy GoogleSignIn.getClient
                val signInButtonOption = GetSignInWithGoogleOption.Builder(webClientId).build()
                val secondaryRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(signInButtonOption)
                    .build()
                val secondaryStartedAt = SystemClock.elapsedRealtime()
                val secondaryOutcome = tryCredentialRequest(credentialManager, activityContext, secondaryRequest)
                val secondaryElapsedMs = SystemClock.elapsedRealtime() - secondaryStartedAt

                return when (secondaryOutcome) {
                    is CredentialAttemptResult.Token -> {
                        exchangeIdTokenWithFirebase(secondaryOutcome.idToken)
                    }
                    is CredentialAttemptResult.Cancelled -> {
                        if (secondaryElapsedMs < FAST_CANCEL_FLICKER_MS) {
                            GoogleSignInOutcome.FallbackToLegacySignIn(
                                primaryDiagnostic = "${primaryOutcome.summary}; GetSignInWithGoogleOption tertutup otomatis (${secondaryElapsedMs}ms)."
                            )
                        } else {
                            GoogleSignInOutcome.Cancelled(
                                diagnosticNote = "Pemilihan akun Google dibatalkan."
                            )
                        }
                    }
                    is CredentialAttemptResult.Failed -> {
                        GoogleSignInOutcome.FallbackToLegacySignIn(
                            primaryDiagnostic = "${primaryOutcome.summary} | ${secondaryOutcome.summary}"
                        )
                    }
                }
            }
        }
    }

    private sealed class CredentialAttemptResult {
        data class Token(val idToken: String) : CredentialAttemptResult()
        data class Cancelled(val exceptionName: String, val rawMessage: String?) : CredentialAttemptResult()
        data class Failed(val summary: String) : CredentialAttemptResult()
    }

    private suspend fun tryCredentialRequest(
        credentialManager: CredentialManager,
        activityContext: Context,
        request: GetCredentialRequest
    ): CredentialAttemptResult {
        return try {
            val result = credentialManager.getCredential(activityContext, request)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                CredentialAttemptResult.Token(idToken)
            } else {
                CredentialAttemptResult.Failed(
                    "Tipe kredensial tidak dikenali (${credential.type})."
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            CredentialAttemptResult.Cancelled(
                exceptionName = e.javaClass.simpleName,
                rawMessage = e.message
            )
        } catch (e: NoCredentialException) {
            Log.w(TAG, "NoCredentialException: ${e.message}", e)
            CredentialAttemptResult.Failed(
                "NoCredentialException: ${e.message ?: "Tidak ada kredensial Google yang tersedia di Credential Manager"}"
            )
        } catch (e: GoogleIdTokenParsingException) {
            Log.e(TAG, "GoogleIdTokenParsingException: ${e.message}", e)
            CredentialAttemptResult.Failed(
                "GoogleIdTokenParsingException: ${e.message ?: "Gagal membaca token Google"}"
            )
        } catch (e: GetCredentialException) {
            Log.e(TAG, "GetCredentialException (${e.type}): ${e.message}", e)
            CredentialAttemptResult.Failed(
                "${e.javaClass.simpleName} (${e.type}): ${e.message ?: "Gagal meminta kredensial"}"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected Credential Manager exception", e)
            CredentialAttemptResult.Failed(
                "${e.javaClass.simpleName}: ${e.localizedMessage ?: "Kesalahan tidak diketahui"}"
            )
        }
    }

    /**
     * Prepares the legacy `GoogleSignIn.getClient` intent (`DEFAULT_SIGN_IN` + `requestIdToken` + `requestEmail`).
     * Clears any cached legacy sign-in state first so the Android account picker always displays cleanly.
     */
    suspend fun prepareLegacyGoogleSignInIntent(context: Context): Result<Intent> {
        val activityContext = context.findActivity() ?: context
        val webClientId = resolveWebClientId(activityContext).getOrElse { err ->
            return Result.failure(err)
        }
        return runCatching {
            val client = GoogleSignIn.getClient(activityContext, buildLegacyGso(webClientId))
            runCatching { client.signOut().await() }
            client.signInIntent
        }
    }

    /**
     * Handles the ActivityResult from `GoogleSignIn.getClient(...).signInIntent`.
     * IMPORTANT: Always invokes `GoogleSignIn.getSignedInAccountFromIntent(data)` even when
     * `resultCode == Activity.RESULT_CANCELED`, because Play Services delivers `ApiException`
     * code 10 (`DEVELOPER_ERROR` / SHA-1 mismatch) and 12500 (`SIGN_IN_FAILED`) with `RESULT_CANCELED`.
     */
    suspend fun handleLegacyGoogleSignInResult(
        resultCode: Int,
        data: Intent?,
        primaryDiagnostic: String?
    ): GoogleSignInOutcome {
        return try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            val account = task.getResult(ApiException::class.java)
            val idToken = account?.idToken.orEmpty()
            if (idToken.isBlank()) {
                GoogleSignInOutcome.Error(
                    "[GoogleSignIn — ID Token Kosong] Akun Google dipilih (${account?.email ?: "-"}), " +
                        "tetapi ID Token kosong.\n\n" +
                        "Saran: Pastikan default_web_client_id di google-services.json adalah OAuth Web Client ID (client_type: 3) yang benar."
                )
            } else {
                exchangeIdTokenWithFirebase(idToken)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            val code = e.statusCode
            val statusName = GoogleSignInStatusCodes.getStatusCodeString(code)
                .takeIf { !it.startsWith("unknown status code") }
                ?: CommonStatusCodes.getStatusCodeString(code)
            Log.e(TAG, "Legacy GoogleSignIn ApiException code=$code ($statusName): ${e.message}", e)

            when (code) {
                CommonStatusCodes.DEVELOPER_ERROR -> {
                    GoogleSignInOutcome.Error(
                        "[Kode 10 — DEVELOPER_ERROR] Google Sign-In ditolak oleh Firebase/Google Play Services.\n\n" +
                            "Penyebab utama: Sidik jari SHA-1 / SHA-256 keystore APK ini belum didaftarkan di Firebase Console " +
                            "untuk package com.aistudio.lapakkita.rfldev, atau default_web_client_id tidak cocok.\n\n" +
                            "Solusi: Tambahkan SHA-1 & SHA-256 build ini di Firebase Console > Project Settings > Android App, " +
                            "lalu pastikan Web Client ID (client_type 3) sesuai."
                    )
                }
                GoogleSignInStatusCodes.SIGN_IN_FAILED -> {
                    GoogleSignInOutcome.Error(
                        "[Kode 12500 — SIGN_IN_FAILED] Konfigurasi Google Sign-In gagal diverifikasi.\n\n" +
                            "Penyebab umum: SHA-1 belum terdaftar di Firebase Console, Support Email / OAuth Consent Screen belum diisi, " +
                            "atau Google Play Services perangkat perlu diperbarui."
                    )
                }
                GoogleSignInStatusCodes.SIGN_IN_CANCELLED -> {
                    if (!primaryDiagnostic.isNullOrBlank()) {
                        GoogleSignInOutcome.Error(
                            "[Kode 12501 — SIGN_IN_CANCELLED] Login Google ditutup/dibatalkan setelah fallback.\n\n" +
                                "Info awal: $primaryDiagnostic\n" +
                                "Saran: Jika daftar akun Google tidak sempat muncul, pastikan akun Google aktif di Pengaturan HP " +
                                "dan SHA-1 APK sudah terdaftar di Firebase Console."
                        )
                    } else {
                        GoogleSignInOutcome.Cancelled(
                            diagnosticNote = "Pemilihan akun Google dibatalkan (Kode 12501)."
                        )
                    }
                }
                GoogleSignInStatusCodes.SIGN_IN_CURRENTLY_IN_PROGRESS -> {
                    GoogleSignInOutcome.Error(
                        "[Kode 12502 — SIGN_IN_CURRENTLY_IN_PROGRESS] Proses masuk Google sedang berlangsung. Tunggu sebentar lalu coba lagi."
                    )
                }
                CommonStatusCodes.NETWORK_ERROR -> {
                    GoogleSignInOutcome.Error(
                        "[Kode 7 — NETWORK_ERROR] Koneksi internet bermasalah saat menghubungi Google Play Services.\n\n" +
                            "Saran: Periksa Wi-Fi / data seluler Anda lalu ulangi."
                    )
                }
                CommonStatusCodes.INTERNAL_ERROR -> {
                    GoogleSignInOutcome.Error(
                        "[Kode 8 — INTERNAL_ERROR] Terjadi gangguan internal pada Google Play Services. Silakan coba lagi."
                    )
                }
                else -> {
                    val primaryNote = primaryDiagnostic?.let { "\nDetail Credential Manager: $it" }.orEmpty()
                    GoogleSignInOutcome.Error(
                        "[Kode $code — $statusName] Gagal masuk dengan Google (${e.localizedMessage ?: "tanpa pesan"}).$primaryNote\n\n" +
                            "Saran: Pastikan Google Play Services aktif, koneksi internet lancar, dan SHA-1 terdaftar di Firebase Console."
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected legacy GoogleSignIn result error (resultCode=$resultCode)", e)
            val primaryNote = primaryDiagnostic?.let { "\nDetail awal: $it" }.orEmpty()
            GoogleSignInOutcome.Error(
                "[GoogleSignIn — ${e.javaClass.simpleName}] Gagal memproses hasil login Google " +
                    "(resultCode=$resultCode): ${e.localizedMessage ?: "tanpa detail"}.$primaryNote"
            )
        }
    }

    suspend fun signOut(context: Context) {
        val activityContext = context.findActivity() ?: context
        withContext(NonCancellable) {
            runCatching {
                CredentialManager.create(activityContext).clearCredentialState(ClearCredentialStateRequest())
            }
            runCatching {
                val webClientId = resolveWebClientId(activityContext).getOrNull()
                if (!webClientId.isNullOrBlank()) {
                    GoogleSignIn.getClient(activityContext, buildLegacyGso(webClientId)).signOut().await()
                }
            }
        }
        Firebase.auth.signOut()
    }
}
