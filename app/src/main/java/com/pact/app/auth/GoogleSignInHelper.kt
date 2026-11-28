package com.pact.app.auth

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.pact.app.BuildConfig

object GoogleSignInHelper {
    /** Shows Google's account chooser and returns a Google ID token. */
    suspend fun getIdToken(activity: Activity): Result<String> {
        if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) {
            return Result.failure(Exception("Google sign-in is not configured in this build. See the README (\"Optional: cloud accounts\")."))
        }
        return try {
            val option = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(BuildConfig.GOOGLE_WEB_CLIENT_ID)
                .setAutoSelectEnabled(false)
                .build()
            val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
            val result = CredentialManager.create(activity).getCredential(activity, request)
            val cred = result.credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                Result.success(GoogleIdTokenCredential.createFrom(cred.data).idToken)
            } else Result.failure(Exception("Unexpected credential type from Google."))
        } catch (e: GetCredentialCancellationException) {
            Result.failure(Exception("Google sign-in was cancelled."))
        } catch (e: GetCredentialException) {
            Result.failure(Exception("Google sign-in failed: ${e.message ?: e.type}"))
        } catch (e: Exception) {
            Result.failure(Exception("Google sign-in failed: ${e.message}"))
        }
    }
}
