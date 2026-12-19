package com.niamo.nmanager.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.music.NMusicCodec
import com.niamo.nmanager.music.NMusicPlaybackService
import com.niamo.nmanager.music.NMusicTrack
import com.niamo.nmanager.ui.NManagerViewModel
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun NMusicSettingsScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val playback by NMusicPlaybackService.playbackState.collectAsStateWithLifecycle()

    val playlist = remember(settings.nMusicPlaylistJson) {
        NMusicCodec.decodePlaylist(settings.nMusicPlaylistJson)
    }

    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val added = uris.mapNotNull { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val title = DocumentFile.fromSingleUri(context, uri)?.name
                ?.substringBeforeLast('.')
                ?.ifBlank { null } ?: uri.lastPathSegment ?: "Audio Track"
            NMusicTrack(id = UUID.randomUUID().toString(), uriString = uri.toString(), title = title)
        }
        val merged = (playlist + added).distinctBy { it.uriString }
        scope.launch {
            viewModel.settingsRepo.update {
                it.copy(
                    nMusicEnabled = true,
                    nMusicPlaylistJson = NMusicCodec.encodePlaylist(merged)
                )
            }
            viewModel.showToast("Added ${added.size} track(s) to N Music playlist")
        }
    }

    BackHandler { viewModel.closeViewer() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }, modifier = Modifier.testTag("music_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(Modifier.weight(1f)) {
                    Text("N Music", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "${playlist.size} saved track(s) • Media3 ExoPlayer",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Enable N Music & Dynamic Island", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Show compact music bar while navigating inside N Manager",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.nMusicEnabled,
                                onCheckedChange = { checked ->
                                    scope.launch {
                                        viewModel.settingsRepo.update { it.copy(nMusicEnabled = checked) }
                                    }
                                    if (!checked && playback.isActive) {
                                        NMusicPlaybackService.sendCommand(context, NMusicPlaybackService.ACTION_CLOSE)
                                    }
                                }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { audioPicker.launch(arrayOf("audio/*")) },
                                modifier = Modifier.weight(1f).testTag("music_select_btn")
                            ) {
                                Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Select Music")
                            }
                            OutlinedButton(
                                enabled = playlist.isNotEmpty() && settings.nMusicEnabled,
                                onClick = {
                                    NMusicPlaybackService.playTracks(context, playlist, settings.nMusicLastIndex.coerceIn(0, playlist.lastIndex))
                                },
                                modifier = Modifier.weight(1f).testTag("music_play_all_btn")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Play Saved")
                            }
                        }
                        if (playback.isActive) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { NMusicPlaybackService.sendCommand(context, NMusicPlaybackService.ACTION_STOP) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Stop")
                                }
                                TextButton(
                                    onClick = { NMusicPlaybackService.sendCommand(context, NMusicPlaybackService.ACTION_CLOSE) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Close Player", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Saved Playlist (${playlist.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (playlist.isNotEmpty()) {
                        TextButton(onClick = {
                            NMusicPlaybackService.sendCommand(context, NMusicPlaybackService.ACTION_CLOSE)
                            scope.launch {
                                viewModel.settingsRepo.update { it.copy(nMusicPlaylistJson = "[]", nMusicLastIndex = 0) }
                            }
                        }) { Text("Clear All") }
                    }
                }
            }

            if (playlist.isEmpty()) {
                item {
                    Text(
                        "Tap \"Select Music\" to pick supported audio files (MP3, WAV, M4A, FLAC, OGG, AAC) from your device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            itemsIndexed(playlist, key = { _, t -> t.id }) { idx, track ->
                val isCurrent = playback.isActive && playback.currentTrackIndex == idx
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .clickable(enabled = settings.nMusicEnabled) {
                                scope.launch { viewModel.settingsRepo.update { it.copy(nMusicLastIndex = idx) } }
                                NMusicPlaybackService.playTracks(context, playlist, idx)
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(Modifier.weight(1f)) {
                            Text(track.title, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (isCurrent && playback.isPlaying) "Now playing" else "Track ${idx + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = {
                            val updated = playlist.filterNot { it.id == track.id }
                            scope.launch {
                                viewModel.settingsRepo.update {
                                    it.copy(nMusicPlaylistJson = NMusicCodec.encodePlaylist(updated))
                                }
                            }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove ${track.title}", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            }
        }
    }
}
