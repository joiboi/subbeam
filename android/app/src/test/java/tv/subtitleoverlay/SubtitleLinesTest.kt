package tv.subtitleoverlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleLinesTest {
    private val starts = listOf(1.0, 4.283, 70.5)

    @Test fun lateLineGivesPositiveShift() = assertEquals(1.717, SubtitleLines.shiftFor(6.0, starts, 4283L)!!, 0.0001)

    @Test fun earlyLineGivesNegativeShift() = assertEquals(-10.5, SubtitleLines.shiftFor(60.0, starts, 70_500L)!!, 0.0001)

    @Test fun lineFromAnotherFileIsIgnored() = assertNull(SubtitleLines.shiftFor(6.0, starts, 5000L))

    @Test fun shiftOverOneMinuteIsIgnored() = assertNull(SubtitleLines.shiftFor(140.0, starts, 70_500L))

    @Test fun shiftOfOneMinuteIsAllowed() = assertEquals(60.0, SubtitleLines.shiftFor(61.0, starts, 1000L)!!, 0.0001)
}
