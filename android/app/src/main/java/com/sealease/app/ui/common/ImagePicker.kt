package com.sealease.app.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.sealease.app.data.UploadImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** Must match the backend's app.documents.max-file-size. */
const val MAX_UPLOAD_BYTES = 2 * 1024 * 1024

/** Long side of an uploaded photo: documents stay readable, files stay small. */
private const val MAX_SIDE_PX = 2400

/** The file chosen for an upload, with a preview (an image, or a PDF's first page when it can be drawn). */
class PickedImage(val upload: UploadImage, val preview: Bitmap?)

/** A PDF chosen for an upload that could not be used, and why. */
private class UnusableFile(message: String) : Exception(message)

/**
 * Choose a file or take an image with the camera, for a document upload. An image is turned into a JPEG of at most
 * 2 MB (phone photos are larger), which also leaves out its metadata, such as where it was taken. With [allowPdf], a
 * PDF (an e-PAN, a bank statement) is sent as it is, if it is at most 2 MB. Shows the chosen file under the buttons.
 */
@Composable
fun ImageField(
    label: String,
    picked: PickedImage?,
    error: String?,
    onPicked: (PickedImage?) -> Unit,
    onError: (String) -> Unit,
    allowPdf: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var capture by remember { mutableStateOf<File?>(null) }

    fun use(uri: Uri, cleanup: () -> Unit = {}) {
        working = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { prepare(context, uri, label, allowPdf) } }
            cleanup()
            working = false
            result.fold(onPicked) { e ->
                onError((e as? UnusableFile)?.message
                    ?: if (allowPdf) "This file could not be read. Choose a PDF, JPG or PNG file." else "This image could not be read. Choose a JPG or PNG image.")
            }
        }
    }

    // The system's file picker: Files, Downloads, Drive and the gallery, limited to what this upload takes.
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { use(it) } }
    val types = if (allowPdf) arrayOf("application/pdf", "image/*") else arrayOf("image/*")
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = capture ?: return@rememberLauncherForActivityResult
        if (taken) use(Uri.fromFile(file)) { file.delete() } else file.delete()
    }

    Text(label, style = MaterialTheme.typography.labelLarge)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { files.launch(types) },
            enabled = !working, modifier = Modifier.weight(1f),
        ) { Text("Choose file") }
        OutlinedButton(
            onClick = {
                val file = File(File(context.cacheDir, "captures").apply { mkdirs() }, "capture-${System.nanoTime()}.jpg")
                capture = file
                camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
            },
            enabled = !working, modifier = Modifier.weight(1f),
        ) { Text("Take image") }
    }
    Hint(if (allowPdf) "PDF, JPG or PNG, up to 2 MB" else "JPG or PNG image")
    when {
        working -> Hint("Preparing the file…")
        picked != null -> {
            picked.preview?.let {
                Image(it.asImageBitmap(), contentDescription = "$label, chosen", contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp))
            }
            val kind = if (picked.upload.mimeType == PDF_TYPE) "PDF, " else ""
            Hint("$kind${picked.upload.bytes.size / 1024} KB, ready to upload")
        }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
}

private const val PDF_TYPE = "application/pdf"

/** A PDF as it is (checked to be one, and small enough), or an image made ready by [prepareImage]. */
private fun prepare(context: Context, uri: Uri, label: String, allowPdf: Boolean): PickedImage {
    val head = ByteArray(5)
    val read = context.contentResolver.openInputStream(uri)?.use { input ->
        var n = 0
        while (n < head.size) { val r = input.read(head, n, head.size - n); if (r < 0) break; n += r }
        n
    } ?: error("unreadable file")
    if (read < head.size) error("not a document")
    val isPdf = head.contentEquals("%PDF-".toByteArray(Charsets.US_ASCII))
    if (!isPdf) return prepareImage(context, uri, label)
    if (!allowPdf) throw UnusableFile("A PDF can't be used here. Choose a JPG or PNG image.")
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("unreadable file")
    if (bytes.size > MAX_UPLOAD_BYTES) throw UnusableFile("This PDF is larger than 2 MB. Choose a smaller file, or take an image instead.")
    return PickedImage(UploadImage(fileName(label, "pdf"), PDF_TYPE, bytes), runCatching { firstPage(context, uri) }.getOrNull())
}

/** The PDF's first page as a picture, for the preview. */
private fun firstPage(context: Context, uri: Uri): Bitmap? =
    context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
            if (renderer.pageCount == 0) return null
            renderer.openPage(0).use { page ->
                val scale = 900f / maxOf(page.width, page.height)
                val bitmap = Bitmap.createBitmap((page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }

private fun fileName(label: String, extension: String) =
    label.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "document" } + "." + extension

/** Decodes the image (turned the right way up), scales it down, and saves it as a JPEG under the size limit. */
private fun prepareImage(context: Context, uri: Uri, label: String): PickedImage {
    val bitmap = decode(context, uri)
    val scale = minOf(1f, MAX_SIDE_PX.toFloat() / maxOf(bitmap.width, bitmap.height))
    var image = if (scale < 1f) {
        Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
    } else bitmap
    var quality = 88
    while (true) {
        val bytes = ByteArrayOutputStream().use { out ->
            image.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.toByteArray()
        }
        if (bytes.size <= MAX_UPLOAD_BYTES) {
            return PickedImage(UploadImage(fileName(label, "jpg"), "image/jpeg", bytes), image)
        }
        // Still too large: lower the quality first, then the size.
        if (quality > 60) quality -= 10
        else image = Bitmap.createScaledBitmap(image, (image.width * 0.8f).toInt(), (image.height * 0.8f).toInt(), true)
    }
}

private fun decode(context: Context, uri: Uri): Bitmap =
    if (Build.VERSION.SDK_INT >= 28) {
        // ImageDecoder applies the photo's rotation; software memory, so the bitmap can be compressed.
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val side = maxOf(info.size.width, info.size.height)
            if (side > MAX_SIDE_PX * 2) decoder.setTargetSampleSize(side / (MAX_SIDE_PX * 2) + 1)
        }
    } else {
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: error("unreadable image")
    }
