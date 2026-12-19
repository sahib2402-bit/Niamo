package com.niamo.nmanager.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.niamo.nmanager.games.NGamesSound
import kotlinx.coroutines.delay
import kotlin.math.abs

// 6. MEMORY MATCH (4x4 pairs)
@Composable
fun MemoryMatchGame(paused: Boolean, resetKey: Int, soundOn: Boolean, onScore: (Int) -> Unit) {
    val deck = remember(resetKey) {
        val symbols = listOf("◆", "●", "▲", "■", "★", "♣", "♥", "♠")
        (symbols + symbols).shuffled()
    }
    var flipped by remember(resetKey) { mutableStateOf(emptyList<Int>()) }
    var matched by remember(resetKey) { mutableStateOf(emptySet<Int>()) }
    var moves by remember(resetKey) { mutableIntStateOf(0) }

    LaunchedEffect(flipped) {
        if (flipped.size == 2) {
            delay(520L)
            val (a, b) = flipped
            if (deck[a] == deck[b]) {
                matched = matched + a + b
                onScore((matched.size / 2) * 10)
                NGamesSound.playScore(soundOn)
            }
            flipped = emptyList()
        }
    }

    Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            if (matched.size == 16) "Matched All! Moves: $moves" else "Pairs: ${matched.size / 2}/8 • Moves: $moves",
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Column(Modifier.fillMaxWidth(0.9f).aspectRatio(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (r in 0..3) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in 0..3) {
                        val idx = r * 4 + c
                        val shown = idx in matched || idx in flipped
                        Surface(
                            color = when {
                                idx in matched -> MaterialTheme.colorScheme.primaryContainer
                                shown -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.surface
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.weight(1f).fillMaxSize().clickable {
                                if (paused || shown || flipped.size >= 2) return@clickable
                                NGamesSound.playTap(soundOn)
                                val next = flipped + idx
                                flipped = next
                                if (next.size == 2) moves++
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    if (shown) deck[idx] else "?",
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (shown && idx !in matched) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// 7. SUDOKU (Compact 4x4 fast logic puzzle with conflict checks)
@Composable
fun SudokuGame(paused: Boolean, resetKey: Int, soundOn: Boolean, onScore: (Int) -> Unit) {
    val puzzle = remember(resetKey) {
        val base = listOf(
            1, 2, 3, 4,
            3, 4, 1, 2,
            2, 1, 4, 3,
            4, 3, 2, 1
        )
        val hide = (0 until 16).shuffled().take(7).toSet()
        base to hide
    }
    val solution = puzzle.first
    val fixed = remember(puzzle) { (0 until 16).filter { it !in puzzle.second }.toSet() }
    var values by remember(puzzle) { mutableStateOf(List(16) { i -> if (i in fixed) solution[i] else 0 }) }
    var selected by remember(resetKey) { mutableIntStateOf(-1) }
    val solved = values == solution

    Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (solved) "Solved! Great Job!" else "Fill rows, columns & 2×2 boxes with 1–4", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Column(
            Modifier.fillMaxWidth(0.84f).aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (r in 0..3) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (c in 0..3) {
                        val idx = r * 4 + c
                        val v = values[idx]
                        val isFixed = idx in fixed
                        val isSel = selected == idx
                        val conflict = v != 0 && !isFixed && v != solution[idx]
                        Surface(
                            color = when {
                                isSel -> MaterialTheme.colorScheme.primaryContainer
                                conflict -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.surface
                            },
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                if (isSel) 2.dp else 1.dp,
                                if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.weight(1f).fillMaxSize().clickable {
                                if (!paused && !isFixed) selected = idx
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    if (v == 0) "" else "$v",
                                    fontSize = 22.sp,
                                    fontWeight = if (isFixed) FontWeight.Bold else FontWeight.Medium,
                                    color = if (conflict) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..4).forEach { num ->
                Button(enabled = selected >= 0 && !paused && !solved, onClick = {
                    val next = values.toMutableList().apply { this[selected] = num }
                    values = next
                    if (next == solution) {
                        onScore(100)
                        NGamesSound.playScore(soundOn)
                    } else {
                        NGamesSound.playTap(soundOn)
                    }
                }) { Text("$num") }
            }
        }
    }
}

// 8. MINI RUNNER
@Composable
fun MiniRunnerGame(paused: Boolean, resetKey: Int, soundOn: Boolean, onScore: (Int) -> Unit) {
    var playerY by remember(resetKey) { mutableFloatStateOf(0f) }
    var velY by remember(resetKey) { mutableFloatStateOf(0f) }
    var obstacleX by remember(resetKey) { mutableFloatStateOf(1.1f) }
    var score by remember(resetKey) { mutableIntStateOf(0) }
    var gameOver by remember(resetKey) { mutableStateOf(false) }

    val primary = MaterialTheme.colorScheme.primary
    val error = MaterialTheme.colorScheme.error
    val bg = MaterialTheme.colorScheme.surfaceVariant

    LaunchedEffect(paused, gameOver, resetKey) {
        while (!paused && !gameOver) {
            delay(16L)
            val speed = (0.015f + score * 0.0005f).coerceAtMost(0.032f)
            obstacleX -= speed
            if (obstacleX < -0.1f) {
                obstacleX = 1.05f
                score++
                onScore(score)
                NGamesSound.playScore(soundOn)
            }
            if (playerY > 0f || velY > 0f) {
                playerY = (playerY + velY).coerceAtLeast(0f)
                velY -= 0.0038f
                if (playerY == 0f) velY = 0f
            }
            if (obstacleX in 0.14f..0.24f && playerY < 0.16f) {
                gameOver = true
                NGamesSound.playGameOver(soundOn)
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (gameOver) "Hit Obstacle • Score: $score" else "Score: $score", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Box(
            Modifier.fillMaxWidth().aspectRatio(1.9f).clip(RoundedCornerShape(14.dp)).background(bg)
                .clickable {
                    if (!paused && !gameOver && playerY == 0f) {
                        velY = 0.052f
                        NGamesSound.playTap(soundOn)
                    }
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val groundY = size.height * 0.80f
                drawLine(primary.copy(alpha = 0.4f), Offset(0f, groundY), Offset(size.width, groundY), strokeWidth = 4f)
                val pSize = size.height * 0.14f
                drawRoundRect(
                    primary,
                    topLeft = Offset(size.width * 0.17f, groundY - pSize - playerY * size.height * 0.85f),
                    size = Size(pSize, pSize),
                    cornerRadius = CornerRadius(10f)
                )
                val oW = size.width * 0.06f
                val oH = size.height * 0.16f
                drawRoundRect(
                    error,
                    topLeft = Offset(obstacleX * size.width, groundY - oH),
                    size = Size(oW, oH),
                    cornerRadius = CornerRadius(6f)
                )
            }
        }
        Button(onClick = {
            if (!paused && !gameOver && playerY == 0f) {
                velY = 0.052f
                NGamesSound.playTap(soundOn)
            }
        }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("JUMP") }
    }
}

// 9. BUBBLE SHOOTER (Compact grid match-pop arcade)
@Composable
fun BubbleShooterGame(paused: Boolean, resetKey: Int, soundOn: Boolean, onScore: (Int) -> Unit) {
    val palette = listOf(Color(0xFF7C3AED), Color(0xFFEC4899), Color(0xFF0EA5E9), Color(0xFF10B981))
    val cols = 6
    val rows = 5
    var grid by remember(resetKey) { mutableStateOf(List(rows * cols) { (0..3).random() }) }
    var shooterCol by remember(resetKey) { mutableIntStateOf(2) }
    var nextColor by remember(resetKey) { mutableIntStateOf((0..3).random()) }
    var score by remember(resetKey) { mutableIntStateOf(0) }

    fun shoot() {
        if (paused) return
        val next = grid.toMutableList()
        // Find lowest occupied in shooterCol, pop contiguous same-color neighbors
        val targetRow = (rows - 1 downTo 0).firstOrNull { next[it * cols + shooterCol] >= 0 } ?: 0
        val idx = targetRow * cols + shooterCol
        val colorHit = next[idx]
        if (colorHit == nextColor) {
            val popped = mutableSetOf<Int>()
            val q = ArrayDeque<Int>().apply { add(idx) }
            while (q.isNotEmpty()) {
                val cur = q.removeFirst()
                if (!popped.add(cur)) continue
                val r = cur / cols; val c = cur % cols
                listOf((r - 1) to c, (r + 1) to c, r to (c - 1), r to (c + 1)).forEach { (nr, nc) ->
                    val ni = nr * cols + nc
                    if (nr in 0 until rows && nc in 0 until cols && ni !in popped && next[ni] == colorHit) q.add(ni)
                }
            }
            popped.forEach { next[it] = -1 }
            score += popped.size * 10
            onScore(score)
            NGamesSound.playScore(soundOn)
        } else {
            // Place below or replace top empty
            if (targetRow + 1 < rows) next[(targetRow + 1) * cols + shooterCol] = nextColor
            NGamesSound.playTap(soundOn)
        }
        grid = next
        nextColor = (0..3).random()
    }

    Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Score: $score • Match bubble color to pop", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Column(
            Modifier.fillMaxWidth(0.92f).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (r in 0 until rows) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    for (c in 0 until cols) {
                        val colorIdx = grid[r * cols + c]
                        Box(
                            Modifier.size(36.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .background(if (colorIdx >= 0) palette[colorIdx] else Color.Transparent)
                                .clickable { shooterCol = c; shoot() }
                        )
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { shooterCol = (shooterCol - 1).coerceAtLeast(0) }) { Text("←") }
            Box(Modifier.size(34.dp).clip(androidx.compose.foundation.shape.CircleShape).background(palette[nextColor]))
            Button(onClick = { shoot() }) { Text("SHOOT (Col ${shooterCol + 1})") }
            OutlinedButton(onClick = { shooterCol = (shooterCol + 1).coerceAtMost(cols - 1) }) { Text("→") }
        }
    }
}

// 10. 15 PUZZLE (Solvable 4x4 sliding tiles)
@Composable
fun Puzzle15Game(paused: Boolean, resetKey: Int, soundOn: Boolean, onScore: (Int) -> Unit) {
    var board by remember(resetKey) { mutableStateOf(generateSolvable15()) }
    var moves by remember(resetKey) { mutableIntStateOf(0) }
    val solved = board == (1..15).toList() + 0

    Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (solved) "Solved in $moves moves!" else "Moves: $moves", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Column(
            Modifier.fillMaxWidth(0.88f).aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (r in 0..3) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in 0..3) {
                        val idx = r * 4 + c
                        val v = board[idx]
                        Surface(
                            color = if (v == 0) Color.Transparent else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            border = if (v == 0) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.weight(1f).fillMaxSize().clickable {
                                if (paused || solved || v == 0) return@clickable
                                val emptyIdx = board.indexOf(0)
                                val er = emptyIdx / 4; val ec = emptyIdx % 4
                                if (abs(r - er) + abs(c - ec) == 1) {
                                    board = board.toMutableList().apply {
                                        this[emptyIdx] = v
                                        this[idx] = 0
                                    }
                                    moves++
                                    if (board == (1..15).toList() + 0) {
                                        onScore((1000 - moves * 5).coerceAtLeast(10))
                                        NGamesSound.playScore(soundOn)
                                    } else {
                                        NGamesSound.playTap(soundOn)
                                    }
                                }
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (v != 0) Text("$v", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun generateSolvable15(): List<Int> {
    val arr = ((1..15).toList() + 0).toMutableList()
    var empty = 15
    repeat(80) {
        val r = empty / 4; val c = empty % 4
        val neighbors = listOf((r - 1) to c, (r + 1) to c, r to (c - 1), r to (c + 1))
            .filter { (nr, nc) -> nr in 0..3 && nc in 0..3 }
            .map { (nr, nc) -> nr * 4 + nc }
        val swap = neighbors.random()
        arr[empty] = arr[swap]
        arr[swap] = 0
        empty = swap
    }
    return arr
}
