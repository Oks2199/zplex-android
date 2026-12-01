package zechs.zplex.ui.casting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CastingProtocolTest {
    @Test
    fun byteRangesSupportSeekingAndReadingTheEndOfAFile() {
        assertEquals(10L..19L, parseMediaRange("bytes=10-19", 100))
        assertEquals(90L..99L, parseMediaRange("bytes=90-", 100))
        assertEquals(90L..99L, parseMediaRange("bytes=-10", 100))
        assertEquals(90L..99L, parseMediaRange("bytes=90-199", 100))
        assertEquals(0L..99L, parseMediaRange("bytes=-500", 100))
    }

    @Test
    fun invalidOrMultipleRangesAreRejected() {
        assertNull(parseMediaRange("bytes=100-", 100))
        assertNull(parseMediaRange("bytes=10-9", 100))
        assertNull(parseMediaRange("bytes=0-9,10-19", 100))
        assertNull(parseMediaRange("bytes=-0", 100))
        assertNull(parseMediaRange("bytes=999999999999999999999-", 100))
    }

    @Test
    fun dlnaPositionsAcceptFractionalSeconds() {
        assertEquals(3_723_500L, parseDlnaTime("01:02:03.5"))
        assertEquals(0L, parseDlnaTime("NOT_IMPLEMENTED"))
        assertEquals(0L, parseDlnaTime("00:00:NaN"))
    }
}
