package com.streamtube.tv.core

import android.content.Context
import android.util.LruCache
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Immutable
data class LyricLine(
    val timeMs: Long,
    val text: String
)

@Immutable
data class LyricsResult(
    val track: String = "",
    val artist: String = "",
    val synced: Boolean = false,
    val lines: List<LyricLine> = emptyList(),
    val found: Boolean = false
)

@Serializable
private data class LrcLibRecord(
    val trackName: String? = null,
    val artistName: String? = null,
    val syncedLyrics: String? = null,
    val plainLyrics: String? = null
)

/**
 * Lightweight async LRCLIB lyrics client with bracket/noise sanitization,
 * synced `[mm:ss.xx]` LRC parser, and bounded 24-entry LRU memory cache.
 */
object LyricsEngine {
    private val cache = object : LruCache<String, LyricsResult>(24) {}

    private val BRACKET_NOISE_RE = Regex(
        """[\(\[][^\)\]]*(?:official|audio|video|lyric|lyrics|visualizer|visualiser|live|remaster|remastered|4k|8k|hd|hq|uhd|explicit|clean|mv|m/v|feat\.?|ft\.?|version|edit|ost)[^\)\]]*[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_NOISE_RE = Regex(
        """\s*(?:official\s+(?:music\s+)?(?:video|audio|lyric\s*video)|lyric\s*video|m/v|\bmv\b|\b4k\b|\bhd\b|\bhq\b)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val CHANNEL_NOISE_RE = Regex(
        """\s*(?:-\s*topic|vevo|official)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val LRC_TAG_RE = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\]""")

    fun cleanTrackMeta(rawTitle: String, channelName: String): Pair<String, String> {
        var title = rawTitle
            .replace(BRACKET_NOISE_RE, " ")
            .replace(TRAILING_NOISE_RE, " ")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
            .trim('-', '–', '—', '|')
            .trim()

        val cleanedChannel = channelName
            .replace(CHANNEL_NOISE_RE, "")
            .trim()

        val seps = listOf(" - ", " – ", " — ", " | ")
        for (sep in seps) {
            val idx = title.indexOf(sep)
            if (idx > 0 && idx + sep.length < title.length) {
                val artistPart = title.substring(0, idx).trim()
                val trackPart = title.substring(idx + sep.length).trim()
                if (artistPart.isNotEmpty() && trackPart.isNotEmpty()) {
                    return artistPart to trackPart
                }
            }
        }
        return cleanedChannel to title.ifBlank { rawTitle.trim() }
    }

    fun parseLrc(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val parsed = ArrayList<LyricLine>(64)
        for (rawLine in raw.lineSequence()) {
            val matches = LRC_TAG_RE.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val text = LRC_TAG_RE.replace(rawLine, "").trim()
            if (text.isEmpty()) continue
            for (m in matches) {
                val mins = m.groupValues[1].toLongOrNull() ?: continue
                val secs = m.groupValues[2].toLongOrNull() ?: continue
                val fracStr = m.groupValues.getOrElse(3) { "" }
                val millis = when (fracStr.length) {
                    0 -> 0L
                    1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                    else -> fracStr.take(3).toLongOrNull() ?: 0L
                }
                val totalMs = mins * 60_000L + secs * 1_000L + millis
                parsed.add(LyricLine(timeMs = totalMs, text = text))
            }
        }
        parsed.sortBy { it.timeMs }
        return parsed
    }

    private fun recordToResult(rec: LrcLibRecord, fallbackArtist: String, fallbackTrack: String): LyricsResult? {
        val synced = rec.syncedLyrics?.let(::parseLrc).orEmpty()
        if (synced.isNotEmpty()) {
            return LyricsResult(
                track = rec.trackName?.takeIf { it.isNotBlank() } ?: fallbackTrack,
                artist = rec.artistName?.takeIf { it.isNotBlank() } ?: fallbackArtist,
                synced = true,
                lines = synced,
                found = true
            )
        }
        val plain = rec.plainLyrics
            ?.lineSequence()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.mapIndexed { idx, line -> LyricLine(timeMs = idx.toLong(), text = line) }
            ?.toList()
            .orEmpty()
        if (plain.isNotEmpty()) {
            return LyricsResult(
                track = rec.trackName?.takeIf { it.isNotBlank() } ?: fallbackTrack,
                artist = rec.artistName?.takeIf { it.isNotBlank() } ?: fallbackArtist,
                synced = false,
                lines = plain,
                found = true
            )
        }
        return null
    }

    suspend fun fetchLyrics(
        context: Context,
        videoId: String,
        rawTitle: String,
        channelName: String,
        durationSecs: Long
    ): LyricsResult {
        val key = "$videoId|${rawTitle.hashCode()}"
        synchronized(cache) {
            cache.get(key)?.let { return it }
        }

        val (artist, track) = cleanTrackMeta(rawTitle, channelName)
        if (track.isBlank()) {
            return LyricsResult(track = rawTitle, artist = channelName, found = false)
        }

        val result = withContext(Dispatchers.IO) {
            val client = AppRuntime.okHttpClient(context).newBuilder()
                .callTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()

            fun getRecord(withDuration: Boolean): LyricsResult? = runCatching {
                val urlBuilder = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
                    .addQueryParameter("track_name", track)
                if (artist.isNotBlank()) urlBuilder.addQueryParameter("artist_name", artist)
                if (withDuration && durationSecs > 0L) {
                    urlBuilder.addQueryParameter("duration", durationSecs.toString())
                }
                val req = Request.Builder()
                    .url(urlBuilder.build())
                    .header("User-Agent", "M-Assahtout-TV/1.1.0 (https://github.com/meeedsahtoute/M-Assahtout-TV)")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val body = resp.body?.string() ?: return@runCatching null
                    val rec = NativeBridge.json.decodeFromString<LrcLibRecord>(body)
                    recordToResult(rec, artist, track)
                }
            }.getOrNull()

            fun searchRecord(): LyricsResult? = runCatching {
                val q = if (artist.isNotBlank()) "$artist $track" else track
                val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
                    .addQueryParameter("q", q)
                    .build()
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "M-Assahtout-TV/1.1.0 (https://github.com/meeedsahtoute/M-Assahtout-TV)")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val body = resp.body?.string() ?: return@runCatching null
                    val list = NativeBridge.json.decodeFromString<List<LrcLibRecord>>(body)
                    val syncedBest = list.firstNotNullOfOrNull { r ->
                        recordToResult(r, artist, track)?.takeIf { it.synced }
                    }
                    syncedBest ?: list.firstNotNullOfOrNull { r -> recordToResult(r, artist, track) }
                }
            }.getOrNull()

            getRecord(withDuration = true)
                ?: getRecord(withDuration = false)
                ?: searchRecord()
                ?: LyricsResult(track = track, artist = artist, found = false)
        }

        synchronized(cache) {
            cache.put(key, result)
        }
        return result
    }
}
