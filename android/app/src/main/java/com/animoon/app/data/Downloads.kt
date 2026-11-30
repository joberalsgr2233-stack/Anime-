package com.animoon.app.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Offline downloads for sources the admin flagged as downloadable (direct MP4 only).
 * Uses the system DownloadManager (resumes, shows progress notification).
 */
object Downloads {
    @Serializable
    data class Entry(
        val episodeId: Int,
        val animeId: Int,
        val number: Int,
        val titleAr: String? = null,
        val titleEn: String? = null,
        val path: String,
        val downloadId: Long,
    )

    data class Status(val done: Boolean, val failed: Boolean, val progress: Float)

    private val json = Json { ignoreUnknownKeys = true }
    private val ser = ListSerializer(Entry.serializer())
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("downloads", Context.MODE_PRIVATE)
    private fun dm(c: Context) = c.applicationContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    fun all(c: Context): List<Entry> =
        try { json.decodeFromString(ser, prefs(c).getString("index", "[]") ?: "[]") } catch (e: Exception) { emptyList() }

    private fun save(c: Context, list: List<Entry>) {
        prefs(c).edit().putString("index", json.encodeToString(ser, list)).apply()
    }

    fun get(c: Context, episodeId: Int): Entry? = all(c).firstOrNull { it.episodeId == episodeId }

    fun canDownload(play: PlayResponse): Boolean = play.sources.any { it.downloadable && it.kind == "mp4" }

    fun start(c: Context, play: PlayResponse): Boolean {
        val src = play.sources.firstOrNull { it.downloadable && it.kind == "mp4" } ?: return false
        if (get(c, play.episode.id) != null) return true
        val dir = c.getExternalFilesDir("downloads") ?: return false
        dir.mkdirs()
        val file = File(dir, "ep_${play.episode.id}.mp4")
        val label = play.episode.animeTitleAr ?: play.episode.animeTitleEn ?: "Animoon"
        val req = DownloadManager.Request(Uri.parse(src.url))
            .setTitle("$label · ${play.episode.number}")
            .setDestinationUri(Uri.fromFile(file))
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(!Prefs.dataSaver)
        val id = try { dm(c).enqueue(req) } catch (e: Exception) { return false }
        save(
            c,
            all(c) + Entry(play.episode.id, play.episode.animeId, play.episode.number, play.episode.animeTitleAr, play.episode.animeTitleEn, file.absolutePath, id),
        )
        return true
    }

    fun status(c: Context, e: Entry): Status {
        dm(c).query(DownloadManager.Query().setFilterById(e.downloadId))?.use { cur ->
            if (cur.moveToFirst()) {
                val st = cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val got = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                return when (st) {
                    DownloadManager.STATUS_SUCCESSFUL -> Status(done = true, failed = false, progress = 1f)
                    DownloadManager.STATUS_FAILED -> Status(done = false, failed = true, progress = 0f)
                    else -> Status(false, false, if (total > 0) (got.toFloat() / total).coerceIn(0f, 1f) else 0f)
                }
            }
        }
        val exists = File(e.path).exists()
        return Status(done = exists, failed = !exists, progress = if (exists) 1f else 0f)
    }

    fun delete(c: Context, episodeId: Int) {
        val e = get(c, episodeId) ?: return
        try { dm(c).remove(e.downloadId) } catch (_: Exception) {}
        File(e.path).delete()
        save(c, all(c).filter { it.episodeId != episodeId })
    }

    /** A playable response built from a finished download, usable with no connection. */
    fun offlinePlay(c: Context, episodeId: Int): PlayResponse? {
        val e = get(c, episodeId) ?: return null
        if (!status(c, e).done || !File(e.path).exists()) return null
        return PlayResponse(
            episode = PlayEpisode(e.episodeId, e.animeId, 1, e.number, null, e.titleAr, e.titleEn, null),
            sources = listOf(SourceItem(0, "Offline", Uri.fromFile(File(e.path)).toString(), "mp4", false)),
        )
    }
}
