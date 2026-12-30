package com.onde.plan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Sharp enough to zoom into a room, and small enough to draw from memory. */
private const val MAX_SIDE_PX = 3072

private val PDF_SIGNATURE = "%PDF".toByteArray()

/** A picked document, copied into the app's cache. */
class PlanDocument(
    internal val file: File,
    internal val isPdf: Boolean,
    /** File name without its extension. */
    val name: String,
    val pageCount: Int,
)

/** Reads images and PDF pages. Every function throws [IOException] when the document can't be read. */
class PlanImporter(private val context: Context) {
    /** PDFs need random access, which not every document provider offers, so this makes a copy. */
    suspend fun open(uri: Uri): PlanDocument = withContext(Dispatchers.IO) {
        val file = File.createTempFile("import", null, context.cacheDir)
        try {
            readable {
                val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Nothing to read")
                input.use { from -> file.outputStream().use { from.copyTo(it) } }
                val start = ByteArray(PDF_SIGNATURE.size)
                file.inputStream().use { it.read(start) }
                val isPdf = start.contentEquals(PDF_SIGNATURE)
                PlanDocument(
                    file = file,
                    isPdf = isPdf,
                    name = displayName(uri).orEmpty().substringBeforeLast('.'),
                    pageCount = if (isPdf) withPdf(file) { it.pageCount } else 1,
                )
            }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    /** [page] counts from 0 and only matters for PDFs. */
    suspend fun render(document: PlanDocument, page: Int): Bitmap = withContext(Dispatchers.IO) {
        readable { if (document.isPdf) renderPdf(document.file, page) else decodeImage(document.file) }
    }

    fun discard(document: PlanDocument) {
        document.file.delete()
    }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    private fun renderPdf(file: File, page: Int): Bitmap = withPdf(file) { pdf ->
        pdf.openPage(page).use {
            val scale = MAX_SIDE_PX / max(it.width, it.height).toFloat()
            val bitmap = whiteBitmap(scaled(it.width, scale), scaled(it.height, scale))
            it.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }
    }

    private fun decodeImage(file: File): Bitmap {
        val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = MAX_SIDE_PX / max(info.size.width, info.size.height).toFloat()
            if (scale < 1f) decoder.setTargetSize(scaled(info.size.width, scale), scaled(info.size.height, scale))
        }
        if (!decoded.hasAlpha()) return decoded
        // Black lines on a transparent background would vanish on the black canvas
        return whiteBitmap(decoded.width, decoded.height).also {
            Canvas(it).drawBitmap(decoded, 0f, 0f, null)
        }
    }
}

private fun scaled(side: Int, scale: Float) = (side * scale).roundToInt().coerceAtLeast(1)

private fun whiteBitmap(width: Int, height: Int): Bitmap =
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

private inline fun <T> withPdf(file: File, action: (PdfRenderer) -> T): T =
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use(action)
    }

/** Document providers and the PDF renderer report unreadable files with several exception types. */
private inline fun <T> readable(action: () -> T): T = try {
    action()
} catch (e: SecurityException) {
    throw IOException("No access, or the PDF has a password", e)
} catch (e: IllegalArgumentException) {
    throw IOException("The document is broken", e)
} catch (e: IllegalStateException) {
    throw IOException("The document is broken", e)
}
