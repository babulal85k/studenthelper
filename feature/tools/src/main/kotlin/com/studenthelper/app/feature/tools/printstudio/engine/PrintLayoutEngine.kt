package com.studenthelper.app.feature.tools.printstudio.engine

import com.studenthelper.app.feature.tools.printstudio.domain.PaperConfig
import com.studenthelper.app.feature.tools.printstudio.domain.PhysicalRectMm
import com.studenthelper.app.feature.tools.printstudio.domain.PrintPhotoObject
import com.studenthelper.app.feature.tools.printstudio.domain.PrintProject
import com.studenthelper.app.feature.tools.printstudio.domain.PrintSnapSettings
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

enum class PhotoAlignAction(val label: String) {
    LEFT("Left"),
    CENTER_H("Center H"),
    RIGHT("Right"),
    TOP("Top"),
    CENTER_V("Center V"),
    BOTTOM("Bottom")
}

enum class PhotoDistributeAction(val label: String) {
    HORIZONTAL("Distribute H"),
    VERTICAL("Distribute V")
}

data class ActiveSnapGuide(
    val isVertical: Boolean,
    val positionMm: Double
)

data class SnapResult(
    val xMm: Double,
    val yMm: Double,
    val activeGuides: List<ActiveSnapGuide>
)

data class AutoArrangeCapacity(
    val columns: Int,
    val rows: Int,
    val maxCount: Int,
    val rotated90: Boolean
)

data class AutoArrangeResult(
    val photos: List<PrintPhotoObject>,
    val columns: Int,
    val rows: Int,
    val maxFitCount: Int,
    val placedCount: Int,
    val rotatedForBestFit: Boolean,
    val warning: String?
)

data class LayoutValidationReport(
    val overlappingPairs: List<Pair<String, String>>,
    val outOfPrintableAreaIds: List<String>
) {
    val isClean: Boolean get() = overlappingPairs.isEmpty() && outOfPrintableAreaIds.isEmpty()
}

/**
 * Pure physical-millimetre arrangement engine for Passport Photo Print Studio.
 * All math runs in physical sheet millimetres so editor preview, PDF export, and print output match 1:1.
 */
object PrintLayoutEngine {

    private const val SNAP_TOLERANCE_MM = 2.0

    /**
     * Dynamically computes how many photos of [photoWidthMm] × [photoHeightMm] fit inside
     * [paper]'s effective printable area given spacing and optional cutting margin.
     */
    fun calculateCapacity(
        paper: PaperConfig,
        photoWidthMm: Double,
        photoHeightMm: Double,
        horizontalSpacingMm: Double,
        verticalSpacingMm: Double,
        cuttingMarginMm: Double = 0.0,
        allowRotate90ForBestFit: Boolean = false
    ): AutoArrangeCapacity {
        val printable = paper.printableRectMm
        val hSpace = horizontalSpacingMm.coerceAtLeast(0.0)
        val vSpace = verticalSpacingMm.coerceAtLeast(0.0)
        val cutMargin = cuttingMarginMm.coerceAtLeast(0.0)

        fun fitFor(w: Double, h: Double, rotated: Boolean): AutoArrangeCapacity {
            val cellW = w + 2.0 * cutMargin
            val cellH = h + 2.0 * cutMargin
            if (cellW <= 0.1 || cellH <= 0.1 || printable.widthMm + 1e-4 < cellW || printable.heightMm + 1e-4 < cellH) {
                return AutoArrangeCapacity(0, 0, 0, rotated)
            }
            val cols = floor((printable.widthMm + hSpace + 1e-4) / (cellW + hSpace)).toInt().coerceAtLeast(0)
            val rows = floor((printable.heightMm + vSpace + 1e-4) / (cellH + vSpace)).toInt().coerceAtLeast(0)
            return AutoArrangeCapacity(cols, rows, cols * rows, rotated)
        }

        val upright = fitFor(photoWidthMm, photoHeightMm, rotated = false)
        if (!allowRotate90ForBestFit) return upright

        val rotated = fitFor(photoHeightMm, photoWidthMm, rotated = true)
        return if (rotated.maxCount > upright.maxCount) rotated else upright
    }

    /**
     * Automatically arranges [requestedCount] (or maximum fitting copies when null) of [templatePhoto]
     * centered inside the printable area with zero overlaps and preserved aspect ratio.
     */
    fun autoArrange(
        paper: PaperConfig,
        templatePhoto: PrintPhotoObject,
        photoWidthMm: Double,
        photoHeightMm: Double,
        requestedCount: Int?,
        horizontalSpacingMm: Double,
        verticalSpacingMm: Double,
        cuttingMarginMm: Double = 0.0,
        allowRotate90ForBestFit: Boolean = true
    ): AutoArrangeResult {
        val safeW = photoWidthMm.coerceAtLeast(5.0)
        val safeH = photoHeightMm.coerceAtLeast(5.0)
        val hSpace = horizontalSpacingMm.coerceAtLeast(0.0)
        val vSpace = verticalSpacingMm.coerceAtLeast(0.0)
        val cutMargin = cuttingMarginMm.coerceAtLeast(0.0)

        val capacity = calculateCapacity(
            paper = paper,
            photoWidthMm = safeW,
            photoHeightMm = safeH,
            horizontalSpacingMm = hSpace,
            verticalSpacingMm = vSpace,
            cuttingMarginMm = cutMargin,
            allowRotate90ForBestFit = allowRotate90ForBestFit
        )

        if (capacity.maxCount == 0) {
            return AutoArrangeResult(
                photos = emptyList(),
                columns = 0,
                rows = 0,
                maxFitCount = 0,
                placedCount = 0,
                rotatedForBestFit = false,
                warning = "Photo (${"%.1f".format(safeW)}×${"%.1f".format(safeH)} mm) does not fit inside the printable area of ${paper.preset.label}."
            )
        }

        val targetCount = (requestedCount ?: capacity.maxCount).coerceIn(1, capacity.maxCount)
        val warning = if (requestedCount != null && requestedCount > capacity.maxCount) {
            "Requested $requestedCount copies, but only ${capacity.maxCount} fit safely inside printable margins."
        } else {
            null
        }

        // Compute tight centered grid dimensions for the actual placed count
        val usedCols = min(capacity.columns, targetCount)
        val usedRows = ceil(targetCount.toDouble() / usedCols.toDouble()).toInt().coerceAtMost(capacity.rows)

        val effW = if (capacity.rotated90) safeH else safeW
        val effH = if (capacity.rotated90) safeW else safeH
        val cellW = effW + 2.0 * cutMargin
        val cellH = effH + 2.0 * cutMargin

        val blockH = usedRows * cellH + max(0, usedRows - 1) * vSpace

        val printable = paper.printableRectMm
        val startY = printable.topMm + (printable.heightMm - blockH) / 2.0

        val result = ArrayList<PrintPhotoObject>(targetCount)
        var idx = 0
        for (row in 0 until usedRows) {
            val remaining = targetCount - idx
            val itemsInRow = min(usedCols, remaining)
            val rowW = itemsInRow * cellW + max(0, itemsInRow - 1) * hSpace
            val rowStartX = printable.leftMm + (printable.widthMm - rowW) / 2.0

            for (col in 0 until itemsInRow) {
                val cellLeft = rowStartX + col * (cellW + hSpace)
                val cellTop = startY + row * (cellH + vSpace)
                // Center of the cell in mm
                val centerX = cellLeft + cellW / 2.0
                val centerY = cellTop + cellH / 2.0
                // Store unrotated top-left such that rotation around center produces the exact cell
                val objX = centerX - safeW / 2.0
                val objY = centerY - safeH / 2.0

                result.add(
                    templatePhoto.copy(
                        id = if (idx == 0) templatePhoto.id else "photo_${UUID.randomUUID().toString().take(8)}",
                        xMm = objX,
                        yMm = objY,
                        widthMm = safeW,
                        heightMm = safeH,
                        rotationDegrees = if (capacity.rotated90) 90f else 0f,
                        locked = false,
                        zIndex = idx
                    )
                )
                idx++
            }
        }

        return AutoArrangeResult(
            photos = result,
            columns = usedCols,
            rows = usedRows,
            maxFitCount = capacity.maxCount,
            placedCount = result.size,
            rotatedForBestFit = capacity.rotated90,
            warning = warning
        )
    }

    /**
     * Arranges an existing heterogeneous list of photos (e.g., passport photos + signatures)
     * in clean centered rows without overlap inside the printable area.
     */
    fun autoArrangeExistingPhotos(
        paper: PaperConfig,
        photos: List<PrintPhotoObject>,
        horizontalSpacingMm: Double,
        verticalSpacingMm: Double,
        cuttingMarginMm: Double = 0.0
    ): List<PrintPhotoObject> {
        if (photos.isEmpty()) return emptyList()
        val printable = paper.printableRectMm
        val hSpace = horizontalSpacingMm.coerceAtLeast(0.0)
        val vSpace = verticalSpacingMm.coerceAtLeast(0.0)
        val cutMargin = cuttingMarginMm.coerceAtLeast(0.0)

        data class RowBucket(val items: MutableList<PrintPhotoObject> = mutableListOf(), var width: Double = 0.0, var height: Double = 0.0)

        val rows = mutableListOf<RowBucket>()
        var currentRow = RowBucket()
        for (photo in photos) {
            val bounds = photo.boundingRectMm()
            val itemW = bounds.widthMm + 2.0 * cutMargin
            val itemH = bounds.heightMm + 2.0 * cutMargin
            val projectedW = if (currentRow.items.isEmpty()) itemW else currentRow.width + hSpace + itemW

            if (currentRow.items.isNotEmpty() && projectedW > printable.widthMm + 0.05) {
                rows.add(currentRow)
                currentRow = RowBucket()
            }
            currentRow.width = if (currentRow.items.isEmpty()) itemW else currentRow.width + hSpace + itemW
            currentRow.height = max(currentRow.height, itemH)
            currentRow.items.add(photo)
        }
        if (currentRow.items.isNotEmpty()) rows.add(currentRow)

        val totalH = rows.sumOf { it.height } + max(0, rows.size - 1) * vSpace
        var cursorY = printable.topMm + max(0.0, (printable.heightMm - totalH) / 2.0)

        val placed = mutableListOf<PrintPhotoObject>()
        var z = 0
        for (row in rows) {
            var cursorX = printable.leftMm + max(0.0, (printable.widthMm - row.width) / 2.0)
            for (photo in row.items) {
                val bounds = photo.boundingRectMm()
                val itemW = bounds.widthMm + 2.0 * cutMargin
                val targetCenterX = cursorX + itemW / 2.0
                val targetCenterY = cursorY + row.height / 2.0
                val clampedX = (targetCenterX - photo.widthMm / 2.0)
                val clampedY = (targetCenterY - photo.heightMm / 2.0)
                placed.add(photo.copy(xMm = clampedX, yMm = clampedY, zIndex = z++))
                cursorX += itemW + hSpace
            }
            cursorY += row.height + vSpace
        }
        return placed
    }

    /**
     * Snaps a dragged object to grid, printable edges, sheet center, and sibling object guides.
     */
    fun snapPosition(
        moving: PrintPhotoObject,
        proposedXMm: Double,
        proposedYMm: Double,
        paper: PaperConfig,
        siblings: List<PrintPhotoObject>,
        snapSettings: PrintSnapSettings
    ): SnapResult {
        val candidate = moving.copy(xMm = proposedXMm, yMm = proposedYMm)
        val bounds = candidate.boundingRectMm()
        val halfW = bounds.widthMm / 2.0
        val halfH = bounds.heightMm / 2.0

        var centerX = candidate.centerXMm
        var centerY = candidate.centerYMm
        val guides = mutableListOf<ActiveSnapGuide>()

        if (snapSettings.snapToGrid && snapSettings.gridStepMm > 0.25) {
            val step = snapSettings.gridStepMm
            val snappedLeft = round((centerX - halfW) / step) * step
            val snappedTop = round((centerY - halfH) / step) * step
            centerX = snappedLeft + halfW
            centerY = snappedTop + halfH
        }

        if (snapSettings.snapToGuides) {
            val printable = paper.printableRectMm
            val xTargets = mutableListOf(
                printable.leftMm,
                printable.centerXMm,
                printable.rightMm,
                paper.effectiveWidthMm / 2.0
            )
            val yTargets = mutableListOf(
                printable.topMm,
                printable.centerYMm,
                printable.bottomMm,
                paper.effectiveHeightMm / 2.0
            )

            siblings.forEach { other ->
                if (other.id != moving.id) {
                    val ob = other.boundingRectMm()
                    xTargets.add(ob.leftMm)
                    xTargets.add(ob.centerXMm)
                    xTargets.add(ob.rightMm)
                    yTargets.add(ob.topMm)
                    yTargets.add(ob.centerYMm)
                    yTargets.add(ob.bottomMm)
                }
            }

            // Check left, center, right against X targets
            var bestDx = SNAP_TOLERANCE_MM + 1.0
            var snappedXGuide: Double? = null
            val xAnchors = listOf(centerX - halfW, centerX, centerX + halfW)
            for (anchor in xAnchors) {
                for (target in xTargets) {
                    val delta = target - anchor
                    if (abs(delta) < abs(bestDx) && abs(delta) <= SNAP_TOLERANCE_MM) {
                        bestDx = delta
                        snappedXGuide = target
                    }
                }
            }
            if (snappedXGuide != null) {
                centerX += bestDx
                guides.add(ActiveSnapGuide(isVertical = true, positionMm = snappedXGuide))
            }

            // Check top, center, bottom against Y targets
            var bestDy = SNAP_TOLERANCE_MM + 1.0
            var snappedYGuide: Double? = null
            val yAnchors = listOf(centerY - halfH, centerY, centerY + halfH)
            for (anchor in yAnchors) {
                for (target in yTargets) {
                    val delta = target - anchor
                    if (abs(delta) < abs(bestDy) && abs(delta) <= SNAP_TOLERANCE_MM) {
                        bestDy = delta
                        snappedYGuide = target
                    }
                }
            }
            if (snappedYGuide != null) {
                centerY += bestDy
                guides.add(ActiveSnapGuide(isVertical = false, positionMm = snappedYGuide))
            }
        }

        // Clamp within sheet boundaries so objects cannot be dragged completely off the page
        centerX = centerX.coerceIn(halfW, max(halfW, paper.effectiveWidthMm - halfW))
        centerY = centerY.coerceIn(halfH, max(halfH, paper.effectiveHeightMm - halfH))

        return SnapResult(
            xMm = centerX - moving.widthMm / 2.0,
            yMm = centerY - moving.heightMm / 2.0,
            activeGuides = guides
        )
    }

    /**
     * Aligns selected unlocked photos either against the printable area (when 1 is selected)
     * or against the selection bounding box (when 2+ are selected).
     */
    fun alignSelected(
        photos: List<PrintPhotoObject>,
        selectedIds: Set<String>,
        paper: PaperConfig,
        action: PhotoAlignAction
    ): List<PrintPhotoObject> {
        val selected = photos.filter { it.id in selectedIds && !it.locked }
        if (selected.isEmpty()) return photos

        val refRect: PhysicalRectMm = if (selected.size == 1) {
            paper.printableRectMm
        } else {
            val rects = selected.map { it.boundingRectMm() }
            PhysicalRectMm(
                leftMm = rects.minOf { it.leftMm },
                topMm = rects.minOf { it.topMm },
                rightMm = rects.maxOf { it.rightMm },
                bottomMm = rects.maxOf { it.bottomMm }
            )
        }

        return photos.map { obj ->
            if (obj.id !in selectedIds || obj.locked) return@map obj
            val b = obj.boundingRectMm()
            val halfW = b.widthMm / 2.0
            val halfH = b.heightMm / 2.0
            val newCenterX = when (action) {
                PhotoAlignAction.LEFT -> refRect.leftMm + halfW
                PhotoAlignAction.CENTER_H -> refRect.centerXMm
                PhotoAlignAction.RIGHT -> refRect.rightMm - halfW
                else -> obj.centerXMm
            }
            val newCenterY = when (action) {
                PhotoAlignAction.TOP -> refRect.topMm + halfH
                PhotoAlignAction.CENTER_V -> refRect.centerYMm
                PhotoAlignAction.BOTTOM -> refRect.bottomMm - halfH
                else -> obj.centerYMm
            }
            obj.copy(
                xMm = newCenterX - obj.widthMm / 2.0,
                yMm = newCenterY - obj.heightMm / 2.0
            )
        }
    }

    /**
     * Evenly distributes 3+ selected unlocked objects horizontally or vertically between
     * the outermost selected objects.
     */
    fun distributeSelected(
        photos: List<PrintPhotoObject>,
        selectedIds: Set<String>,
        action: PhotoDistributeAction
    ): List<PrintPhotoObject> {
        val selected = photos.filter { it.id in selectedIds && !it.locked }
        if (selected.size < 3) return photos

        val updatedMap = mutableMapOf<String, PrintPhotoObject>()
        if (action == PhotoDistributeAction.HORIZONTAL) {
            val sorted = selected.sortedBy { it.boundingRectMm().leftMm }
            val firstRect = sorted.first().boundingRectMm()
            val lastRect = sorted.last().boundingRectMm()
            val span = lastRect.rightMm - firstRect.leftMm
            val totalItemWidth = sorted.sumOf { it.boundingRectMm().widthMm }
            val gap = (span - totalItemWidth) / (sorted.size - 1)
            var cursor = firstRect.leftMm
            sorted.forEach { obj ->
                val b = obj.boundingRectMm()
                val newCenterX = cursor + b.widthMm / 2.0
                updatedMap[obj.id] = obj.copy(xMm = newCenterX - obj.widthMm / 2.0)
                cursor += b.widthMm + gap
            }
        } else {
            val sorted = selected.sortedBy { it.boundingRectMm().topMm }
            val firstRect = sorted.first().boundingRectMm()
            val lastRect = sorted.last().boundingRectMm()
            val span = lastRect.bottomMm - firstRect.topMm
            val totalItemHeight = sorted.sumOf { it.boundingRectMm().heightMm }
            val gap = (span - totalItemHeight) / (sorted.size - 1)
            var cursor = firstRect.topMm
            sorted.forEach { obj ->
                val b = obj.boundingRectMm()
                val newCenterY = cursor + b.heightMm / 2.0
                updatedMap[obj.id] = obj.copy(yMm = newCenterY - obj.heightMm / 2.0)
                cursor += b.heightMm + gap
            }
        }

        return photos.map { updatedMap[it.id] ?: it }
    }

    /**
     * Checks a print composition for overlapping photographs or photographs outside the printable region.
     */
    fun validateLayout(project: PrintProject): LayoutValidationReport {
        val printable = project.paper.printableRectMm
        val overlapping = mutableListOf<Pair<String, String>>()
        val outside = mutableListOf<String>()

        val rects = project.photos.map { it.id to it.boundingRectMm() }
        rects.forEachIndexed { i, (idA, rectA) ->
            if (!printable.contains(rectA, epsilon = 0.1)) {
                outside.add(idA)
            }
            for (j in (i + 1) until rects.size) {
                val (idB, rectB) = rects[j]
                if (rectA.overlaps(rectB, epsilon = 0.1)) {
                    overlapping.add(idA to idB)
                }
            }
        }
        return LayoutValidationReport(
            overlappingPairs = overlapping,
            outOfPrintableAreaIds = outside
        )
    }
}
