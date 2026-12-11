package com.rudra.rudrastudio.data

import android.content.Context
import android.net.Uri
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.rudra.rudrastudio.model.DriveFileItem
import com.rudra.rudrastudio.model.StudioProject
import com.rudra.rudrastudio.model.VideoClip
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Pure Native Google Drive REST API v3 Client (Zero Termux, Zero Internal Storage File Manager!):
 * - Signs in via native Android Google Sign-In with Drive scope
 * - Browses live Google Drive folders & files directly (Telegram Raw, In Progress, Rudra studio new, YouTube video, My Drive)
 * - Streams videos directly into Media3 ExoPlayer with Bearer auth header (0 MB permanent phone storage)
 * - Downloads .gstudio.zip into temporary cache only while open, and uploads/deletes directly via Drive v3 API
 */
object NativeGoogleDriveClient {

    private const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive"
    private const val OAUTH_SCOPE = "oauth2:$DRIVE_SCOPE"

    @Volatile
    var latestAccessToken: String? = null
        private set

    fun getSignInClient(context: Context): GoogleSignInClient {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(DRIVE_SCOPE))
            .build()
        return GoogleSignIn.getClient(context, gso)
    }

    fun getSignedInEmail(context: Context): String? {
        val acc = GoogleSignIn.getLastSignedInAccount(context) ?: return null
        return if (GoogleSignIn.hasPermissions(acc, Scope(DRIVE_SCOPE))) acc.email else null
    }

    fun authHeaders(): Map<String, String> {
        val tok = latestAccessToken ?: return emptyMap()
        return mapOf("Authorization" to "Bearer $tok")
    }

    fun refreshToken(context: Context): Result<String> {
        return try {
            val acc = GoogleSignIn.getLastSignedInAccount(context)?.account
                ?: return Result.failure(IllegalStateException("Not signed in to Google Drive"))
            val token = GoogleAuthUtil.getToken(context, acc, OAUTH_SCOPE)
            latestAccessToken = token
            Result.success(token)
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    fun listFolder(context: Context, folderId: String = "root"): Result<List<DriveFileItem>> {
        return try {
            val token = refreshToken(context).getOrThrow()
            val q = "'$folderId' in parents and trashed = false"
            val fields = "files(id,name,mimeType,size,modifiedTime)"
            val urlStr = "https://www.googleapis.com/drive/v3/files" +
                "?q=" + URLEncoder.encode(q, "UTF-8") +
                "&fields=" + URLEncoder.encode(fields, "UTF-8") +
                "&orderBy=" + URLEncoder.encode("folder,modifiedTime desc", "UTF-8") +
                "&pageSize=100"

            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12000
                readTimeout = 20000
                setRequestProperty("Authorization", "Bearer $token")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
            conn.disconnect()
            if (code !in 200..299) {
                return Result.failure(IllegalStateException("Drive API HTTP $code: $body"))
            }

            val root = JSONObject(body)
            val arr = root.optJSONArray("files")
            val out = mutableListOf<DriveFileItem>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optString("id")
                    val name = o.optString("name", "Untitled")
                    val mime = o.optString("mimeType", "")
                    val size = o.optString("size", "0").toLongOrNull() ?: 0L
                    val isFolder = mime == "application/vnd.google-apps.folder"
                    val isZip = name.endsWith(".zip", ignoreCase = true) || mime.contains("zip")
                    val isMedia = mime.startsWith("video/") || mime.startsWith("audio/") ||
                        name.endsWith(".mp4", ignoreCase = true) ||
                        name.endsWith(".mkv", ignoreCase = true) ||
                        name.endsWith(".mov", ignoreCase = true) ||
                        name.endsWith(".mp3", ignoreCase = true)

                    if (isFolder || isZip || isMedia) {
                        val streamUrl = "https://www.googleapis.com/drive/v3/files/$id?alt=media"
                        out.add(
                            DriveFileItem(
                                name = name,
                                uri = Uri.parse(streamUrl),
                                mimeType = mime,
                                sizeBytes = size,
                                isZip = isZip,
                                driveId = id,
                                isFolder = isFolder
                            )
                        )
                    }
                }
            }
            Result.success(out)
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    fun openDriveFileAsProject(
        context: Context,
        item: DriveFileItem,
        repo: ProjectRepository
    ): Result<StudioProject> {
        return try {
            val token = refreshToken(context).getOrThrow()
            val mediaUrl = "https://www.googleapis.com/drive/v3/files/${item.driveId}?alt=media"
            if (item.isZip) {
                // Download .gstudio.zip into temporary cache, unpack via repo, delete temp zip immediately
                val tmpZip = File(context.cacheDir, "drive_tmp_${System.currentTimeMillis()}.zip")
                try {
                    val conn = (URL(mediaUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15000
                        readTimeout = 60000
                        setRequestProperty("Authorization", "Bearer $token")
                    }
                    if (conn.responseCode !in 200..299) {
                        throw IllegalStateException("Drive download HTTP ${conn.responseCode}")
                    }
                    BufferedInputStream(conn.inputStream, 65536).use { inp ->
                        FileOutputStream(tmpZip).use { out ->
                            inp.copyTo(out, 65536)
                        }
                    }
                    conn.disconnect()
                    repo.openDriveMediaOrZip(Uri.fromFile(tmpZip), item.name)
                } finally {
                    tmpZip.delete()
                }
            } else {
                // Direct Cloud Video Stream (0 MB internal storage!)
                val cleanTitle = item.name.substringBeforeLast(".")
                val project = StudioProject(
                    id = "drive_${item.driveId}",
                    title = cleanTitle.ifBlank { item.name },
                    duration = 30.0,
                    videoUri = mediaUrl,
                    clips = listOf(
                        VideoClip(
                            id = "clip_drive_${item.driveId}",
                            name = cleanTitle,
                            sourceStart = 0.0,
                            sourceEnd = 30.0,
                            timelineStart = 0.0,
                            timelineEnd = 30.0
                        )
                    )
                )
                Result.success(project)
            }
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    fun deleteDriveFile(context: Context, fileId: String): Result<Boolean> {
        return try {
            val token = refreshToken(context).getOrThrow()
            val conn = (URL("https://www.googleapis.com/drive/v3/files/$fileId").openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 12000
                readTimeout = 15000
                setRequestProperty("Authorization", "Bearer $token")
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299 || code == 204) Result.success(true)
            else Result.failure(IllegalStateException("Delete HTTP $code"))
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    fun uploadBytesToFolder(
        context: Context,
        folderId: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): Result<String> {
        return try {
            val token = refreshToken(context).getOrThrow()
            val boundary = "rudra_studio_boundary_${System.currentTimeMillis()}"
            val metaJson = JSONObject().apply {
                put("name", fileName)
                put("parents", org.json.JSONArray().put(folderId))
            }.toString()

            val payload = ByteArrayOutputStream().apply {
                write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metaJson\r\n".toByteArray())
                write("--$boundary\r\nContent-Type: $mimeType\r\n\r\n".toByteArray())
                write(bytes)
                write("\r\n--$boundary--\r\n".toByteArray())
            }.toByteArray()

            val conn = (URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15000
                readTimeout = 60000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
                setRequestProperty("Content-Length", payload.size.toString())
            }
            conn.outputStream.use { it.write(payload) }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) Result.success("Saved $fileName directly to Google Drive!")
            else Result.failure(IllegalStateException("Upload HTTP $code"))
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }
}
