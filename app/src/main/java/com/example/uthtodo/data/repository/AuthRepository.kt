package com.example.uthtodo.data.repository

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import java.io.IOException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.tasks.await

/**
 * OOP Data class representing authenticated user data.
 */
data class AuthUser(
    val uid: String,
    val displayName: String?,
    val email: String?,
    val photoUrl: String?,
    val isAnonymous: Boolean = false
)

/**
 * Extension property to format user display name initials consistently.
 */
val AuthUser?.initials: String
    get() {
        if (this == null || this.isAnonymous) return "UTH"
        val name = this.displayName
        if (name.isNullOrBlank()) return "UTH"
        return name.split(" ")
            .mapNotNull { it.firstOrNull()?.toString() }
            .takeLast(2)
            .joinToString("")
            .uppercase()
            .ifEmpty { name.take(2).uppercase() }
    }

/**
 * OOP Interface contract for Authentication Repository.
 */
interface AuthRepository {
    val currentUserFlow: Flow<AuthUser?>
    fun getCurrentUser(): AuthUser?
    suspend fun signInWithGoogle(context: Context): Result<AuthUser>
    suspend fun signInAnonymously(): Result<AuthUser>
    fun signOut()
}

/**
 * Concrete OOP Implementation using Firebase Authentication & Android Credential Manager API.
 */
class FirebaseAuthRepositoryImpl(
    private val firebaseAuth: FirebaseAuth = FirebaseAuth.getInstance(),
    context: Context? = null
) : AuthRepository {

    private val prefs = context?.applicationContext?.getSharedPreferences(AUTH_PREFS, Context.MODE_PRIVATE)

    init {
        if (prefs != null && firebaseAuth.currentUser == null) {
            offlineGuestFlow.value = prefs.getBoolean(KEY_OFFLINE_GUEST, false)
        }
    }

    private val firebaseUserFlow: Flow<AuthUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            val user = auth.currentUser
            trySend(user?.let {
                AuthUser(
                    uid = it.uid,
                    displayName = it.displayName,
                    email = it.email,
                    photoUrl = it.photoUrl?.toString(),
                    isAnonymous = it.isAnonymous
                )
            })
        }
        firebaseAuth.addAuthStateListener(listener)
        awaitClose { firebaseAuth.removeAuthStateListener(listener) }
    }

    override val currentUserFlow: Flow<AuthUser?> = combine(
        firebaseUserFlow,
        offlineGuestFlow
    ) { firebaseUser, isOfflineGuest ->
        firebaseUser ?: if (isOfflineGuest) OFFLINE_GUEST_USER else null
    }

    override fun getCurrentUser(): AuthUser? {
        val user = firebaseAuth.currentUser
        if (user != null) {
            return AuthUser(
                uid = user.uid,
                displayName = user.displayName,
                email = user.email,
                photoUrl = user.photoUrl?.toString(),
                isAnonymous = user.isAnonymous
            )
        }
        val persistedGuest = prefs?.getBoolean(KEY_OFFLINE_GUEST, false) ?: offlineGuestFlow.value
        return if (persistedGuest) OFFLINE_GUEST_USER else null
    }

    override suspend fun signInAnonymously(): Result<AuthUser> {
        return try {
            val authResult = firebaseAuth.signInAnonymously().await()
            val user = authResult.user ?: throw IllegalStateException("Không thể tạo tài khoản ẩn danh từ Firebase")
            setOfflineGuest(false)
            Result.success(
                AuthUser(
                    uid = user.uid,
                    displayName = user.displayName,
                    email = user.email,
                    photoUrl = user.photoUrl?.toString(),
                    isAnonymous = user.isAnonymous
                )
            )
        } catch (e: Exception) {
            if (isNetworkError(e)) {
                setOfflineGuest(true)
                Result.success(OFFLINE_GUEST_USER)
            } else {
                Result.failure(e)
            }
        }
    }

    override suspend fun signInWithGoogle(context: Context): Result<AuthUser> {
        return runCatching {
            val webClientId = try {
                context.getString(com.example.uthtodo.R.string.default_web_client_id)
            } catch (_: Exception) {
                ""
            }

            if (webClientId.isEmpty()) {
                throw IllegalStateException("Vui lòng cấu hình google-services.json chứa Web Client ID trong thư mục app/")
            }

            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(false)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val credentialManager = CredentialManager.create(context)
            val result = try {
                credentialManager.getCredential(context = context, request = request)
            } catch (_: NoCredentialException) {
                throw IllegalStateException("Không tìm thấy thông tin xác thực Google. Đảm bảo thiết bị đã có tài khoản Google và SHA-1 của keystore Release đã được thêm trên Firebase Console.")
            } catch (_: GetCredentialCancellationException) {
                throw IllegalStateException("Bạn đã hủy thao tác đăng nhập.")
            } catch (e: GetCredentialException) {
                throw IllegalStateException("Lỗi Credential Manager: ${e.localizedMessage}")
            }

            val credential = result.credential
            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val idToken = googleIdTokenCredential.idToken
                val authCredential = GoogleAuthProvider.getCredential(idToken, null)
                val authResult = firebaseAuth.signInWithCredential(authCredential).await()

                val user = authResult.user ?: throw IllegalStateException("Không thể lấy thông tin người dùng từ Firebase")
                setOfflineGuest(false)
                AuthUser(
                    uid = user.uid,
                    displayName = user.displayName,
                    email = user.email,
                    photoUrl = user.photoUrl?.toString()
                )
            } else {
                throw IllegalStateException("Loại thông tin xác thực không hợp lệ")
            }
        }
    }

    override fun signOut() {
        setOfflineGuest(false)
        firebaseAuth.signOut()
    }

    private fun setOfflineGuest(enabled: Boolean) {
        prefs?.edit()?.putBoolean(KEY_OFFLINE_GUEST, enabled)?.apply()
        offlineGuestFlow.value = enabled
    }

    private fun isNetworkError(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (current is FirebaseNetworkException || current is IOException) return true
            current = current.cause
        }
        return false
    }

    companion object {
        private const val AUTH_PREFS = "uth_todo_auth"
        private const val KEY_OFFLINE_GUEST = "key_offline_guest"
        private val offlineGuestFlow = MutableStateFlow(false)
        val OFFLINE_GUEST_USER = AuthUser(
            uid = "guest_user",
            displayName = null,
            email = null,
            photoUrl = null,
            isAnonymous = true
        )
    }
}
