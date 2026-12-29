package tv.subtitleoverlay

import org.junit.Assert.*
import org.junit.Test

class EpisodeFollowTest {
    private val end = 1420.0
    private fun EpisodeWatcher.play(from: Int, to: Int): Boolean {
        var hit = false
        for (second in from..to) if (observe(second.toDouble(), end)) hit = true
        return hit
    }
    @Test fun nextEpisodeAfterTheEnd() = EpisodeWatcher().run { assertFalse(play(0, 1419)); assertTrue(play(0, 20)) }
    @Test fun skippingTheCredits() = EpisodeWatcher().run { assertFalse(play(600, 1300)); assertTrue(play(0, 5)) }
    @Test fun onlyOnce() = EpisodeWatcher().run { play(600, 1300); assertTrue(play(0, 5)); assertFalse(play(6, 80)) }
    @Test fun restartFromTheMiddleIsNotNext() = EpisodeWatcher().run { play(0, 780); assertFalse(play(0, 60)) }
    @Test fun rewindNearTheEndIsNotNext() = EpisodeWatcher().run { play(0, 1300); assertFalse(play(1100, 1200)); assertFalse(play(0, 60)) }
    @Test fun fileLoadedDuringCreditsStays() = EpisodeWatcher().run { play(1300, 1400); assertFalse(play(0, 60)) }
    @Test fun oneBadZeroIsIgnored() = EpisodeWatcher().run { play(0, 1300); assertFalse(observe(0.0, end)); assertFalse(play(1301, 1310)) }
    @Test fun noFileNoGuess() = EpisodeWatcher().run { assertFalse(observe(500.0, 0.0)); assertFalse(observe(0.0, 0.0)) }
    @Test fun readsTitles() {
        assertEquals(EpisodeRef("Dark", 1, 2, "2017"), EpisodeRef.parse("Dark S01E02 (2017)"))
        assertEquals("Dark S01E03 (2017)", EpisodeRef.parse("Dark S01E02 (2017)")!!.title(1, 3))
        assertEquals("One Piece S21E1100", EpisodeRef.parse("One Piece S21E1099")!!.title(21, 1100))
        assertNull(EpisodeRef.parse("Glass Onion (2022)"))
        assertTrue(EpisodeRef.sameShow("Dark S01E02 (2017)", "Dark S01E03"))
        assertFalse(EpisodeRef.sameShow("Dark S01E02", "Dark Matter S01E03"))
    }
}
