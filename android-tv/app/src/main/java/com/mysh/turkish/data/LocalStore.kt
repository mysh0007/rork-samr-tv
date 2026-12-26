package com.mysh.turkish.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * Favorites and continue-watching, stored on-device (per TV). Written at most
 * every 5 seconds from the player, and cleared from Settings.
 */
@Serializable
data class WatchProgress(
    val episodeId: String,
    val seriesId: String? = null,
    val title: String,
    val poster: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val season: Int? = null,
    val episodeNumber: Int? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)

class LocalStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("samr_store", Context.MODE_PRIVATE)

    // ---- favorites ----
    fun favorites(): List<CatalogItem> = load("favorites")

    fun isFavorite(id: String): Boolean = favorites().any { it.id == id }

    fun toggleFavorite(item: CatalogItem) {
        val current = favorites().toMutableList()
        val existing = current.firstOrNull { it.id == item.id }
        if (existing != null) current.remove(existing) else current.add(0, item)
        save("favorites", current)
    }

    fun clearFavorites() = save("favorites", emptyList())

    // ---- continue watching ----
    fun continueWatching(): List<WatchProgress> {
        val raw = prefs.getString("progress", null) ?: return emptyList()
        return runCatching {
            Json_format.decodeFromString(ListSerializer(WatchProgress.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    fun progressOf(episodeId: String): WatchProgress? =
        continueWatching().firstOrNull { it.episodeId == episodeId }

    /** Throttled: called every 5 seconds from the player, not on every tick. */
    fun saveProgress(p: WatchProgress) {
        val list = continueWatching().filterNot { it.episodeId == p.episodeId }
            .toMutableList()
        list.add(0, p)
        save("progress", list.take(30))
    }

    fun removeProgress(episodeId: String) {
        save("progress", continueWatching().filterNot { it.episodeId == episodeId })
    }

    fun clearContinueWatching() = save("progress", emptyList<WatchProgress>())

    /**
     * Rewrites links saved by older versions (old mirror domains such as
     * ww4.3ick.club) onto the active domain, so favorites and continue-watching
     * never request a dead mirror again.
     */
    fun migrateUrls(fix: (String?) -> String?) {
        val fav = favorites()
        val favFixed = fav.map {
            it.copy(
                id = fix(it.id) ?: it.id,
                series_id = fix(it.series_id),
                poster = fix(it.poster),
                backdrop = fix(it.backdrop),
            )
        }.distinctBy { it.id }
        if (favFixed != fav) save("favorites", favFixed)

        val prog = continueWatching()
        val progFixed = prog.map {
            it.copy(
                episodeId = fix(it.episodeId) ?: it.episodeId,
                seriesId = fix(it.seriesId),
                poster = fix(it.poster),
            )
        }.distinctBy { it.episodeId }
        if (progFixed != prog) save("progress", progFixed)
    }

    // ---- notifications shown once ----
    fun isNotificationSeen(key: String): Boolean =
        prefs.getStringSet("seen_notifications", emptySet())!!.contains(key)

    fun markNotificationSeen(key: String) {
        val set = prefs.getStringSet("seen_notifications", emptySet())!!.toMutableSet()
        set.add(key)
        prefs.edit().putStringSet("seen_notifications", set).apply()
    }

    // ---- infra ----
    private fun load(key: String): List<CatalogItem> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            Json_format.decodeFromString(ListSerializer(CatalogItem.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    private fun save(key: String, items: List<Any>) {
        val raw = when (key) {
            "favorites" -> Json_format.encodeToString(
                ListSerializer(CatalogItem.serializer()), items as List<CatalogItem>
            )
            else -> Json_format.encodeToString(
                ListSerializer(WatchProgress.serializer()), items as List<WatchProgress>
            )
        }
        prefs.edit().putString(key, raw).apply()
    }
}
