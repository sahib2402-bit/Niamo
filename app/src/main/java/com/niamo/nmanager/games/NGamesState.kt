package com.niamo.nmanager.games

import android.media.AudioManager
import android.media.ToneGenerator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

enum class NGameId(val id: String, val title: String, val subtitle: String) {
    TIC_TAC_TOE("tictactoe", "Tic Tac Toe", "Play vs smart AI or 2-player"),
    SNAKE("snake", "Snake", "Classic growing snake grid"),
    GAME_2048("game2048", "2048", "Slide & merge matching tiles"),
    MINESWEEPER("minesweeper", "Minesweeper", "8×8 logic board with flags"),
    BRICK_BREAKER("bricks", "Brick Breaker", "Paddle & ball arcade"),
    MEMORY_MATCH("memory", "Memory Match", "Find all 8 matching pairs"),
    SUDOKU("sudoku", "Sudoku", "Classic number puzzle"),
    MINI_RUNNER("runner", "Mini Runner", "Jump over obstacles"),
    BUBBLE_SHOOTER("bubble", "Bubble Shooter", "Match 3 colored bubbles"),
    PUZZLE_15("puzzle15", "15 Puzzle", "Slide tiles 1–15 in order")
}

object NGamesCodec {
    fun encodeScores(scores: Map<String, Int>): String = buildJsonObject {
        scores.forEach { (k, v) -> put(k, v) }
    }.toString()

    fun decodeScores(json: String?): Map<String, Int> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = Json.parseToJsonElement(json) as? JsonObject ?: return emptyMap()
            obj.mapNotNull { (k, v) -> v.jsonPrimitive.intOrNull?.let { k to it } }.toMap()
        }.getOrDefault(emptyMap())
    }

    fun formatDuration(totalSeconds: Long): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }
}

object NGamesSound {
    private fun tone(toneType: Int, durationMs: Int) {
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 45)
            tg.startTone(toneType, durationMs)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tg.release() }, durationMs + 60L)
        }
    }

    fun playTap(enabled: Boolean) {
        if (enabled) tone(ToneGenerator.TONE_PROP_BEEP, 40)
    }

    fun playScore(enabled: Boolean) {
        if (enabled) tone(ToneGenerator.TONE_PROP_ACK, 85)
    }

    fun playGameOver(enabled: Boolean) {
        if (enabled) tone(ToneGenerator.TONE_PROP_NACK, 180)
    }
}
