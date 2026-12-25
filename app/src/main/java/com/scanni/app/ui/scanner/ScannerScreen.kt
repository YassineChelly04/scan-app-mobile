package com.scanni.app.ui.scanner

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.sharp.Close
import androidx.compose.material.icons.sharp.FlashlightOff
import androidx.compose.material.icons.sharp.FlashlightOn
import androidx.compose.material.icons.sharp.MotionPhotosAuto
import androidx.compose.material.icons.sharp.MotionPhotosOff
import androidx.compose.material.icons.sharp.NoPhotography
import androidx.compose.material.icons.sharp.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scanni.app.R
import com.scanni.app.di.AppGraph
import com.scanni.app.domain.model.CapturedPage
import com.scanni.app.domain.model.ScanMode
import com.scanni.app.ui.common.EventEffect
import com.scanni.app.ui.common.IconAction
import com.scanni.app.ui.common.KeepOrLoseDialog
import com.scanni.app.ui.common.MainButton
import com.scanni.app.ui.common.PageImage
import com.scanni.app.ui.common.QuietButton
import com.scanni.app.ui.common.TextAction
import com.scanni.app.ui.common.graphViewModel
import com.scanni.app.ui.theme.CameraTheme
import com.scanni.app.ui.theme.Motion
import com.scanni.app.ui.theme.ScanniColors
import com.scanni.app.vision.CameraFrameAnalyzer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** @param onLeave leaves the scan; the session is already cleared when needed */
@Composable
fun ScannerScreen(graph: AppGraph, onLeave: () -> Unit, onReview: () -> Unit) = CameraTheme {
    val context = LocalContext.current
    val viewModel = graphViewModel {
        ScannerViewModel(graph.scanSession, graph.settingsRepository, graph.pageIntake)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    fun permitted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    var hasPermission by remember { mutableStateOf(permitted()) }
    // After a final refusal Android ignores further requests: send people to settings.
    var refused by rememberSaveable { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        if (!granted) {
            refused = (context as? Activity)
                ?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false
        }
    }
    LaunchedEffect(Unit) { if (!hasPermission) askPermission.launch(Manifest.permission.CAMERA) }
    // Coming back from system settings with the permission now granted.
    LifecycleResumeEffect(Unit) {
        hasPermission = permitted()
        onPauseOrDispose { }
    }

    var askLeave by rememberSaveable { mutableStateOf(false) }
    fun leave() {
        when {
            state.retakingPage > 0 -> {
                viewModel.cancelRetake()
                onReview()
            }
            graph.scanSession.pages.value.isNotEmpty() -> askLeave = true
            else -> {
                graph.scanSession.clear()
                onLeave()
            }
        }
    }
    BackHandler(onBack = ::leave)

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(30),
    ) { uris -> if (uris.isNotEmpty()) viewModel.importPhotos(context, uris) }
    fun import() = importLauncher.launch(
        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
    )

    Box(Modifier.fillMaxSize().background(ScanniColors.cameraInk).systemBarsPadding()) {
        if (hasPermission) {
            CameraContent(graph, viewModel, state, ::leave, ::import, onReview)
        } else {
            PermissionNeeded(
                refused = refused,
                onClose = ::leave,
                onAllow = {
                    if (refused) {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            ),
                        )
                    } else {
                        askPermission.launch(Manifest.permission.CAMERA)
                    }
                },
                onUsePhoto = ::import,
            )
            // Without a camera there is no Done button: go on once photos arrive.
            LaunchedEffect(state.pages.size) { if (state.pages.isNotEmpty()) onReview() }
        }
    }

    if (askLeave) {
        KeepOrLoseDialog(
            title = pluralStringResource(R.plurals.scan_leave_title, state.pages.size, state.pages.size),
            body = stringResource(R.string.scan_leave_body),
            keepLabel = stringResource(R.string.scan_leave_keep),
            loseLabel = stringResource(R.string.scan_leave_discard),
            onKeep = { askLeave = false },
            onLose = {
                askLeave = false
                graph.scanSession.clear()
                graph.fileStore.clearSession()
                graph.fileStore.clearPreviews()
                onLeave()
            },
        )
    }
}

@Composable
private fun CameraContent(
    graph: AppGraph,
    viewModel: ScannerViewModel,
    state: ScannerUiState,
    onClose: () -> Unit,
    onImport: () -> Unit,
    onReview: () -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val live = viewModel.outline.collectAsStateWithLifecycle()

    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val controller = remember { ScannerCameraController() }
    val analyzer = remember {
        CameraFrameAnalyzer(
            detector = graph.documentDetector,
            isEnabled = { viewModel.mode.detectionEnabled },
            isTracking = { viewModel.isTracking },
            minAreaFraction = { viewModel.mode.minAreaFraction },
            onReading = viewModel::onReading,
        )
    }
    LaunchedEffect(Unit) {
        runCatching { controller.bind(context, owner, previewView, analyzer) }
            .onSuccess {
                controller.setTorch(viewModel.uiState.value.torchOn)
                viewModel.onCameraReady()
            }
            .onFailure { if (it !is CancellationException) viewModel.onCameraBusy() }
    }
    DisposableEffect(Unit) { onDispose { controller.release() } }
    LaunchedEffect(state.torchOn) { controller.setTorch(state.torchOn) }
    LaunchedEffect(Unit) {
        viewModel.outline.collect { o -> o.quad?.takeIf { o.progress > 0.15f }?.let(controller::focusOn) }
    }
    LaunchedEffect(Unit) {
        owner.lifecycle.currentStateFlow.collect { if (it == Lifecycle.State.RESUMED) view.keepScreenOn = true }
    }
    DisposableEffect(Unit) { onDispose { view.keepScreenOn = false } }
    LaunchedEffect(Unit) { graph.shutterKey.collect { viewModel.requestCapture() } }

    val landing = remember { Animatable(1f) }
    val importFailed = stringResource(R.string.scanner_import_failed)
    EventEffect(viewModel.events) { event ->
        when (event) {
            ScannerEvent.Capture -> controller.takePicture(
                context,
                graph.fileStore.newSessionFile(),
                onSaved = { viewModel.onCaptured(it.absolutePath, controller.heldRotation) },
                onError = { viewModel.onCaptureError() },
            )
            ScannerEvent.Captured -> {
                view.confirm()
                scope.launch {
                    landing.snapTo(0f)
                    landing.animateTo(1f, Motion.land())
                }
            }
            ScannerEvent.RetakeDone -> {
                view.confirm()
                onReview()
            }
            ScannerEvent.ImportFailed ->
                android.widget.Toast.makeText(context, importFailed, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Controls keep their place; on short screens the picture gives way.
        val controls = 56.dp + 48.dp + 104.dp
        val picture = minOf(maxWidth * 4 / 3, maxHeight - 56.dp - controls)
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconAction(Icons.Sharp.Close, stringResource(R.string.cd_close), onClose, tint = Color.White)
                Spacer(Modifier.weight(1f))
                if (state.mode.detectionEnabled) {
                    TextAction(
                        stringResource(if (state.autoCapture) R.string.scanner_auto else R.string.scanner_manual),
                        viewModel::toggleAuto,
                        icon = if (state.autoCapture) Icons.Sharp.MotionPhotosAuto else Icons.Sharp.MotionPhotosOff,
                        color = if (state.autoCapture) MaterialTheme.colorScheme.primary else Color.White,
                    )
                }
                IconAction(Icons.Sharp.PhotoLibrary, stringResource(R.string.scanner_cd_gallery), onImport, tint = Color.White)
                IconAction(
                    if (state.torchOn) Icons.Sharp.FlashlightOn else Icons.Sharp.FlashlightOff,
                    stringResource(if (state.torchOn) R.string.scanner_cd_flash_on else R.string.scanner_cd_flash_off),
                    viewModel::toggleTorch,
                    tint = if (state.torchOn) ScanniColors.cameraInk else Color.White,
                    background = if (state.torchOn) Color.White else Color.Transparent,
                )
            }
            Box(Modifier.fillMaxWidth().height(picture).clipToBounds()) {
                AndroidView({ previewView }, Modifier.fillMaxSize())
                if (state.mode.detectionEnabled) {
                    val capturing by rememberUpdatedState(state.capturing)
                    OutlineOverlay(live, { capturing }, Modifier.fillMaxSize())
                }
            }
            StatusLine(state, viewModel::toggleTorch)
            ModeRow(state.mode, viewModel::setMode)
            Row(
                Modifier.fillMaxWidth().weight(1f).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (state.retakingPage == 0) PageStack(state.pages, { landing.value }, onReview)
                }
                Shutter(state.capturing, viewModel::requestCapture)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (state.retakingPage == 0) {
                        val done = stringResource(R.string.action_done)
                        if (state.pages.isEmpty()) {
                            QuietButton(done, {}, Modifier.width(104.dp), enabled = false, outlined = true)
                        } else {
                            MainButton(done, onReview, Modifier.width(104.dp), plain = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusLine(state: ScannerUiState, onLight: () -> Unit) {
    val text = if (state.retakingPage > 0 && state.hint == ScanHint.SEARCHING) {
        stringResource(R.string.scanner_hint_retaking, state.retakingPage)
    } else {
        stringResource(
            when (state.hint) {
                ScanHint.SEARCHING -> R.string.scanner_hint_searching
                ScanHint.NOT_FOUND -> R.string.scanner_hint_not_found
                ScanHint.HOLD_STILL -> R.string.scanner_hint_hold_steady
                ScanHint.READY -> R.string.scanner_hint_ready
                ScanHint.CAPTURED -> R.string.scanner_hint_captured
                ScanHint.NEXT_PAGE -> R.string.scanner_hint_same_page
                ScanHint.MOVE_BACK -> R.string.scanner_hint_move_back
                ScanHint.DARK -> R.string.scanner_hint_dark
                ScanHint.PHOTO -> R.string.scanner_hint_photo
                ScanHint.FAILED -> R.string.scanner_hint_failed
                ScanHint.BUSY -> R.string.scanner_hint_busy
            },
        )
    }
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            color = Color.White,
            style = if (text.length > 28) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (state.hint == ScanHint.DARK) {
            Row(
                Modifier
                    .background(Color.White, MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClick = onLight)
                    .height(48.dp)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Sharp.FlashlightOn, null, Modifier.size(20.dp), tint = ScanniColors.cameraInk)
                Text(stringResource(R.string.scanner_light_on), color = ScanniColors.cameraInk, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private fun ScanMode.labelRes(): Int = when (this) {
    ScanMode.DOCUMENT -> R.string.scanner_mode_document
    ScanMode.WHITEBOARD -> R.string.scanner_mode_whiteboard
    ScanMode.CARD -> R.string.scanner_mode_card
    ScanMode.PHOTO -> R.string.scanner_mode_photo
}

@Composable
private fun ModeRow(selected: ScanMode, onSelect: (ScanMode) -> Unit) {
    val line = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
            ScanMode.entries.forEach { mode ->
                val on = mode == selected
                Box(
                    Modifier
                        .selectable(on, role = Role.Tab) { onSelect(mode) }
                        .height(48.dp)
                        .padding(horizontal = 12.dp)
                        .drawBehind {
                            if (on) {
                                val h = 3.dp.toPx()
                                drawRect(line, Offset(0f, size.height - 6.dp.toPx()), Size(size.width, h))
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(mode.labelRes()),
                        color = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = if (on) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

/** A sheet of paper on its side. */
@Composable
private fun Shutter(capturing: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed || capturing) 0.94f else 1f, Motion.press(), label = "shutter")
    val label = stringResource(R.string.scanner_cd_capture)
    Box(
        Modifier
            .size(112.dp, 72.dp)
            .scale(scale)
            .background(Color.White, RoundedCornerShape(8.dp))
            .clickable(source, null, enabled = !capturing, role = Role.Button, onClick = onClick)
            .padding(3.dp)
            .border(2.dp, ScanniColors.cameraInk, RoundedCornerShape(5.dp))
            .semantics { contentDescription = label },
    )
}

@Composable
private fun PageStack(pages: List<CapturedPage>, landing: () -> Float, onClick: () -> Unit) {
    val dashed = MaterialTheme.colorScheme.outline
    if (pages.isEmpty()) {
        Box(
            Modifier.size(54.dp, 72.dp).drawBehind {
                val w = 1.5.dp.toPx()
                drawRect(
                    dashed,
                    style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))),
                )
            },
        )
        return
    }
    val label = pluralStringResource(R.plurals.library_page_count, pages.size, pages.size)
    Box(
        Modifier
            .size(68.dp, 82.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        PageImage(
            pages.last().originalPath,
            Modifier
                .align(Alignment.BottomStart)
                .size(54.dp, 72.dp)
                .graphicsLayer {
                    // The captured page shrinks onto the stack.
                    val t = landing()
                    val s = 1f + (1f - t) * 1.6f
                    scaleX = s
                    scaleY = s
                    translationY = -(1f - t) * 160.dp.toPx()
                    translationX = (1f - t) * 70.dp.toPx()
                }
                .background(Color.White)
                .padding(1.dp),
            contentScale = ContentScale.Crop,
        )
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .size(26.dp)
                .background(ScanniColors.cameraInk)
                .padding(1.dp)
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            Text(pages.size.toString(), color = ScanniColors.cameraInk, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun PermissionNeeded(refused: Boolean, onClose: () -> Unit, onAllow: () -> Unit, onUsePhoto: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        IconAction(Icons.Sharp.Close, stringResource(R.string.cd_close), onClose, Modifier.padding(4.dp), tint = Color.White)
        Spacer(Modifier.weight(1f))
        Column(Modifier.padding(horizontal = 24.dp, vertical = 32.dp)) {
            Icon(Icons.Sharp.NoPhotography, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                stringResource(R.string.scanner_permission_title),
                Modifier.padding(top = 20.dp),
                color = Color.White,
                style = MaterialTheme.typography.headlineLarge,
            )
            Text(
                stringResource(R.string.scanner_permission_body),
                Modifier.padding(top = 12.dp, bottom = 24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
            MainButton(
                stringResource(if (refused) R.string.scanner_permission_settings else R.string.scanner_permission_grant),
                onAllow, Modifier.fillMaxWidth(), plain = true,
            )
            TextAction(
                stringResource(R.string.scanner_use_photo), onUsePhoto,
                Modifier.padding(top = 8.dp).fillMaxWidth(), color = Color.White,
            )
        }
    }
}

/** One buzz per photo, and nothing on lock: two buzzes feel like two photos. */
private fun View.confirm() {
    performHapticFeedback(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS,
    )
}
