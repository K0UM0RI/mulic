package com.metrolist.shared.mulic

import com.metrolist.shared.network.sharedOkHttpClient
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException

data class MulicDriveAppDataFile(
    val id: String,
    val name: String,
    val modifiedTime: String?,
    val sizeBytes: Long? = null,
)

class MulicDriveUnauthorizedException : IOException("Drive token expired")

@Serializable
private data class MulicDriveFileListResponse(
    val files: List<MulicDriveFileDto> = emptyList(),
)

@Serializable
private data class MulicDriveFileDto(
    val id: String,
    val name: String,
    val modifiedTime: String? = null,
    val size: String? = null,
)

@Serializable
private data class MulicGoogleUserInfoDto(
    val email: String? = null,
)

/**
 * Shared REST client for Google Drive's hidden `appDataFolder` scope.
 * Platform callers supply a valid OAuth bearer token and retry on [MulicDriveUnauthorizedException].
 */
object MulicDriveRestClient {
    const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    const val PRIMARY_STATS_FILE_NAME = "mulic_stats_v1.json"
    const val STATS_SNAPSHOT_PREFIX = "mulic_stats_snapshot_"
    const val MAX_STATS_SNAPSHOTS = 5
    const val PRIMARY_BACKUP_FILE_NAME = "mulic_backup_latest.zip"
    const val PRIMARY_SETTINGS_FILE_NAME = "mulic_settings_sync_v1.json"
    const val SETTINGS_SNAPSHOT_PREFIX = "mulic_settings_snapshot_"
    const val MAX_SETTINGS_SNAPSHOTS = 3

    private const val FILES_ENDPOINT = "https://www.googleapis.com/drive/v3/files"
    private const val UPLOAD_ENDPOINT = "https://www.googleapis.com/upload/drive/v3/files"
    private const val USER_INFO_ENDPOINT = "https://www.googleapis.com/oauth2/v2/userinfo"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    private val client by lazy { sharedOkHttpClient.newBuilder().build() }

    fun sortOldestFirst(files: List<MulicDriveAppDataFile>): List<MulicDriveAppDataFile> =
        files.sortedWith(compareBy<MulicDriveAppDataFile> { it.modifiedTime.orEmpty() }.thenBy { it.id })

    fun listFiles(accessToken: String): List<MulicDriveAppDataFile> {
        val url =
            "$FILES_ENDPOINT?spaces=appDataFolder&pageSize=100" +
                "&fields=files(id,name,modifiedTime,size)&orderBy=modifiedTime%20desc"
        val request =
            Request
                .Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
        client.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (response.code == 401) throw MulicDriveUnauthorizedException()
            if (!response.isSuccessful) throw IOException("Drive list failed (${response.code})")
            val parsed = json.decodeFromString<MulicDriveFileListResponse>(body)
            return parsed.files.map { dto ->
                MulicDriveAppDataFile(
                    id = dto.id,
                    name = dto.name,
                    modifiedTime = dto.modifiedTime,
                    sizeBytes = dto.size?.toLongOrNull(),
                )
            }
        }
    }

    fun downloadFileText(
        accessToken: String,
        fileId: String,
    ): String {
        val request =
            Request
                .Builder()
                .url("$FILES_ENDPOINT/$fileId?alt=media")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
        client.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (response.code == 401) throw MulicDriveUnauthorizedException()
            if (!response.isSuccessful) throw IOException("Drive download failed (${response.code})")
            return body
        }
    }

    fun uploadFileText(
        accessToken: String,
        existingFileId: String?,
        name: String,
        jsonContent: String,
    ): MulicDriveAppDataFile {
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
                    .url("$UPLOAD_ENDPOINT?uploadType=multipart&fields=id,name,modifiedTime,size")
                    .header("Authorization", "Bearer $accessToken")
                    .post(multipartBody)
                    .build()
            } else {
                Request
                    .Builder()
                    .url("$UPLOAD_ENDPOINT/$existingFileId?uploadType=media&fields=id,name,modifiedTime,size")
                    .header("Authorization", "Bearer $accessToken")
                    .patch(jsonContent.toRequestBody(jsonMediaType))
                    .build()
            }
        client.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (response.code == 401) throw MulicDriveUnauthorizedException()
            if (!response.isSuccessful) throw IOException("Drive upload failed (${response.code})")
            val dto = json.decodeFromString<MulicDriveFileDto>(body)
            return MulicDriveAppDataFile(
                id = dto.id,
                name = dto.name,
                modifiedTime = dto.modifiedTime,
                sizeBytes = dto.size?.toLongOrNull(),
            )
        }
    }

    fun downloadFileToFile(
        accessToken: String,
        fileId: String,
        destination: File,
    ) {
        destination.parentFile?.mkdirs()
        val request =
            Request
                .Builder()
                .url("$FILES_ENDPOINT/$fileId?alt=media")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 401) throw MulicDriveUnauthorizedException()
            if (!response.isSuccessful) throw IOException("Drive backup download failed (${response.code})")
            response.body.byteStream().buffered().use { input ->
                destination.outputStream().buffered().use { output ->
                    input.copyTo(output)
                }
            }
        }
    }

    fun uploadFile(
        accessToken: String,
        existingFileId: String?,
        name: String,
        mimeType: String,
        source: File,
    ): MulicDriveAppDataFile {
        val fileMediaType = mimeType.toMediaType()
        val request =
            if (existingFileId == null) {
                val metadataJson =
                    """{"name":"$name","parents":["appDataFolder"],"mimeType":"$mimeType"}"""
                val multipartBody =
                    MultipartBody
                        .Builder()
                        .setType("multipart/related".toMediaType())
                        .addPart(metadataJson.toRequestBody(jsonMediaType))
                        .addPart(source.asRequestBody(fileMediaType))
                        .build()
                Request
                    .Builder()
                    .url("$UPLOAD_ENDPOINT?uploadType=multipart&fields=id,name,modifiedTime,size")
                    .header("Authorization", "Bearer $accessToken")
                    .post(multipartBody)
                    .build()
            } else {
                Request
                    .Builder()
                    .url("$UPLOAD_ENDPOINT/$existingFileId?uploadType=media&fields=id,name,modifiedTime,size")
                    .header("Authorization", "Bearer $accessToken")
                    .patch(source.asRequestBody(fileMediaType))
                    .build()
            }
        client.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (response.code == 401) throw MulicDriveUnauthorizedException()
            if (!response.isSuccessful) throw IOException("Drive backup upload failed (${response.code})")
            val dto = json.decodeFromString<MulicDriveFileDto>(body)
            return MulicDriveAppDataFile(
                id = dto.id,
                name = dto.name,
                modifiedTime = dto.modifiedTime,
                sizeBytes = dto.size?.toLongOrNull(),
            )
        }
    }

    fun deleteFile(
        accessToken: String,
        fileId: String,
    ) {
        val request =
            Request
                .Builder()
                .url("$FILES_ENDPOINT/$fileId")
                .header("Authorization", "Bearer $accessToken")
                .delete()
                .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 401) throw MulicDriveUnauthorizedException()
            if (!response.isSuccessful && response.code != 404) {
                throw IOException("Drive delete failed (${response.code})")
            }
        }
    }

    fun fetchUserEmail(accessToken: String): String {
        val request =
            Request
                .Builder()
                .url(USER_INFO_ENDPOINT)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
        client.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (response.code == 401) throw MulicDriveUnauthorizedException()
            if (!response.isSuccessful) throw IOException("Google user info lookup failed (${response.code})")
            val email = json.decodeFromString<MulicGoogleUserInfoDto>(body).email?.takeIf(String::isNotBlank)
            return email ?: throw IOException("Google account email was empty.")
        }
    }
}
