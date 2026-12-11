package com.rudra.rudrastudio.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudra.rudrastudio.R
import com.rudra.rudrastudio.model.DriveFileItem
import com.rudra.rudrastudio.model.StudioProject

@Composable
fun HomeScreen(
    statusMessage: String?,
    connectedFolderName: String?,
    driveFiles: List<DriveFileItem>,
    lastOpenedProject: StudioProject?,
    savedChatUrl: String,
    isLoadingFile: Boolean,
    onImportDirectFile: () -> Unit,
    onConnectDriveFolder: () -> Unit,
    onRefreshDriveFolder: () -> Unit,
    onDisconnectDriveFolder: () -> Unit,
    onOpenDriveFile: (DriveFileItem) -> Unit,
    onResumeLastProject: () -> Unit,
    onSaveChatUrl: (String) -> Unit,
    onOpenChat: () -> Unit,
    canNavigateUpFolder: Boolean = false,
    onNavigateUpFolder: () -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var showChatDialog by remember { mutableStateOf(false) }
    var chatUrlDraft by remember(savedChatUrl) { mutableStateOf(savedChatUrl) }

    val filteredFiles = remember(driveFiles, searchQuery) {
        if (searchQuery.isBlank()) driveFiles
        else driveFiles.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }
    }

    if (showChatDialog) {
        AlertDialog(
            onDismissRequest = { showChatDialog = false },
            containerColor = StudioPanel,
            titleContentColor = Color.White,
            textContentColor = StudioMuted,
            title = {
                Text("Connect Gemini Chat", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste your Gemini chat link below or leave default to open Gemini directly:",
                        fontSize = 12.sp,
                        color = StudioMuted
                    )
                    OutlinedTextField(
                        value = chatUrlDraft,
                        onValueChange = { chatUrlDraft = it },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = TrackActiveBlue,
                            unfocusedBorderColor = StudioBorder
                        ),
                        placeholder = { Text("https://gemini.google.com/app", fontSize = 12.sp) }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveChatUrl(chatUrlDraft)
                        showChatDialog = false
                        onOpenChat()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TrackActiveBlue)
                ) {
                    Text("Save & Open Chat", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showChatDialog = false }) {
                    Text("Cancel", color = StudioMuted)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF07090F), Color(0xFF0C101B), Color(0xFF07090F)))
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // ========== FLAGSHIP STUDIO HEADER ==========
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioBar)
                .border(0.5.dp, StudioBorder)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.ic_studio_logo),
                    contentDescription = "Rudra Studio",
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(
                            1.2.dp,
                            Brush.linearGradient(listOf(SelectionGold, TrackActiveBlue)),
                            RoundedCornerShape(10.dp)
                        )
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "RUDRA STUDIO",
                        style = TextStyle(
                            brush = Brush.horizontalGradient(listOf(Color.White, SelectionGold)),
                            fontWeight = FontWeight.Black,
                            fontSize = 16.sp,
                            letterSpacing = 1.1.sp
                        )
                    )
                    Text(
                        text = "DRIVE CLOUD NLE • 0 MB LOCAL",
                        color = Color(0xFF60A5FA),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                // Gemini Chat Connect Button
                IconButton(
                    onClick = { showChatDialog = true },
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xFF1A2338))
                        .border(1.dp, Color(0xFF3B82F6).copy(alpha = 0.6f), RoundedCornerShape(9.dp))
                ) {
                    Icon(Icons.Default.Forum, contentDescription = "Connect Chat", tint = Color(0xFF93C5FD), modifier = Modifier.size(18.dp))
                }
                // Drive Folder Connect Button
                IconButton(
                    onClick = onConnectDriveFolder,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (connectedFolderName != null) Color(0xFF123023) else StudioPanel)
                        .border(1.dp, if (connectedFolderName != null) Color(0xFF4ADE80) else StudioBorder, RoundedCornerShape(9.dp))
                ) {
                    Icon(
                        if (connectedFolderName != null) Icons.Default.CloudDone else Icons.Default.Folder,
                        contentDescription = "Connect Drive Folder",
                        tint = if (connectedFolderName != null) Color(0xFF4ADE80) else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                // Direct + Picker Button
                IconButton(
                    onClick = onImportDirectFile,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            Brush.linearGradient(listOf(TrackActiveBlue, Color(0xFF1D4ED8)))
                        )
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Open File", tint = Color.White, modifier = Modifier.size(21.dp))
                }
            }
        }

        if (isLoadingFile) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.5.dp),
                color = SelectionGold,
                trackColor = StudioBar
            )
        }

        if (statusMessage != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141E30))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(statusMessage, color = SelectionGold, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }

        // ========== RESUME ACTIVE STUDIO SESSION CARD ==========
        if (lastOpenedProject != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.horizontalGradient(listOf(Color(0xFF19243B), Color(0xFF1E1A2E)))
                    )
                    .border(
                        1.dp,
                        Brush.horizontalGradient(listOf(TrackActiveBlue, SelectionGold)),
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { onResumeLastProject() }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = SelectionGold, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("RESUME STUDIO EDITOR", color = SelectionGold, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                        Text(lastOpenedProject.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text("OPEN →", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        // ========== CONNECTED GOOGLE DRIVE STATUS & SEARCH ==========
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(StudioPanel)
                .border(1.dp, StudioBorder, RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (connectedFolderName != null) Color(0xFF4ADE80) else StudioMuted)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = if (connectedFolderName != null) "Drive: $connectedFolderName" else "Connect Google Drive Folder",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (connectedFolderName != null) "${driveFiles.size} total items • Direct Cloud Mode (Zero Phone Storage)" else "Tap Connect to stream all Drive zips & videos directly",
                            color = StudioMuted,
                            fontSize = 10.sp
                        )
                    }
                }
                if (connectedFolderName != null) {
                    if (canNavigateUpFolder) {
                        Text(
                            "← Back",
                            color = Color(0xFF93C5FD),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF1A2338))
                                .clickable { onNavigateUpFolder() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    IconButton(onClick = onRefreshDriveFolder, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White, modifier = Modifier.size(17.dp))
                    }
                    Text(
                        "Unlink",
                        color = Color(0xFFF87171),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable { onDisconnectDriveFolder() }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                } else {
                    Text(
                        "Connect",
                        color = Color.Black,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(SelectionGold)
                            .clickable { onConnectDriveFolder() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            if (connectedFolderName != null && driveFiles.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search all ${driveFiles.size} Drive files...", color = StudioMuted, fontSize = 11.5.sp) },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = StudioMuted, modifier = Modifier.size(17.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = StudioMuted, modifier = Modifier.size(15.dp))
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = TrackActiveBlue,
                        unfocusedBorderColor = StudioBorder,
                        focusedContainerColor = StudioBar,
                        unfocusedContainerColor = StudioBar
                    ),
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                )
            }
        }

        // ========== ALL 19+ DRIVE ITEMS (UNLIMITED SCROLLABLE LIST!) ==========
        if (connectedFolderName == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null, tint = TrackActiveBlue, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("No Drive Folder Linked", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Connect your Google Drive folder or tap + to stream any project zip or video directly without using internal storage.",
                        color = StudioMuted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onConnectDriveFolder,
                        colors = ButtonDefaults.buttonColors(containerColor = TrackActiveBlue),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Connect Google Drive Folder", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredFiles, key = { it.uri.toString() }) { file ->
                    val sizeMb = file.sizeBytes / (1024.0 * 1024.0)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(StudioPanel)
                            .border(1.dp, StudioBorder, RoundedCornerShape(11.dp))
                            .clickable { onOpenDriveFile(file) }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    when {
                                        file.isFolder -> Color(0xFF10B981).copy(alpha = 0.20f)
                                        file.isZip -> TrackActiveBlue.copy(alpha = 0.18f)
                                        else -> TrackGold.copy(alpha = 0.22f)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                when {
                                    file.isFolder -> Icons.Default.Folder
                                    file.isZip -> Icons.Default.FolderZip
                                    else -> Icons.Default.Movie
                                },
                                contentDescription = null,
                                tint = when {
                                    file.isFolder -> Color(0xFF34D399)
                                    file.isZip -> Color(0xFF60A5FA)
                                    else -> SelectionGold
                                },
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(Modifier.width(11.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = file.name,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (file.isFolder) "GOOGLE DRIVE FOLDER • Tap to open" else "${if (file.isZip) "PROJECT BUNDLE" else "VIDEO STREAM"} • ${"%.1f".format(sizeMb)} MB • Live Drive",
                                color = StudioMuted,
                                fontSize = 10.sp
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (file.isFolder) "OPEN" else "EDIT",
                            color = Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (file.isFolder) Color(0xFF059669) else TrackActiveBlue)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}
