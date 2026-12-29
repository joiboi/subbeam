package tv.subtitleoverlay

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

internal data class OpenSubtitlesSession(val token: String, val baseUrl: String)
internal data class OpenSubtitleChoice(
    val fileId: Long,
    val fileName: String,
    val language: String,
    val release: String,
    val downloads: Int,
    val hearingImpaired: Boolean
) {
    fun displayName(): String = buildString {
        append(release.ifBlank { fileName })
        append(" · ").append(language.uppercase())
        if (hearingImpaired) append(" · SDH")
    }
}
internal data class OpenSubtitleGroup(
    val id: String,
    val title: String,
    val year: String,
    val type: String,
    val coverUrl: String,
    val files: List<OpenSubtitleChoice>
) {
    fun displayName(): String = buildString {
        append(title.ifBlank { "Unknown title" })
        if (year.isNotBlank()) append(" (").append(year).append(")")
        append(if (type == "show") " · choose episode" else " · ${files.size} subtitles")
    }
}
/** The episode exists, but has no file in the wanted language. */
internal class NoSubtitleException(message: String) : IOException(message)
internal data class DownloadedOpenSubtitle(val fileName: String, val bytes: ByteArray)

/** Small client for OpenSubtitles.com's REST API. */
internal class OpenSubtitlesClient {
    private val userAgent = "SubtitleOverlayTV v${BuildConfig.VERSION_NAME}"
    private val defaultBase = "https://api.opensubtitles.com/api/v1"

    fun login(username: String, password: String): OpenSubtitlesSession {
        val response = request(
            URL("$defaultBase/login"), "POST",
            JSONObject().put("username", username).put("password", password).toString()
        )
        val json = JSONObject(response.toString(Charsets.UTF_8))
        val token = json.optString("token")
        if (token.isBlank()) throw IOException("OpenSubtitles did not return a login token.")
        val host = json.optString("base_url", "api.opensubtitles.com")
            .removePrefix("https://").removePrefix("http://").trimEnd('/')
        if (host != "api.opensubtitles.com" && host != "vip-api.opensubtitles.com") throw IOException("OpenSubtitles returned an unexpected API address.")
        return OpenSubtitlesSession(token, "https://$host/api/v1")
    }

    private val finderBase = "https://v3-cinemeta.strem.io"
    private val subtitleBase = "https://opensubtitles-v3.strem.io"
    private val fileBase = "https://subs5.strem.io/en/download/subencoding-stremio-utf8/src-api/file/"
    private val episodePattern = Regex("(?i)[\\s,:-]*\\b(?:s(?:eason)?\\s*(\\d{1,2})[\\s,:-]*e(?:p(?:isode)?)?\\s*(\\d{1,3})|(\\d{1,2})x(\\d{1,3}))\\b.*$")

    /** Finds titles by name, then subtitles by IMDb id, as Stremio does. */
    fun search(baseUrl: String, query: String, language: String, type: String): List<OpenSubtitleGroup> {
        val match = episodePattern.find(query)
        val name = (if (match == null) query else query.substring(0, match.range.first)).trim()
        if (name.isBlank()) throw IOException("Enter a title.")
        val seen = SeenTitles()
        val exact = { group: OpenSubtitleGroup -> group.title.equals(name, ignoreCase = true) }
        val groups = if (match != null) {
            val numbers = match.groupValues.drop(1).filter { it.isNotEmpty() }.map { it.toInt() }
            findTitles("series", name).mapNotNull { withFiles(it, language, numbers[0], numbers[1], seen) }
        } else when (type) {
            "episode" -> findShows(name).ifEmpty { findMovies(name, language, seen) }
            "movie" -> findMovies(name, language, seen).ifEmpty { findShows(name) }
            else -> (findShows(name).take(5) + findMovies(name, language, seen)).sortedByDescending(exact)
        }
        if (groups.isEmpty()) throw IOException(seen.explain(name, language))
        return groups
    }

    internal data class Episode(val season: Int, val number: Int, val name: String)

    /** All episodes of a show, seasons in order, specials last. */
    fun episodes(showId: String): List<Episode> {
        checkId(showId)
        val videos = JSONObject(get("$finderBase/meta/series/$showId.json")).optJSONObject("meta")?.optJSONArray("videos") ?: JSONArray()
        val list = (0 until videos.length()).mapNotNull { videos.optJSONObject(it) }.mapNotNull { video ->
            val season = video.optInt("season", -1)
            val number = video.optInt("episode", video.optInt("number", -1))
            if (season < 0 || number < 0) null
            else Episode(season, number, video.optString("name").takeUnless { it == "null" }.orEmpty())
        }.distinctBy { it.season to it.number }.sortedWith(compareBy({ if (it.season == 0) Int.MAX_VALUE else it.season }, { it.number }))
        if (list.isEmpty()) throw IOException("No episode list for this show. Search with the number, like: Dark S01E01")
        return list
    }

    /** Subtitle files for one chosen episode. */
    fun episodeSubtitles(showId: String, title: String, season: Int, episode: Int, language: String): OpenSubtitleGroup {
        checkId(showId)
        val seen = SeenTitles()
        return withFiles(Title(showId, title, "", true), language, season, episode, seen)
            ?: throw if (seen.first == null) IOException("The subtitle server did not answer. Try again.")
            else NoSubtitleException(seen.explain(title, language))
    }

    /** The id of a show with exactly this name, for subtitles loaded before ids were remembered. */
    fun findShowId(name: String, year: String): String? = findTitles("series", name, 8)
        .filter { it.name.equals(name, ignoreCase = true) }
        .let { shows -> shows.firstOrNull { year.isNotBlank() && it.year == year } ?: shows.singleOrNull() }?.id

    private fun sameName(first: String, second: String): Boolean {
        fun plain(name: String) = name.lowercase().replace("&", "and").filter { it.isLetterOrDigit() }
        return plain(first).isNotEmpty() && plain(first) == plain(second)
    }

    /** Id and year of the only show with this name. */
    fun findOnlyShow(name: String): Pair<String, String>? =
        findTitles("series", name, 8).filter { sameName(it.name, name) }.singleOrNull()?.let { it.id to it.year }

    /** Subtitle files for the only film with this name, or null when the name does not settle it. */
    fun onlyMovieSubtitles(name: String, language: String): OpenSubtitleGroup? {
        val movie = findTitles("movie", name, 8).filter { sameName(it.name, name) }.singleOrNull() ?: return null
        val seen = SeenTitles()
        return withFiles(movie, language, 0, 0, seen)
            ?: throw if (seen.first == null) IOException("The subtitle server did not answer. Try again.")
            else NoSubtitleException(seen.explain(name, language))
    }

    private data class Title(val id: String, val name: String, val year: String, val isShow: Boolean)

    private inner class SeenTitles {
        val languages = sortedSetOf<String>()
        var first: String? = null
        fun explain(name: String, language: String): String {
            val title = first ?: return "No title found for \"$name\". Check the spelling, or use the English name."
            val known = languageNames.filterKeys { code -> languageCodes[code].orEmpty().any { it in languages } }.values
            return "Found $title, but no ${languageNames[language] ?: language} subtitle." +
                if (known.isEmpty()) " No other language either." else " There is: ${known.joinToString(", ")}."
        }
    }

    private fun checkId(id: String) { if (!id.matches(Regex("tt\\d{1,12}"))) throw IOException("Unknown show.") }

    private fun posterUrl(id: String) = "https://images.metahub.space/poster/small/$id/img"

    private fun findShows(name: String): List<OpenSubtitleGroup> = findTitles("series", name, 8)
        .map { OpenSubtitleGroup(it.id, it.name, it.year, "show", posterUrl(it.id), emptyList()) }

    private fun findMovies(name: String, language: String, seen: SeenTitles): List<OpenSubtitleGroup> =
        findTitles("movie", name).mapNotNull { withFiles(it, language, 0, 0, seen) }

    private fun withFiles(title: Title, language: String, season: Int, episode: Int, seen: SeenTitles): OpenSubtitleGroup? {
        val path = if (title.isShow) "series/${title.id}:$season:$episode" else "movie/${title.id}"
        val label = title.name + if (title.isShow) " S%02dE%02d".format(season, episode) else ""
        val list = try { JSONObject(get("$subtitleBase/subtitles/$path.json")).optJSONArray("subtitles") }
            catch (error: IOException) { null } ?: return null
        val items = (0 until list.length()).mapNotNull { list.optJSONObject(it) }
        if (seen.first == null) { seen.first = label; items.forEach { seen.languages += it.optString("lang") } }
        val wanted = languageCodes[language] ?: listOf(language)
        val files = items.filter { it.optString("lang") in wanted }
            .mapNotNull { item ->
                val fileId = item.optString("url").substringAfterLast('/').toLongOrNull() ?: return@mapNotNull null
                val fileName = item.optString("subtitleFileName").ifBlank { "subtitle-$fileId.srt" }
                OpenSubtitleChoice(fileId, fileName, language, item.optString("movieReleaseName"), 0, false)
            }
            .distinctBy { it.fileId }.sortedByDescending { netflixScore(it.release + " " + it.fileName) }.take(40)
        if (files.isEmpty()) return null
        return OpenSubtitleGroup(title.id, label, title.year, if (title.isShow) "episode" else "movie", posterUrl(title.id), files)
    }

    private fun findTitles(kind: String, name: String, limit: Int = 5): List<Title> {
        var metas = catalog(kind, name)
        val withoutYear = name.replace(Regex("\\s*\\(?\\b(?:19|20)\\d{2}\\)?$"), "")
        if (metas.length() == 0 && withoutYear != name && withoutYear.isNotBlank()) metas = catalog(kind, withoutYear)
        return (0 until metas.length()).mapNotNull { metas.optJSONObject(it) }
            .filter { it.optString("id").matches(Regex("tt\\d+")) }.take(limit)
            .map { Title(it.optString("id"), it.optString("name", name), it.optString("releaseInfo").takeUnless { y -> y == "null" }.orEmpty(), kind == "series") }
    }

    private fun catalog(kind: String, name: String): JSONArray {
        val encoded = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        return JSONObject(get("$finderBase/catalog/$kind/top/search=$encoded.json")).optJSONArray("metas") ?: JSONArray()
    }

    private val languageNames = linkedMapOf("en" to "English", "zh" to "Chinese (Simplified)", "zh-tw" to "Chinese (Traditional)", "ms" to "Malay", "id" to "Indonesian", "ta" to "Tamil", "th" to "Thai", "vi" to "Vietnamese", "tl" to "Filipino", "ar" to "Arabic", "bn" to "Bengali", "nl" to "Dutch", "fr" to "French", "de" to "German", "hi" to "Hindi", "it" to "Italian", "ja" to "Japanese", "ko" to "Korean", "fa" to "Persian", "pl" to "Polish", "pt" to "Portuguese", "ru" to "Russian", "es" to "Spanish", "tr" to "Turkish", "uk" to "Ukrainian")

    /** Files timed to Netflix's own release fit best, then other web releases. */
    private fun netflixScore(name: String): Int = when {
        Regex("(?i)(^|[^a-z])(nf|netflix)([^a-z]|$)").containsMatchIn(name) -> 2
        name.contains("web", ignoreCase = true) -> 1
        else -> 0
    }

    private val languageCodes = mapOf(
        "en" to listOf("eng"), "zh" to listOf("zho", "chi", "zhe"), "zh-tw" to listOf("zht", "zhe"), "ms" to listOf("msa", "may"), "id" to listOf("ind"),
        "ta" to listOf("tam"), "th" to listOf("tha"), "vi" to listOf("vie"), "tl" to listOf("tgl", "fil"), "bn" to listOf("ben"),
        "ar" to listOf("ara"), "fr" to listOf("fra", "fre"), "de" to listOf("deu", "ger"), "hi" to listOf("hin"),
        "it" to listOf("ita"), "ja" to listOf("jpn"), "ko" to listOf("kor"), "fa" to listOf("fas", "per"),
        "pt" to listOf("por", "pob"), "ru" to listOf("rus"), "es" to listOf("spa", "spn"), "tr" to listOf("tur"),
        "uk" to listOf("ukr"), "nl" to listOf("nld", "dut"), "pl" to listOf("pol")
    )

    fun download(token: String, baseUrl: String, fileId: Long): DownloadedOpenSubtitle =
        DownloadedOpenSubtitle("subtitle-$fileId.srt", unpack(getBytes("$fileBase$fileId")))

    private fun get(url: String): String = getBytes(url).toString(Charsets.UTF_8)

    private fun getBytes(url: String): ByteArray {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", "SubBeam")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("Subtitle search is not answering (HTTP $code).")
            val bytes = connection.inputStream.use { it.readBytes() }
            if (bytes.size > 8 * 1024 * 1024) throw IOException("The answer was too big.")
            return bytes
        } finally { connection.disconnect() }
    }

    private fun request(url: URL, method: String, body: String? = null, token: String? = null): ByteArray {
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Api-Key", BuildConfig.OPENSUBTITLES_API_KEY)
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            if (code !in 200..299) {
                val message = try { JSONObject(bytes.toString(Charsets.UTF_8)).optString("message") } catch (_: Exception) { "" }
                throw IOException(message.ifBlank { "OpenSubtitles request failed (HTTP $code)." })
            }
            return bytes
        } finally { connection.disconnect() }
    }

    private fun normalizeBase(baseUrl: String): String {
        val clean = baseUrl.trim().trimEnd('/')
        return if (clean.endsWith("/api/v1")) clean else "$clean/api/v1"
    }

    private fun unpack(bytes: ByteArray): ByteArray {
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory && entry.name.endsWith(".srt", true)) {
                        val output = ByteArrayOutputStream()
                        zip.copyTo(output)
                        return output.toByteArray()
                    }
                }
            }
            throw IOException("The downloaded archive did not contain an SRT file.")
        }
        if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            return GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
        }
        return bytes
    }
}
