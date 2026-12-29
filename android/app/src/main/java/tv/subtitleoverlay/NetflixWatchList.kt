package tv.subtitleoverlay

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import org.json.JSONObject
import java.io.IOException

/** One title Netflix put in Android TV's Watch Next list. Films have no season or episode. */
internal data class WatchedTitle(val title: String, val season: Int?, val episode: Int?, val savedAt: Long) {
    /** What to type in the search box. */
    fun query(): String = if (season == null || episode == null) title
        else "%s S%02dE%02d".format(java.util.Locale.ROOT, title, season, episode)
}

/**
 * Reads the title Netflix listed last. Netflix updates the list after a playback stops. A finished episode
 * gives the next one, but skipping away in the middle still gives the old one, so the page lets the user
 * correct the episode. The time in the list is not when it changed; it is only used to pick the newest.
 */
internal object NetflixWatchList {
    private const val PERMISSION = "android.permission.READ_TV_LISTINGS"
    private const val ROWS = "content://android.media.tv/watch_next_program"

    fun latest(titles: List<WatchedTitle>): WatchedTitle? = titles.filter { it.title.isNotBlank() }.maxByOrNull { it.savedAt }

    fun current(context: Context): WatchedTitle {
        if (context.checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            throw IOException("SubBeam may not read the TV's Watch Next list yet.")
        }
        val titles = mutableListOf<WatchedTitle>()
        // The TV refuses filters from ordinary apps, so pick out Netflix here.
        context.contentResolver.query(Uri.parse(ROWS), null, null, null, null)?.use { row ->
            fun text(name: String) = row.getColumnIndex(name).takeIf { it >= 0 }?.let { row.getString(it) }
            while (row.moveToNext()) {
                if (text("package_name") != "com.netflix.ninja") continue
                titles += WatchedTitle(
                    text("title").orEmpty().trim(),
                    text("season_display_number")?.trim()?.toIntOrNull(),
                    text("episode_display_number")?.trim()?.toIntOrNull(),
                    text("last_engagement_time_utc_millis")?.toLongOrNull() ?: 0L
                )
            }
        }
        return latest(titles) ?: throw IOException("Netflix has not saved a show on this TV yet.")
    }

    fun read(context: Context): JSONObject {
        val found = current(context)
        return JSONObject().put("query", found.query()).put("isShow", found.season != null && found.episode != null)
    }
}

/**
 * Decides when a change in Netflix's list should load another subtitle. It acts only on a change, so a
 * file picked by hand stays. A change must be seen twice, because Netflix rewrites the list in steps.
 */
internal class NetflixFollower {
    enum class Step { NOTHING, REMEMBER, LOAD }
    private var candidate: String? = null

    fun check(listed: String, remembered: String?, loaded: String): Step {
        if (listed == remembered) { candidate = null; return Step.NOTHING }
        if (listed != candidate) { candidate = listed; return Step.NOTHING }
        candidate = null
        return if (remembered == null || sameTitle(listed, loaded)) Step.REMEMBER else Step.LOAD
    }

    companion object {
        private fun plain(title: String) = title.trim().replace(Regex(" \\([^)]*\\)$"), "").lowercase()
        fun sameTitle(first: String, second: String) = plain(first) == plain(second)
    }
}
