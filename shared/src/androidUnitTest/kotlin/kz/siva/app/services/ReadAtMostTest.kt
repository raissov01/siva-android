package kz.siva.app.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream

/** the picker never reads a file past its limit + 1 byte */
class ReadAtMostTest {
    /** an endless stream counting what was read from it */
    private class Endless : InputStream() {
        var read = 0L
        override fun read(): Int { read++; return 1 }
        override fun read(b: ByteArray, off: Int, len: Int): Int { read += len; return len }
    }

    @Test fun stopsAtTheLimitPlusOne() {
        val s = Endless()
        val (bytes, over) = readAtMost(s, 1000)
        assertTrue(over)
        assertEquals(1001, bytes.size)
        assertEquals(1001L, s.read)
    }

    @Test fun smallFilesComeWhole() {
        val (bytes, over) = readAtMost(ByteArray(1000) { 7 }.inputStream(), 1000)
        assertFalse(over)
        assertEquals(1000, bytes.size)
        val (b2, o2) = readAtMost(ByteArray(0).inputStream(), 10)
        assertFalse(o2); assertEquals(0, b2.size)
    }
}
