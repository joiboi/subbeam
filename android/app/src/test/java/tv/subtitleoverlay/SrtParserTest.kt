package tv.subtitleoverlay

import org.junit.Assert.assertEquals
import org.junit.Test

class SrtParserTest {
    private fun line(text: String) = SrtParser.parse("1\n00:00:01,000 --> 00:00:02,000\n$text\n").map { it.text }

    @Test fun directionCodesAreRemoved() =
        assertEquals(listOf("２年前 宗妃が\n突然 謎の病にかかり"), line("&lrm;２年前 宗妃が\n&lrm;突然 謎の病にかかり"))

    @Test fun realDirectionMarksAreRemovedToo() = assertEquals(listOf("Hello"), line("\u200EHello\u200F"))

    @Test fun rightToLeftLinesKeepTheirMarks() = assertEquals(listOf("\u200Fשלום!\u200F"), line("&rlm;שלום!&rlm;"))

    @Test fun webCodesBecomeSigns() =
        assertEquals(listOf("Tom & Jerry's \"<3\" é"), line("Tom &amp; Jerry&#39;s &quot;&lt;3&quot; &#xE9;"))

    @Test fun codesAreReadOnlyOnce() = assertEquals(listOf("&lt;"), line("&amp;lt;"))

    @Test fun unknownCodesStay() = assertEquals(listOf("R&B; &#0; &#9999999; AT&T"), line("R&B; &#0; &#9999999; AT&T"))

    @Test fun styleTagsAreRemoved() = assertEquals(listOf("Run!"), line("{\\an8}{\\fad(200,200)}<i>Run!</i>"))

    @Test fun lineWithOnlyAMarkIsDropped() = assertEquals(emptyList<String>(), line("&lrm;"))
}
