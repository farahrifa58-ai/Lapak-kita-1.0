package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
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
    data class Cancelled(val diagnosticNote: String? = null) : GoogleSignInOutcome()
    data class Error(val message: String) : GoogleSignInOutcome()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Android Google Sign-In helper using classic Google Play Services `GoogleSignIn.getClient`
 * (`DEFAULT_SIGN_IN` + `requestIdToken(default_web_client_id)` + `requestEmail()`) launched via
 * `ActivityResultContracts.StartActivityForResult()` as the primary interactive account picker,
 * ensuring the Google account chooser always opens reliably without Credential Manager auto-cancellation.
 */
@Suppress("DEPRECATION")
object GoogleAuthHelper {

    private const val TAG = "GoogleAuthHelper"

    /**
     * Reads `R.string.default_web_client_id` generated from `app/google-services.json` (`client_type: 3`).
     */
    fun resolveWebClientId(context: Context): Result<String> {
        val raw = runCatching { context.getString(R.string.default_web_client_id).trim() }
            .getOrElse { err ->
                return Result.failure(
                    IllegalStateException(
                        "[Konfigurasi Client ID] Resource R.string.default_web_client_id tidak ditemukan " +
                            "(${err.javaClass.simpleName}). Pastikan app/google-services.json memiliki OAuth Web Client (client_type: 3)."
                    )
                )
            }
        if (raw.isBlank() || !raw.contains(".")) {
            return Result.failure(
                IllegalStateException(
                    "[Konfigurasi Client ID] Nilai R.string.default_web_client_id kosong atau tidak valid. " +
                        "Pastikan app/google-services.json sinkron dengan Firebase Console (client_type: 3)."
                )
            )
        }
        return Result.success(raw)
    }

    private fun buildGoogleSignInOptions(webClientId: String): GoogleSignInOptions =
        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .build()

    private suspend fun exchangeIdTokenWithFirebase(idToken: String): GoogleSignInOutcome {
        if (idToken.isBlank()) {
            return GoogleSignInOutcome.Error(
                "[ID Token Kosong] Google tidak mengembalikan ID Token.\n\n" +
                    "Kemungkinan penyebab: default_web_client_id (client_type 3) di app/google-services.json " +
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
                    "Periksa pengaturan Firebase Authentication dan pastikan metode masuk Google aktif."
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

    /**
     * Primary interactive Google Sign-In intent built with `GoogleSignIn.getClient`
     * (`DEFAULT_SIGN_IN` + `requestIdToken(webClientId)` + `requestEmail()`).
     * Signs out any stale Play Services account cache first so the account picker always displays.
     */
    suspend fun prepareGoogleSignInIntent(context: Context): Result<Intent> {
        val activityContext = context.findActivity() ?: context
        val webClientId = resolveWebClientId(activityContext).getOrElse { err ->
            return Result.failure(err)
        }
        return runCatching {
            val client = GoogleSignIn.getClient(activityContext, buildGoogleSignInOptions(webClientId))
            runCatching { client.signOut().await() }
            client.signInIntent
        }
    }

    /**
     * Processes the `ActivityResult` returned by `GoogleSignIn.getClient(...).signInIntent`.
     * Always inspects `GoogleSignIn.getSignedInAccountFromIntent(data)` even when `resultCode != RESULT_OK`
     * and formats `CommonStatusCodes.getStatusCodeString(statusCode)` so the exact failure cause is visible.
     */
    suspend fun handleGoogleSignInResult(
        resultCode: Int,
        data: Intent?
    ): GoogleSignInOutcome {
        val resultCodeLabel = when (resultCode) {
            Activity.RESULT_OK -> "RESULT_OK (-1)"
            Activity.RESULT_CANCELED -> "RESULT_CANCELED (0)"
            else -> "RESULT_CODE ($resultCode)"
        }

        if (data == null && resultCode != Activity.RESULT_OK) {
            val canceledCodeStr = CommonStatusCodes.getStatusCodeString(CommonStatusCodes.CANCELED)
            return GoogleSignInOutcome.Error(
                "[Status: $canceledCodeStr | $resultCodeLabel]\n" +
                    "Dialog Google Sign-In ditutup tanpa data hasil.\n\n" +
                    "Saran: Jika Anda tidak menekan tombol kembali, pastikan Google Play Services aktif " +
                    "dan ada akun Google yang masuk di Pengaturan HP."
            )
        }

        return try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            val account = task.getResult(ApiException::class.java)
            if (resultCode != Activity.RESULT_OK && account == null) {
                val canceledCodeStr = CommonStatusCodes.getStatusCodeString(CommonStatusCodes.CANCELED)
                return GoogleSignInOutcome.Error(
                    "[Status: $canceledCodeStr | $resultCodeLabel]\n" +
                        "Login Google tidak selesai (akun tidak diterima)."
                )
            }

            val idToken = account?.idToken.orEmpty()
            if (idToken.isBlank()) {
                GoogleSignInOutcome.Error(
                    "[GoogleSignIn — ID Token Kosong | $resultCodeLabel]\n" +
                        "Akun Google dipilih (${account?.email ?: "-"}), tetapi ID Token kosong.\n\n" +
                        "Saran: Pastikan R.string.default_web_client_id di app/google-services.json " +
                        "adalah OAuth Web Client ID (client_type: 3) yang benar."
                )
            } else {
                exchangeIdTokenWithFirebase(idToken)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            val statusCode = e.statusCode
            val commonStatusStr = CommonStatusCodes.getStatusCodeString(statusCode)
            val signInStatusStr = GoogleSignInStatusCodes.getStatusCodeString(statusCode)
                .takeIf { !it.startsWith("unknown status code") && it != commonStatusStr }
            val statusLabel = if (signInStatusStr != null) {
                "$commonStatusStr / $signInStatusStr"
            } else {
                commonStatusStr
            }

            Log.e(TAG, "GoogleSignIn ApiException code=$statusCode ($statusLabel) result=$resultCodeLabel: ${e.message}", e)

            val guidance = when (statusCode) {
                CommonStatusCodes.DEVELOPER_ERROR ->
                    "Sidik jari SHA-1 APK ini belum terdaftar di proyek Firebase gen-lang-client-0676480047 " +
                        "untuk package com.aistudio.lapakkita.rfldev (SHA-1 build ini: " +
                        "CB:BB:7F:89:88:C4:1F:26:66:CE:87:4C:A0:56:AE:93:21:45:19:F0).\n\n" +
                        "Penyebab saat ini: Proyek Google Cloud telah mencapai batas maksimal OAuth 2.0 Client ID. " +
                        "Hapus OAuth Client ID Android lama yang tidak terpakai di console.cloud.google.com/apis/credentials?project=gen-lang-client-0676480047, " +
                        "lalu daftarkan SHA-1 di atas. Sementara itu Anda bisa masuk menggunakan Email & Password di bawah."
                GoogleSignInStatusCodes.SIGN_IN_FAILED ->
                    "Konfigurasi OAuth Google Sign-In gagal diverifikasi. Pastikan SHA-1 terdaftar di Firebase Console, " +
                        "Support Email / OAuth Consent Screen sudah diisi, dan Google Play Services diperbarui."
                GoogleSignInStatusCodes.SIGN_IN_CANCELLED,
                CommonStatusCodes.CANCELED ->
                    "Pemilihan akun Google dibatalkan. Ketuk tombol masuk lagi untuk memilih akun Google Anda."
                GoogleSignInStatusCodes.SIGN_IN_CURRENTLY_IN_PROGRESS ->
                    "Proses masuk Google sebelumnya masih berjalan. Tunggu beberapa detik lalu coba lagi."
                CommonStatusCodes.NETWORK_ERROR ->
                    "Koneksi internet bermasalah saat menghubungi Google Play Services. Periksa Wi-Fi / data seluler Anda."
                CommonStatusCodes.INTERNAL_ERROR ->
                    "Terjadi gangguan internal sementara pada Google Play Services. Silakan coba lagi."
                CommonStatusCodes.SERVICE_VERSION_UPDATE_REQUIRED,
                CommonStatusCodes.SERVICE_DISABLED,
                1 ->
                    "Google Play Services pada perangkat perlu diaktifkan atau diperbarui melalui Play Store."
                else ->
                    "Pastikan Google Play Services aktif, koneksi internet lancar, dan SHA-1 APK terdaftar di Firebase Console."
            }

            val detailLine = e.localizedMessage?.takeIf { it.isNotBlank() }?.let { "\nDetail: $it" }.orEmpty()
            GoogleSignInOutcome.Error(
                "[Kode $statusCode — $statusLabel | $resultCodeLabel]$detailLine\n\n$guidance"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected GoogleSignIn result error ($resultCodeLabel)", e)
            GoogleSignInOutcome.Error(
                "[GoogleSignIn — ${e.javaClass.simpleName} | $resultCodeLabel]\n" +
                    "Gagal memproses hasil login Google: ${e.localizedMessage ?: "tanpa detail"}."
            )
        }
    }

    /**
     * Silent auto sign-in used only on startup when `device_registry` detects the same device.
     */
    suspend fun attemptAutoSignIn(context: Context): GoogleSignInOutcome {
        val activityContext = context.findActivity() ?: context
        val webClientId = resolveWebClientId(activityContext).getOrElse { err ->
            return GoogleSignInOutcome.Error(err.message ?: "Konfigurasi Google Sign-In belum tersedia.")
        }

        // First try silent sign-in via GoogleSignIn.getClient
        val silentResult = runCatching {
            val client = GoogleSignIn.getClient(activityContext, buildGoogleSignInOptions(webClientId))
            val account = client.silentSignIn().await()
            account?.idToken.orEmpty()
        }.getOrNull()

        if (!silentResult.isNullOrBlank()) {
            return exchangeIdTokenWithFirebase(silentResult)
        }

        // Fallback silent check via Credential Manager for authorized accounts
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
            GoogleSignInOutcome.Cancelled()
        } catch (e: Exception) {
            Log.w(TAG, "Auto sign-in skipped: ${e.message}")
            GoogleSignInOutcome.Cancelled()
        }
    }

    suspend fun signOut(context: Context) {
        val activityContext = context.findActivity() ?: context
        withContext(NonCancellable) {
            runCatching {
                val webClientId = resolveWebClientId(activityContext).getOrNull()
                if (!webClientId.isNullOrBlank()) {
                    GoogleSignIn.getClient(activityContext, buildGoogleSignInOptions(webClientId)).signOut().await()
                }
            }
            runCatching {
                CredentialManager.create(activityContext).clearCredentialState(ClearCredentialStateRequest())
            }
        }
        Firebase.auth.signOut()
    }
}
