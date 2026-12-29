package tv.subtitleoverlay

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.subtitleoverlay.EpisodeSkipWatcher.Move.*

/** Positions and pauses follow what a real TV reported on 29 December 2026. */
class EpisodeSkipWatcherTest {
    private val watcher = EpisodeSkipWatcher()
    private var now = 1_000L
    private val end = 1_400.0
    private fun play(from: Double, seconds: Int): List<EpisodeSkipWatcher.Move> = (0 until seconds * 10 / 6).map {
        now += 600; watcher.observe(now, from + it * 0.6, end)
    }.filter { it != NONE }
    private fun stop(ms: Long) { val until = now + ms; while (now + 600 <= until) { now += 600; watcher.observe(now, null, 0.0) } }
    private val none = emptyList<EpisodeSkipWatcher.Move>()

    @Test fun skipInsideThePlayerIsNext() {
        assertEquals(none, play(656.0, 13)); stop(1_200)
        assertEquals(listOf(NEXT), play(0.0, 60))
    }
    @Test fun resumingAfterAShortStopIsNotASkip() {
        play(656.0, 13); stop(1_200); now += 300
        assertEquals(NONE, watcher.observe(now, 0.0, end))
        assertEquals(none, play(669.0, 60))
    }
    @Test fun slowOpeningIsNotGuessed() { play(656.0, 13); stop(15_000); assertEquals(none, play(0.0, 60)) }
    @Test fun nearTheEndIsLeftToTheOtherWatcher() { play(1_350.0, 20); stop(1_200); assertEquals(none, play(0.0, 60)) }
    @Test fun rewindingWithoutAStopIsNotASkip() { play(656.0, 13); assertEquals(none, play(0.0, 60)) }
    @Test fun aFewSecondsOfAnEpisodeDoNotCount() { play(0.0, 20); stop(1_200); assertEquals(none, play(0.0, 60)) }
    @Test fun trailerAfterLeavingIsTakenBack() {
        play(656.0, 13); stop(1_800)
        assertEquals(listOf(NEXT), play(0.0, 25)); stop(6_000)
        assertEquals(listOf(UNDO), play(668.0, 30))
    }
    @Test fun aRealSkipIsKeptWhenReopenedLater() {
        play(656.0, 13); stop(1_200)
        assertEquals(listOf(NEXT), play(0.0, 660)); stop(6_000)
        assertEquals(none, play(660.0, 30))
    }
    @Test fun twoSkipsInARow() {
        play(656.0, 13); stop(1_200); assertEquals(listOf(NEXT), play(0.0, 90))
        stop(1_200); assertEquals(listOf(NEXT), play(0.0, 30))
    }
    @Test fun pickingAFileByHandStopsTheGuess() {
        play(656.0, 13); stop(1_200); play(0.0, 2); watcher.subtitleLoaded()
        assertEquals(none, play(2.0, 60))
    }
}
