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

/**
 * Notices a jump to another episode from inside Netflix's player. Netflix then stops and plays again from
 * zero within about a second. Leaving and coming back takes longer, or jumps to where the user left.
 * A trailer after leaving can look the same, so the guess is taken back when the old place returns.
 */
internal class EpisodeSkipWatcher {
    enum class Move { NONE, NEXT, UNDO }
    private var last = 0.0
    private var left = 0.0
    private var stoppedAt: Long? = null
    private var startedAt: Long? = null
    private var quick = false
    private var guessedFrom: Double? = null
    private var guessedAt = 0L

    /** Another subtitle was loaded, so a start that is still being watched needs no guess any more. */
    @Synchronized
    fun subtitleLoaded() { startedAt = null }

    /** [position] is null while Netflix has nothing playing or paused. */
    @Synchronized
    fun observe(now: Long, position: Double?, subtitleEnd: Double): Move {
        if (position == null) {
            if (stoppedAt == null) { stoppedAt = now; if (startedAt == null) left = last }
            startedAt = null
            return Move.NONE
        }
        stoppedAt?.let { quick = now - it <= 4_000L; startedAt = now; stoppedAt = null }
        val began = startedAt
        if (began == null) {
            last = position
            if (guessedFrom != null && now - guessedAt > 120_000L) guessedFrom = null
            return Move.NONE
        }
        if (position > 30.0) {
            val back = guessedFrom?.let { kotlin.math.abs(position - it) <= 20.0 } == true
            startedAt = null; last = position; guessedFrom = null
            return if (back) Move.UNDO else Move.NONE
        }
        // A resumed episode reports zero for a moment too, so wait before deciding.
        if (now - began < 4_000L) return Move.NONE
        startedAt = null; last = position
        // Close to the end EpisodeWatcher decides.
        if (!quick || left < 60.0 || (subtitleEnd >= 240.0 && left >= subtitleEnd * 0.85)) return Move.NONE
        guessedFrom = left; guessedAt = now
        return Move.NEXT
    }
}
