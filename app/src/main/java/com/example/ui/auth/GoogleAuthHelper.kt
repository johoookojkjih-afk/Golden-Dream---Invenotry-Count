package com.example.ui.auth

import android.app.Activity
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
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope,
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = resolveDefaultWebClientId(context) ?: run {
        onUnauthenticated()
        return
    }

    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val result = credentialManager.getCredential(context, request)
            val credential = result.credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val authCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
                Firebase.auth.signInWithCredential(authCredential).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
) {
    val clientId = resolveDefaultWebClientId(context) ?: run {
        onAuthError(
            "Google Sign-In configuration missing (default_web_client_id). Check google-services.json and add the release keystore SHA-1 fingerprint in Firebase Console."
        )
        return
    }

    val activity = context as? Activity
    if (activity == null) {
        onAuthError("Sign-in requires an active screen context.")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val result = credentialManager.getCredential(activity, request)
            val credential = result.credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val authCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
                Firebase.auth.signInWithCredential(authCredential).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type received.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            val hasApiOrShaConfigFailure = findApiException(e) != null || looksLikeShaOrConfigError(e.message)
            if (hasApiOrShaConfigFailure) {
                onAuthError(formatGoogleSignInError(e))
            } else {
                onAuthCancelled()
            }
        } catch (e: ApiException) {
            Log.e("Auth", "Google Sign-In ApiException (code=${e.statusCode})", e)
            onAuthError(formatGoogleSignInError(e))
        } catch (e: GetCredentialException) {
            Log.e("Auth", "Google Sign-In GetCredentialException", e)
            onAuthError(formatGoogleSignInError(e))
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(formatGoogleSignInError(e))
        }
    }
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {},
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

internal fun findApiException(error: Throwable): ApiException? =
    generateSequence(error) { it.cause }
        .filterIsInstance<ApiException>()
        .firstOrNull()

internal fun looksLikeShaOrConfigError(rawMessage: String?): Boolean {
    val msg = rawMessage?.lowercase().orEmpty()
    if (msg.isBlank()) return false
    return "developer console" in msg ||
        "developer_error" in msg ||
        "28444" in msg ||
        "sha-1" in msg ||
        "sha1" in msg ||
        "apiexception: 10" in msg ||
        "apiexception: 16" in msg ||
        "signature" in msg ||
        "12500" in msg
}

internal fun formatGoogleSignInError(error: Throwable): String {
    val apiEx = findApiException(error)
    if (apiEx != null) {
        return when (apiEx.statusCode) {
            CommonStatusCodes.NETWORK_ERROR ->
                "Network error during Google Sign-In (code ${apiEx.statusCode}). Check your internet connection and try again."
            CommonStatusCodes.DEVELOPER_ERROR, 16, 12500 ->
                "Google Sign-In blocked (ApiException ${apiEx.statusCode}). Please ask your admin to add this Release APK keystore's SHA-1 fingerprint in Firebase Console → Project Settings → Android App."
            else ->
                "Google Sign-In failed (ApiException ${apiEx.statusCode}). If running a Release APK or Firebase App Distribution build, please add the release keystore's SHA-1 fingerprint in Firebase Console and retry."
        }
    }
    if (error is NoCredentialException) {
        return "No Google account credential is available on this device. Add a Google account in Settings, or remind your admin to register the release keystore's SHA-1 fingerprint in Firebase Console."
    }
    if (looksLikeShaOrConfigError(error.message)) {
        return "Google Sign-In configuration mismatch. Please remind your admin to add the release keystore's SHA-1 fingerprint in Firebase Console → Project Settings → Your Apps."
    }
    return error.localizedMessage?.takeIf { it.isNotBlank() } ?: "Google Sign-In failed. Please try again."
}

private fun resolveDefaultWebClientId(context: Context): String? =
    runCatching { context.getString(R.string.default_web_client_id) }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }
