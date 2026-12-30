package tv.subtitleoverlay

import kotlin.math.abs
import kotlin.math.roundToLong

/** Works out the time shift when the user taps the line that is spoken on the TV. */
internal object SubtitleLines {
    const val MAX_SHIFT = 60.0

    /**
     * The shift that puts the line starting at [startMs] at [heardAt] seconds. Null when the loaded file has
     * no such line, or when the shift would be larger than SubBeam can store.
     */
    fun shiftFor(heardAt: Double, starts: List<Double>, startMs: Long): Double? {
        val start = starts.firstOrNull { (it * 1000.0).roundToLong() == startMs } ?: return null
        return (heardAt - start).takeIf { abs(it) <= MAX_SHIFT }
    }
}
