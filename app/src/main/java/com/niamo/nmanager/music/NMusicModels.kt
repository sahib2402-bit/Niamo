package com.niamo.nmanager.music

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

data class NMusicTrack(
    val id: String,
    val uriString: String,
    val title: String,
    val durationMs: Long = 0L
)

data class NMusicPlaybackState(
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val currentTrackIndex: Int = 0,
    val currentTrackTitle: String = "",
    val playlist: List<NMusicTrack> = emptyList(),
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val error: String? = null
)

object NMusicCodec {
    fun encodePlaylist(tracks: List<NMusicTrack>): String = buildJsonArray {
        tracks.forEach { t ->
            add(buildJsonObject {
                put("id", t.id)
                put("uri", t.uriString)
                put("title", t.title)
                put("dur", t.durationMs)
            })
        }
    }.toString()

    fun decodePlaylist(json: String?): List<NMusicTrack> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = Json.parseToJsonElement(json) as? JsonArray ?: return emptyList()
            arr.mapIndexedNotNull { idx, el ->
                val o = el as? JsonObject ?: return@mapIndexedNotNull null
                val uri = o["uri"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank) ?: return@mapIndexedNotNull null
                NMusicTrack(
                    id = o["id"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: "trk_$idx",
                    uriString = uri,
                    title = o["title"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: "Track ${idx + 1}",
                    durationMs = o["dur"]?.jsonPrimitive?.longOrNull ?: 0L
                )
            }
        }.getOrDefault(emptyList())
    }
}
