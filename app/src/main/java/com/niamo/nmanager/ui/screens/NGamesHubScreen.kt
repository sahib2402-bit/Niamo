package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.games.NGameId
import com.niamo.nmanager.games.NGamesCodec
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun NGamesHubScreen(viewModel: NManagerViewModel) {
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var activeGame by remember { mutableStateOf<NGameId?>(null) }
    var paused by remember { mutableStateOf(false) }
    var resetKey by remember { mutableIntStateOf(0) }
    var sessionSeconds by remember { mutableLongStateOf(0L) }

    val scores = remember(settings.nGamesScoresJson) {
        NGamesCodec.decodeScores(settings.nGamesScoresJson)
    }

    // Track active play time while unpaused
    LaunchedEffect(activeGame, paused) {
        val g = activeGame ?: return@LaunchedEffect
        while (!paused) {
            delay(1000L)
            sessionSeconds++
            if (sessionSeconds % 10L == 0L) {
                viewModel.settingsRepo.update { it.copy(nGamesPlayTimeSeconds = it.nGamesPlayTimeSeconds + 10L) }
            }
        }
    }

    fun recordScore(game: NGameId, score: Int) {
        val currentBest = scores[game.id] ?: 0
        if (score > currentBest) {
            val updated = scores.toMutableMap().apply { this[game.id] = score }
            scope.launch {
                viewModel.settingsRepo.update { it.copy(nGamesScoresJson = NGamesCodec.encodeScores(updated)) }
            }
        }
    }

    BackHandler {
        if (activeGame != null) {
            activeGame = null
            paused = false
        } else {
            viewModel.closeViewer()
        }
    }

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
                IconButton(
                    onClick = {
                        if (activeGame != null) {
                            activeGame = null
                            paused = false
                        } else {
                            viewModel.closeViewer()
                        }
                    },
                    modifier = Modifier.testTag("games_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(Modifier.weight(1f)) {
                    Text(activeGame?.title ?: "N Games", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        if (activeGame != null) {
                            "Best: ${scores[activeGame!!.id] ?: 0} • Session: ${NGamesCodec.formatDuration(sessionSeconds)}"
                        } else {
                            "10 offline games • Total play time: ${NGamesCodec.formatDuration(settings.nGamesPlayTimeSeconds)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = JetBrainsMonoFamily
                    )
                }
                IconButton(
                    onClick = {
                        scope.launch { viewModel.settingsRepo.update { it.copy(nGamesSoundEnabled = !it.nGamesSoundEnabled) } }
                    }
                ) {
                    Icon(
                        if (settings.nGamesSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = if (settings.nGamesSoundEnabled) "Mute sound" else "Enable sound"
                    )
                }
                if (activeGame != null) {
                    IconButton(onClick = { paused = !paused }) {
                        Icon(if (paused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = if (paused) "Resume" else "Pause")
                    }
                    IconButton(onClick = { resetKey++; paused = false }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset game")
                    }
                }
            }
        }

        val current = activeGame
        if (current == null) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(NGameId.entries, key = { it.id }) { game ->
                    Card(
                        onClick = {
                            activeGame = game
                            paused = false
                            sessionSeconds = 0L
                            resetKey++
                        },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth().testTag("game_card_${game.id}")
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.SportsEsports, contentDescription = game.title, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                            Text(game.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            Text(game.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("High score: ${scores[game.id] ?: 0}", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when (current) {
                        NGameId.TIC_TAC_TOE -> TicTacToeGame(paused, resetKey, settings.nGamesSoundEnabled) { recordScore(current, it) }
                        NGameId.SNAKE -> SnakeGame(paused, resetKey, settings.nGamesSoundEnabled) { recordScore(current, it) }
                        NGameId.GAME_2048 -> Game2048(paused, resetKey, settings.nGamesSoundEnabled) { recordScore(current, it) }
                        NGameId.MINESWEEPER -> MinesweeperGame(paused, resetKey, settings.nGamesSoundEnabled) { recordScore(current, it) }
                        NGameId.BRICK_BREAKER -> BrickBreakerGame(paused, resetKey, settings.nGamesSoundEnabled) { recordScore(current, it) }
                        NGameId.MEMORY_MATCH -> MemoryMatchGame(paused, resetKey, settings.nGamesSoundEnabled) { recordScore(current, it) }
                        NGameId.SUDOKU -> SudokuGame(paused, resetKey, settings.nGamesSoundEnabled) { recordScore(current, it) }
                        NGameId.MINI_RUNNER -> MiniRunnerGame(paused, resetKey, settings.nGamesSoundEnabled) { recordScore(current, it) }
                        NGameId.BUBBLE_SHOOTER -> BubbleShooterGame(paused, resetKey, settings.nGamesSoundEnabled) { recordScore(current, it) }
                        NGameId.PUZZLE_15 -> Puzzle15Game(paused, resetKey, settings.nGamesSoundEnabled) { recordScore(current, it) }
                    }
                }
                if (paused) {
                    Box(
                        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            shadowElevation = 6.dp
                        ) {
                            Column(
                                Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Paused", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Button(onClick = { paused = false }) { Text("Resume") }
                            }
                        }
                    }
                }
            }
        }
    }
}
