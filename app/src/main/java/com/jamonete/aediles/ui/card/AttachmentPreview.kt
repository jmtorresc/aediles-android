package com.jamonete.aediles.ui.card

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.view.WindowCompat
import coil3.compose.AsyncImage
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Attachment
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.data.safeFileName
import com.jamonete.aediles.ui.LocalActions
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Cómo se ve un adjunto dentro de la aplicación (docs/personalizacion.md#vista-previa-de-adjuntos). */
enum class PreviewKind { Image, Pdf, Text, None }

/** Un texto más largo se abre en su aplicación. */
private const val MAX_TEXT = 1024 * 1024L

fun previewKind(mime: String?, size: Long?): PreviewKind = when {
    mime == "application/pdf" -> PreviewKind.Pdf
    mime in setOf("text/plain", "text/csv", "text/markdown", "application/json") && (size ?: 0) <= MAX_TEXT -> PreviewKind.Text
    mime?.startsWith("image/") == true -> PreviewKind.Image
    else -> PreviewKind.None
}

/**
 * Abre un adjunto de fichero: imágenes, PDF y texto, con su vista previa; los demás, en la
 * aplicación predeterminada para su tipo tras confirmarlo, o se guardan.
 */
@Composable
fun AttachmentViewer(session: Session, attachment: Attachment, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val actions = LocalActions.current
    // Sigue viva al cerrar el diálogo: la descarga termina y el fichero se abre o se guarda
    val scope = session.scope
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(attachment.mime ?: "application/octet-stream")) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.Main) {
                val saved = runCatching { copyTo(context, session.openedFiles.file(attachment), uri) }.isSuccess
                actions.showMessage(resources.getString(if (saved) R.string.attachment_saved else R.string.attachment_not_saved), null)
            }
            onDismiss()
        }
    }

    fun openExternal() {
        actions.showMessage(resources.getString(R.string.attachment_downloading), null)
        scope.launch(Dispatchers.Main) {
            try {
                val file = session.openedFiles.file(attachment)
                if (!openWithApp(context, file, attachment.mime)) actions.showMessage(resources.getString(R.string.attachment_no_app), null)
            } catch (_: ApiException) {
                actions.showMessage(resources.getString(R.string.attachment_not_downloaded), null)
            }
        }
        onDismiss()
    }

    val kind = previewKind(attachment.mime, attachment.size)
    if (kind == PreviewKind.None) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.attachment_open_question, attachment.name)) },
            text = { Text(stringResource(R.string.attachment_open_description)) },
            confirmButton = { TextButton(onClick = ::openExternal) { Text(stringResource(R.string.attachment_open)) } },
            dismissButton = {
                TextButton(onClick = { save.launch(safeFileName(attachment.name)) }) { Text(stringResource(R.string.save)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            },
        )
    } else {
        Preview(session, attachment, kind, onSave = { save.launch(safeFileName(attachment.name)) }, onOpen = ::openExternal, onDismiss = onDismiss)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Preview(session: Session, attachment: Attachment, kind: PreviewKind, onSave: () -> Unit, onOpen: () -> Unit, onDismiss: () -> Unit) {
    var file by remember { mutableStateOf<File?>(null) }
    // Por qué no se puede ver, si no se puede
    var problem by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(attachment.id) {
        try {
            file = session.openedFiles.file(attachment)
        } catch (e: ApiException) {
            problem = if (e is ApiException.Network) R.string.attachments_need_connection else R.string.attachment_not_downloaded
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // El diálogo es otra ventana: los iconos de la barra de estado, según el tema
        val view = LocalView.current
        val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light }
            }
        }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(attachment.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, stringResource(R.string.close)) } },
                    actions = {
                        IconButton(onClick = onSave) { Icon(Icons.Outlined.Download, stringResource(R.string.save)) }
                        IconButton(onClick = onOpen) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.attachment_open_elsewhere)) }
                    },
                )
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                val ready = file
                when {
                    problem != null -> Text(
                        stringResource(problem!!),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(32.dp),
                    )
                    ready == null -> CircularProgressIndicator()
                    kind == PreviewKind.Image -> ImagePreview(ready, attachment) { problem = R.string.attachment_no_preview }
                    kind == PreviewKind.Pdf -> PdfPreview(ready) { problem = R.string.attachment_no_preview }
                    else -> TextPreview(ready)
                }
            }
        }
    }
}

/** La imagen, con zoom con dos dedos o doble toque. Si Android no lee su formato, la miniatura del servidor. */
@Composable
private fun ImagePreview(file: File, attachment: Attachment, onFailed: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var model by remember { mutableStateOf<Any>(file) }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        // Sin salirse: con zoom se llega hasta el borde de la imagen, y sin él no se mueve
        fun limit(value: Offset) = Offset(
            value.x.coerceIn(-width * (scale - 1) / 2, width * (scale - 1) / 2),
            value.y.coerceIn(-height * (scale - 1) / 2, height * (scale - 1) / 2),
        )
        val state = rememberTransformableState { zoom, pan, _ ->
            scale = (scale * zoom).coerceIn(1f, 8f)
            offset = limit(offset + pan)
        }
        AsyncImage(
            model = model,
            contentDescription = attachment.name,
            contentScale = ContentScale.Fit,
            onError = { if (model == file && attachment.thumbnailUrl != null) model = attachment.thumbnailUrl else onFailed() },
            modifier = Modifier
                .fillMaxSize()
                .transformable(state)
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = {
                        scale = if (scale > 1f) 1f else 3f
                        offset = Offset.Zero
                    })
                }
                .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
        )
    }
}

/** Un PDF abierto: cada página se pinta cuando se va a ver. `PdfRenderer` solo admite una a la vez. */
private class PdfPages(file: File) : AutoCloseable {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = try {
        PdfRenderer(descriptor)
    } catch (e: Exception) {
        descriptor.close()
        throw e
    }
    private val lock = Mutex()
    private var closed = false

    /** Ancho entre alto de cada página. */
    val ratios: List<Float> = List(renderer.pageCount) { index ->
        renderer.openPage(index).use { (it.width.toFloat() / it.height.coerceAtLeast(1)).coerceIn(0.1f, 10f) }
    }

    suspend fun page(index: Int, width: Int): Bitmap? = withContext(Dispatchers.IO) {
        lock.withLock {
            if (closed) return@withLock null
            val height = (width / ratios[index]).toInt().coerceIn(1, 8192)
            renderer.openPage(index).use { page ->
                createBitmap(width, height).also {
                    it.eraseColor(android.graphics.Color.WHITE)
                    page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }

    /** Cuando acabe la página que se esté pintando. */
    suspend fun closeWhenIdle() = lock.withLock { close() }

    override fun close() {
        if (closed) return
        closed = true
        renderer.close()
        descriptor.close()
    }
}

@Composable
private fun PdfPreview(file: File, onFailed: () -> Unit) {
    var pages by remember { mutableStateOf<PdfPages?>(null) }
    LaunchedEffect(file) {
        // No es un PDF válido o tiene contraseña
        pages = try {
            withContext(Dispatchers.IO) { PdfPages(file) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onFailed()
            null
        }
    }
    val opened = pages ?: return CircularProgressIndicator()
    // Fuera de la pantalla, que ya se ha cerrado: espera a la página que se esté pintando
    DisposableEffect(opened) { onDispose { CoroutineScope(Dispatchers.IO).launch { opened.closeWhenIdle() } } }
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer)) {
        val width = with(LocalDensity.current) { (maxWidth - 16.dp).toPx() }.toInt().coerceIn(1, 4096)
        LazyColumn(contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
            items(opened.ratios.size) { index ->
                val description = stringResource(R.string.pdf_page, index + 1, opened.ratios.size)
                val bitmap by produceState<Bitmap?>(null, opened, index, width) { value = runCatching { opened.page(index, width) }.getOrNull() }
                Box(Modifier.fillMaxWidth().aspectRatio(opened.ratios[index]).background(Color.White)) {
                    bitmap?.let { Image(it.asImageBitmap(), description, Modifier.fillMaxSize()) }
                }
            }
        }
    }
}

@Composable
private fun TextPreview(file: File) {
    val lines by produceState<List<String>?>(null, file) { value = withContext(Dispatchers.IO) { file.readText().lines() } }
    val text = lines ?: return CircularProgressIndicator()
    SelectionContainer {
        LazyColumn(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxSize()) {
            items(text) { line -> Text(line, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace) }
        }
    }
}

/** Abre el fichero en la aplicación predeterminada, con permiso de lectura solo para él. */
private fun openWithApp(context: Context, file: File, mime: String?): Boolean {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime ?: "application/octet-stream").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

private suspend fun copyTo(context: Context, file: File, uri: Uri) = withContext(Dispatchers.IO) {
    val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("no se puede escribir")
    output.use { out -> file.inputStream().use { it.copyTo(out) } }
}
