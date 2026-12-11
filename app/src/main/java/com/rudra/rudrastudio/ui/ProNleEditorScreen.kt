@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.rudra.rudrastudio.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.rudra.rudrastudio.data.NativeGoogleDriveClient
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.rudra.rudrastudio.model.ShotItem
import com.rudra.rudrastudio.model.StudioProject
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// Flagship Pro Obsidian Palette
val StudioBg = Color(0xFF07090F)
val StudioBar = Color(0xFF0F141F)
val StudioPanel = Color(0xFF141A27)
val StudioBorder = Color(0xFF232B3E)
val StudioMuted = Color(0xFF8B96B0)

val TrackGold = Color(0xFFB38928)
val TrackVideoBlue = Color(0xFF28364A)
val TrackActiveBlue = Color(0xFF2563EB)
val TrackPurple = Color(0xFF6B3FA0)
val TrackPurpleLine = Color(0xFFC084FC)
val TrackTeal = Color(0xFF0F766E)
val TrackGreen = Color(0xFF15803D)
val PlayheadRed = Color(0xFFEF4444)
val SelectionGold = Color(0xFFF5C518)
val LockAmber = Color(0xFFF59E0B)

enum class BottomTool { NONE, EDIT_CLIP, SPEED, ANIMATION, LAYER_STACK, EFFECTS, FILTERS, AUDIO, BEATS, ADJUST, EXPORT }

private val ANIM_PRESETS = listOf(
    "none", "zoom_punch_in", "kinetic_drift", "cinema_bars_open",
    "cinema_bars_close", "reverse_whip", "shake_impact", "slide_reveal", "spin_snap"
)
private val VFX_PRESETS = listOf(
    "none", "rgb_chroma_split", "obsidian_fade_out", "neon_edge_glow",
    "film_grain_35mm", "lens_flare", "radial_zoom_blur", "strobe_beat", "halftone_pulse"
)
private val TRANS_PRESETS = listOf(
    "none", "whip_pan", "flash_cut", "zoom_blur", "glitch_slice", "cross_dissolve", "luma_wipe"
)
private val RAMP_PRESETS = listOf(
    "linear_silk", "ease_in_out_60", "beat_drop_ramp", "bullet_time_025", "hyper_burst_2x"
)
private val LUT_PRESETS = listOf(
    "Original (Raw HD)",
    "Giallo Orion Gold-Obsidian",
    "Cyberpunk Teal-Orange",
    "Noir High-Contrast",
    "Emerald Cinema",
    "Warm Sunset 35mm",
    "Raw Rec.709"
)

@Composable
fun ProNleEditorScreen(
    project: StudioProject,
    connectedFolderName: String?,
    onBackToHome: (StudioProject) -> Unit,
    onImportMedia: () -> Unit,
    onImportAudio: () -> Unit,
    onConnectDriveFolder: () -> Unit,
    onSaveToDriveFolder: (StudioProject) -> Result<String>,
    onUploadToGoogleDrive: (StudioProject) -> Result<Unit>,
    onShareExport: (StudioProject) -> Result<Unit>,
    onOpenGeminiChat: (StudioProject) -> Result<String>
) {
    val context = LocalContext.current

    // Editable Project State + Undo/Redo History
    var editedProject by remember(project.id, project.audioUri) { mutableStateOf(project) }
    val undoStack = remember(project.id) { mutableStateListOf<StudioProject>() }
    val redoStack = remember(project.id) { mutableStateListOf<StudioProject>() }
    var hasUnsavedChanges by remember(project.id) { mutableStateOf(false) }

    // Isolated 60fps Playhead State (Zero timeline recomposition!)
    var isPlaying by remember { mutableStateOf(false) }
    val playheadSecState = remember(project.id) { mutableDoubleStateOf(0.0) }
    var baseSpeed by remember { mutableFloatStateOf(1.0f) }
    var loopEnabled by remember { mutableStateOf(true) }
    var isFullscreen by remember { mutableStateOf(false) }
    var zoomPct by remember { mutableIntStateOf(100) }
    var tracksLocked by remember { mutableStateOf(false) }
    var selectedTrack by remember { mutableIntStateOf(2) }
    var selectedShotId by remember(project.id) { mutableIntStateOf(project.shots.firstOrNull()?.id ?: 1) }
    var activeTool by remember { mutableStateOf(BottomTool.NONE) }
    var toastMsg by remember { mutableStateOf<String?>(null) }

    // Track Visibility Toggles (1..6) — directly controls live video preview too!
    val layerVisible = remember { mutableStateMapOf(1 to true, 2 to true, 3 to true, 4 to true, 5 to true, 6 to true) }

    // Safe Back Navigation (Fullscreen -> Editor -> HomeScreen, never kills app!)
    BackHandler(enabled = isFullscreen) { isFullscreen = false }
    BackHandler(enabled = !isFullscreen && activeTool != BottomTool.NONE) { activeTool = BottomTool.NONE }
    BackHandler(enabled = !isFullscreen && activeTool == BottomTool.NONE) { onBackToHome(editedProject) }

    // Strict Master Lock Guard
    fun applyEdit(label: String? = null, transform: (StudioProject) -> StudioProject) {
        if (tracksLocked) {
            toastMsg = "Layers LOCKED — Turn Lock OFF to edit"
            return
        }
        val next = transform(editedProject)
        if (next != editedProject) {
            undoStack.add(editedProject)
            if (undoStack.size > 30) undoStack.removeAt(0)
            redoStack.clear()
            editedProject = next
            hasUnsavedChanges = true
            if (label != null) toastMsg = label
        }
    }

    fun performUndo() {
        if (tracksLocked) {
            toastMsg = "Layers LOCKED — Unlock to Undo"
            return
        }
        if (undoStack.isNotEmpty()) {
            redoStack.add(editedProject)
            editedProject = undoStack.removeAt(undoStack.lastIndex)
            hasUnsavedChanges = true
            toastMsg = "Undo applied"
        }
    }

    fun performRedo() {
        if (tracksLocked) {
            toastMsg = "Layers LOCKED — Unlock to Redo"
            return
        }
        if (redoStack.isNotEmpty()) {
            undoStack.add(editedProject)
            editedProject = redoStack.removeAt(redoStack.lastIndex)
            hasUnsavedChanges = true
            toastMsg = "Redo applied"
        }
    }

    // Fast ExoPlayer streaming directly from Drive URI or ephemeral session file
    val exoPlayer = remember(editedProject.videoUri) {
        val vUri = editedProject.videoUri
        if (!vUri.isNullOrBlank()) {
            val trackSelector = DefaultTrackSelector(context).apply {
                setParameters(
                    buildUponParameters()
                        .setForceHighestSupportedBitrate(true)
                        .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                        .setMaxVideoFrameRate(Int.MAX_VALUE)
                )
            }
            val httpFactory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(NativeGoogleDriveClient.authHeaders())
            val mediaSourceFactory = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, httpFactory))
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(mediaSourceFactory)
                .setTrackSelector(trackSelector)
                .build()
                .apply {
                    setSeekParameters(SeekParameters.CLOSEST_SYNC)
                    setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                    setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS)
                    setMediaItem(MediaItem.fromUri(Uri.parse(vUri)))
                    repeatMode = Player.REPEAT_MODE_ONE
                    volume = editedProject.volume
                    prepare()
                    playWhenReady = false
                }
        } else null
    }

    val audioPlayer = remember(editedProject.audioUri) {
        val aUri = editedProject.audioUri
        if (!aUri.isNullOrBlank()) {
            val httpFactory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(NativeGoogleDriveClient.authHeaders())
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, httpFactory)))
                .build().apply {
                setMediaItem(MediaItem.fromUri(Uri.parse(aUri)))
                repeatMode = Player.REPEAT_MODE_ONE
                volume = editedProject.volume
                prepare()
                playWhenReady = false
            }
        } else null
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    var wasPlayingBeforeBg by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, exoPlayer, audioPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    wasPlayingBeforeBg = exoPlayer?.isPlaying == true || isPlaying
                    exoPlayer?.pause()
                    audioPlayer?.pause()
                    playerViewRef?.onPause()
                }
                Lifecycle.Event.ON_RESUME -> {
                    playerViewRef?.onResume()
                    if (exoPlayer != null) {
                        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                        playerViewRef?.player = null
                        playerViewRef?.player = exoPlayer
                        exoPlayer.prepare()
                        exoPlayer.seekTo(pos)
                        if (wasPlayingBeforeBg) {
                            exoPlayer.play()
                            audioPlayer?.seekTo(pos)
                            audioPlayer?.play()
                            isPlaying = true
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(exoPlayer) { onDispose { exoPlayer?.release() } }
    DisposableEffect(audioPlayer) { onDispose { audioPlayer?.release() } }

    LaunchedEffect(editedProject.volume, layerVisible[5]) {
        val effectiveVol = if (layerVisible[5] == true) editedProject.volume else 0f
        exoPlayer?.volume = effectiveVol
        audioPlayer?.volume = effectiveVol
    }

    // Smooth 60fps playback & LIVE Speed-Ramp engine!
    LaunchedEffect(exoPlayer, audioPlayer, isPlaying, baseSpeed, loopEnabled, editedProject.shots, layerVisible[4]) {
        var lastAppliedSpeed = -1f
        while (true) {
            if (exoPlayer != null) {
                val pos = (exoPlayer.currentPosition.coerceAtLeast(0L)) / 1000.0
                playheadSecState.doubleValue = pos
                if (isPlaying != exoPlayer.isPlaying) isPlaying = exoPlayer.isPlaying

                val curShot = editedProject.shots.firstOrNull { pos >= it.t0 && pos < it.t1 }
                if (curShot != null) {
                    if (isPlaying && curShot.id != selectedShotId) selectedShotId = curShot.id
                    // LIVE SPEED-RAMP ON REAL VIDEO!
                    val rampMult = if (layerVisible[4] == true) {
                        val p = ((pos - curShot.t0) / (curShot.t1 - curShot.t0).coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1f)
                        when (curShot.ramp) {
                            "bullet_time_025" -> 0.35f
                            "hyper_burst_2x" -> 1.75f
                            "beat_drop_ramp" -> if (p < 0.45f) 1.45f else 0.55f
                            "ease_in_out_60" -> 0.85f + 0.3f * sin(p * PI).toFloat()
                            else -> 1.0f
                        }
                    } else 1.0f
                    val targetSpeed = (baseSpeed * rampMult).coerceIn(0.2f, 3.0f)
                    if (abs(targetSpeed - lastAppliedSpeed) > 0.04f) {
                        exoPlayer.setPlaybackSpeed(targetSpeed)
                        audioPlayer?.setPlaybackSpeed(targetSpeed)
                        lastAppliedSpeed = targetSpeed
                    }
                }
            } else if (isPlaying) {
                var next = playheadSecState.doubleValue + (0.016 * baseSpeed)
                if (next >= editedProject.duration) {
                    next = if (loopEnabled) 0.0 else editedProject.duration
                    if (!loopEnabled) isPlaying = false
                }
                playheadSecState.doubleValue = next
                val curShot = editedProject.shots.firstOrNull { next >= it.t0 && next < it.t1 }
                if (curShot != null && curShot.id != selectedShotId) selectedShotId = curShot.id
            }
            delay(16L)
        }
    }

    fun togglePlayPause() {
        if (exoPlayer != null) {
            if (exoPlayer.isPlaying) {
                exoPlayer.pause()
                audioPlayer?.pause()
                isPlaying = false
            } else {
                exoPlayer.play()
                audioPlayer?.seekTo(exoPlayer.currentPosition)
                audioPlayer?.play()
                isPlaying = true
            }
        } else {
            isPlaying = !isPlaying
            if (isPlaying) {
                audioPlayer?.seekTo((playheadSecState.doubleValue * 1000.0).toLong())
                audioPlayer?.play()
            } else {
                audioPlayer?.pause()
            }
        }
    }

    fun seekToSec(sec: Double) {
        val clamped = sec.coerceIn(0.0, editedProject.duration)
        playheadSecState.doubleValue = clamped
        val ms = (clamped * 1000.0).toLong()
        exoPlayer?.seekTo(ms)
        audioPlayer?.seekTo(ms)
        val s = editedProject.shots.firstOrNull { clamped >= it.t0 && clamped < it.t1 }
        if (s != null) selectedShotId = s.id
    }

    val activeShot = remember(editedProject.shots, selectedShotId) {
        editedProject.shots.firstOrNull { it.id == selectedShotId } ?: editedProject.shots.firstOrNull()
    }

    val timelineScroll = rememberScrollState()
    val pxPerSec = remember(zoomPct) { 84f * (zoomPct / 100f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // ========== 1. STYLISH TOP PRO BAR ==========
        if (!isFullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioBar)
                    .border(0.5.dp, StudioBorder)
                    .padding(horizontal = 6.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onBackToHome(editedProject) }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Home", tint = Color.White, modifier = Modifier.size(25.dp))
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        text = "RUDRA STUDIO  •  PRO",
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        fontSize = 12.5.sp,
                        letterSpacing = 0.7.sp,
                        maxLines = 1
                    )
                    Text(
                        text = "${editedProject.title}${if (hasUnsavedChanges) " • Edited" else ""}",
                        color = if (hasUnsavedChanges) SelectionGold else StudioMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { performUndo() }, enabled = undoStack.isNotEmpty() && !tracksLocked, modifier = Modifier.size(29.dp)) {
                    Icon(Icons.Default.Undo, contentDescription = "Undo", tint = if (undoStack.isNotEmpty() && !tracksLocked) Color.White else Color(0xFF434C61), modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = { performRedo() }, enabled = redoStack.isNotEmpty() && !tracksLocked, modifier = Modifier.size(29.dp)) {
                    Icon(Icons.Default.Redo, contentDescription = "Redo", tint = if (redoStack.isNotEmpty() && !tracksLocked) Color.White else Color(0xFF434C61), modifier = Modifier.size(17.dp))
                }
                IconButton(
                    onClick = {
                        onOpenGeminiChat(editedProject)
                            .onSuccess { toastMsg = it }
                            .onFailure { toastMsg = "Chat error: ${it.message}" }
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.Default.Forum, contentDescription = "Gemini Chat", tint = Color(0xFF93C5FD), modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(3.dp))
                Button(
                    onClick = { activeTool = if (activeTool == BottomTool.EXPORT) BottomTool.NONE else BottomTool.EXPORT },
                    colors = ButtonDefaults.buttonColors(containerColor = TrackActiveBlue, contentColor = Color.White),
                    shape = RoundedCornerShape(7.dp),
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Drive", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (toastMsg != null && !isFullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (tracksLocked) Color(0xFF33210B) else Color(0xFF142033))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(toastMsg!!, color = if (tracksLocked) LockAmber else SelectionGold, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Text("OK", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { toastMsg = null })
            }
        }

        // ========== 2. LIVE REAL-TIME GPU VIDEO VIEWPORT (SHOWS EVERY TRACK EDIT LIVE!) ==========
        LiveVideoViewport(
            modifier = Modifier
                .fillMaxWidth()
                .weight(if (isFullscreen) 1f else 0.40f),
            exoPlayer = exoPlayer,
            project = editedProject,
            playheadSecState = playheadSecState,
            layerVisible = layerVisible,
            isFullscreen = isFullscreen,
            baseSpeed = baseSpeed,
            onPlayerViewReady = { playerViewRef = it },
            onTogglePlay = { togglePlayPause() },
            onExitFullscreen = { isFullscreen = false },
            onCycleBaseSpeed = {
                baseSpeed = when (baseSpeed) {
                    1.0f -> 0.5f
                    0.5f -> 0.25f
                    else -> 1.0f
                }
            }
        )

        // ========== 3. ISOLATED SCRUBBER & TRANSPORT BAR ==========
        IsolatedPlaybackControls(
            playheadSecState = playheadSecState,
            duration = editedProject.duration,
            isPlaying = isPlaying,
            loopEnabled = loopEnabled,
            isFullscreen = isFullscreen,
            onSeek = { seekToSec(it) },
            onTogglePlay = { togglePlayPause() },
            onNextCut = {
                val cur = playheadSecState.doubleValue
                val next = editedProject.shots.firstOrNull { it.t0 > cur + 0.05 } ?: editedProject.shots.firstOrNull()
                if (next != null) seekToSec(next.t0)
            },
            onToggleLoop = {
                loopEnabled = !loopEnabled
                val mode = if (loopEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                exoPlayer?.repeatMode = mode
                audioPlayer?.repeatMode = mode
            },
            onToggleFullscreen = { isFullscreen = !isFullscreen }
        )

        if (!isFullscreen) {
            // ========== 4. ACTION RIBBON (+, Layers, Strict Lock, Drive, Zoom) ==========
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioBg)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    RibbonBtn(Icons.Default.Add, "", false) { onImportMedia() }
                    RibbonBtn(Icons.Default.Layers, "Layers", activeTool == BottomTool.LAYER_STACK) {
                        activeTool = if (activeTool == BottomTool.LAYER_STACK) BottomTool.NONE else BottomTool.LAYER_STACK
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (tracksLocked) Color(0xFF452408) else StudioPanel)
                            .border(1.dp, if (tracksLocked) LockAmber else StudioBorder, RoundedCornerShape(6.dp))
                            .clickable {
                                tracksLocked = !tracksLocked
                                toastMsg = if (tracksLocked) "LOCK ON • All layers protected" else "LOCK OFF • All layers editable"
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (tracksLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = "Lock",
                            tint = if (tracksLocked) LockAmber else Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (tracksLocked) "Locked" else "Lock",
                            color = if (tracksLocked) LockAmber else Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    RibbonBtn(
                        if (connectedFolderName != null) Icons.Default.CloudDone else Icons.Default.Folder,
                        "Drive",
                        connectedFolderName != null
                    ) { onConnectDriveFolder() }
                }

                Text(
                    text = "$zoomPct%",
                    color = Color.White,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(StudioPanel)
                        .border(1.dp, StudioBorder, RoundedCornerShape(5.dp))
                        .clickable {
                            zoomPct = when (zoomPct) {
                                100 -> 150
                                150 -> 200
                                200 -> 75
                                else -> 100
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            // ========== 5. CONTEXTUAL LAYER EDITOR DRAWER ==========
            if (activeTool != BottomTool.NONE) {
                ContextualToolSheet(
                    tool = activeTool,
                    project = editedProject,
                    activeShot = activeShot,
                    currentSec = playheadSecState.doubleValue,
                    speed = baseSpeed,
                    tracksLocked = tracksLocked,
                    layerVisible = layerVisible,
                    connectedFolderName = connectedFolderName,
                    onSpeedChange = { s -> baseSpeed = s },
                    onUpdateShot = { updatedShot ->
                        applyEdit("Applied to S%02d (Live Preview)".format(updatedShot.id)) { proj ->
                            proj.copy(shots = proj.shots.map { if (it.id == updatedShot.id) updatedShot else it })
                        }
                    },
                    onSplitShot = {
                        val shot = activeShot ?: return@ContextualToolSheet
                        val splitAt = playheadSecState.doubleValue
                        if (splitAt > shot.t0 + 0.15 && splitAt < shot.t1 - 0.15) {
                            applyEdit("Split S%02d at %.2fs".format(shot.id, splitAt)) { proj ->
                                val nextId = (proj.shots.maxOfOrNull { it.id } ?: 0) + 1
                                val list = mutableListOf<ShotItem>()
                                proj.shots.forEach { s ->
                                    if (s.id == shot.id) {
                                        list.add(s.copy(t1 = splitAt))
                                        list.add(s.copy(id = nextId, t0 = splitAt, label = "${s.label} B"))
                                    } else {
                                        list.add(s)
                                    }
                                }
                                proj.copy(shots = list)
                            }
                        } else {
                            toastMsg = "Move playhead inside S%02d to split".format(shot.id)
                        }
                    },
                    onDuplicateShot = {
                        val shot = activeShot ?: return@ContextualToolSheet
                        applyEdit("Duplicated S%02d".format(shot.id)) { proj ->
                            val dur = (shot.t1 - shot.t0).coerceAtLeast(0.5)
                            val nextId = (proj.shots.maxOfOrNull { it.id } ?: 0) + 1
                            val lastEnd = proj.shots.maxOfOrNull { it.t1 } ?: proj.duration
                            val newShot = shot.copy(id = nextId, t0 = lastEnd, t1 = lastEnd + dur, label = "${shot.label} Copy")
                            proj.copy(shots = proj.shots + newShot, duration = maxOf(proj.duration, lastEnd + dur))
                        }
                    },
                    onDeleteShot = {
                        val shot = activeShot ?: return@ContextualToolSheet
                        if (editedProject.shots.size <= 1) {
                            toastMsg = "Cannot delete the last clip"
                            return@ContextualToolSheet
                        }
                        applyEdit("Deleted S%02d".format(shot.id)) { proj ->
                            val remaining = proj.shots.filterNot { it.id == shot.id }
                            selectedShotId = remaining.first().id
                            proj.copy(shots = remaining)
                        }
                    },
                    onUpdateLut = { lut -> applyEdit("LUT: $lut") { it.copy(lutPreset = lut) } },
                    onUpdateAdjust = { exp, con, sat -> applyEdit { it.copy(exposure = exp, contrast = con, saturation = sat) } },
                    onVolumeChange = { vol -> applyEdit { it.copy(volume = vol) } },
                    onImportAudio = {
                        if (tracksLocked) toastMsg = "Layers LOCKED — Turn Lock OFF to change audio"
                        else onImportAudio()
                    },
                    onAddBeatAtPlayhead = {
                        val t = (playheadSecState.doubleValue * 100.0).roundToInt() / 100.0
                        applyEdit("Beat added @ ${fmtTime(t)}") { proj ->
                            proj.copy(beats = (proj.beats + t).distinct().sorted())
                        }
                    },
                    onDeleteNearestBeat = {
                        val cur = playheadSecState.doubleValue
                        val nearest = editedProject.beats.minByOrNull { abs(it - cur) }
                        if (nearest != null) {
                            applyEdit("Removed beat @ ${fmtTime(nearest)}") { proj ->
                                proj.copy(beats = proj.beats.filterNot { it == nearest })
                            }
                        }
                    },
                    onUpdateBpm = { delta -> applyEdit { proj -> proj.copy(bpm = (proj.bpm + delta).coerceIn(60.0, 240.0)) } },
                    onToggleLayer = { idx ->
                        if (tracksLocked) toastMsg = "Layers LOCKED — Unlock to toggle visibility"
                        else layerVisible[idx] = !(layerVisible[idx] ?: true)
                    },
                    onJumpToTime = { seekToSec(it) },
                    onSaveDriveFolder = {
                        onSaveToDriveFolder(editedProject)
                            .onSuccess { name ->
                                hasUnsavedChanges = false
                                toastMsg = "Saved to Google Drive: $name"
                            }
                            .onFailure { toastMsg = it.message ?: "Connect Drive folder first" }
                    },
                    onUploadDriveApp = {
                        onUploadToGoogleDrive(editedProject)
                            .onFailure { toastMsg = "Drive upload error: ${it.message}" }
                    },
                    onShareExport = {
                        onShareExport(editedProject)
                            .onFailure { toastMsg = "Share error: ${it.message}" }
                    },
                    onConnectDrive = onConnectDriveFolder,
                    onClose = { activeTool = BottomTool.NONE }
                )
            }

            // ========== 6. 60FPS MULTI-LAYER 6-TRACK TIMELINE ==========
            val totalTimelineWidthDp = remember(editedProject.duration, pxPerSec) {
                (editedProject.duration * pxPerSec).dp.coerceAtLeast(540.dp)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.60f)
                    .background(Color(0xFF080A10))
            ) {
                Row(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Column(modifier = Modifier.width(102.dp)) {
                        Spacer(Modifier.height(22.dp))
                        TrackHeaderCell("TRACK 1", "Animations", selectedTrack == 1, layerVisible[1] == true, tracksLocked, TrackGold) {
                            selectedTrack = 1
                            if (!tracksLocked) activeTool = BottomTool.ANIMATION else toastMsg = "Layers LOCKED"
                        }
                        TrackHeaderCell("TRACK 2", "Main Video", selectedTrack == 2, layerVisible[2] == true, tracksLocked, TrackActiveBlue) {
                            selectedTrack = 2
                            if (!tracksLocked) activeTool = BottomTool.EDIT_CLIP else toastMsg = "Layers LOCKED"
                        }
                        TrackHeaderCell("TRACK 3", "Effects / VFX", selectedTrack == 3, layerVisible[3] == true, tracksLocked, Color(0xFF38BDF8)) {
                            selectedTrack = 3
                            if (!tracksLocked) activeTool = BottomTool.EFFECTS else toastMsg = "Layers LOCKED"
                        }
                        TrackHeaderCell("TRACK 4", "Ramp & LUT", selectedTrack == 4, layerVisible[4] == true, tracksLocked, TrackPurpleLine) {
                            selectedTrack = 4
                            if (!tracksLocked) activeTool = BottomTool.FILTERS else toastMsg = "Layers LOCKED"
                        }
                        TrackHeaderCell("TRACK 5", "Audio - A1", selectedTrack == 5, layerVisible[5] == true, tracksLocked, Color(0xFF2DD4BF)) {
                            selectedTrack = 5
                            if (!tracksLocked) activeTool = BottomTool.AUDIO else toastMsg = "Layers LOCKED"
                        }
                        TrackHeaderCell("TRACK 6", "Beat Markers", selectedTrack == 6, layerVisible[6] == true, tracksLocked, Color(0xFF4ADE80)) {
                            selectedTrack = 6
                            if (!tracksLocked) activeTool = BottomTool.BEATS else toastMsg = "Layers LOCKED"
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(timelineScroll)
                    ) {
                        Column(modifier = Modifier.width(totalTimelineWidthDp + 86.dp)) {
                            // Time Ruler
                            Row(
                                modifier = Modifier
                                    .width(totalTimelineWidthDp)
                                    .height(22.dp)
                                    .background(StudioBar)
                                    .padding(top = 3.dp)
                            ) {
                                val totalSecs = editedProject.duration.toInt() + 1
                                for (s in 0 until totalSecs step 2) {
                                    Box(modifier = Modifier.width((2 * pxPerSec).dp)) {
                                        Text(
                                            text = "00:%02d".format(s),
                                            color = StudioMuted,
                                            fontSize = 9.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.padding(start = 3.dp)
                                        )
                                    }
                                }
                            }

                            // TRACK 1: ANIMATIONS
                            TimelineTrackRow(visible = layerVisible[1] == true) {
                                editedProject.shots.forEach { s ->
                                    val w = ((s.t1 - s.t0) * pxPerSec).dp.coerceAtLeast(38.dp)
                                    val isBlank = s.anim == "none" || s.anim.isBlank()
                                    TrackClipBlock(
                                        width = w,
                                        title = if (isBlank) "" else s.anim,
                                        bg = if (isBlank) Color.Transparent else TrackGold.copy(alpha = 0.85f),
                                        border = if (isBlank) Color(0xFF202636) else SelectionGold,
                                        isBlank = isBlank,
                                        selected = selectedShotId == s.id
                                    ) {
                                        selectedTrack = 1
                                        selectedShotId = s.id
                                        seekToSec(s.t0)
                                        if (!tracksLocked) activeTool = BottomTool.ANIMATION
                                        else toastMsg = "Layers LOCKED — Unlock to edit Animation"
                                    }
                                }
                            }

                            // TRACK 2: MAIN VIDEO CLIP
                            TimelineTrackRow(visible = layerVisible[2] == true) {
                                editedProject.shots.forEachIndexed { i, s ->
                                    val w = ((s.t1 - s.t0) * pxPerSec).dp.coerceAtLeast(46.dp)
                                    Box(modifier = Modifier.width(w).fillMaxHeight()) {
                                        TrackClipBlock(
                                            width = w,
                                            title = "S%02d • %s".format(s.id, s.label),
                                            bg = TrackVideoBlue,
                                            border = if (selectedShotId == s.id) SelectionGold else Color(0xFF475569),
                                            isBlank = false,
                                            selected = selectedShotId == s.id
                                        ) {
                                            selectedTrack = 2
                                            selectedShotId = s.id
                                            seekToSec(s.t0)
                                            if (!tracksLocked) activeTool = BottomTool.EDIT_CLIP
                                            else toastMsg = "Layers LOCKED — Unlock to edit Clip"
                                        }
                                        if (i > 0 && s.trans != "none") {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.CenterStart)
                                                    .size(18.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(Color(0xEE11141C))
                                                    .border(1.dp, SelectionGold, RoundedCornerShape(4.dp)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("⋈", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }

                            // TRACK 3: EFFECTS / VFX
                            TimelineTrackRow(visible = layerVisible[3] == true) {
                                editedProject.shots.forEach { s ->
                                    val w = ((s.t1 - s.t0) * pxPerSec).dp.coerceAtLeast(38.dp)
                                    val isBlank = s.vfx == "none" || s.vfx.isBlank()
                                    TrackClipBlock(
                                        width = w,
                                        title = if (isBlank) "" else s.vfx,
                                        bg = if (isBlank) Color.Transparent else TrackActiveBlue,
                                        border = if (isBlank) Color(0xFF202636) else Color(0xFF93C5FD),
                                        isBlank = isBlank,
                                        selected = selectedShotId == s.id,
                                        showHandles = !isBlank
                                    ) {
                                        selectedTrack = 3
                                        selectedShotId = s.id
                                        seekToSec(s.t0)
                                        if (!tracksLocked) activeTool = BottomTool.EFFECTS
                                        else toastMsg = "Layers LOCKED — Unlock to edit VFX"
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .padding(start = 6.dp)
                                        .width(52.dp)
                                        .height(42.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .border(1.dp, StudioMuted.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                        .clickable { onImportMedia() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("+", color = StudioMuted, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            // TRACK 4: RAMP & LUT
                            TimelineTrackRow(visible = layerVisible[4] == true) {
                                Box(
                                    modifier = Modifier
                                        .width(totalTimelineWidthDp)
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(TrackPurple.copy(alpha = 0.65f))
                                        .border(1.dp, TrackPurpleLine.copy(alpha = 0.7f), RoundedCornerShape(7.dp))
                                        .clickable {
                                            selectedTrack = 4
                                            if (!tracksLocked) activeTool = BottomTool.FILTERS
                                            else toastMsg = "Layers LOCKED — Unlock to edit LUT/Ramp"
                                        }
                                ) {
                                    Text(
                                        "${editedProject.lutPreset} • ${activeShot?.ramp ?: "linear_silk"}",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(start = 8.dp, top = 3.dp)
                                    )
                                    Canvas(modifier = Modifier.fillMaxSize().padding(top = 18.dp, bottom = 6.dp, start = 8.dp, end = 8.dp)) {
                                        val w = size.width
                                        val h = size.height
                                        val pts = listOf(
                                            Offset(0f, h * 0.7f), Offset(w * 0.22f, h * 0.75f),
                                            Offset(w * 0.37f, h * 0.2f), Offset(w * 0.62f, h * 0.55f),
                                            Offset(w * 0.75f, h * 0.15f), Offset(w, h * 0.65f)
                                        )
                                        val path = Path().apply {
                                            moveTo(pts.first().x, pts.first().y)
                                            for (i in 1 until pts.size) {
                                                val prev = pts[i - 1]
                                                val curr = pts[i]
                                                val midX = (prev.x + curr.x) / 2f
                                                cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                                            }
                                        }
                                        drawPath(path, TrackPurpleLine, style = Stroke(width = 3.2f))
                                        pts.forEach { p ->
                                            drawCircle(Color.White, radius = 5.5f, center = p)
                                            drawCircle(TrackPurple, radius = 2.8f, center = p)
                                        }
                                    }
                                }
                            }

                            // TRACK 5: GPU CANVAS WAVEFORM
                            TimelineTrackRow(visible = layerVisible[5] == true) {
                                val bars = remember(editedProject.waveBars) {
                                    if (editedProject.waveBars.isNotEmpty()) editedProject.waveBars.take(120) else List(80) { 0.45f }
                                }
                                Box(
                                    modifier = Modifier
                                        .width(totalTimelineWidthDp)
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(TrackTeal.copy(alpha = 0.68f))
                                        .border(1.dp, Color(0xFF2DD4BF).copy(alpha = 0.6f), RoundedCornerShape(7.dp))
                                        .clickable {
                                            selectedTrack = 5
                                            if (!tracksLocked) activeTool = BottomTool.AUDIO
                                            else toastMsg = "Layers LOCKED — Unlock to edit Audio"
                                        }
                                ) {
                                    Text(
                                        "♪ ${editedProject.audioTitle} • ${editedProject.bpm.toInt()} BPM • Vol ${(editedProject.volume * 100).toInt()}%",
                                        color = Color.White,
                                        fontSize = 9.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = 8.dp, top = 2.dp)
                                    )
                                    Canvas(modifier = Modifier.fillMaxSize().padding(top = 16.dp, bottom = 4.dp, start = 6.dp, end = 6.dp)) {
                                        val count = bars.size.coerceAtLeast(1)
                                        val slotW = size.width / count
                                        val barW = (slotW * 0.65f).coerceAtLeast(2f)
                                        val barColor = Color(0xFF99F6E4)
                                        for (i in 0 until count) {
                                            val amp = bars[i].coerceIn(0.15f, 1.0f)
                                            val bh = size.height * amp
                                            drawRoundRect(
                                                color = barColor,
                                                topLeft = Offset(i * slotW, (size.height - bh) / 2f),
                                                size = Size(barW, bh),
                                                cornerRadius = CornerRadius(2f, 2f)
                                            )
                                        }
                                    }
                                }
                            }

                            // TRACK 6: BEAT MARKERS
                            TimelineTrackRow(visible = layerVisible[6] == true) {
                                Box(
                                    modifier = Modifier
                                        .width(totalTimelineWidthDp)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(TrackGreen.copy(alpha = 0.65f))
                                        .border(1.dp, Color(0xFF4ADE80).copy(alpha = 0.55f), RoundedCornerShape(7.dp))
                                        .clickable {
                                            selectedTrack = 6
                                            if (!tracksLocked) activeTool = BottomTool.BEATS
                                            else toastMsg = "Layers LOCKED — Unlock to edit Beats"
                                        }
                                ) {
                                    Text(
                                        "BEAT SYNC • ${editedProject.bpm.toInt()} BPM • ${editedProject.beats.size} Markers",
                                        color = Color.White,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(start = 8.dp, top = 3.dp)
                                    )
                                    Canvas(modifier = Modifier.fillMaxSize().padding(top = 18.dp, bottom = 4.dp)) {
                                        val dur = editedProject.duration.coerceAtLeast(0.1)
                                        editedProject.beats.forEach { b ->
                                            val x = ((b / dur) * size.width).toFloat().coerceIn(4f, size.width - 4f)
                                            drawCircle(SelectionGold, radius = 4.5f, center = Offset(x, size.height / 2f))
                                        }
                                    }
                                }
                            }
                        }

                        IsolatedPlayheadOverlay(playheadSecState = playheadSecState, pxPerSec = pxPerSec)
                    }
                }
            }

            // ========== 7. BOTTOM PRO TOOL DOCK ==========
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioBar)
                    .border(0.5.dp, StudioBorder)
                    .padding(vertical = 7.dp, horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DockItem(Icons.Default.ContentCut, "Edit", activeTool == BottomTool.EDIT_CLIP) {
                    activeTool = if (activeTool == BottomTool.EDIT_CLIP) BottomTool.NONE else BottomTool.EDIT_CLIP
                }
                DockItem(Icons.Default.Speed, "Speed", activeTool == BottomTool.SPEED) {
                    activeTool = if (activeTool == BottomTool.SPEED) BottomTool.NONE else BottomTool.SPEED
                }
                DockItem(Icons.Default.Animation, "Animation", activeTool == BottomTool.ANIMATION) {
                    activeTool = if (activeTool == BottomTool.ANIMATION) BottomTool.NONE else BottomTool.ANIMATION
                }
                DockItem(Icons.Default.FilterNone, "Effects", activeTool == BottomTool.EFFECTS) {
                    activeTool = if (activeTool == BottomTool.EFFECTS) BottomTool.NONE else BottomTool.EFFECTS
                }
                DockItem(Icons.Default.Tune, "Filters", activeTool == BottomTool.FILTERS) {
                    activeTool = if (activeTool == BottomTool.FILTERS) BottomTool.NONE else BottomTool.FILTERS
                }
                DockItem(Icons.Default.MusicNote, "Audio", activeTool == BottomTool.AUDIO) {
                    activeTool = if (activeTool == BottomTool.AUDIO) BottomTool.NONE else BottomTool.AUDIO
                }
                DockItem(Icons.Default.GraphicEq, "Beats", activeTool == BottomTool.BEATS) {
                    activeTool = if (activeTool == BottomTool.BEATS) BottomTool.NONE else BottomTool.BEATS
                }
                DockItem(Icons.Default.Contrast, "Adjust", activeTool == BottomTool.ADJUST) {
                    activeTool = if (activeTool == BottomTool.ADJUST) BottomTool.NONE else BottomTool.ADJUST
                }
            }
        }
    }
}

/**
 * LIVE REAL-TIME GPU VIEWPORT:
 * Renders Track 1 (Animations), Track 2 (Transitions), Track 3 (VFX), Track 4 (LUT/Grade),
 * Track 6 (Beat Pulse), and Adjust (Exposure/Contrast/Saturation) LIVE over the video!
 */
@Composable
private fun LiveVideoViewport(
    modifier: Modifier,
    exoPlayer: ExoPlayer?,
    project: StudioProject,
    playheadSecState: DoubleState,
    layerVisible: Map<Int, Boolean>,
    isFullscreen: Boolean,
    baseSpeed: Float,
    onPlayerViewReady: (PlayerView) -> Unit,
    onTogglePlay: () -> Unit,
    onExitFullscreen: () -> Unit,
    onCycleBaseSpeed: () -> Unit
) {
    val curSec = playheadSecState.doubleValue
    val curShot = project.shots.firstOrNull { curSec >= it.t0 && curSec < it.t1 } ?: project.shots.firstOrNull()
    val shotProgress = if (curShot != null) {
        ((curSec - curShot.t0) / (curShot.t1 - curShot.t0).coerceAtLeast(0.05)).toFloat().coerceIn(0f, 1f)
    } else 0f
    val elapsedInShot = if (curShot != null) (curSec - curShot.t0).coerceAtLeast(0.0).toFloat() else 0f

    // 1. LIVE TRACK 1 ANIMATION + TRACK 2 TRANSITION GPU TRANSFORMS
    var scale = 1.0f
    var tx = 0f
    var ty = 0f
    var rotZ = 0f
    var videoAlpha = 1.0f
    var barFraction = 0f

    if (curShot != null && layerVisible[1] == true) {
        when (curShot.anim) {
            "zoom_punch_in" -> scale *= (1.0f + 0.24f * shotProgress)
            "kinetic_drift" -> {
                scale *= 1.12f
                tx += (shotProgress - 0.5f) * 46f
            }
            "cinema_bars_open" -> barFraction = (1f - shotProgress).coerceIn(0f, 1f) * 0.14f
            "cinema_bars_close" -> barFraction = shotProgress.coerceIn(0f, 1f) * 0.14f
            "reverse_whip" -> {
                scale *= (1.22f - 0.22f * shotProgress)
                tx += (1f - shotProgress) * 32f
            }
            "shake_impact" -> {
                scale *= 1.08f
                tx += sin(curSec * 42.0).toFloat() * 14f
                ty += cos(curSec * 38.0).toFloat() * 10f
            }
            "slide_reveal" -> tx += (1f - shotProgress.coerceAtMost(0.35f) / 0.35f) * 90f
            "spin_snap" -> {
                scale *= 1.12f
                rotZ += (1f - shotProgress.coerceAtMost(0.35f) / 0.35f) * 14f
            }
        }
    }

    // LIVE TRACK 2 TRANSITION (First 0.28s of shot)
    val transP = (elapsedInShot / 0.28f).coerceIn(0f, 1f)
    if (curShot != null && transP < 1f && layerVisible[2] == true) {
        when (curShot.trans) {
            "whip_pan" -> tx += (1f - transP) * 140f
            "zoom_blur" -> scale *= (1.32f - 0.32f * transP)
            "cross_dissolve" -> videoAlpha *= transP
        }
    }

    // LIVE TRACK 6 BEAT HIT PULSE
    val onBeat = layerVisible[6] == true && project.beats.any { abs(it - curSec) < 0.06 }

    Box(
        modifier = modifier.background(Color(0xFF04060A)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .aspectRatio(9f / 16f)
                .clip(RoundedCornerShape(if (isFullscreen) 0.dp else 10.dp))
                .background(Color(0xFF0D111A))

                .clickable { onTogglePlay() },
            contentAlignment = Alignment.Center
        ) {
            // Video Layer with REAL-TIME GPU graphicsLayer transforms!
            if (exoPlayer != null && layerVisible[2] == true) {
                val hasTransform = scale != 1.0f || tx != 0f || ty != 0f || rotZ != 0f || videoAlpha != 1.0f
                val videoMod = if (hasTransform) {
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = tx
                        translationY = ty
                        rotationZ = rotZ
                        alpha = videoAlpha
                    }
                } else {
                    Modifier.fillMaxSize()
                }
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                            setKeepContentOnPlayerReset(true)
                            onPlayerViewReady(this)
                        }
                    },
                    modifier = videoMod
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(12.dp)) {
                    Icon(Icons.Default.Movie, contentDescription = null, tint = SelectionGold, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(if (layerVisible[2] != true) "Video Track Hidden" else "Drive Cloud Viewport", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }

            // LIVE GPU CANVAS OVERLAY: Track 3 VFX + Track 4 LUT + Track 2 Flash/Glitch + Adjust + Cinema Bars!
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // A. TRACK 4 LUT & ADJUST COLOR GRADING
                if (layerVisible[4] == true) {
                    val lutColor = when (project.lutPreset) {
                        "Giallo Orion Gold-Obsidian" -> Color(0xFFF5C518).copy(alpha = 0.10f)
                        "Cyberpunk Teal-Orange" -> Color(0xFF06B6D4).copy(alpha = 0.14f)
                        "Noir High-Contrast" -> Color(0xFF090D16).copy(alpha = 0.24f)
                        "Emerald Cinema" -> Color(0xFF10B981).copy(alpha = 0.14f)
                        "Warm Sunset 35mm" -> Color(0xFFF97316).copy(alpha = 0.14f)
                        else -> Color.Transparent
                    }
                    if (lutColor != Color.Transparent) drawRect(lutColor)
                }

                // Exposure / Contrast / Saturation visual grading
                if (project.exposure < 0.48f) {
                    drawRect(Color.Black.copy(alpha = ((0.5f - project.exposure) * 0.85f).coerceIn(0f, 0.7f)))
                } else if (project.exposure > 0.52f) {
                    drawRect(Color.White.copy(alpha = ((project.exposure - 0.5f) * 0.55f).coerceIn(0f, 0.45f)))
                }
                if (project.contrast > 0.53f) {
                    val cAlpha = ((project.contrast - 0.55f) * 0.55f).coerceIn(0f, 0.35f)
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = cAlpha)),
                            center = Offset(w / 2f, h / 2f),
                            radius = h * 0.65f
                        )
                    )
                }
                if (project.saturation < 0.47f) {
                    drawRect(Color(0xFF64748B).copy(alpha = ((0.5f - project.saturation) * 0.55f).coerceIn(0f, 0.35f)))
                } else if (project.saturation > 0.55f) {
                    drawRect(Color(0xFFF59E0B).copy(alpha = ((project.saturation - 0.6f) * 0.25f).coerceIn(0f, 0.18f)))
                }

                // B. LIVE TRACK 3 VFX
                if (curShot != null && layerVisible[3] == true) {
                    when (curShot.vfx) {
                        "rgb_chroma_split" -> {
                            drawRect(Color(0xFFEF4444).copy(alpha = 0.18f), topLeft = Offset(0f, 0f), size = Size(w * 0.08f, h))
                            drawRect(Color(0xFF06B6D4).copy(alpha = 0.18f), topLeft = Offset(w * 0.92f, 0f), size = Size(w * 0.08f, h))
                            for (i in 0 until 8) {
                                val y = ((curSec * 120 + i * 37) % h.toDouble()).toFloat()
                                drawLine(Color(0xFF22D3EE).copy(alpha = 0.35f), Offset(0f, y), Offset(w, y), strokeWidth = 2f)
                            }
                        }
                        "obsidian_fade_out" -> {
                            drawRect(Color.Black.copy(alpha = (shotProgress * 0.85f).coerceIn(0f, 0.85f)))
                        }
                        "neon_edge_glow" -> {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    listOf(Color(0xFF3B82F6).copy(alpha = 0.38f), Color.Transparent, Color(0xFFA855F7).copy(alpha = 0.38f))
                                )
                            )
                        }
                        "film_grain_35mm" -> {
                            val seed = (curSec * 24).toInt()
                            for (i in 0 until 36) {
                                val gx = ((seed * 73 + i * 197) % 100) / 100f * w
                                val gy = ((seed * 41 + i * 313) % 100) / 100f * h
                                drawCircle(Color.White.copy(alpha = 0.22f), radius = 1.8f, center = Offset(gx, gy))
                            }
                        }
                        "lens_flare" -> {
                            val fx = w * (0.2f + 0.6f * shotProgress)
                            val fy = h * 0.28f
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(Color(0xFFFDE047).copy(alpha = 0.55f), Color(0xFF38BDF8).copy(alpha = 0.22f), Color.Transparent),
                                    center = Offset(fx, fy),
                                    radius = w * 0.45f
                                ),
                                radius = w * 0.45f,
                                center = Offset(fx, fy)
                            )
                            drawLine(Color(0xFF93C5FD).copy(alpha = 0.55f), Offset(0f, fy), Offset(w, fy), strokeWidth = 3f)
                        }
                        "radial_zoom_blur" -> {
                            drawRect(
                                brush = Brush.radialGradient(
                                    listOf(Color.Transparent, Color(0xFF0F172A).copy(alpha = 0.55f)),
                                    center = Offset(w / 2f, h / 2f),
                                    radius = w * 0.62f
                                )
                            )
                        }
                        "strobe_beat" -> {
                            val pulse = abs(sin(curSec * 18.0)).toFloat()
                            if (pulse > 0.72f) drawRect(Color.White.copy(alpha = (pulse - 0.72f) * 1.3f))
                        }
                        "halftone_pulse" -> {
                            val r = 2.2f + 1.5f * abs(sin(curSec * 10.0)).toFloat()
                            var y = 14f
                            while (y < h) {
                                var x = 14f
                                while (x < w) {
                                    drawCircle(Color.White.copy(alpha = 0.14f), radius = r, center = Offset(x, y))
                                    x += 26f
                                }
                                y += 26f
                            }
                        }
                    }
                }

                // C. LIVE TRACK 2 FLASH / GLITCH / LUMA TRANSITION
                if (curShot != null && transP < 1f && layerVisible[2] == true) {
                    when (curShot.trans) {
                        "flash_cut" -> drawRect(Color.White.copy(alpha = (1f - transP) * 0.85f))
                        "glitch_slice" -> {
                            drawRect(Color(0xFFEF4444).copy(alpha = (1f - transP) * 0.45f), topLeft = Offset(0f, h * 0.25f), size = Size(w, h * 0.12f))
                            drawRect(Color(0xFF06B6D4).copy(alpha = (1f - transP) * 0.45f), topLeft = Offset(0f, h * 0.62f), size = Size(w, h * 0.10f))
                        }
                        "luma_wipe" -> drawRect(Color.Black.copy(alpha = 0.9f), topLeft = Offset(w * transP, 0f), size = Size(w * (1f - transP), h))
                    }
                }

                // D. CINEMA LETTERBOX BARS
                if (barFraction > 0.005f) {
                    val bh = h * barFraction
                    drawRect(Color.Black, topLeft = Offset(0f, 0f), size = Size(w, bh))
                    drawRect(Color.Black, topLeft = Offset(0f, h - bh), size = Size(w, bh))
                }
            }

            // Active Live FX Badge
            if (curShot != null && !isFullscreen) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp, start = 6.dp, end = 6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xD9090C12))
                        .border(1.dp, SelectionGold.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    val tags = buildList {
                        add("S%02d".format(curShot.id))
                        if (curShot.anim != "none") add(curShot.anim)
                        if (curShot.vfx != "none") add(curShot.vfx)
                    }.joinToString(" • ")
                    Text(tags, color = Color.White, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        if (isFullscreen) {
            IconButton(
                onClick = onExitFullscreen,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xCC111622))
                    .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
            ) {
                Icon(Icons.Default.ChevronLeft, contentDescription = "Exit Fullscreen", tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xCC131824))
                .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
                .clickable { onCycleBaseSpeed() }
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text("${project.fps}fps • ${baseSpeed}x ▾", color = Color(0xFFDDE2EE), fontSize = 10.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun IsolatedPlayheadOverlay(playheadSecState: DoubleState, pxPerSec: Float) {
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .offset {
                val xDp = (playheadSecState.doubleValue * pxPerSec).toFloat()
                IntOffset(with(density) { xDp.dp.roundToPx() }, 0)
            }
            .width(2.dp)
            .height(330.dp)
            .background(PlayheadRed)
    )
    Box(
        modifier = Modifier
            .offset {
                val xDp = (playheadSecState.doubleValue * pxPerSec).toFloat() - 5f
                IntOffset(with(density) { xDp.dp.roundToPx() }, with(density) { 2.dp.roundToPx() })
            }
            .size(12.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(PlayheadRed)
    )
}

@Composable
private fun IsolatedPlaybackControls(
    playheadSecState: DoubleState,
    duration: Double,
    isPlaying: Boolean,
    loopEnabled: Boolean,
    isFullscreen: Boolean,
    onSeek: (Double) -> Unit,
    onTogglePlay: () -> Unit,
    onNextCut: () -> Unit,
    onToggleLoop: () -> Unit,
    onToggleFullscreen: () -> Unit
) {
    val cur = playheadSecState.doubleValue
    Slider(
        value = (cur / duration.coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1f),
        onValueChange = { onSeek(it * duration) },
        colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = SelectionGold,
            inactiveTrackColor = Color(0xFF252D40)
        ),
        modifier = Modifier.fillMaxWidth().height(20.dp).padding(horizontal = 6.dp)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioBar)
            .padding(horizontal = 12.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("${fmtTime(cur)} / ${fmtTime(duration)}", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconButton(onClick = onTogglePlay, modifier = Modifier.size(32.dp)) {
                Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Play/Pause", tint = Color.White, modifier = Modifier.size(24.dp))
            }
            IconButton(onClick = onNextCut, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.SkipNext, contentDescription = "Next Cut", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = onToggleLoop, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Repeat, contentDescription = "Loop", tint = if (loopEnabled) SelectionGold else StudioMuted, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(30.dp)) {
                Icon(if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, contentDescription = "Fullscreen", tint = Color.White, modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun ContextualToolSheet(
    tool: BottomTool,
    project: StudioProject,
    activeShot: ShotItem?,
    currentSec: Double,
    speed: Float,
    tracksLocked: Boolean,
    layerVisible: Map<Int, Boolean>,
    connectedFolderName: String?,
    onSpeedChange: (Float) -> Unit,
    onUpdateShot: (ShotItem) -> Unit,
    onSplitShot: () -> Unit,
    onDuplicateShot: () -> Unit,
    onDeleteShot: () -> Unit,
    onUpdateLut: (String) -> Unit,
    onUpdateAdjust: (Float, Float, Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onImportAudio: () -> Unit,
    onAddBeatAtPlayhead: () -> Unit,
    onDeleteNearestBeat: () -> Unit,
    onUpdateBpm: (Double) -> Unit,
    onToggleLayer: (Int) -> Unit,
    onJumpToTime: (Double) -> Unit,
    onSaveDriveFolder: () -> Unit,
    onUploadDriveApp: () -> Unit,
    onShareExport: () -> Unit,
    onConnectDrive: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 225.dp)
            .background(StudioPanel)
            .border(1.dp, if (tracksLocked && tool != BottomTool.EXPORT) LockAmber else StudioBorder)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tool.name.replace("_", " "), color = SelectionGold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                if (tracksLocked && tool != BottomTool.EXPORT) {
                    Text(
                        "LOCKED",
                        color = LockAmber,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF452408)).padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(4.dp))

        when (tool) {
            BottomTool.EDIT_CLIP -> {
                if (activeShot == null) {
                    Text("Select a clip on Track 2 to edit.", color = StudioMuted, fontSize = 11.sp)
                } else {
                    Text("S%02d • %s (%.2fs – %.2fs)".format(activeShot.id, activeShot.label, activeShot.t0, activeShot.t1), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        ActionChip("Split Here", !tracksLocked) { onSplitShot() }
                        ActionChip("Trim -0.2s", !tracksLocked) { onUpdateShot(activeShot.copy(t1 = (activeShot.t1 - 0.2).coerceAtLeast(activeShot.t0 + 0.3))) }
                        ActionChip("Extend +0.2s", !tracksLocked) { onUpdateShot(activeShot.copy(t1 = activeShot.t1 + 0.2)) }
                        ActionChip("Duplicate", !tracksLocked) { onDuplicateShot() }
                        ActionChip("Delete", !tracksLocked, danger = true) { onDeleteShot() }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Live Cut Transition (${activeShot.trans}):", color = StudioMuted, fontSize = 10.5.sp)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        TRANS_PRESETS.forEach { tr -> PresetPill(tr, activeShot.trans == tr, !tracksLocked) { onUpdateShot(activeShot.copy(trans = tr)) } }
                    }
                }
            }
            BottomTool.ANIMATION -> {
                if (activeShot != null) {
                    Text("Live Animation for S%02d (${activeShot.anim})".format(activeShot.id), color = Color.White, fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        ANIM_PRESETS.forEach { anim ->
                            PresetPill(anim, activeShot.anim == anim, !tracksLocked, activeColor = TrackGold) { onUpdateShot(activeShot.copy(anim = anim)) }
                        }
                    }
                }
            }
            BottomTool.EFFECTS -> {
                if (activeShot != null) {
                    Text("Live VFX for S%02d (${activeShot.vfx})".format(activeShot.id), color = Color.White, fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        VFX_PRESETS.forEach { fx ->
                            PresetPill(fx, activeShot.vfx == fx, !tracksLocked, activeColor = TrackActiveBlue) { onUpdateShot(activeShot.copy(vfx = fx)) }
                        }
                    }
                }
            }
            BottomTool.SPEED -> {
                Text("Base Preview Speed:", color = StudioMuted, fontSize = 10.5.sp)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.5f, 2.0f).forEach { sp -> PresetPill("${sp}x", speed == sp, true) { onSpeedChange(sp) } }
                }
                if (activeShot != null) {
                    Spacer(Modifier.height(6.dp))
                    Text("Live Speed-Ramp for S%02d:".format(activeShot.id), color = StudioMuted, fontSize = 10.5.sp)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        RAMP_PRESETS.forEach { r ->
                            PresetPill(r, activeShot.ramp == r, !tracksLocked, activeColor = TrackPurple) { onUpdateShot(activeShot.copy(ramp = r)) }
                        }
                    }
                }
            }
            BottomTool.FILTERS -> {
                Text("Live Cinema LUT Grade (Track 4):", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    LUT_PRESETS.forEach { lut -> PresetPill(lut, project.lutPreset == lut, !tracksLocked, activeColor = TrackPurple) { onUpdateLut(lut) } }
                }
            }
            BottomTool.AUDIO -> {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Audio Vol ${(project.volume * 100).toInt()}%", color = Color.White, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ActionChip(if (project.volume > 0f) "Mute" else "Unmute", !tracksLocked) { onVolumeChange(if (project.volume > 0f) 0f else 1f) }
                        ActionChip("+ Drive Audio", !tracksLocked) { onImportAudio() }
                    }
                }
                Slider(
                    value = project.volume,
                    onValueChange = { if (!tracksLocked) onVolumeChange(it) },
                    enabled = !tracksLocked,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFF2DD4BF), activeTrackColor = Color(0xFF2DD4BF))
                )
            }
            BottomTool.BEATS -> {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Beats (${project.beats.size}) • ${project.bpm.toInt()} BPM", color = Color.White, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ActionChip("-5 BPM", !tracksLocked) { onUpdateBpm(-5.0) }
                        ActionChip("+5 BPM", !tracksLocked) { onUpdateBpm(5.0) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ActionChip("+ Beat @ ${fmtTime(currentSec)}", !tracksLocked) { onAddBeatAtPlayhead() }
                    ActionChip("Delete Nearest Beat", !tracksLocked, danger = true) { onDeleteNearestBeat() }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    project.beats.forEachIndexed { idx, b ->
                        PresetPill("B${idx + 1} ${"%.2fs".format(b)}", false, true, activeColor = TrackGreen) { onJumpToTime(b) }
                    }
                }
            }
            BottomTool.LAYER_STACK -> {
                val names = listOf(1 to "T1 Animations", 2 to "T2 Main Video", 3 to "T3 Effects / VFX", 4 to "T4 Ramp & LUT", 5 to "T5 Audio", 6 to "T6 Beat Markers")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    names.forEach { (idx, name) ->
                        val vis = layerVisible[idx] ?: true
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onToggleLayer(idx) }.padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(name, color = if (vis) Color.White else StudioMuted, fontSize = 11.5.sp)
                            Text(if (vis) "VISIBLE" else "HIDDEN", color = if (vis) Color(0xFF4ADE80) else StudioMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            BottomTool.ADJUST -> {
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text("Exposure (${((project.exposure - 0.5f) * 100).toInt()})", color = Color.White, fontSize = 10.5.sp)
                    Slider(value = project.exposure, enabled = !tracksLocked, onValueChange = { onUpdateAdjust(it, project.contrast, project.saturation) }, colors = SliderDefaults.colors(thumbColor = TrackActiveBlue, activeTrackColor = TrackActiveBlue), modifier = Modifier.height(24.dp))
                    Text("Contrast (${((project.contrast - 0.5f) * 100).toInt()})", color = Color.White, fontSize = 10.5.sp)
                    Slider(value = project.contrast, enabled = !tracksLocked, onValueChange = { onUpdateAdjust(project.exposure, it, project.saturation) }, colors = SliderDefaults.colors(thumbColor = TrackActiveBlue, activeTrackColor = TrackActiveBlue), modifier = Modifier.height(24.dp))
                    Text("Saturation (${((project.saturation - 0.5f) * 100).toInt()})", color = Color.White, fontSize = 10.5.sp)
                    Slider(value = project.saturation, enabled = !tracksLocked, onValueChange = { onUpdateAdjust(project.exposure, project.contrast, it) }, colors = SliderDefaults.colors(thumbColor = SelectionGold, activeTrackColor = SelectionGold), modifier = Modifier.height(24.dp))
                }
            }
            BottomTool.EXPORT -> {
                Text(
                    if (connectedFolderName != null) "Drive Cloud: $connectedFolderName (0 MB Local Storage)" else "Save directly to Google Drive",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    ActionChip("Save Edited .zip to Drive", true) { onSaveDriveFolder() }
                    ActionChip("Upload to Google Drive", true) { onUploadDriveApp() }
                    ActionChip("Share", true) { onShareExport() }
                    ActionChip(if (connectedFolderName != null) "Change Drive Folder" else "Connect Drive Folder", true) { onConnectDrive() }
                }
            }
            BottomTool.NONE -> Unit
        }
    }
}

@Composable
private fun ActionChip(label: String, enabled: Boolean, danger: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(when { !enabled -> Color(0xFF1A1F2B); danger -> Color(0xFF4C1D24); else -> Color(0xFF1E293B) })
            .border(1.dp, when { !enabled -> StudioBorder; danger -> Color(0xFFEF4444); else -> Color(0xFF3B4B6B) }, RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(label, color = if (!enabled) StudioMuted else if (danger) Color(0xFFFCA5A5) else Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PresetPill(label: String, selected: Boolean, enabled: Boolean, activeColor: Color = TrackActiveBlue, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) activeColor else StudioBar)
            .border(1.dp, if (selected) Color.White.copy(alpha = 0.75f) else StudioBorder, RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(label, color = if (!enabled && !selected) StudioMuted else Color.White, fontSize = 10.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun RibbonBtn(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) TrackActiveBlue else StudioPanel)
            .border(1.dp, if (active) Color(0xFF93C5FD) else StudioBorder, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(if (label.isEmpty()) 16.dp else 13.dp))
        if (label.isNotEmpty()) {
            Spacer(Modifier.width(4.dp))
            Text(label, color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun TrackHeaderCell(title: String, sub: String, selected: Boolean, visible: Boolean, locked: Boolean, accent: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(if (selected) Color(0xFF1A2942) else StudioBar)
            .border(0.5.dp, StudioBorder)
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.width(3.dp).fillMaxHeight().background(if (selected) accent else accent.copy(alpha = 0.45f)))
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 7.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(title, color = if (visible) Color.White else StudioMuted, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                if (locked) Icon(Icons.Default.Lock, contentDescription = null, tint = LockAmber, modifier = Modifier.size(10.dp))
            }
            Text(sub, color = if (selected) Color(0xFFCBD5E1) else StudioMuted, fontSize = 8.8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TimelineTrackRow(visible: Boolean, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(if (visible) Color(0xFF0D111A) else Color(0xFF07090E))
            .border(0.5.dp, Color(0xFF192030))
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        content = content
    )
}

@Composable
private fun TrackClipBlock(
    width: androidx.compose.ui.unit.Dp,
    title: String,
    bg: Color,
    border: Color,
    isBlank: Boolean,
    selected: Boolean,
    showHandles: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(if (selected && !isBlank) 1.5.dp else 1.dp, border, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (isBlank) {
            Text("TAP", color = Color(0xFF3E465C), fontSize = 8.5.sp, modifier = Modifier.align(Alignment.Center))
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                if (showHandles) Text("||", color = Color.White.copy(alpha = 0.7f), fontSize = 9.sp, modifier = Modifier.padding(end = 3.dp))
                Text(title, color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DockItem(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 2.dp)
    ) {
        Icon(icon, contentDescription = label, tint = if (active) SelectionGold else Color(0xFFD0D6E4), modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, color = if (active) SelectionGold else StudioMuted, fontSize = 9.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
    }
}

private fun fmtTime(sec: Double): String {
    val total = sec.coerceAtLeast(0.0)
    val mins = (total / 60).toInt()
    val secs = (total % 60).toInt()
    val cs = ((total - total.toInt()) * 100).toInt()
    return "%02d:%02d.%02d".format(mins, secs, cs)
}
