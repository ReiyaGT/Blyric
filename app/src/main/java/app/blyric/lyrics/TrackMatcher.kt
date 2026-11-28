package app.blyric.lyrics

import kotlin.math.abs

/** Skor kecocokan hasil pencarian (QQ/KuGou/NetEase/...) terhadap lagu yang sedang diputar. */
internal object TrackMatcher {
    const val MIN_SCORE = 50

    private val nonWord = Regex("[^\\p{L}\\p{N}]+")

    class Candidate<T>(val item: T, val title: String, val artist: String, val durationMs: Long)

    fun norm(s: String): String = s.lowercase().replace(nonWord, "")

    fun score(track: TrackInfo, title: String, artist: String, durationMs: Long): Int {
        var s = 0
        val wantTitle = norm(track.title)
        val gotTitle = norm(title)
        if (wantTitle.isNotEmpty() && gotTitle.isNotEmpty()) {
            s += when {
                wantTitle == gotTitle -> 60
                gotTitle.contains(wantTitle) || wantTitle.contains(gotTitle) -> 35
                else -> 0
            }
        }
        val wantArtist = norm(track.artist)
        val gotArtist = norm(artist)
        if (wantArtist.isNotEmpty() && gotArtist.isNotEmpty()) {
            s += when {
                wantArtist == gotArtist -> 30
                gotArtist.contains(wantArtist) || wantArtist.contains(gotArtist) -> 20
                else -> 0
            }
        }
        if (track.durationMs > 0 && durationMs > 0) {
            val d = abs(track.durationMs - durationMs)
            s += when {
                d <= 2_000 -> 25
                d <= 5_000 -> 10
                d > 15_000 -> -30
                else -> 0
            }
        }
        return s
    }

    /** Kandidat dengan skor tertinggi, atau null bila tidak ada yang cukup mirip. */
    fun <T> pick(track: TrackInfo, candidates: List<Candidate<T>>): T? {
        var best: Candidate<T>? = null
        var bestScore = Int.MIN_VALUE
        for (c in candidates) {
            val sc = score(track, c.title, c.artist, c.durationMs)
            if (sc > bestScore) {
                best = c
                bestScore = sc
            }
        }
        return if (best != null && bestScore >= MIN_SCORE) best.item else null
    }
}
