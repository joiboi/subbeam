package tv.subtitleoverlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.subtitleoverlay.NetflixFollower.Step.*

class NetflixFollowerTest {
    private val follower = NetflixFollower()
    private fun twice(listed: String, remembered: String?, loaded: String): NetflixFollower.Step {
        assertEquals(NOTHING, follower.check(listed, remembered, loaded))
        return follower.check(listed, remembered, loaded)
    }
    @Test fun firstLookOnlyRemembers() = assertEquals(REMEMBER, twice("Dark S01E02", null, "Other S01E01"))
    @Test fun changeLoads() = assertEquals(LOAD, twice("Dark S01E04", "Dark S01E03", "Dark S01E03 (2017)"))
    @Test fun newShowLoads() = assertEquals(LOAD, twice("Black Doves S02E03", "Dark S01E03", "Dark S01E03 (2017)"))
    @Test fun changeToLoadedFileIsLeftAlone() = assertEquals(REMEMBER, twice("Dark S01E04", "Dark S01E03", "dark S01E04 (2017)"))
    @Test fun unchangedListKeepsHandPickedFile() {
        repeat(5) { assertEquals(NOTHING, follower.check("Dark S01E03", "Dark S01E03", "Dark S01E07 (2017)")) }
    }
    @Test fun shortGlitchIsIgnored() {
        assertEquals(NOTHING, follower.check("Black Doves S02E03", "Dark S01E03", "Dark S01E03"))
        assertEquals(NOTHING, follower.check("Dark S01E03", "Dark S01E03", "Dark S01E03"))
        assertEquals(NOTHING, follower.check("Black Doves S02E03", "Dark S01E03", "Dark S01E03"))
    }
    @Test fun filmsMatchWithoutYear() {
        assertTrue(NetflixFollower.sameTitle("Glass Onion", "Glass Onion (2022)"))
        assertFalse(NetflixFollower.sameTitle("Glass Onion", "Glass"))
    }
}
