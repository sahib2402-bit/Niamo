package com.niamo.nmanager.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.niamo.nmanager.games.NGamesSound
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.random.Random

// 1. TIC TAC TOE
@Composable
fun TicTacToeGame(paused: Boolean, resetKey: Int, soundOn: Boolean, onScore: (Int) -> Unit) {
    var vsAi by remember { mutableStateOf(true) }
    var board by remember(resetKey) { mutableStateOf(List(9) { "" }) }
    var xTurn by remember(resetKey) { mutableStateOf(true) }
    var wins by remember { mutableIntStateOf(0) }
    val winner = remember(board) { checkTttWinner(board) }
    val isDraw = winner == null && board.none { it.isEmpty() }

    LaunchedEffect(winner) {
        if (winner == "X") {
            wins++
            onScore(wins)
            NGamesSound.playScore(soundOn)
        } else if (winner == "O" || isDraw) {
            NGamesSound.playGameOver(soundOn)
        }
    }

    fun playMove(idx: Int) {
        if (paused || winner != null || isDraw || board[idx].isNotEmpty()) return
        val next = board.toMutableList()
        next[idx] = if (xTurn) "X" else "O"
        NGamesSound.playTap(soundOn)
        if (vsAi && xTurn && checkTttWinner(next) == null && next.any { it.isEmpty() }) {
            val aiIdx = pickTttAiMove(next)
            if (aiIdx >= 0) next[aiIdx] = "O"
            board = next
            xTurn = true
        } else {
            board = next
            xTurn = !xTurn
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = vsAi, onClick = { vsAi = true; board = List(9) { "" }; xTurn = true }, label = { Text("vs AI") })
            FilterChip(selected = !vsAi, onClick = { vsAi = false; board = List(9) { "" }; xTurn = true }, label = { Text("2 Players") })
        }
        Text(
            when {
                winner != null -> "$winner Wins!"
                isDraw -> "Draw!"
                else -> "Turn: ${if (xTurn) "X" else "O"} • Wins: $wins"
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Column(Modifier.fillMaxWidth(0.88f).aspectRatio(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (r in 0..2) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in 0..2) {
                        val idx = r * 3 + c
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.weight(1f).fillMaxSize().clickable { playMove(idx) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    board[idx],
                                    fontSize = 38.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (board[idx] == "X") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }
            }
        }
        if (winner != null || isDraw) {
            Button(onClick = { board = List(9) { "" }; xTurn = true }) { Text("Play Again") }
        }
    }
}

private fun checkTttWinner(b: List<String>): String? {
    val lines = listOf(
        listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
        listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
        listOf(0, 4, 8), listOf(2, 4, 6)
    )
    for ((a, c, d) in lines) {
        if (b[a].isNotEmpty() && b[a] == b[c] && b[c] == b[d]) return b[a]
    }
    return null
}

private fun pickTttAiMove(b: List<String>): Int {
    val empty = b.indices.filter { b[it].isEmpty() }
    for (i in empty) {
        val t = b.toMutableList().apply { this[i] = "O" }
        if (checkTttWinner(t) == "O") return i
    }
    for (i in empty) {
        val t = b.toMutableList().apply { this[i] = "X" }
        if (checkTttWinner(t) == "X") return i
    }
    return if (4 in empty) 4 else empty.randomOrNull() ?: -1
}

// 2. SNAKE
@Composable
fun SnakeGame(paused: Boolean, resetKey: Int, soundOn: Boolean, onScore: (Int) -> Unit) {
    val gridSize = 14
    var snake by remember(resetKey) { mutableStateOf(listOf(7 to 7, 6 to 7, 5 to 7)) }
    var dir by remember(resetKey) { mutableStateOf(1 to 0) }
    var food by remember(resetKey) { mutableStateOf(10 to 7) }
    var score by remember(resetKey) { mutableIntStateOf(0) }
    var gameOver by remember(resetKey) { mutableStateOf(false) }

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val bg = MaterialTheme.colorScheme.surfaceVariant
    val onBg = MaterialTheme.colorScheme.outlineVariant

    LaunchedEffect(paused, gameOver, resetKey, score) {
        while (!paused && !gameOver) {
            delay((210L - score * 4L).coerceAtLeast(95L))
            val head = snake.first()
            val next = (head.first + dir.first) to (head.second + dir.second)
            if (next.first !in 0 until gridSize || next.second !in 0 until gridSize || next in snake) {
                gameOver = true
                NGamesSound.playGameOver(soundOn)
                break
            }
            val newSnake = mutableListOf(next).apply { addAll(snake) }
            if (next == food) {
                score++
                onScore(score)
                NGamesSound.playScore(soundOn)
                val open = (0 until gridSize).flatMap { x -> (0 until gridSize).map { y -> x to y } } - newSnake.toSet()
                if (open.isNotEmpty()) food = open.random()
            } else {
                newSnake.removeAt(newSnake.lastIndex)
            }
            snake = newSnake
        }
    }

    fun setDir(nx: Int, ny: Int) {
        if (nx != -dir.first || ny != -dir.second) dir = nx to ny
    }

    Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (gameOver) "Game Over • Score: $score" else "Score: $score", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Box(
            Modifier.fillMaxWidth(0.9f).aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(bg)
                .border(1.5.dp, onBg, RoundedCornerShape(14.dp))
                .pointerInput(Unit) {
                    detectDragGestures { _, dragAmount ->
                        if (abs(dragAmount.x) > abs(dragAmount.y)) {
                            if (dragAmount.x > 8) setDir(1, 0) else if (dragAmount.x < -8) setDir(-1, 0)
                        } else {
                            if (dragAmount.y > 8) setDir(0, 1) else if (dragAmount.y < -8) setDir(0, -1)
                        }
                    }
                }
        ) {
            Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                val cell = size.minDimension / gridSize
                drawRoundRect(secondary, topLeft = Offset(food.first * cell + 2f, food.second * cell + 2f), size = Size(cell - 4f, cell - 4f), cornerRadius = CornerRadius(cell / 2f))
                snake.forEachIndexed { idx, (x, y) ->
                    drawRoundRect(
                        color = if (idx == 0) primary else primary.copy(alpha = 0.72f),
                        topLeft = Offset(x * cell + 1f, y * cell + 1f),
                        size = Size(cell - 2f, cell - 2f),
                        cornerRadius = CornerRadius(6f)
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(onClick = { setDir(0, -1) }) { Icon(Icons.Default.ArrowUpward, contentDescription = "Up") }
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                IconButton(onClick = { setDir(-1, 0) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Left") }
                IconButton(onClick = { setDir(1, 0) }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Right") }
            }
            IconButton(onClick = { setDir(0, 1) }) { Icon(Icons.Default.ArrowDownward, contentDescription = "Down") }
        }
    }
}

// 3. 2048
@Composable
fun Game2048(paused: Boolean, resetKey: Int, soundOn: Boolean, onScore: (Int) -> Unit) {
    var board by remember(resetKey) { mutableStateOf(spawn2048(spawn2048(List(16) { 0 }))) }
    var score by remember(resetKey) { mutableIntStateOf(0) }
    var gameOver by remember(resetKey) { mutableStateOf(false) }

    fun move(direction: Int) { // 0=left, 1=right, 2=up, 3=down
        if (paused || gameOver) return
        val next = board.toMutableList()
        var gained = 0
        var changed = false
        for (i in 0..3) {
            val indices = when (direction) {
                0 -> listOf(i * 4, i * 4 + 1, i * 4 + 2, i * 4 + 3)
                1 -> listOf(i * 4 + 3, i * 4 + 2, i * 4 + 1, i * 4)
                2 -> listOf(i, i + 4, i + 8, i + 12)
                else -> listOf(i + 12, i + 8, i + 4, i)
            }
            val orig = indices.map { board[it] }
            val filtered = orig.filter { it != 0 }.toMutableList()
            val merged = mutableListOf<Int>()
            var k = 0
            while (k < filtered.size) {
                if (k + 1 < filtered.size && filtered[k] == filtered[k + 1]) {
                    val v = filtered[k] * 2
                    merged += v
                    gained += v
                    k += 2
                } else {
                    merged += filtered[k]
                    k++
                }
            }
            while (merged.size < 4) merged += 0
            if (merged != orig) changed = true
            indices.forEachIndexed { pos, bi -> next[bi] = merged[pos] }
        }
        if (changed) {
            val spawned = spawn2048(next)
            board = spawned
            score += gained
            onScore(score)
            if (gained > 0) NGamesSound.playScore(soundOn) else NGamesSound.playTap(soundOn)
            if (spawned.none { it == 0 } && !canMerge2048(spawned)) {
                gameOver = true
                NGamesSound.playGameOver(soundOn)
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (gameOver) "No Moves • Score: $score" else "Score: $score", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Column(
            Modifier.fillMaxWidth(0.88f).aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (r in 0..3) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in 0..3) {
                        val v = board[r * 4 + c]
                        val alpha = when {
                            v == 0 -> 0f
                            v <= 4 -> 0.14f
                            v <= 16 -> 0.28f
                            v <= 64 -> 0.50f
                            v <= 256 -> 0.72f
                            else -> 0.92f
                        }
                        Surface(
                            color = if (v == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primary.copy(alpha = alpha),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).fillMaxSize()
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (v > 0) {
                                    Text(
                                        "$v",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = if (v >= 1024) 18.sp else 22.sp,
                                        color = if (alpha >= 0.5f) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { move(0) }) { Text("←") }
            Button(onClick = { move(2) }) { Text("↑") }
            Button(onClick = { move(3) }) { Text("↓") }
            Button(onClick = { move(1) }) { Text("→") }
        }
    }
}

private fun spawn2048(board: List<Int>): List<Int> {
    val empty = board.indices.filter { board[it] == 0 }
    if (empty.isEmpty()) return board
    val pick = empty.random()
    return board.toMutableList().apply { this[pick] = if (Random.nextFloat() < 0.9f) 2 else 4 }
}

private fun canMerge2048(b: List<Int>): Boolean {
    for (r in 0..3) for (c in 0..3) {
        val v = b[r * 4 + c]
        if (c < 3 && v == b[r * 4 + c + 1]) return true
        if (r < 3 && v == b[(r + 1) * 4 + c]) return true
    }
    return false
}

// 4. MINESWEEPER (8x8, 10 mines)
@Composable
fun MinesweeperGame(paused: Boolean, resetKey: Int, soundOn: Boolean, onScore: (Int) -> Unit) {
    val sizeN = 8
    val totalMines = 10
    val mines = remember(resetKey) { (0 until sizeN * sizeN).shuffled().take(totalMines).toSet() }
    var revealed by remember(resetKey) { mutableStateOf(emptySet<Int>()) }
    var flagged by remember(resetKey) { mutableStateOf(emptySet<Int>()) }
    var flagMode by remember { mutableStateOf(false) }
    var lost by remember(resetKey) { mutableStateOf(false) }
    val won = !lost && revealed.size == sizeN * sizeN - totalMines

    fun adjCount(idx: Int): Int {
        val r = idx / sizeN; val c = idx % sizeN
        var cnt = 0
        for (dr in -1..1) for (dc in -1..1) {
            val nr = r + dr; val nc = c + dc
            if (nr in 0 until sizeN && nc in 0 until sizeN && (nr * sizeN + nc) in mines) cnt++
        }
        return cnt
    }

    fun floodReveal(start: Int): Set<Int> {
        val acc = revealed.toMutableSet()
        val stack = ArrayDeque<Int>().apply { add(start) }
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            if (!acc.add(cur)) continue
            if (adjCount(cur) == 0) {
                val r = cur / sizeN; val c = cur % sizeN
                for (dr in -1..1) for (dc in -1..1) {
                    val nr = r + dr; val nc = c + dc
                    val ni = nr * sizeN + nc
                    if (nr in 0 until sizeN && nc in 0 until sizeN && ni !in acc && ni !in mines) stack.add(ni)
                }
            }
        }
        return acc
    }

    Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = !flagMode, onClick = { flagMode = false }, label = { Text("Dig") })
            FilterChip(selected = flagMode, onClick = { flagMode = true }, label = { Text("Flag (${flagged.size}/$totalMines)") })
        }
        Text(
            when {
                lost -> "Boom! Mine Hit"
                won -> "Cleared!"
                else -> "Revealed: ${revealed.size}/${sizeN * sizeN - totalMines}"
            },
            fontWeight = FontWeight.Bold,
            color = if (lost) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        )
        Column(Modifier.fillMaxWidth(0.95f).aspectRatio(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            for (r in 0 until sizeN) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (c in 0 until sizeN) {
                        val idx = r * sizeN + c
                        val isRev = idx in revealed || (lost && idx in mines)
                        val isFlag = idx in flagged
                        val cnt = adjCount(idx)
                        Surface(
                            color = when {
                                lost && idx in mines -> MaterialTheme.colorScheme.errorContainer
                                isRev -> MaterialTheme.colorScheme.surface
                                isFlag -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                            },
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.weight(1f).fillMaxSize().clickable {
                                if (paused || lost || won) return@clickable
                                if (flagMode) {
                                    if (idx !in revealed) {
                                        flagged = if (isFlag) flagged - idx else flagged + idx
                                        NGamesSound.playTap(soundOn)
                                    }
                                } else {
                                    if (isFlag) return@clickable
                                    if (idx in mines) {
                                        lost = true
                                        NGamesSound.playGameOver(soundOn)
                                    } else {
                                        val nextRev = floodReveal(idx)
                                        revealed = nextRev
                                        onScore(nextRev.size)
                                        NGamesSound.playTap(soundOn)
                                        if (nextRev.size == sizeN * sizeN - totalMines) NGamesSound.playScore(soundOn)
                                    }
                                }
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    when {
                                        lost && idx in mines -> "●"
                                        isFlag -> "⚑"
                                        isRev && cnt > 0 -> "$cnt"
                                        else -> ""
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (lost && idx in mines) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// 5. BRICK BREAKER
@Composable
fun BrickBreakerGame(paused: Boolean, resetKey: Int, soundOn: Boolean, onScore: (Int) -> Unit) {
    var ballX by remember(resetKey) { mutableFloatStateOf(0.5f) }
    var ballY by remember(resetKey) { mutableFloatStateOf(0.75f) }
    var vx by remember(resetKey) { mutableFloatStateOf(0.011f) }
    var vy by remember(resetKey) { mutableFloatStateOf(-0.014f) }
    var paddleX by remember(resetKey) { mutableFloatStateOf(0.5f) }
    var bricks by remember(resetKey) { mutableStateOf(List(24) { true }) }
    var score by remember(resetKey) { mutableIntStateOf(0) }
    var lives by remember(resetKey) { mutableIntStateOf(3) }

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val bg = MaterialTheme.colorScheme.surfaceVariant
    val lost = lives <= 0
    val won = bricks.none { it }

    LaunchedEffect(paused, lost, won, resetKey) {
        while (!paused && !lost && !won) {
            delay(16L)
            var nx = ballX + vx
            var ny = ballY + vy
            if (nx < 0.03f || nx > 0.97f) { vx = -vx; nx = nx.coerceIn(0.03f, 0.97f) }
            if (ny < 0.03f) { vy = -vy; ny = 0.03f }

            // Brick collision (4 rows x 6 cols in top 0.08..0.34)
            if (ny in 0.06f..0.35f) {
                val col = (nx * 6f).toInt().coerceIn(0, 5)
                val row = ((ny - 0.08f) / 0.065f).toInt()
                if (row in 0..3) {
                    val idx = row * 6 + col
                    if (bricks[idx]) {
                        bricks = bricks.toMutableList().apply { this[idx] = false }
                        vy = -vy
                        score += 10
                        onScore(score)
                        NGamesSound.playScore(soundOn)
                    }
                }
            }

            // Paddle collision
            if (ny >= 0.88f && ny <= 0.92f && abs(nx - paddleX) <= 0.14f && vy > 0) {
                vy = -vy
                vx = ((nx - paddleX) * 0.08f).coerceIn(-0.02f, 0.02f)
                NGamesSound.playTap(soundOn)
            } else if (ny > 0.98f) {
                lives--
                NGamesSound.playGameOver(soundOn)
                nx = 0.5f; ny = 0.72f; vy = -0.014f
            }
            ballX = nx; ballY = ny
        }
    }

    Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            when {
                won -> "Cleared! Score: $score"
                lost -> "Game Over • Score: $score"
                else -> "Score: $score • Lives: $lives"
            },
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Box(
            Modifier.fillMaxWidth(0.95f).aspectRatio(0.85f).clip(RoundedCornerShape(14.dp)).background(bg)
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        paddleX = (change.position.x / size.width).coerceIn(0.14f, 0.86f)
                    }
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val bw = size.width / 6f
                val bh = size.height * 0.055f
                bricks.forEachIndexed { idx, alive ->
                    if (!alive) return@forEachIndexed
                    val r = idx / 6; val c = idx % 6
                    drawRoundRect(
                        color = if (r % 2 == 0) primary else secondary,
                        topLeft = Offset(c * bw + 4f, size.height * 0.08f + r * (bh + 6f)),
                        size = Size(bw - 8f, bh),
                        cornerRadius = CornerRadius(8f)
                    )
                }
                drawCircle(primary, radius = size.minDimension * 0.025f, center = Offset(ballX * size.width, ballY * size.height))
                drawRoundRect(
                    color = primary,
                    topLeft = Offset((paddleX - 0.13f) * size.width, size.height * 0.89f),
                    size = Size(size.width * 0.26f, 16f),
                    cornerRadius = CornerRadius(8f)
                )
            }
        }
        Text("Drag horizontally to move paddle", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
