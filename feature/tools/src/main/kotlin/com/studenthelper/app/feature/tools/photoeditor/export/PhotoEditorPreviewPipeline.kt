package com.studenthelper.app.feature.tools.photoeditor.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.studenthelper.app.core.common.DefaultDispatcher
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.feature.tools.photoeditor.background.BackgroundAndOverlayEngine
import com.studenthelper.app.feature.tools.photoeditor.data.SafeImageImportManager
import com.studenthelper.app.feature.tools.photoeditor.domain.BackgroundSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.CropTransformSpec
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorBackgroundMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorBrushStroke
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoAdjustments
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoEditProject
import com.studenthelper.app.feature.tools.photoeditor.filters.PhotoAdjustmentEngine
import com.studenthelper.app.feature.tools.photoeditor.perspective.PerspectiveTransformEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlin.math.abs

/**
 * Immutable snapshot handed to Compose UI for zero-copy rendering.
 * [imageBitmap] is pre-wrapped once off the main thread / creation point so Compose never
 * re-wraps `Bitmap.asImageBitmap()` during recomposition.
 */
@Immutable
data class EditorPreviewFrame(
    val version: Long,
    val imageBitmap: ImageBitmap,
    val width: Int,
    val height: Int,
    val warnings: List<String> = emptyList()
)

private data class GeometryCacheKey(
    val sourceUri: String,
    val rotationDegrees: Int,
    val flipHorizontal: Boolean,
    val flipVertical: Boolean,
    val applyCropQuad: Boolean,
    val quadKey: String,
    val perspectiveEnabled: Boolean,
    val straightenTenths: Int
)

private data class BgBrushCacheKey(
    val geometryKey: GeometryCacheKey,
    val background: BackgroundSettings,
    val brushStrokes: List<EditorBrushStroke>,
    val supportsTransparency: Boolean
)

private data class CpuEffectCacheKey(
    val bgBrushKey: BgBrushCacheKey,
    val highlightsInt: Int,
    val shadowsInt: Int,
    val blackAndWhite: Boolean,
    val documentEnhancement: Boolean,
    val noiseInt: Int,
    val sharpnessInt: Int
)

/**
 * Separated Interactive Preview Pipeline with bounded staged caching.
 *
 * Key design guarantees:
 * 1. Decodes the source image ONCE per loaded URI into a memory-safe downsampled bitmap (max 1080 px,
 *    or 900 px on low-heap devices) — zero disk I/O during crop, straighten, slider, filter, or text edits.
 * 2. Caches intermediate stages (decoded source -> geometry -> ML Kit segmentation mask -> background+brush -> CPU-only effects).
 * 3. Never bakes GPU ColorMatrix adjustments (Brightness, Contrast, Saturation, Exposure, Temperature, Tint, Grayscale)
 *    into the preview bitmap — those run directly on the GPU via Compose ColorFilter at 60/120 FPS.
 * 4. Never bakes Text layers into the preview bitmap — text layers render in an independent GPU graphicsLayer overlay
 *    and are composited onto the full-resolution image only during Final Export.
 * 5. Never used as the Final Export source (PhotoEditorExportEngine always decodes the original high-res file).
 */
class PhotoEditorPreviewPipeline @Inject constructor(
    private val imageImportManager: SafeImageImportManager,
    private val backgroundAndOverlayEngine: BackgroundAndOverlayEngine,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {
    private val mutex = Mutex()
    private val versionCounter = AtomicLong(0L)

    // Stage 1: Downsampled decoded source (decoded once per URI)
    private var cachedSourceUri: String? = null
    private var cachedSourceBitmap: Bitmap? = null

    // Stage 2: Oriented / flipped / cropped / straightened preview
    private var cachedGeometryKey: GeometryCacheKey? = null
    private var cachedGeometryBitmap: Bitmap? = null

    // Stage 2b: Cached ML Kit segmentation mask for the current geometry bitmap
    private var cachedMaskGeometryKey: GeometryCacheKey? = null
    private var cachedForegroundMask: FloatArray? = null

    // Stage 3: Background + manual brush strokes
    private var cachedBgBrushKey: BgBrushCacheKey? = null
    private var cachedBgBrushBitmap: Bitmap? = null
    private var cachedBgWarnings: List<String> = emptyList()

    // Stage 4: CPU-only adjustment passes (Highlights, Shadows, B&W, Doc Enhance, Noise, Sharpness)
    private var cachedCpuEffectKey: CpuEffectCacheKey? = null
    private var cachedCpuEffectFrame: EditorPreviewFrame? = null

    // Lightweight counters for automated cache verification & profiling diagnostics
    @Volatile var sourceDecodeCount: Int = 0
        private set
    @Volatile var geometryComputeCount: Int = 0
        private set
    @Volatile var cpuEffectComputeCount: Int = 0
        private set

    /**
     * Memory-aware preview resolution ceiling (keeps interactive preview ~3-4.5 MB in RAM).
     */
    val adaptiveMaxPreviewDim: Int
        get() {
            val maxHeapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
            return if (maxHeapMb < 256L) LOW_MEM_PREVIEW_DIM else STANDARD_PREVIEW_DIM
        }

    /**
     * Returns whether changing from [oldProject] to [newProject] requires re-running any
     * background preview stage (false for pure GPU ColorMatrix sliders, text layer edits,
     * live crop handle dragging while in CROP mode, DPI edits, or export setting edits).
     */
    fun needsPreviewBitmapUpdate(
        oldProject: PhotoEditProject,
        newProject: PhotoEditProject,
        inCropMode: Boolean
    ): Boolean {
        if (oldProject.sourceUriString != newProject.sourceUriString) return true
        if (oldProject.background != newProject.background) return true
        if (oldProject.brushStrokes != newProject.brushStrokes) return true
        if (oldProject.exportSettings.format.supportsTransparency != newProject.exportSettings.format.supportsTransparency) {
            if (newProject.background.mode == EditorBackgroundMode.TRANSPARENT) return true
        }

        val oldCrop = oldProject.crop
        val newCrop = newProject.crop
        val orientationChanged = oldCrop.rotationDegrees != newCrop.rotationDegrees ||
            oldCrop.flipHorizontal != newCrop.flipHorizontal ||
            oldCrop.flipVertical != newCrop.flipVertical
        if (orientationChanged) return true

        // While in CROP mode, quad changes are drawn live on the vector Canvas overlay without warping the bitmap
        if (!inCropMode) {
            if (oldCrop.quad != newCrop.quad || oldCrop.perspectiveEnabled != newCrop.perspectiveEnabled) {
                return true
            }
        }
        if (abs(oldCrop.straightenDegrees - newCrop.straightenDegrees) > 0.05f) return true

        // Check if any CPU-only adjustment parameter changed (pure GPU ColorMatrix params return false!)
        return cpuKeyChanged(oldProject.adjustments, newProject.adjustments)
    }

    /**
     * Renders (or hits cache for) the interactive preview frame for [project].
     * Always executes decoding on [ioDispatcher] and CPU transforms on [defaultDispatcher].
     */
    suspend fun renderInteractivePreview(
        project: PhotoEditProject,
        applyCropQuad: Boolean
    ): EditorPreviewFrame = mutex.withLock {
        val uriStr = project.sourceUriString
        require(uriStr.isNotBlank()) { "No image loaded." }

        // Stage 1: Decode once per URI on Dispatchers.IO, strictly bounded to adaptiveMaxPreviewDim
        val sourceBmp = if (cachedSourceUri == uriStr && cachedSourceBitmap != null && !cachedSourceBitmap!!.isRecycled) {
            cachedSourceBitmap!!
        } else {
            val maxDim = adaptiveMaxPreviewDim
            val decoded = withContext(ioDispatcher) {
                val raw = imageImportManager.decodeMemorySafeWithExif(Uri.parse(uriStr), maxDim)
                val longest = maxOf(raw.width, raw.height)
                if (longest > maxDim && raw.width > 0 && raw.height > 0) {
                    val scale = maxDim.toFloat() / longest.toFloat()
                    val targetW = (raw.width * scale).toInt().coerceAtLeast(1)
                    val targetH = (raw.height * scale).toInt().coerceAtLeast(1)
                    val scaled = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(scaled)
                    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
                    canvas.drawBitmap(raw, null, Rect(0, 0, targetW, targetH), paint)
                    raw.recycle()
                    scaled
                } else {
                    raw
                }
            }
            sourceDecodeCount++
            clearAllCachesLocked()
            cachedSourceUri = uriStr
            cachedSourceBitmap = decoded
            decoded
        }

        // Stage 2: Geometry transform (Rotate / Flip / Perspective / Straighten) on Dispatchers.Default
        val geomKey = buildGeometryKey(uriStr, project.crop, applyCropQuad)
        val geomBmp = if (cachedGeometryKey == geomKey && cachedGeometryBitmap != null && !cachedGeometryBitmap!!.isRecycled) {
            cachedGeometryBitmap!!
        } else {
            val transformed = withContext(defaultDispatcher) {
                PerspectiveTransformEngine.applyAllTransforms(
                    source = sourceBmp,
                    spec = project.crop,
                    applyCropQuad = applyCropQuad
                )
            }
            geometryComputeCount++
            // Invalidate downstream caches when geometry changes
            cachedGeometryKey = geomKey
            cachedGeometryBitmap = transformed
            cachedMaskGeometryKey = null
            cachedForegroundMask = null
            cachedBgBrushKey = null
            cachedBgBrushBitmap = null
            cachedCpuEffectKey = null
            cachedCpuEffectFrame = null
            transformed
        }

        // Stage 3: Background segmentation (with cached ML Kit mask!) + Manual Brush strokes
        val bgKey = BgBrushCacheKey(
            geometryKey = geomKey,
            background = project.background,
            brushStrokes = project.brushStrokes,
            supportsTransparency = project.exportSettings.format.supportsTransparency
        )
        val bgWarnings = mutableListOf<String>()
        val bgBmp = if (cachedBgBrushKey == bgKey && cachedBgBrushBitmap != null && !cachedBgBrushBitmap!!.isRecycled) {
            bgWarnings.addAll(cachedBgWarnings)
            cachedBgBrushBitmap!!
        } else {
            val processed = withContext(defaultDispatcher) {
                var working = geomBmp
                if (project.background.mode != EditorBackgroundMode.ORIGINAL) {
                    val mask = if (cachedMaskGeometryKey == geomKey && cachedForegroundMask != null) {
                        cachedForegroundMask
                    } else {
                        backgroundAndOverlayEngine.computeForegroundMask(geomBmp, bgWarnings)?.also {
                            cachedMaskGeometryKey = geomKey
                            cachedForegroundMask = it
                        }
                    }
                    if (mask != null) {
                        working = backgroundAndOverlayEngine.applyBackgroundWithMask(
                            source = geomBmp,
                            mask = mask,
                            settings = project.background,
                            exportFormat = project.exportSettings.format,
                            warnings = bgWarnings
                        )
                    }
                }
                if (project.brushStrokes.isNotEmpty()) {
                    working = backgroundAndOverlayEngine.applyBrushStrokes(
                        current = working,
                        originalSubject = geomBmp,
                        strokes = project.brushStrokes,
                        backgroundSettings = project.background,
                        exportFormat = project.exportSettings.format
                    )
                }
                working
            }
            cachedBgBrushKey = bgKey
            cachedBgBrushBitmap = processed
            cachedBgWarnings = bgWarnings.toList()
            cachedCpuEffectKey = null
            cachedCpuEffectFrame = null
            processed
        }

        // Stage 4: CPU-only adjustments (skipped completely when only GPU ColorMatrix params are active!)
        val effAdj = PhotoAdjustmentEngine.resolveEffectiveAdjustments(project.adjustments)
        val cpuKey = CpuEffectCacheKey(
            bgBrushKey = bgKey,
            highlightsInt = (effAdj.highlights * 100f).toInt(),
            shadowsInt = (effAdj.shadows * 100f).toInt(),
            blackAndWhite = effAdj.blackAndWhite,
            documentEnhancement = effAdj.documentEnhancement,
            noiseInt = (effAdj.noiseReduction * 100f).toInt(),
            sharpnessInt = (effAdj.sharpness * 100f).toInt()
        )

        val existingFrame = cachedCpuEffectFrame
        if (cachedCpuEffectKey == cpuKey && existingFrame != null) {
            return@withLock existingFrame
        }

        val finalPreviewBmp = if (PhotoAdjustmentEngine.requiresCpuPixelPass(project.adjustments)) {
            cpuEffectComputeCount++
            withContext(defaultDispatcher) {
                PhotoAdjustmentEngine.applyCpuOnlyPasses(bgBmp, project.adjustments)
            }
        } else {
            bgBmp
        }

        val frame = EditorPreviewFrame(
            version = versionCounter.incrementAndGet(),
            imageBitmap = finalPreviewBmp.asImageBitmap(),
            width = finalPreviewBmp.width,
            height = finalPreviewBmp.height,
            warnings = bgWarnings.distinct()
        )
        cachedCpuEffectKey = cpuKey
        cachedCpuEffectFrame = frame
        frame
    }

    /**
     * Releases references to all cached preview bitmaps when the editor closes or switches images.
     * Lets ART GC reclaim bitmaps safely without risking a "trying to use a recycled bitmap" UI crash.
     */
    suspend fun clear() = mutex.withLock {
        clearAllCachesLocked()
    }

    fun clearSync() {
        clearAllCachesLocked()
    }

    private fun clearAllCachesLocked() {
        cachedSourceUri = null
        cachedSourceBitmap = null
        cachedGeometryKey = null
        cachedGeometryBitmap = null
        cachedMaskGeometryKey = null
        cachedForegroundMask = null
        cachedBgBrushKey = null
        cachedBgBrushBitmap = null
        cachedBgWarnings = emptyList()
        cachedCpuEffectKey = null
        cachedCpuEffectFrame = null
    }

    private fun buildGeometryKey(
        sourceUri: String,
        crop: CropTransformSpec,
        applyCropQuad: Boolean
    ): GeometryCacheKey {
        val quadKey = if (applyCropQuad) {
            val q = crop.quad
            "${q.topLeft.x},${q.topLeft.y},${q.topRight.x},${q.topRight.y},${q.bottomRight.x},${q.bottomRight.y},${q.bottomLeft.x},${q.bottomLeft.y}"
        } else {
            "UNCROPPED"
        }
        return GeometryCacheKey(
            sourceUri = sourceUri,
            rotationDegrees = crop.rotationDegrees,
            flipHorizontal = crop.flipHorizontal,
            flipVertical = crop.flipVertical,
            applyCropQuad = applyCropQuad,
            quadKey = quadKey,
            perspectiveEnabled = if (applyCropQuad) crop.perspectiveEnabled else false,
            straightenTenths = (crop.straightenDegrees * 10f).toInt()
        )
    }

    private fun cpuKeyChanged(oldAdj: PhotoAdjustments, newAdj: PhotoAdjustments): Boolean {
        val a = PhotoAdjustmentEngine.resolveEffectiveAdjustments(oldAdj)
        val b = PhotoAdjustmentEngine.resolveEffectiveAdjustments(newAdj)
        return abs(a.highlights - b.highlights) > 0.005f ||
            abs(a.shadows - b.shadows) > 0.005f ||
            a.blackAndWhite != b.blackAndWhite ||
            a.documentEnhancement != b.documentEnhancement ||
            abs(a.noiseReduction - b.noiseReduction) > 0.005f ||
            abs(a.sharpness - b.sharpness) > 0.005f
    }

    companion object {
        const val STANDARD_PREVIEW_DIM = 1080
        const val LOW_MEM_PREVIEW_DIM = 900
    }
}
