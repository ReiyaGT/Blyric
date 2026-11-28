package app.blyric

import app.blyric.lyrics.TrackInfo
import app.blyric.lyrics.TrackMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackMatcherTest {
    private val track = TrackInfo("Idol", "YOASOBI", null, 213_000, "pkg")

    @Test fun picksBestMatchByTitleArtistAndDuration() {
        val c = listOf(
            TrackMatcher.Candidate(1, "Other Song", "Someone", 200_000),
            TrackMatcher.Candidate(2, "Idol", "YOASOBI", 212_000),
        )
        assertEquals(2, TrackMatcher.pick(track, c))
    }

    @Test fun rejectsWeakMatches() {
        val c = listOf(TrackMatcher.Candidate(1, "Completely Different", "Nobody", 100_000))
        assertNull(TrackMatcher.pick(track, c))
    }

    @Test fun normalizesCaseAndPunctuation() {
        assertEquals(TrackMatcher.norm("IDOL!"), TrackMatcher.norm("idol"))
    }
}
