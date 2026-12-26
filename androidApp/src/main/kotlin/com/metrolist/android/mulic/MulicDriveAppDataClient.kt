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
import com.metrolist.shared.network.sharedOkHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

internal data class DriveAppDataFile(
    val id: String,
    val name: String,
    val modifiedTime: String?,
)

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

@Serializable
private data class DriveFileListResponse(
    val files: List<DriveFileDto> = emptyList(),
)

@Serializable
private data class DriveFileDto(
    val id: String,
    val name: String,
    val modifiedTime: String? = null,
)

/**
 * Lightweight REST client for Google Drive's hidden `appDataFolder` scope using
 * native Android `play-services-auth` (zero embedded OAuth client secrets).
 */
@Suppress("DEPRECATION")
internal object MulicDriveAppDataClient {
    const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    const val PRIMARY_FILE_NAME = "mulic_stats_v1.json"
    const val SNAPSHOT_PREFIX = "mulic_stats_snapshot_"
    const val MAX_SNAPSHOTS = 5

    private const val FILES_ENDPOINT = "https://www.googleapis.com/drive/v3/files"
    private const val UPLOAD_ENDPOINT = "https://www.googleapis.com/upload/drive/v3/files"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    private val client by lazy { sharedOkHttpClient.newBuilder().build() }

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
        } catch (_: UnauthorizedDriveException) {
            val refreshedToken = fetchAccessToken(context, accountOverride = accountOverride, forceRefresh = true)
            block(refreshedToken)
        }
    }

    suspend fun listFiles(
        context: Context,
        accountOverride: Account? = null,
    ): List<DriveAppDataFile> =
        withContext(Dispatchers.IO) {
            withAuthRetry(context, accountOverride) { token ->
                val url =
                    "$FILES_ENDPOINT?spaces=appDataFolder&pageSize=100" +
                        "&fields=files(id,name,modifiedTime)&orderBy=modifiedTime%20desc"
                val request =
                    Request
                        .Builder()
                        .url(url)
                        .header("Authorization", "Bearer $token")
                        .get()
                        .build()
                client.newCall(request).execute().use { response ->
                    val body = response.body.string()
                    if (response.code == 401) throw UnauthorizedDriveException()
                    if (!response.isSuccessful) throw IOException("Drive list failed (${response.code})")
                    val parsed = json.decodeFromString<DriveFileListResponse>(body)
                    parsed.files.map { DriveAppDataFile(it.id, it.name, it.modifiedTime) }
                }
            }
        }

    suspend fun downloadFileText(
        context: Context,
        fileId: String,
        accountOverride: Account? = null,
    ): String =
        withContext(Dispatchers.IO) {
            withAuthRetry(context, accountOverride) { token ->
                val request =
                    Request
                        .Builder()
                        .url("$FILES_ENDPOINT/$fileId?alt=media")
                        .header("Authorization", "Bearer $token")
                        .get()
                        .build()
                client.newCall(request).execute().use { response ->
                    val body = response.body.string()
                    if (response.code == 401) throw UnauthorizedDriveException()
                    if (!response.isSuccessful) throw IOException("Drive download failed (${response.code})")
                    body
                }
            }
        }

    suspend fun uploadFileText(
        context: Context,
        existingFileId: String?,
        name: String,
        jsonContent: String,
        accountOverride: Account? = null,
    ): DriveAppDataFile =
        withContext(Dispatchers.IO) {
            withAuthRetry(context, accountOverride) { token ->
                val request =
                    if (existingFileId == null) {
                        val metadataJson =
                            """{"name":"$name","parents":["appDataFolder"],"mimeType":"application/json"}"""
                        val multipartBody =
                            MultipartBody
                                .Builder()
                                .setType("multipart/related".toMediaType())
                                .addPart(metadataJson.toRequestBody(jsonMediaType))
                                .addPart(jsonContent.toRequestBody(jsonMediaType))
                                .build()
                        Request
                            .Builder()
                            .url("$UPLOAD_ENDPOINT?uploadType=multipart&fields=id,name,modifiedTime")
                            .header("Authorization", "Bearer $token")
                            .post(multipartBody)
                            .build()
                    } else {
                        Request
                            .Builder()
                            .url("$UPLOAD_ENDPOINT/$existingFileId?uploadType=media&fields=id,name,modifiedTime")
                            .header("Authorization", "Bearer $token")
                            .patch(jsonContent.toRequestBody(jsonMediaType))
                            .build()
                    }
                client.newCall(request).execute().use { response ->
                    val body = response.body.string()
                    if (response.code == 401) throw UnauthorizedDriveException()
                    if (!response.isSuccessful) throw IOException("Drive upload failed (${response.code})")
                    val dto = json.decodeFromString<DriveFileDto>(body)
                    DriveAppDataFile(dto.id, dto.name, dto.modifiedTime)
                }
            }
        }

    suspend fun deleteFile(
        context: Context,
        fileId: String,
        accountOverride: Account? = null,
    ) = withContext(Dispatchers.IO) {
        withAuthRetry(context, accountOverride) { token ->
            val request =
                Request
                    .Builder()
                    .url("$FILES_ENDPOINT/$fileId")
                    .header("Authorization", "Bearer $token")
                    .delete()
                    .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401) throw UnauthorizedDriveException()
                if (!response.isSuccessful && response.code != 404) {
                    throw IOException("Drive delete failed (${response.code})")
                }
            }
        }
    }

    private class UnauthorizedDriveException : IOException("Drive token expired")
}
