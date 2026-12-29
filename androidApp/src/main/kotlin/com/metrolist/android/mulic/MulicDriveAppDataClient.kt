package com.metrolist.android.mulic

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import com.metrolist.shared.mulic.MulicDriveAppDataFile
import com.metrolist.shared.mulic.MulicDriveRestClient
import com.metrolist.shared.mulic.MulicDriveUnauthorizedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

internal data class DriveSignInSuccess(
    val email: String,
    val account: Account?,
)

internal sealed interface DriveSignInResult {
    data class Success(
        val data: DriveSignInSuccess,
    ) : DriveSignInResult

    data object Cancelled : DriveSignInResult

    data class Failure(
        val message: String,
    ) : DriveSignInResult
}

internal class DriveConsentRequiredException(
    val consentIntent: Intent,
) : IOException("Additional Google Drive consent is required.")

/**
 * Lightweight REST client for Google Drive's hidden `appDataFolder` scope using
 * native Android `play-services-auth` (zero embedded OAuth client secrets).
 */
@Suppress("DEPRECATION")
internal object MulicDriveAppDataClient {
    const val DRIVE_APPDATA_SCOPE = MulicDriveRestClient.DRIVE_APPDATA_SCOPE
    const val PRIMARY_FILE_NAME = MulicDriveRestClient.PRIMARY_STATS_FILE_NAME
    const val SNAPSHOT_PREFIX = MulicDriveRestClient.STATS_SNAPSHOT_PREFIX
    const val MAX_SNAPSHOTS = MulicDriveRestClient.MAX_STATS_SNAPSHOTS
    const val PRIMARY_BACKUP_FILE_NAME = MulicDriveRestClient.PRIMARY_BACKUP_FILE_NAME
    const val PRIMARY_SETTINGS_FILE_NAME = MulicDriveRestClient.PRIMARY_SETTINGS_FILE_NAME
    const val SETTINGS_SNAPSHOT_PREFIX = MulicDriveRestClient.SETTINGS_SNAPSHOT_PREFIX
    const val MAX_SETTINGS_SNAPSHOTS = MulicDriveRestClient.MAX_SETTINGS_SNAPSHOTS

    private fun signInOptions(): GoogleSignInOptions =
        GoogleSignInOptions
            .Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(DRIVE_APPDATA_SCOPE))
            .build()

    fun buildSignInIntent(context: Context): Intent = GoogleSignIn.getClient(context, signInOptions()).signInIntent

    fun prepareFreshSignInIntent(
        context: Context,
        onReady: (Intent) -> Unit,
    ) {
        val signInClient = GoogleSignIn.getClient(context, signInOptions())
        signInClient.signOut().addOnCompleteListener {
            onReady(signInClient.signInIntent)
        }
    }

    fun parseSignInResult(data: Intent?): DriveSignInResult {
        if (data == null) return DriveSignInResult.Cancelled
        return try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            val account = task.getResult(ApiException::class.java)
            val email = account.email?.takeIf(String::isNotBlank)
            if (email == null) {
                DriveSignInResult.Failure("Google account email was empty.")
            } else {
                DriveSignInResult.Success(DriveSignInSuccess(email = email, account = account.account))
            }
        } catch (e: ApiException) {
            when (e.statusCode) {
                GoogleSignInStatusCodes.SIGN_IN_CANCELLED,
                CommonStatusCodes.CANCELED,
                -> DriveSignInResult.Cancelled

                CommonStatusCodes.DEVELOPER_ERROR -> DriveSignInResult.Failure(
                    "Google OAuth config mismatch (DEVELOPER_ERROR). Verify package ID and signing SHA-1.",
                )

                CommonStatusCodes.NETWORK_ERROR -> DriveSignInResult.Failure(
                    "Network error during Google sign-in. Check your connection and try again.",
                )

                else -> DriveSignInResult.Failure("Google sign-in failed (code ${e.statusCode}).")
            }
        } catch (e: Exception) {
            DriveSignInResult.Failure(e.message ?: "Google sign-in failed.")
        }
    }

    fun signOut(context: Context) {
        GoogleSignIn.getClient(context, signInOptions()).signOut()
    }

    private fun resolveAccount(
        context: Context,
        accountOverride: Account? = null,
    ): Account? {
        if (accountOverride != null) return accountOverride
        GoogleSignIn.getLastSignedInAccount(context)?.account?.let { return it }
        return runCatching {
            Tasks.await(GoogleSignIn.getClient(context, signInOptions()).silentSignIn())?.account
        }.getOrNull()
    }

    suspend fun trySilentSignIn(context: Context): DriveSignInSuccess? =
        withContext(Dispatchers.IO) {
            val existing =
                GoogleSignIn.getLastSignedInAccount(context)
                    ?: runCatching { Tasks.await(GoogleSignIn.getClient(context, signInOptions()).silentSignIn()) }.getOrNull()
            val email = existing?.email?.takeIf(String::isNotBlank) ?: return@withContext null
            if (!GoogleSignIn.hasPermissions(existing, Scope(DRIVE_APPDATA_SCOPE))) return@withContext null
            DriveSignInSuccess(email = email, account = existing.account)
        }

    private suspend fun fetchAccessToken(
        context: Context,
        accountOverride: Account? = null,
        forceRefresh: Boolean = false,
    ): String =
        withContext(Dispatchers.IO) {
            val account =
                resolveAccount(context, accountOverride)
                    ?: throw IOException("Google Drive session expired. Please reconnect your account.")
            val scope = "oauth2:$DRIVE_APPDATA_SCOPE"
            try {
                if (forceRefresh) {
                    val previous = runCatching { GoogleAuthUtil.getToken(context, account, scope) }.getOrNull()
                    if (!previous.isNullOrBlank()) {
                        runCatching { GoogleAuthUtil.clearToken(context, previous) }
                    }
                }
                GoogleAuthUtil.getToken(context, account, scope)
            } catch (e: UserRecoverableAuthException) {
                val consentIntent = e.intent
                if (consentIntent != null) {
                    throw DriveConsentRequiredException(consentIntent)
                }
                throw IOException("Google Drive permission required.", e)
            }
        }

    private suspend fun <T> withAuthRetry(
        context: Context,
        accountOverride: Account? = null,
        block: (token: String) -> T,
    ): T {
        val firstToken = fetchAccessToken(context, accountOverride = accountOverride, forceRefresh = false)
        return try {
            block(firstToken)
        } catch (_: MulicDriveUnauthorizedException) {
            val refreshedToken = fetchAccessToken(context, accountOverride = accountOverride, forceRefresh = true)
            block(refreshedToken)
        }
    }

    suspend fun listFiles(
        context: Context,
        accountOverride: Account? = null,
    ): List<MulicDriveAppDataFile> =
        withContext(Dispatchers.IO) {
            withAuthRetry(context, accountOverride) { token ->
                MulicDriveRestClient.listFiles(token)
            }
        }

    suspend fun downloadFileText(
        context: Context,
        fileId: String,
        accountOverride: Account? = null,
    ): String =
        withContext(Dispatchers.IO) {
            withAuthRetry(context, accountOverride) { token ->
                MulicDriveRestClient.downloadFileText(token, fileId)
            }
        }

    suspend fun uploadFileText(
        context: Context,
        existingFileId: String?,
        name: String,
        jsonContent: String,
        accountOverride: Account? = null,
    ): MulicDriveAppDataFile =
        withContext(Dispatchers.IO) {
            withAuthRetry(context, accountOverride) { token ->
                MulicDriveRestClient.uploadFileText(token, existingFileId, name, jsonContent)
            }
        }

    suspend fun downloadFileToFile(
        context: Context,
        fileId: String,
        destination: File,
        accountOverride: Account? = null,
    ) = withContext(Dispatchers.IO) {
        withAuthRetry(context, accountOverride) { token ->
            MulicDriveRestClient.downloadFileToFile(token, fileId, destination)
        }
    }

    suspend fun uploadFile(
        context: Context,
        existingFileId: String?,
        name: String,
        mimeType: String,
        source: File,
        accountOverride: Account? = null,
    ): MulicDriveAppDataFile =
        withContext(Dispatchers.IO) {
            withAuthRetry(context, accountOverride) { token ->
                MulicDriveRestClient.uploadFile(token, existingFileId, name, mimeType, source)
            }
        }

    suspend fun deleteFile(
        context: Context,
        fileId: String,
        accountOverride: Account? = null,
    ) = withContext(Dispatchers.IO) {
        withAuthRetry(context, accountOverride) { token ->
            MulicDriveRestClient.deleteFile(token, fileId)
        }
    }
}
