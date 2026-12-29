package tv.subtitleoverlay

import android.content.SharedPreferences
import org.json.JSONObject

/** The show and episode a loaded subtitle belongs to, read from its title: "Dark S01E02 (2017)". */
internal data class EpisodeRef(val show: String, val season: Int, val number: Int, val year: String) {
    fun title(season: Int, number: Int): String =
        "%s S%02dE%02d".format(java.util.Locale.ROOT, show, season, number) + if (year.isBlank()) "" else " ($year)"

    companion object {
        private val pattern = Regex("^(.+) S(\\d{1,3})E(\\d{1,4})(?: \\(([^)]*)\\))?$")
        fun parse(title: String): EpisodeRef? = pattern.matchEntire(title.trim())?.let {
            EpisodeRef(it.groupValues[1], it.groupValues[2].toInt(), it.groupValues[3].toInt(), it.groupValues[4])
        }
        fun sameShow(first: String, second: String): Boolean {
            val a = parse(first) ?: return false
            return a.show.equals(parse(second)?.show, ignoreCase = true)
        }
    }
}

/** Remembers which show id a title came from, so the next episode is looked up for the right show. */
internal object ShowIds {
    private const val KEY = "episode_show_ids"
    private fun name(show: String, year: String) = "${show.lowercase()}|$year"
    private fun saved(prefs: SharedPreferences) = try { JSONObject(prefs.getString(KEY, "{}") ?: "{}") } catch (_: Exception) { JSONObject() }

    fun remember(prefs: SharedPreferences, group: OpenSubtitleGroup) {
        if (group.type != "episode") return
        val ref = EpisodeRef.parse(group.title) ?: return
        val ids = saved(prefs)
        if (ids.length() > 100) ids.keys().next().let { ids.remove(it) }
        prefs.edit().putString(KEY, ids.put(name(ref.show, group.year), group.id).toString()).apply()
    }

    fun find(prefs: SharedPreferences, ref: EpisodeRef): String? = saved(prefs).optString(name(ref.show, ref.year)).ifBlank { null }

    /** Id and year of a remembered show, when only one show with this name was used. */
    fun findByName(prefs: SharedPreferences, show: String): Pair<String, String>? {
        val ids = saved(prefs)
        val key = ids.keys().asSequence().filter { it.substringBeforeLast('|') == show.lowercase() }.toList().singleOrNull() ?: return null
        return ids.optString(key) to key.substringAfterLast('|')
    }
}

/**
 * Decides when an episode has ended and the next one began, from playback positions only.
 * It says yes only when this file was watched to near its end and playback then restarts at zero.
 */
internal class EpisodeWatcher {
    private var sawEarlierPart = false
    private var nearEnd = false
    private var startHits = 0

    @Synchronized
    fun reset() { sawEarlierPart = false; nearEnd = false; startHits = 0 }

    @Synchronized
    fun observe(position: Double, subtitleEnd: Double): Boolean {
        if (subtitleEnd < 240.0) return false
        if (position >= subtitleEnd * 0.85) {
            startHits = 0
            // A file loaded during the credits is most likely for the episode that comes next.
            if (sawEarlierPart) nearEnd = true
            return false
        }
        sawEarlierPart = true
        if (nearEnd && position < 90.0) {
            startHits++
            if (startHits < 3) return false
            nearEnd = false; startHits = 0
            return true
        }
        nearEnd = false; startHits = 0
        return false
    }
}
