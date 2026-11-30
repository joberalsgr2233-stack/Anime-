package com.animoon.app.data

import android.content.Context

/** Local watch positions (ms) with a "pending upload" set that Sync pushes when signed in. */
object ProgressStore {
    data class Entry(val posMs: Long, val durMs: Long, val ts: Long)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("progress", Context.MODE_PRIVATE)

    private fun read(c: Context, id: Int): Entry? {
        val s = prefs(c).getString("ep_$id", null) ?: return null
        val p = s.split('|')
        if (p.size < 3) return null
        return Entry(p[0].toLongOrNull() ?: 0L, p[1].toLongOrNull() ?: 0L, p[2].toLongOrNull() ?: 0L)
    }

    private fun pendingIds(c: Context): MutableSet<String> =
        HashSet(prefs(c).getStringSet("pending", emptySet()) ?: emptySet())

    fun put(c: Context, id: Int, posMs: Long, durMs: Long) {
        val pending = pendingIds(c).also { it.add(id.toString()) }
        prefs(c).edit()
            .putString("ep_$id", "$posMs|$durMs|${System.currentTimeMillis()}")
            .putStringSet("pending", pending).apply()
    }

    /** Where to resume; 0 when the episode was (almost) finished. */
    fun resumeMs(c: Context, id: Int): Long {
        val e = read(c, id) ?: return 0L
        return if (e.durMs > 0 && e.posMs.toDouble() / e.durMs > 0.92) 0L else e.posMs
    }

    fun pending(c: Context): Map<Int, Entry> =
        pendingIds(c).mapNotNull { s -> s.toIntOrNull()?.let { id -> read(c, id)?.let { id to it } } }.toMap()

    fun clearPending(c: Context, sent: Map<Int, Entry>) {
        val pending = pendingIds(c)
        sent.forEach { (id, e) -> if (read(c, id)?.ts == e.ts) pending.remove(id.toString()) }
        prefs(c).edit().putStringSet("pending", pending).apply()
    }

    /** Merge a server record; newer wins. Does not mark it pending. */
    fun applyRemote(c: Context, id: Int, posSec: Int, durSec: Int, tsMs: Long) {
        val local = read(c, id)
        if (local == null || tsMs > local.ts) {
            prefs(c).edit().putString("ep_$id", "${posSec * 1000L}|${durSec * 1000L}|$tsMs").apply()
        }
    }

    fun clearAll(c: Context) { prefs(c).edit().clear().apply() }
}
