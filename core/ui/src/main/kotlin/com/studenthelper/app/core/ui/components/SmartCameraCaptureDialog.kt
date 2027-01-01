package com.studenthelper.app.core.ui.components

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.studenthelper.app.core.ui.R
import com.studenthelper.app.core.ui.i18n.guidanceRes
import com.studenthelper.app.core.ui.i18n.labelRes
import kotlinx.coroutines.delay
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * Reusable real-time lighting & focus status HUD displayed directly on a live CameraX viewfinder.
 */
@Composable
fun CameraQualityHudOverlay(
    qualityState: CameraQualityState,
    isAssistingFocus: Boolean,
    torchEnabled: Boolean,
    hasFlashUnit: Boolean,
    onToggleTorch: () -> Unit,
    onTriggerFocusAssist: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lightingColor = when (qualityState.lightingStatus) {
        LightingStatus.GOOD -> Color(0xFF22C55E)
        LightingStatus.DIM, LightingStatus.UNEVEN_SHADOW -> Color(0xFFF59E0B)
        LightingStatus.TOO_DARK, LightingStatus.TOO_BRIGHT -> Color(0xFFEF4444)
    }
    val focusColor = when {
        isAssistingFocus -> Color(0xFF38BDF8)
        qualityState.focusStatus == FocusStatus.SHARP -> Color(0xFF22C55E)
        qualityState.focusStatus == FocusStatus.SOFT -> Color(0xFFF59E0B)
        else -> Color(0xFFEF4444)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Two live status pills: Lighting + Focus
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) {},
                shape = RoundedCornerShape(12.dp),
                color = Color(0xCC0F172A)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (qualityState.lightingStatus == LightingStatus.GOOD) {
                                Icons.Outlined.CheckCircle
                            } else {
                                Icons.Outlined.LightMode
                            },
                            contentDescription = null,
                            tint = lightingColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (qualityState.hasAnalyzedFrame) {
                                stringResource(qualityState.lightingStatus.labelRes())
                            } else {
                                stringResource(R.string.camera_checking_light)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = lightingColor,
                            maxLines = 1
                        )
                    }
                    LinearProgressIndicator(
                        progress = { qualityState.lightingProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = lightingColor,
                        trackColor = Color.White.copy(alpha = 0.20f)
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onTriggerFocusAssist)
                    .semantics(mergeDescendants = true) {},
                shape = RoundedCornerShape(12.dp),
                color = Color(0xCC0F172A)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (qualityState.focusStatus == FocusStatus.SHARP && !isAssistingFocus) {
                                Icons.Outlined.CheckCircle
                            } else {
                                Icons.Outlined.CenterFocusStrong
                            },
                            contentDescription = null,
                            tint = focusColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = when {
                                isAssistingFocus -> stringResource(R.string.camera_focus_assist)
                                qualityState.hasAnalyzedFrame -> stringResource(qualityState.focusStatus.labelRes())
                                else -> stringResource(R.string.camera_checking_focus)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = focusColor,
                            maxLines = 1
                        )
                    }
                    val focusBar = (qualityState.sharpnessScore / 260f).coerceIn(0.08f, 1f)
                    LinearProgressIndicator(
                        progress = { if (qualityState.hasAnalyzedFrame) focusBar else 0.15f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = focusColor,
                        trackColor = Color.White.copy(alpha = 0.20f)
                    )
                }
            }
        }

        // Live coaching banner + quick-action assist chips when needed
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {},
            shape = RoundedCornerShape(12.dp),
            color = if (qualityState.isReadyToCapture) {
                Color(0xD914532D)
            } else {
                Color(0xCC0F172A)
            }
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (qualityState.isReadyToCapture) {
                            Icons.Outlined.CheckCircle
                        } else {
                            Icons.Outlined.WarningAmber
                        },
                        contentDescription = null,
                        tint = if (qualityState.isReadyToCapture) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isAssistingFocus) {
                            stringResource(R.string.camera_focusing_subject)
                        } else {
                            stringResource(qualityState.guidanceRes())
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                }

                if ((qualityState.needsTorchAssist && hasFlashUnit && !torchEnabled) ||
                    qualityState.needsFocusAssist
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (qualityState.needsTorchAssist && hasFlashUnit && !torchEnabled) {
                            FilledTonalButton(
                                onClick = onToggleTorch,
                                modifier = Modifier.semantics(mergeDescendants = true) {}
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.FlashOn,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.camera_turn_on_torch))
                            }
                        }
                        if (qualityState.needsFocusAssist) {
                            FilledTonalButton(
                                onClick = onTriggerFocusAssist,
                                modifier = Modifier.semantics(mergeDescendants = true) {}
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CenterFocusStrong,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.camera_focus_subject))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Full-screen CameraX Smart Capture dialog wrapping [SmartCameraView].
 */
@Composable
fun SmartCameraCaptureDialog(
    title: String? = null,
    defaultUseFrontCamera: Boolean = false,
    onPhotoCaptured: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        SmartCameraView(
            title = title,
            defaultUseFrontCamera = defaultUseFrontCamera,
            applySystemBarsPadding = true,
            onDismiss = onDismiss,
            onPhotoCaptured = onPhotoCaptured,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Reusable live CameraX Smart Capture view with:
 * - Real-time lighting quality monitor (too dark, dim, uneven shadow, glare, good)
 * - Real-time subject focus & sharpness monitor
 * - Automatic & tap-to-focus subject focus assist using CameraX FocusMeteringAction
 * - Torch assist, front/rear camera toggle, optional gallery button, and full-quality capture
 */
@Composable
fun SmartCameraView(
    title: String? = null,
    defaultUseFrontCamera: Boolean = false,
    applySystemBarsPadding: Boolean = false,
    onDismiss: (() -> Unit)? = null,
    onOpenGallery: (() -> Unit)? = null,
    onPhotoCaptured: (Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    var useFrontCamera by remember { mutableStateOf(defaultUseFrontCamera) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var autoFocusAssistEnabled by remember { mutableStateOf(true) }
    var isCapturing by remember { mutableStateOf(false) }
    var isAssistingFocus by remember { mutableStateOf(false) }
    var qualityState by remember { mutableStateOf(CameraQualityState()) }
    var sceneDetection by remember { mutableStateOf(LiveSceneDetection()) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var boundUseCases by remember { mutableStateOf<List<UseCase>>(emptyList()) }
    var isDisposed by remember { mutableStateOf(false) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    var topOverlayHeightPx by remember { mutableIntStateOf(0) }
    var bottomOverlayHeightPx by remember { mutableIntStateOf(0) }
    var focusIndicatorOffset by remember { mutableStateOf<Offset?>(null) }
    var lastAutoFocusMs by remember { mutableLongStateOf(0L) }

    val analyzer = remember {
        LiveCameraQualityAnalyzer(
            context = context.applicationContext,
            isFrontCameraProvider = { useFrontCamera },
            minIntervalMs = 180L,
            minMlIntervalMs = 360L,
            onSceneDetected = { detected ->
                mainHandler.post {
                    sceneDetection = detected
                }
            },
            onQualityUpdated = { state ->
                mainHandler.post {
                    qualityState = state
                }
            }
        )
    }

    fun triggerFocusAndMeterAt(xPx: Float, yPx: Float, showIndicator: Boolean = true) {
        val cam = cameraRef ?: return
        if (previewSize.width <= 0 || previewSize.height <= 0) return
        val point = previewView.meteringPointFactory.createPoint(xPx, yPx)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        )
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()

        if (showIndicator) {
            focusIndicatorOffset = Offset(xPx, yPx)
        }
        isAssistingFocus = true
        val future = cam.cameraControl.startFocusAndMetering(action)
        future.addListener(
            {
                mainHandler.post {
                    isAssistingFocus = false
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    fun triggerFocusOnSubject() {
        val w = previewSize.width.toFloat()
        val h = previewSize.height.toFloat()
        if (w <= 0f || h <= 0f) return
        val detectedBox = sceneDetection.detectedObjects.firstOrNull()
        if (detectedBox != null) {
            val mapped = LiveSceneFusionEngine.mapUprightBoxToPreviewFillCenter(
                box = detectedBox,
                uprightWidth = sceneDetection.uprightImageWidth,
                uprightHeight = sceneDetection.uprightImageHeight,
                previewWidth = w,
                previewHeight = h,
                isFrontCamera = useFrontCamera
            )
            if (mapped.width > 0f && mapped.height > 0f) {
                triggerFocusAndMeterAt(mapped.center.x, mapped.center.y, showIndicator = true)
                return
            }
        }
        val pt = qualityState.subjectFocusPoint
        triggerFocusAndMeterAt(pt.x * w, pt.y * h, showIndicator = true)
    }

    // Fade out focus ring cleanly after 1.5s
    LaunchedEffect(focusIndicatorOffset) {
        if (focusIndicatorOffset != null) {
            delay(1500L)
            focusIndicatorOffset = null
        }
    }

    // Automatic Subject Focus Assist whenever subject is blurry (with 2.5s cooldown)
    LaunchedEffect(qualityState, autoFocusAssistEnabled, isCapturing) {
        if (!autoFocusAssistEnabled || isCapturing || isAssistingFocus) return@LaunchedEffect
        if (qualityState.needsFocusAssist) {
            val now = System.currentTimeMillis()
            if (now - lastAutoFocusMs >= 2500L) {
                lastAutoFocusMs = now
                triggerFocusOnSubject()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            isDisposed = true
            // Unbind only this composable's own use cases so navigation transitions to another camera screen
            // (e.g., Camera tab -> Document Scanner) do not unbind the incoming screen's newly bound camera.
            val ownUseCases = boundUseCases
            if (ownUseCases.isNotEmpty()) {
                runCatching { cameraProviderRef?.unbind(*ownUseCases.toTypedArray()) }
            }
            boundUseCases = emptyList()
            analyzer.close()
            analyzerExecutor.shutdown()
        }
    }

    // Bind CameraX whenever lens changes
    LaunchedEffect(lifecycleOwner, useFrontCamera) {
        analyzer.resetMotionHistory()
        torchEnabled = false
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                if (isDisposed) return@addListener
                runCatching {
                    val provider = providerFuture.get()
                    cameraProviderRef = provider

                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .build()
                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also {
                            it.setAnalyzer(analyzerExecutor, analyzer)
                        }

                    val desiredSelector = if (useFrontCamera) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }
                    val selector = if (provider.hasCamera(desiredSelector)) {
                        desiredSelector
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }

                    provider.unbindAll()
                    val boundCamera = provider.bindToLifecycle(
                        lifecycleOwner,
                        selector,
                        preview,
                        imageCapture,
                        imageAnalysis
                    )
                    boundUseCases = listOf(preview, imageCapture, imageAnalysis)
                    cameraRef = boundCamera
                    imageCaptureRef = imageCapture
                    hasFlashUnit = boundCamera.cameraInfo.hasFlashUnit() && !useFrontCamera
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        resources.getString(R.string.camera_unavailable, err.localizedMessage ?: ""),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    val guideColor by animateColorAsState(
        targetValue = when {
            qualityState.isReadyToCapture -> Color(0xFF22C55E)
            qualityState.lightingStatus == LightingStatus.TOO_DARK ||
                qualityState.lightingStatus == LightingStatus.TOO_BRIGHT ||
                qualityState.focusStatus == FocusStatus.BLURRY -> Color(0xFFEF4444)
            else -> Color(0xFFFBBF24)
        },
        label = "camera_guide_color"
    )

    Surface(
        modifier = modifier,
        color = Color.Black,
        contentColor = Color.White
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Live CameraX preview with Tap-to-Focus
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { previewSize = it }
                    .pointerInput(Unit) {
                        detectTapGestures { tapOffset ->
                            triggerFocusAndMeterAt(tapOffset.x, tapOffset.y, showIndicator = true)
                        }
                    }
            ) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )

                // Center framing guide + live detected object bounding boxes + focus assist reticle
                val mappedObjectRects = remember(sceneDetection, previewSize, useFrontCamera) {
                    if (previewSize.width <= 0 || previewSize.height <= 0) {
                        emptyList()
                    } else {
                        sceneDetection.detectedObjects.map { obj ->
                            val rect = LiveSceneFusionEngine.mapUprightBoxToPreviewFillCenter(
                                box = obj,
                                uprightWidth = sceneDetection.uprightImageWidth,
                                uprightHeight = sceneDetection.uprightImageHeight,
                                previewWidth = previewSize.width.toFloat(),
                                previewHeight = previewSize.height.toFloat(),
                                isFrontCamera = useFrontCamera
                            )
                            obj to rect
                        }.filter { (_, r) -> r.width > 24f && r.height > 24f }
                    }
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val guideW = size.width * 0.78f
                    val guideH = size.height * 0.46f
                    val left = (size.width - guideW) / 2f
                    val top = (size.height - guideH) / 2f
                    val right = left + guideW
                    val bottom = top + guideH
                    val cornerLen = min(guideW, guideH) * 0.10f
                    val stroke = 4.dp.toPx()

                    drawLine(guideColor, Offset(left, top), Offset(left + cornerLen, top), strokeWidth = stroke)
                    drawLine(guideColor, Offset(left, top), Offset(left, top + cornerLen), strokeWidth = stroke)

                    drawLine(guideColor, Offset(right - cornerLen, top), Offset(right, top), strokeWidth = stroke)
                    drawLine(guideColor, Offset(right, top), Offset(right, top + cornerLen), strokeWidth = stroke)

                    drawLine(guideColor, Offset(right - cornerLen, bottom), Offset(right, bottom), strokeWidth = stroke)
                    drawLine(guideColor, Offset(right, bottom - cornerLen), Offset(right, bottom), strokeWidth = stroke)

                    drawLine(guideColor, Offset(left, bottom), Offset(left + cornerLen, bottom), strokeWidth = stroke)
                    drawLine(guideColor, Offset(left, bottom - cornerLen), Offset(left, bottom), strokeWidth = stroke)

                    // Live detected object / person bounding boxes
                    mappedObjectRects.forEach { (obj, rect) ->
                        val boxColor = if (obj.isPersonFace) Color(0xFF4ADE80) else Color(0xFF38BDF8)
                        drawRoundRect(
                            color = boxColor,
                            topLeft = Offset(rect.left, rect.top),
                            size = Size(rect.width, rect.height),
                            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                    }

                    focusIndicatorOffset?.let { center ->
                        val ringColor = if (isAssistingFocus) Color(0xFF38BDF8) else Color(0xFF22C55E)
                        drawCircle(
                            color = ringColor,
                            radius = 34.dp.toPx(),
                            center = center,
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                        drawCircle(
                            color = ringColor.copy(alpha = 0.85f),
                            radius = 4.dp.toPx(),
                            center = center
                        )
                    }
                }

                // Floating object label badges anchored to each live bounding box
                val density = LocalDensity.current
                val labelHeightPx = with(density) { 26.dp.toPx() }
                val safeMinY = (topOverlayHeightPx + 8).coerceAtLeast(8)
                val safeMaxY = (previewSize.height - bottomOverlayHeightPx - labelHeightPx.roundToInt() - 8)
                    .coerceAtLeast(safeMinY)
                mappedObjectRects.forEach { (obj, rect) ->
                    val tagColor = if (obj.isPersonFace) Color(0xDD15803D) else Color(0xDD0369A1)
                    val tagX = rect.left.roundToInt().coerceIn(8, (previewSize.width - 140).coerceAtLeast(8))
                    val tagY = (rect.top - labelHeightPx).roundToInt().coerceIn(safeMinY, safeMaxY)
                    Surface(
                        modifier = Modifier.offset { IntOffset(tagX, tagY) },
                        shape = RoundedCornerShape(6.dp),
                        color = tagColor
                    ) {
                        Text(
                            text = "${obj.label} ${(obj.confidence * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Top Bar + Live Lighting & Focus HUD
            val topModifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .onSizeChanged { topOverlayHeightPx = it.height }
                .background(Color(0x66000000))
                .let { if (applySystemBarsPadding) it.statusBarsPadding() else it }
                .padding(horizontal = 12.dp, vertical = 8.dp)

            Column(
                modifier = topModifier,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onDismiss != null) {
                            IconButton(onClick = onDismiss) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.camera_cd_close),
                                    tint = Color.White
                                )
                            }
                        }
                        Text(
                            text = title ?: stringResource(R.string.camera_smart_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier.padding(start = if (onDismiss == null) 4.dp else 0.dp)
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { autoFocusAssistEnabled = !autoFocusAssistEnabled }
                            .semantics(mergeDescendants = true) {},
                        color = if (autoFocusAssistEnabled) Color(0xFF155EEF) else Color(0x88334155)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (autoFocusAssistEnabled) {
                                        R.string.camera_focus_assist_on
                                    } else {
                                        R.string.camera_focus_assist_off
                                    }
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }

                CameraQualityHudOverlay(
                    qualityState = qualityState,
                    isAssistingFocus = isAssistingFocus,
                    torchEnabled = torchEnabled,
                    hasFlashUnit = hasFlashUnit,
                    onToggleTorch = {
                        val cam = cameraRef ?: return@CameraQualityHudOverlay
                        if (hasFlashUnit) {
                            val next = !torchEnabled
                            cam.cameraControl.enableTorch(next)
                            torchEnabled = next
                        }
                    },
                    onTriggerFocusAssist = ::triggerFocusOnSubject
                )
            }

            // Bottom Overlay: Live "Seeing / Objects Identified" strip + Camera Controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { bottomOverlayHeightPx = it.height }
            ) {
                LiveSceneIdentificationBar(
                    sceneDetection = sceneDetection,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )

                val bottomModifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x99000000))
                    .let { if (applySystemBarsPadding) it.navigationBarsPadding() else it }
                    .padding(horizontal = 20.dp, vertical = 14.dp)

                Row(
                    modifier = bottomModifier,
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                IconButton(
                    onClick = {
                        val cam = cameraRef ?: return@IconButton
                        if (hasFlashUnit) {
                            val next = !torchEnabled
                            cam.cameraControl.enableTorch(next)
                            torchEnabled = next
                        }
                    },
                    enabled = hasFlashUnit,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                torchEnabled -> Color(0xFFF59E0B)
                                qualityState.needsTorchAssist && hasFlashUnit -> Color(0xAA92400E)
                                else -> Color(0x661E293B)
                            }
                        )
                ) {
                    Icon(
                        imageVector = if (torchEnabled) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                        contentDescription = stringResource(
                            if (torchEnabled) R.string.camera_cd_torch_off else R.string.camera_cd_torch_on
                        ),
                        tint = if (hasFlashUnit) Color.White else Color.Gray
                    )
                }

                IconButton(
                    onClick = { useFrontCamera = !useFrontCamera },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0x661E293B))
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Cameraswitch,
                        contentDescription = stringResource(R.string.camera_cd_switch),
                        tint = Color.White
                    )
                }

                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .border(4.dp, guideColor, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (isCapturing) Color.Gray else Color.White)
                        .clickable(enabled = !isCapturing) {
                            val capture = imageCaptureRef ?: return@clickable
                            isCapturing = true
                            val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
                            val outFile = File(dir, "capture_${System.currentTimeMillis()}.jpg")
                            val opts = ImageCapture.OutputFileOptions.Builder(outFile).build()
                            capture.takePicture(
                                opts,
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                        isCapturing = false
                                        onPhotoCaptured(Uri.fromFile(outFile))
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        isCapturing = false
                                        Toast.makeText(
                                            context,
                                            resources.getString(
                                                R.string.camera_capture_failed,
                                                exception.localizedMessage ?: ""
                                            ),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                        }
                        .semantics(mergeDescendants = true) {},
                    contentAlignment = Alignment.Center
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 3.dp,
                            color = Color(0xFF155EEF)
                        )
                    }
                }

                IconButton(
                    onClick = ::triggerFocusOnSubject,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (qualityState.needsFocusAssist || isAssistingFocus) {
                                Color(0xFF0284C7)
                            } else {
                                Color(0x661E293B)
                            }
                        )
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CenterFocusStrong,
                        contentDescription = stringResource(R.string.camera_cd_focus),
                        tint = Color.White
                    )
                }

                if (onOpenGallery != null) {
                    IconButton(
                        onClick = onOpenGallery,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(0x661E293B))
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = stringResource(R.string.camera_cd_import),
                            tint = Color.White
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(48.dp))
                }
                }
            }
        }
    }
}

@Composable
private fun LiveSceneIdentificationBar(
    sceneDetection: LiveSceneDetection,
    modifier: Modifier = Modifier
) {
    val icon = when (sceneDetection.category) {
        LiveSceneCategory.PERSON -> Icons.Outlined.Face
        LiveSceneCategory.DOCUMENT, LiveSceneCategory.SIGNATURE -> Icons.Outlined.Description
        LiveSceneCategory.OBJECT, LiveSceneCategory.SCANNING -> Icons.Outlined.Visibility
    }
    val accentColor = when (sceneDetection.category) {
        LiveSceneCategory.PERSON -> Color(0xFF4ADE80)
        LiveSceneCategory.DOCUMENT, LiveSceneCategory.SIGNATURE -> Color(0xFF38BDF8)
        LiveSceneCategory.OBJECT -> Color(0xFFFBBF24)
        LiveSceneCategory.SCANNING -> Color(0xFFCBD5E1)
    }

    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(14.dp),
        color = Color(0xCC0F172A)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = sceneDetection.headline,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1
                )
            }
            if (sceneDetection.topLabels.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sceneDetection.topLabels.forEach { label ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "${label.name} ${(label.confidence * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
