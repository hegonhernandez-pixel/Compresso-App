package com.example.auth

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.data.remote.CloudStoryRepository
import com.example.domain.model.PersistenceMode
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "AuthSessionManager"

sealed interface AuthSessionState {
    data object Loading : AuthSessionState
    data object Welcome : AuthSessionState
    data object LocalOnly : AuthSessionState
    data class SignedInGoogle(
        val uid: String,
        val displayName: String?,
        val photoUrl: String?
    ) : AuthSessionState
}

class AuthSessionManager(
    private val appContext: Context,
    private val cloudRepository: CloudStoryRepository
) {
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    private val credentialManager: CredentialManager = CredentialManager.create(appContext)

    private val _sessionState = MutableStateFlow<AuthSessionState>(
        auth.currentUser?.let {
            AuthSessionState.SignedInGoogle(
                uid = it.uid,
                displayName = it.displayName,
                photoUrl = it.photoUrl?.toString()
            )
        } ?: AuthSessionState.Loading
    )
    val sessionState: StateFlow<AuthSessionState> = _sessionState.asStateFlow()

    val currentUidOrNull: String?
        get() = auth.currentUser?.uid?.takeIf { it.isNotBlank() }

    suspend fun attemptAutoSignIn(activityContext: Context) {
        val existing = auth.currentUser
        if (existing != null && existing.uid.isNotBlank()) {
            _sessionState.value = AuthSessionState.SignedInGoogle(
                uid = existing.uid,
                displayName = existing.displayName,
                photoUrl = existing.photoUrl?.toString()
            )
            cloudRepository.upsertUserProfile(existing, PersistenceMode.GOOGLE_CLOUD)
            return
        }

        // Only run silent check when in Loading state
        if (_sessionState.value !is AuthSessionState.Loading) return

        val webClientId = appContext.getString(R.string.default_web_client_id)
        if (webClientId.isBlank()) {
            _sessionState.value = AuthSessionState.Welcome
            return
        }

        try {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(true)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val response = credentialManager.getCredential(
                context = activityContext,
                request = request
            )
            handleCredentialResponse(response.credential)
        } catch (e: CancellationException) {
            throw e
        } catch (_: NoCredentialException) {
            _sessionState.value = AuthSessionState.Welcome
        } catch (_: GetCredentialCancellationException) {
            _sessionState.value = AuthSessionState.Welcome
        } catch (e: GetCredentialException) {
            Log.d(TAG, "Silent Credential Manager check skipped: ${e.message}")
            _sessionState.value = AuthSessionState.Welcome
        } catch (e: Exception) {
            Log.w(TAG, "Auto sign-in error", e)
            _sessionState.value = AuthSessionState.Welcome
        }
    }

    suspend fun signInWithGoogle(activityContext: Context): Result<Unit> {
        val webClientId = appContext.getString(R.string.default_web_client_id)
        if (webClientId.isBlank()) {
            return Result.failure(IllegalStateException("Falta configuración de Google Sign-In en google-services.json."))
        }

        return try {
            val signInOption = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()

            val response = credentialManager.getCredential(
                context = activityContext,
                request = request
            )
            handleCredentialResponse(response.credential)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Result.failure(IllegalStateException("Inicio de sesión cancelado por el usuario."))
        } catch (e: GetCredentialException) {
            Log.e(TAG, "Google Credential error", e)
            Result.failure(IllegalStateException("No se pudo iniciar sesión con Google en este dispositivo."))
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected sign-in error", e)
            Result.failure(e)
        }
    }

    private suspend fun handleCredentialResponse(credential: androidx.credentials.Credential) {
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
            val authResult = auth.signInWithCredential(firebaseCred).await()
            val user = authResult.user
                ?: throw IllegalStateException("No se obtuvo sesión de usuario de Firebase.")

            _sessionState.value = AuthSessionState.SignedInGoogle(
                uid = user.uid,
                displayName = user.displayName,
                photoUrl = user.photoUrl?.toString()
            )
            cloudRepository.upsertUserProfile(user, PersistenceMode.GOOGLE_CLOUD)
        } else {
            throw IllegalStateException("Tipo de credencial incompatible.")
        }
    }

    fun continueInLocalMode() {
        _sessionState.value = AuthSessionState.LocalOnly
    }

    fun returnToWelcome() {
        _sessionState.value = AuthSessionState.Welcome
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            runCatching {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            }
            runCatching {
                auth.signOut()
            }
            _sessionState.value = AuthSessionState.Welcome
        }
    }
}
