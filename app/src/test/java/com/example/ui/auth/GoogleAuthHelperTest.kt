package com.example.ui.auth

import androidx.credentials.exceptions.NoCredentialException
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleAuthHelperTest {

    @Test
    fun formatGoogleSignInError_developerErrorApiException_remindsAdminAboutReleaseSha1() {
        val apiException = ApiException(Status(CommonStatusCodes.DEVELOPER_ERROR, "Developer error"))
        val wrapped = IllegalStateException("Auth failed", apiException)

        val message = formatGoogleSignInError(wrapped)
        assertTrue(message.contains("ApiException 10"))
        assertTrue(message.contains("SHA-1"))
        assertTrue(message.contains("Firebase Console"))
    }

    @Test
    fun formatGoogleSignInError_networkErrorApiException_reportsNetworkIssue() {
        val apiException = ApiException(Status(CommonStatusCodes.NETWORK_ERROR, "Network error"))

        val message = formatGoogleSignInError(apiException)
        assertTrue(message.contains("Network error"))
        assertTrue(message.contains("7"))
    }

    @Test
    fun formatGoogleSignInError_noCredential_mentionsGoogleAccountAndReleaseSha1() {
        val message = formatGoogleSignInError(NoCredentialException("No credentials available"))
        assertTrue(message.contains("Google account"))
        assertTrue(message.contains("SHA-1"))
    }

    @Test
    fun looksLikeShaOrConfigError_detectsDeveloperAndSignatureSignals() {
        assertTrue(looksLikeShaOrConfigError("[28444] Developer console is not set up correctly."))
        assertTrue(looksLikeShaOrConfigError("ApiException: 10"))
        assertFalse(looksLikeShaOrConfigError("User dismissed the dialog"))
    }
}
