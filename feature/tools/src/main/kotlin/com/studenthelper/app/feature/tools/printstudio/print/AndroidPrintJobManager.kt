package com.studenthelper.app.feature.tools.printstudio.print

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.studenthelper.app.core.ui.i18n.findActivity
import com.studenthelper.app.feature.tools.photoeditor.dpi.DpiDimensionCalculator
import com.studenthelper.app.feature.tools.printstudio.domain.PaperConfig
import com.studenthelper.app.feature.tools.printstudio.domain.PaperOrientation
import com.studenthelper.app.feature.tools.printstudio.domain.PaperSizePreset
import com.studenthelper.app.feature.tools.printstudio.domain.PrintColorMode
import com.studenthelper.app.feature.tools.printstudio.domain.PrintProject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * Integrates the Android Print Framework (Wi-Fi, network, USB print services).
 * Streams an exact-physical-dimension PDF directly to the selected print service and configures
 * matching [PrintAttributes] (paper size, orientation, color mode, borderless/margins).
 */
object AndroidPrintJobManager {

    const val ACTUAL_SIZE_INSTRUCTION =
        "In the Android Print dialog, verify paper size matches your loaded sheet and select 'Actual Size / 100%' (disable 'Fit to Page' or 'Shrink to Fit') whenever available. Printer drivers vary and may apply extra scaling or restrict borderless output."

    /**
     * Launches the Android system print dialog for an already-generated exact-size [pdfFile].
     */
    fun launchSystemPrint(
        context: Context,
        project: PrintProject,
        pdfFile: File
    ): Boolean {
        val hostContext = context.findActivity() ?: context
        val printManager = hostContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: return false

        val jobName = "StudentHelper_${project.name.ifBlank { "PassportSheet" }}"
        val attributes = buildPrintAttributes(project)
        val adapter = ExactSizePdfPrintDocumentAdapter(
            pdfFile = pdfFile,
            documentName = "$jobName.pdf"
        )
        printManager.print(jobName, adapter, attributes)
        return true
    }

    fun buildPrintAttributes(project: PrintProject): PrintAttributes {
        val mediaSize = resolveMediaSize(project.paper)
        val colorMode = when (project.exportConfig.colorMode) {
            PrintColorMode.COLOR -> PrintAttributes.COLOR_MODE_COLOR
            PrintColorMode.MONOCHROME -> PrintAttributes.COLOR_MODE_MONOCHROME
        }
        val minMargins = if (project.paper.borderlessEnabled) {
            PrintAttributes.Margins.NO_MARGINS
        } else {
            PrintAttributes.Margins(
                mmToMils(project.paper.printerArea.minLeftMm),
                mmToMils(project.paper.printerArea.minTopMm),
                mmToMils(project.paper.printerArea.minRightMm),
                mmToMils(project.paper.printerArea.minBottomMm)
            )
        }

        return PrintAttributes.Builder()
            .setMediaSize(mediaSize)
            .setColorMode(colorMode)
            .setMinMargins(minMargins)
            .build()
    }

    private fun resolveMediaSize(paper: PaperConfig): PrintAttributes.MediaSize {
        val portraitBase = when (paper.preset) {
            PaperSizePreset.PHOTO_4X6 -> PrintAttributes.MediaSize.NA_INDEX_4X6
            PaperSizePreset.PHOTO_5X7 -> PrintAttributes.MediaSize.NA_INDEX_5X8.let {
                PrintAttributes.MediaSize("PHOTO_5X7", "5 × 7 in", 5000, 7000)
            }
            PaperSizePreset.A3 -> PrintAttributes.MediaSize.ISO_A3
            PaperSizePreset.A4 -> PrintAttributes.MediaSize.ISO_A4
            PaperSizePreset.A5 -> PrintAttributes.MediaSize.ISO_A5
            PaperSizePreset.LETTER -> PrintAttributes.MediaSize.NA_LETTER
            PaperSizePreset.LEGAL -> PrintAttributes.MediaSize.NA_LEGAL
            PaperSizePreset.CUSTOM -> {
                val shortMils = mmToMils(minOf(paper.widthMm, paper.heightMm)).coerceAtLeast(1000)
                val longMils = mmToMils(maxOf(paper.widthMm, paper.heightMm)).coerceAtLeast(1000)
                PrintAttributes.MediaSize(
                    "STUDENTHELPER_CUSTOM_${shortMils}x${longMils}",
                    "Custom (${"%.0f".format(paper.widthMm)}×${"%.0f".format(paper.heightMm)} mm)",
                    shortMils,
                    longMils
                )
            }
        }
        return if (paper.orientation == PaperOrientation.LANDSCAPE) {
            portraitBase.asLandscape()
        } else {
            portraitBase.asPortrait()
        }
    }

    private fun mmToMils(mm: Double): Int =
        ((mm / DpiDimensionCalculator.MM_PER_INCH) * 1000.0).roundToInt().coerceAtLeast(0)
}

private class ExactSizePdfPrintDocumentAdapter(
    private val pdfFile: File,
    private val documentName: String
) : PrintDocumentAdapter() {

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        if (!pdfFile.exists()) {
            callback.onLayoutFailed("Print PDF file is no longer available.")
            return
        }
        val info = PrintDocumentInfo.Builder(documentName)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_PHOTO)
            .setPageCount(1)
            .build()
        callback.onLayoutFinished(info, oldAttributes != newAttributes)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onWriteCancelled()
            return
        }
        runCatching {
            FileInputStream(pdfFile).use { input ->
                FileOutputStream(destination.fileDescriptor).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        if (cancellationSignal?.isCanceled == true) {
                            callback.onWriteCancelled()
                            return
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        }.onFailure { err ->
            callback.onWriteFailed(err.localizedMessage ?: "Failed to stream PDF to printer.")
        }
    }
}
