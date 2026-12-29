package tv.subtitleoverlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NetflixWatchListTest {
    @Test fun newestTitleWins() = assertEquals("B", NetflixWatchList.latest(listOf(
        WatchedTitle("A", 1, 1, 10), WatchedTitle("B", 1, 2, 30), WatchedTitle("C", 2, 3, 20)))?.title)
    @Test fun blankTitleIsSkipped() = assertEquals("A", NetflixWatchList.latest(listOf(
        WatchedTitle("A", 1, 1, 10), WatchedTitle(" ", 1, 2, 30)))?.title)
    @Test fun emptyListGivesNothing() = assertNull(NetflixWatchList.latest(emptyList()))
    @Test fun showQueryHasEpisode() = assertEquals("Dark S01E02", WatchedTitle("Dark", 1, 2, 0).query())
    @Test fun filmQueryIsJustTheName() = assertEquals("Glass Onion", WatchedTitle("Glass Onion", null, null, 0).query())
    @Test fun searchableTitleMatchesEpisodeRef() = assertEquals(EpisodeRef("Dark", 1, 2, ""), EpisodeRef.parse(WatchedTitle("Dark", 1, 2, 0).query()))
}
