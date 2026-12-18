package com.niamo.nmanager.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.exifinterface.media.ExifInterface
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun MediaViewerScreen(file: File, viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val ext = file.extension.lowercase()
    val isImage = ext in setOf("png", "jpg", "jpeg", "webp", "gif", "svg")
    val isAudio = ext in setOf("mp3", "wav", "aac", "flac", "ogg", "m4a")

    var showExifDialog by remember { mutableStateOf(false) }
    var metadataText by remember { mutableStateOf("") }

    BackHandler { viewModel.closeViewer() }

    LaunchedEffect(file.absolutePath) {
        withContext(Dispatchers.IO) {
            val sb = StringBuilder()
            sb.appendLine("File: ${file.name}")
            sb.appendLine("Size: ${FileManagerRepository.formatSize(file.length())}")
            if (isImage) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, opts)
                if (opts.outWidth > 0) sb.appendLine("Dimensions: ${opts.outWidth} x ${opts.outHeight}")
                runCatching {
                    val exif = ExifInterface(file.absolutePath)
                    listOf(
                        ExifInterface.TAG_MAKE to "Camera Make",
                        ExifInterface.TAG_MODEL to "Camera Model",
                        ExifInterface.TAG_DATETIME to "Date Taken",
                        ExifInterface.TAG_ORIENTATION to "Orientation",
                        ExifInterface.TAG_F_NUMBER to "Aperture",
                        ExifInterface.TAG_EXPOSURE_TIME to "Exposure",
                        ExifInterface.TAG_ISO_SPEED_RATINGS to "ISO"
                    ).forEach { (tag, label) ->
                        exif.getAttribute(tag)?.let { sb.appendLine("$label: $it") }
                    }
                }
            } else {
                val mmr = MediaMetadataRetriever()
                runCatching {
                    mmr.setDataSource(file.absolutePath)
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { ms ->
                        val sec = ms / 1000
                        sb.appendLine("Duration: ${sec / 60}m ${sec % 60}s")
                    }
                    val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    if (w != null && h != null) sb.appendLine("Resolution: ${w}x${h}")
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.let {
                        sb.appendLine("Bitrate: ${it.toLongOrNull()?.div(1000) ?: it} kbps")
                    }
                }
                runCatching { mmr.release() }
            }
            metadataText = sb.toString()
        }
    }

    var rotationDeg by remember { mutableFloatStateOf(0f) }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.weight(1f))
                if (isImage) {
                    IconButton(onClick = { rotationDeg = (rotationDeg + 90f) % 360f }) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate image")
                    }
                }
                IconButton(onClick = { showExifDialog = true }) {
                    Icon(Icons.Default.Info, contentDescription = "Media metadata")
                }
                IconButton(onClick = {
                    val entry = viewModel.fileRepo.fileToEntry(file)
                    runCatching {
                        context.startActivity(Intent.createChooser(viewModel.fileRepo.buildShareIntent(entry), "Share Media"))
                    }
                }) {
                    Icon(Icons.Default.Share, contentDescription = "Share media")
                }
            }
        }

        if (isImage) {
            var scale by remember { mutableFloatStateOf(1f) }
            var offset by remember { mutableStateOf(Offset.Zero) }
            val state = rememberTransformableState { zoomChange, panChange, _ ->
                scale = (scale * zoomChange).coerceIn(0.5f, 6f)
                offset += panChange
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .transformable(state = state),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = file,
                    contentDescription = file.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                            rotationZ = rotationDeg
                        }
                )
            }
        } else {
            val player = remember(file.absolutePath) {
                ExoPlayer.Builder(context).build().apply {
                    setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                    prepare()
                    playWhenReady = true
                }
            }
            var isPlaying by remember { mutableStateOf(true) }

            DisposableEffect(player) {
                onDispose { player.release() }
            }

            if (isAudio) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Card {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(file.name, style = MaterialTheme.typography.titleMedium)
                            Text(metadataText, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelSmall)
                            Button(onClick = {
                                if (player.isPlaying) {
                                    player.pause()
                                    isPlaying = false
                                } else {
                                    player.play()
                                    isPlaying = true
                                }
                            }) {
                                Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.size(6.dp))
                                Text(if (isPlaying) "Pause" else "Play")
                            }
                        }
                    }
                }
            } else {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                this.player = player
                                useController = true
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    if (showExifDialog) {
        AlertDialog(
            onDismissRequest = { showExifDialog = false },
            title = { Text("Media & EXIF Metadata") },
            text = {
                Box(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(metadataText.ifBlank { "No metadata found." }, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { showExifDialog = false }) { Text("Close") } }
        )
    }
}
