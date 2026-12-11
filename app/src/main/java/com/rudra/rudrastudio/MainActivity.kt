package com.rudra.rudrastudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.rudra.rudrastudio.data.NativeGoogleDriveClient
import com.rudra.rudrastudio.data.ProjectRepository
import com.rudra.rudrastudio.model.DriveFileItem
import com.rudra.rudrastudio.model.StudioParser
import com.rudra.rudrastudio.model.StudioProject
import com.rudra.rudrastudio.ui.HomeScreen
import com.rudra.rudrastudio.ui.ProNleEditorScreen
import com.rudra.rudrastudio.ui.WelcomeSplashScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = ProjectRepository(applicationContext)
        repo.purgeLegacyLocalStorage()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val scope = rememberCoroutineScope()
                var showSplash by remember { mutableStateOf(true) }
                var activeProject by remember { mutableStateOf<StudioProject?>(null) }
                var lastOpenedProject by remember { mutableStateOf<StudioProject?>(null) }
                var statusMsg by remember { mutableStateOf<String?>(null) }
                var isLoadingFile by remember { mutableStateOf(false) }

                // Live Native Google Drive state (folder stack: Pair(folderId, folderName))
                var signedInEmail by remember { mutableStateOf(NativeGoogleDriveClient.getSignedInEmail(applicationContext)) }
                var folderStack by remember { mutableStateOf(listOf("root" to "My Drive")) }
                var driveFiles by remember { mutableStateOf<List<DriveFileItem>>(emptyList()) }
                var savedChatUrl by remember { mutableStateOf(repo.getSavedChatUrl()) }
                var lastBackPressMs by remember { mutableLongStateOf(0L) }

                val currentFolderId = folderStack.last().first
                val currentFolderDisplay = if (signedInEmail != null) {
                    folderStack.joinToString(" / ") { it.second }
                } else null

                fun loadLiveDriveFolder(folderId: String) {
                    scope.launch {
                        isLoadingFile = true
                        val res = withContext(Dispatchers.IO) {
                            NativeGoogleDriveClient.listFolder(applicationContext, folderId)
                        }
                        isLoadingFile = false
                        res.onSuccess { list ->
                            driveFiles = list
                            statusMsg = "Live Drive: ${list.size} items (0 MB local)"
                        }.onFailure { err ->
                            statusMsg = "Drive error: ${err.message}"
                        }
                    }
                }

                // Auto-load live Google Drive if already signed in
                LaunchedEffect(signedInEmail) {
                    if (signedInEmail != null) {
                        loadLiveDriveFolder(currentFolderId)
                    }
                }

                // Pure Native Google Sign-In Launcher (NO internal storage File Manager!)
                val googleSignInLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    try {
                        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                        val account = task.getResult(ApiException::class.java)
                        signedInEmail = account?.email
                        folderStack = listOf("root" to "My Drive")
                        statusMsg = "Signed in to Google Drive: ${account?.email}"
                        loadLiveDriveFolder("root")
                    } catch (e: ApiException) {
                        statusMsg = "Google Sign-In failed (code ${e.statusCode}): Check SHA-1 in Cloud Console"
                    } catch (e: Throwable) {
                        statusMsg = "Sign-In error: ${e.message}"
                    }
                }

                // Direct + Picker (still available if user wants to pick a local file manually)
                val mediaPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        scope.launch {
                            isLoadingFile = true
                            val result = withContext(Dispatchers.IO) { repo.openDriveMediaOrZip(uri) }
                            isLoadingFile = false
                            result.onSuccess { proj ->
                                activeProject = proj
                                lastOpenedProject = proj
                                statusMsg = "Opened: ${proj.title}"
                            }.onFailure { err ->
                                statusMsg = "Open failed: ${err.message}"
                            }
                        }
                    }
                }

                val audioPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    val proj = activeProject
                    if (uri != null && proj != null) {
                        val updated = repo.attachDirectAudio(proj, uri)
                        activeProject = updated
                        lastOpenedProject = updated
                        statusMsg = "Audio attached: ${updated.audioTitle}"
                    }
                }

                BackHandler(enabled = !showSplash && activeProject == null) {
                    if (folderStack.size > 1) {
                        folderStack = folderStack.dropLast(1)
                        loadLiveDriveFolder(folderStack.last().first)
                    } else if (lastOpenedProject != null) {
                        activeProject = lastOpenedProject
                    } else {
                        val now = System.currentTimeMillis()
                        if (now - lastBackPressMs < 2000L) {
                            repo.clearActiveSession()
                            finish()
                        } else {
                            lastBackPressMs = now
                            statusMsg = "Press Back again to exit Rudra Studio"
                        }
                    }
                }

                if (showSplash) {
                    WelcomeSplashScreen(onFinished = { showSplash = false })
                } else {
                    val current = activeProject
                    if (current != null) {
                        ProNleEditorScreen(
                            project = current,
                            connectedFolderName = currentFolderDisplay,
                            onBackToHome = { latest ->
                                lastOpenedProject = latest
                                activeProject = null
                            },
                            onImportMedia = {
                                mediaPicker.launch(arrayOf("application/zip", "video/*", "application/octet-stream", "*/*"))
                            },
                            onImportAudio = {
                                audioPicker.launch(arrayOf("audio/*", "*/*"))
                            },
                            onConnectDriveFolder = {
                                googleSignInLauncher.launch(NativeGoogleDriveClient.getSignInClient(applicationContext).signInIntent)
                            },
                            onSaveToDriveFolder = { updated ->
                                lastOpenedProject = updated
                                val jsonBytes = StudioParser.toJson(updated).toByteArray(Charsets.UTF_8)
                                val safeName = updated.title.replace(Regex("[^A-Za-z0-9_\-\s]"), "").trim().ifBlank { "RudraProject" } + ".json"
                                NativeGoogleDriveClient.uploadBytesToFolder(
                                    applicationContext,
                                    currentFolderId,
                                    safeName,
                                    "application/json",
                                    jsonBytes
                                ).also { res ->
                                    if (res.isSuccess) loadLiveDriveFolder(currentFolderId)
                                }
                            },
                            onUploadToGoogleDrive = { updated ->
                                repo.shareToGoogleDriveApp(updated, preferDriveApp = true)
                            },
                            onShareExport = { updated ->
                                repo.shareToGoogleDriveApp(updated, preferDriveApp = false)
                            },
                            onOpenGeminiChat = { updated ->
                                repo.openConnectedChat(updated)
                            }
                        )
                    } else {
                        HomeScreen(
                            statusMessage = statusMsg,
                            connectedFolderName = currentFolderDisplay,
                            driveFiles = driveFiles,
                            lastOpenedProject = lastOpenedProject,
                            savedChatUrl = savedChatUrl,
                            isLoadingFile = isLoadingFile,
                            onImportDirectFile = {
                                mediaPicker.launch(arrayOf("application/zip", "video/*", "application/octet-stream", "*/*"))
                            },
                            onConnectDriveFolder = {
                                googleSignInLauncher.launch(NativeGoogleDriveClient.getSignInClient(applicationContext).signInIntent)
                            },
                            onRefreshDriveFolder = {
                                loadLiveDriveFolder(currentFolderId)
                            },
                            onDisconnectDriveFolder = {
                                NativeGoogleDriveClient.getSignInClient(applicationContext).signOut()
                                signedInEmail = null
                                folderStack = listOf("root" to "My Drive")
                                driveFiles = emptyList()
                                statusMsg = "Signed out of Google Drive"
                            },
                            onOpenDriveFile = { item ->
                                if (item.isFolder) {
                                    folderStack = folderStack + (item.driveId to item.name)
                                    loadLiveDriveFolder(item.driveId)
                                } else {
                                    scope.launch {
                                        isLoadingFile = true
                                        val res = withContext(Dispatchers.IO) {
                                            NativeGoogleDriveClient.openDriveFileAsProject(applicationContext, item, repo)
                                        }
                                        isLoadingFile = false
                                        res.onSuccess { proj ->
                                            activeProject = proj
                                            lastOpenedProject = proj
                                            statusMsg = null
                                        }.onFailure { err ->
                                            statusMsg = "Could not open ${item.name}: ${err.message}"
                                        }
                                    }
                                }
                            },
                            onResumeLastProject = {
                                if (lastOpenedProject != null) activeProject = lastOpenedProject
                            },
                            onSaveChatUrl = { url ->
                                repo.saveChatUrl(url)
                                savedChatUrl = repo.getSavedChatUrl()
                            },
                            onOpenChat = {
                                repo.openConnectedChat(lastOpenedProject)
                                    .onSuccess { statusMsg = it }
                                    .onFailure { statusMsg = "Chat error: ${it.message}" }
                            },
                            canNavigateUpFolder = folderStack.size > 1,
                            onNavigateUpFolder = {
                                if (folderStack.size > 1) {
                                    folderStack = folderStack.dropLast(1)
                                    loadLiveDriveFolder(folderStack.last().first)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
