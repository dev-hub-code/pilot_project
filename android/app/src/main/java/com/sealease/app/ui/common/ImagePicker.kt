package com.sealease.app.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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

/** The image chosen for an upload, with a preview, or why it could not be used. */
class PickedImage(val upload: UploadImage, val preview: Bitmap)

/**
 * Choose a photo from the gallery or take one with the camera, for a document upload. Whatever is chosen is turned
 * into a JPEG of at most 2 MB (phone photos are larger), which also leaves out the photo's metadata, such as where it
 * was taken. Shows the chosen image under the buttons.
 */
@Composable
fun ImageField(label: String, picked: PickedImage?, error: String?, onPicked: (PickedImage?) -> Unit, onError: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var capture by remember { mutableStateOf<File?>(null) }

    fun use(uri: Uri, cleanup: () -> Unit = {}) {
        working = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { prepare(context, uri, label) }.getOrNull() }
            cleanup()
            working = false
            if (result == null) onError("This image could not be read. Choose a JPG or PNG photo.") else onPicked(result)
        }
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { use(it) } }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = capture ?: return@rememberLauncherForActivityResult
        if (taken) use(Uri.fromFile(file)) { file.delete() } else file.delete()
    }

    Text(label, style = MaterialTheme.typography.labelLarge)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            enabled = !working, modifier = Modifier.weight(1f),
        ) { Text("Choose photo") }
        OutlinedButton(
            onClick = {
                val file = File(File(context.cacheDir, "captures").apply { mkdirs() }, "capture-${System.nanoTime()}.jpg")
                capture = file
                camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
            },
            enabled = !working, modifier = Modifier.weight(1f),
        ) { Text("Take photo") }
    }
    when {
        working -> Hint("Preparing the image…")
        picked != null -> {
            Image(picked.preview.asImageBitmap(), contentDescription = "$label, chosen", contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp))
            Hint("${picked.upload.bytes.size / 1024} KB, ready to upload")
        }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
}

/** Decodes the image (turned the right way up), scales it down, and saves it as a JPEG under the size limit. */
private fun prepare(context: Context, uri: Uri, label: String): PickedImage {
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
            val name = label.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "document" } + ".jpg"
            return PickedImage(UploadImage(name, "image/jpeg", bytes), image)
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
