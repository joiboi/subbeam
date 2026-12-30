package tv.subtitleoverlay

data class Cue(val start: Double, val end: Double, val text: String)

object SrtParser {
    private val timestamp = Regex("^(\\d+):(\\d{2}):(\\d{2})[,.](\\d{1,3})$")
    private val timingLine = Regex("^\\s*(\\d+:\\d{2}:\\d{2}[,.]\\d{1,3})\\s*-->\\s*(\\d+:\\d{2}:\\d{2}[,.]\\d{1,3})(?:\\s+.*)?$")
    private fun seconds(value: String): Double? {
        val m = timestamp.matchEntire(value.trim()) ?: return null
        val fraction = m.groupValues[4].padEnd(3, '0').take(3).toLong() / 1000.0
        return m.groupValues[1].toLong() * 3600 + m.groupValues[2].toLong() * 60 + m.groupValues[3].toLong() + fraction
    }

    private val tag = Regex("<[^>]*>")
    private val styleCode = Regex("\\{\\\\[^}]*\\}")
    private val entity = Regex("&(#\\d{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,8});")
    private val directionMarks = Regex("[\u200B\u200E\u200F\u202A-\u202E\u2066-\u2069\uFEFF]")
    private val namedEntities = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
        "lrm" to "\u200E", "rlm" to "\u200F", "hellip" to "\u2026", "ndash" to "\u2013", "mdash" to "\u2014",
        "lsquo" to "\u2018", "rsquo" to "\u2019", "ldquo" to "\u201C", "rdquo" to "\u201D",
    )

    /** Removes style tags and turns web codes such as &amp; and &#39; into the signs they stand for. */
    private fun clean(raw: String): String {
        val text = entity.replace(raw.replace(tag, "").replace(styleCode, "")) { decode(it.groupValues[1]) ?: it.value }.trim()
        // Marks that only set the reading direction are needed in Arabic, Hebrew and Persian lines alone.
        return if (text.any { it != '\u200F' && Character.getDirectionality(it) in RIGHT_TO_LEFT }) text else text.replace(directionMarks, "").trim()
    }

    private val RIGHT_TO_LEFT = setOf(Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC, Character.DIRECTIONALITY_RIGHT_TO_LEFT)

    private fun decode(name: String): String? {
        if (!name.startsWith("#")) return namedEntities[name]
        val code = if (name[1] in "xX") name.drop(2).toInt(16) else name.drop(1).toInt()
        return if (code >= 32 && Character.isValidCodePoint(code) && code !in 0xD800..0xDFFF) String(Character.toChars(code)) else null
    }

    fun parse(source: String): List<Cue> {
        val result = mutableListOf<Cue>()
        val body = mutableListOf<String>()
        var start: Double? = null
        var end: Double? = null

        fun flush() {
            val from = start
            val to = end
            val text = clean(body.joinToString("\n"))
            if (from != null && to != null && to > from && text.isNotEmpty()) result.add(Cue(from, to, text))
            start = null
            end = null
            body.clear()
        }

        val lines = source.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n')
        for (line in lines) {
            val match = timingLine.matchEntire(line)
            if (match != null) {
                flush()
                start = seconds(match.groupValues[1])
                end = seconds(match.groupValues[2])
            } else if (line.isBlank()) {
                flush()
            } else if (start != null) {
                body.add(line)
            }
        }
        flush()
        return result.sortedBy { it.start }
    }
}
