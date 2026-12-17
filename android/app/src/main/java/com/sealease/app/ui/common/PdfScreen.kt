package com.sealease.app.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sealease.app.data.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Pages drawn this wide: sharp on a phone, without holding very large bitmaps. */
private const val PAGE_WIDTH_PX = 1240
private const val MAX_PAGES = 40

private class PdfPages(val bytes: ByteArray, val pages: List<ImageBitmap>)

/**
 * A PDF from the backend (an invoice, an agreement) shown in the app, since not every phone has a PDF viewer, with
 * a button that saves it where the investor chooses. The file passes through the app's private cache only while it
 * is drawn, and is deleted straight after.
 */
@Composable
fun PdfScreen(fileName: String, snackbar: SnackbarHostState, download: suspend () -> Pair<String, ByteArray>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<Load<PdfPages>>(Load.Loading) }

    LaunchedEffect(attempt) {
        state = Load.Loading
        state = try {
            val (_, bytes) = download()
            Load.Ready(PdfPages(bytes, render(context, bytes)))
        } catch (e: ApiException) {
            Load.Failed(e.message.orEmpty())
        } catch (_: IOException) {
            Load.Failed("This document could not be opened.")
        } catch (_: SecurityException) {
            Load.Failed("This document could not be opened.")
        }
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val ready = state as? Load.Ready ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(ready.value.bytes) } != null }.getOrDefault(false)
            }
            snackbar.showSnackbar(if (saved) "Saved." else "Could not save the file.")
        }
    }

    when (val s = state) {
        Load.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is Load.Failed -> ErrorState(s.message, loading = false, onRetry = { attempt++ })
        is Load.Ready -> LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedButton(onClick = { save.launch(fileName) }, modifier = Modifier.fillMaxWidth()) { Text("Save PDF") }
            }
            itemsIndexed(s.value.pages) { index, page ->
                Image(
                    page, contentDescription = "Page ${index + 1} of ${s.value.pages.size}",
                    contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Draws each page to a bitmap, white behind it, as a printed page looks. */
private suspend fun render(context: Context, bytes: ByteArray): List<ImageBitmap> = withContext(Dispatchers.IO) {
    val file = File.createTempFile("document", ".pdf", context.cacheDir)
    try {
        file.writeBytes(bytes)
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { pdf ->
                (0 until minOf(pdf.pageCount, MAX_PAGES)).map { index ->
                    pdf.openPage(index).use { page ->
                        val height = (PAGE_WIDTH_PX.toLong() * page.height / page.width).toInt()
                        val bitmap = Bitmap.createBitmap(PAGE_WIDTH_PX, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap.asImageBitmap()
                    }
                }
            }
        }
    } finally {
        file.delete()
    }
}
