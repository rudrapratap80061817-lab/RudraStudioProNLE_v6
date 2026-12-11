package com.rudra.rudrastudio.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.rudra.rudrastudio.model.DriveFileItem
import com.rudra.rudrastudio.model.ShotItem
import com.rudra.rudrastudio.model.StudioParser
import com.rudra.rudrastudio.model.StudioProject
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ProjectRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("rudra_studio_prefs", Context.MODE_PRIVATE)

    // Single ephemeral cache slot — wiped on close/switch/launch so internal storage stays ZERO!
    private val activeSessionDir: File
        get() = File(context.cacheDir, "active_session")

    private val exportTempDir: File
        get() = File(context.cacheDir, "exports")

    /**
     * Permanently cleans any leftover local projects (including old #22v3 demo) and ephemeral cache.
     * Ensures Rudra Studio uses Drive storage instead of phone internal storage.
     */
    fun purgeLegacyLocalStorage() {
        runCatching {
            File(context.filesDir, "studio_projects").deleteRecursively()
        }
        clearActiveSession()
    }

    fun clearActiveSession() {
        runCatching { activeSessionDir.deleteRecursively() }
        runCatching { exportTempDir.deleteRecursively() }
    }

    /**
     * Opens a Drive/SAF video or .zip directly without saving permanently to internal storage.
     * - MP4/MOV: streams directly from the Drive content:// URI (0 bytes copied!).
     * - ZIP: unpacks ONLY into the single auto-wiped active_session cache slot.
     */
    fun openDriveMediaOrZip(uri: Uri, knownName: String? = null): Result<StudioProject> {
        val name = (knownName ?: resolveDisplayName(uri)).lowercase()
        val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
        return if (name.endsWith(".mp4") || name.endsWith(".mov") || name.endsWith(".mkv") || mime.startsWith("video/")) {
            openDirectDriveVideo(uri, knownName)
        } else {
            openEphemeralDriveZip(uri, knownName)
        }
    }

    private fun openDirectDriveVideo(uri: Uri, knownName: String?): Result<StudioProject> = runCatching {
        clearActiveSession()
        val displayName = (knownName ?: resolveDisplayName(uri)).substringBeforeLast(".").ifBlank { "Drive Video" }

        var durationSec = 15.0
        runCatching {
            val mmr = MediaMetadataRetriever()
            mmr.setDataSource(context, uri)
            val ms = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 15000L
            durationSec = (ms / 1000.0).coerceAtLeast(1.0)
            mmr.release()
        }

        val count = 4
        val step = durationSec / count
        val shots = (0 until count).map { i ->
            ShotItem(
                id = i + 1,
                t0 = i * step,
                t1 = (i + 1) * step,
                clip = i,
                label = "Clip ${i + 1}",
                ramp = "linear_silk",
                trans = if (i == 0) "none" else "whip_pan",
                vfx = "none",
                anim = "none"
            )
        }
        val beats = (1..8).map { (durationSec / 9.0) * it }
        val waves = List(96) { idx -> (0.25f + 0.65f * kotlin.math.abs(kotlin.math.sin(idx * 0.37)).toFloat()) }

        StudioProject(
            id = "drive_${System.currentTimeMillis()}",
            title = displayName.uppercase(),
            subtitle = "Streaming from Google Drive",
            duration = durationSec,
            fps = 60,
            bpm = 128.0,
            beats = beats,
            waveBars = waves,
            shots = shots,
            videoUri = uri.toString(),
            sourceDriveName = knownName ?: resolveDisplayName(uri)
        )
    }

    private fun openEphemeralDriveZip(uri: Uri, knownName: String?): Result<StudioProject> = runCatching {
        // Wipe previous session FIRST so only 1 temporary cache exists while editing
        clearActiveSession()
        val session = activeSessionDir.apply { mkdirs() }
        val rawName = knownName ?: resolveDisplayName(uri)

        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val safeName = File(entry.name).name
                        FileOutputStream(File(session, safeName)).use { fos -> zis.copyTo(fos) }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } ?: error("Cannot stream selected zip from Drive")

        val timelineFile = File(session, "timeline.json")
        require(timelineFile.exists()) { "Invalid project zip: timeline.json missing" }
        val videoFile = session.listFiles()?.firstOrNull { it.extension.equals("mp4", ignoreCase = true) }
        val audioFile = session.listFiles()?.firstOrNull {
            it.extension.equals("mp3", ignoreCase = true) ||
                it.extension.equals("wav", ignoreCase = true) ||
                it.extension.equals("m4a", ignoreCase = true)
        }

        StudioParser.parseTimeline(
            id = "drive_zip_${System.currentTimeMillis()}",
            jsonStr = timelineFile.readText(),
            videoUri = videoFile?.let { Uri.fromFile(it).toString() },
            audioUri = audioFile?.let { Uri.fromFile(it).toString() },
            sourceDriveName = rawName
        )
    }

    /**
     * Streams custom audio directly from Drive/SAF URI without copying to internal storage!
     */
    fun attachDirectAudio(project: StudioProject, uri: Uri): StudioProject {
        val rawName = resolveDisplayName(uri).ifBlank { "Drive Audio" }
        return project.copy(audioUri = uri.toString(), audioTitle = rawName)
    }

    // ================= GOOGLE DRIVE FOLDER SYNC (ALL ITEMS, UNLIMITED) =================

    fun saveConnectedFolder(treeUri: Uri): String {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        val folderName = DocumentFile.fromTreeUri(context, treeUri)?.name ?: "Google Drive Folder"
        prefs.edit()
            .putString("drive_folder_uri", treeUri.toString())
            .putString("drive_folder_name", folderName)
            .apply()
        return folderName
    }

    fun getConnectedFolderUri(): Uri? =
        prefs.getString("drive_folder_uri", null)?.let { Uri.parse(it) }

    fun getConnectedFolderName(): String? =
        prefs.getString("drive_folder_name", null)

    fun disconnectFolder() {
        prefs.edit().remove("drive_folder_uri").remove("drive_folder_name").apply()
    }

    fun listAllConnectedDriveFiles(): List<DriveFileItem> {
        val treeUri = getConnectedFolderUri() ?: return emptyList()
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        return root.listFiles()
            .filter { f ->
                if (!f.isFile) return@filter false
                val n = f.name?.lowercase().orEmpty()
                n.endsWith(".zip") || n.endsWith(".mp4") || n.endsWith(".mov") || n.endsWith(".mkv") || n.endsWith(".mp3") || n.endsWith(".wav")
            }
            .sortedByDescending { it.lastModified() }
            .map { f ->
                val name = f.name ?: "Unnamed"
                DriveFileItem(
                    name = name,
                    uri = f.uri,
                    mimeType = f.type ?: "application/octet-stream",
                    sizeBytes = f.length(),
                    isZip = name.lowercase().endsWith(".zip")
                )
            }
    }

    fun saveProjectToDriveFolder(project: StudioProject): Result<String> = runCatching {
        val treeUri = getConnectedFolderUri() ?: error("Connect your Google Drive folder first")
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: error("Cannot access connected Drive folder")

        val baseName = project.sourceDriveName?.substringBeforeLast(".zip")?.ifBlank { null }
            ?: project.title.replace(Regex("[^A-Za-z0-9_\\-]"), "_").take(32).ifBlank { "rudra_edit" }
        val fileName = "${baseName}_edited.zip"

        val tempDir = exportTempDir.apply { mkdirs() }
        val tempZip = File(tempDir, fileName)
        ZipOutputStream(FileOutputStream(tempZip)).use { zos ->
            zos.putNextEntry(ZipEntry("timeline.json"))
            zos.write(StudioParser.toJson(project).toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            // Include active session mp4 if available
            val sessionMp4 = activeSessionDir.listFiles()?.firstOrNull { it.extension.equals("mp4", ignoreCase = true) }
            if (sessionMp4 != null && sessionMp4.exists()) {
                zos.putNextEntry(ZipEntry(sessionMp4.name))
                sessionMp4.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }

        root.findFile(fileName)?.delete()
        val target = root.createFile("application/zip", fileName)
            ?: error("Could not write to Drive folder")
        context.contentResolver.openOutputStream(target.uri)?.use { out ->
            tempZip.inputStream().use { inp -> inp.copyTo(out) }
        } ?: error("Drive write failed")

        tempZip.delete()
        fileName
    }

    fun shareToGoogleDriveApp(project: StudioProject, preferDriveApp: Boolean): Result<Unit> = runCatching {
        val sessionMp4 = activeSessionDir.listFiles()?.firstOrNull { it.extension.equals("mp4", ignoreCase = true) }
        val targetFile: File
        val mime: String
        if (sessionMp4 != null && sessionMp4.exists()) {
            targetFile = sessionMp4
            mime = "video/mp4"
        } else {
            val tempDir = exportTempDir.apply { mkdirs() }
            targetFile = File(tempDir, "rudra_timeline.json")
            targetFile.writeText(StudioParser.toJson(project))
            mime = "application/json"
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", targetFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            if (preferDriveApp) setPackage("com.google.android.apps.docs")
        }
        val canHandleDrive = preferDriveApp && intent.resolveActivity(context.packageManager) != null
        if (canHandleDrive) {
            context.startActivity(intent)
        } else {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(fallback, "Send to Google Drive")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    // ================= GEMINI CHAT CONNECT =================

    fun getSavedChatUrl(): String =
        prefs.getString("ai_chat_url", "https://gemini.google.com/app") ?: "https://gemini.google.com/app"

    fun saveChatUrl(url: String) {
        val cleaned = url.trim().ifBlank { "https://gemini.google.com/app" }
        prefs.edit().putString("ai_chat_url", cleaned).apply()
    }

    fun openConnectedChat(project: StudioProject?): Result<String> = runCatching {
        if (project != null) {
            val summary = buildString {
                appendLine("Rudra Studio Project: ${project.title}")
                appendLine("Duration: ${"%.2f".format(project.duration)}s | ${project.fps}fps | ${project.bpm.toInt()} BPM | LUT: ${project.lutPreset}")
                appendLine("Shots (${project.shots.size}):")
                project.shots.forEach { s ->
                    appendLine("- S%02d [%.2f-%.2fs] ${s.label} | anim=${s.anim}, vfx=${s.vfx}, trans=${s.trans}, ramp=${s.ramp}".format(s.id, s.t0, s.t1))
                }
            }
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Rudra Studio Edit", summary))
        }
        val url = getSavedChatUrl()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        if (project != null) "Project copied & Chat opened" else "Connected Chat opened"
    }

    private fun resolveDisplayName(uri: Uri): String {
        var result = ""
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) result = c.getString(0) ?: ""
            }
        }
        return result.ifBlank { uri.lastPathSegment?.substringAfterLast("/") ?: "file" }
    }
}
