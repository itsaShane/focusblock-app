package com.focusblock.app

import org.junit.Assert.assertEquals
import org.junit.Test

class WindowCodecTest {

    @Test
    fun roundTripPreservesWindows() {
        val windows = listOf(
            BlockWindow(id = "a", label = "Work", days = setOf(1, 2, 3, 4, 5), startMinutes = 540, endMinutes = 1020),
            BlockWindow(id = "b", label = "Evening", days = setOf(6, 7), startMinutes = 1320, endMinutes = 420)
        )
        val decoded = WindowCodec.decode(WindowCodec.encode(windows))
        assertEquals(windows, decoded)
    }

    @Test
    fun malformedLinesAreSkipped() {
        val raw = "a|Work|1,2|540|1020\nnot-a-window\nb|Night|7|1320|420"
        val decoded = WindowCodec.decode(raw)
        assertEquals(2, decoded.size)
        assertEquals("b", decoded[1].id)
    }

    @Test
    fun labelsCannotBreakFraming() {
        val w = BlockWindow(id = "x", label = "a|b\nc", days = setOf(1), startMinutes = 0, endMinutes = 60)
        val decoded = WindowCodec.decode(WindowCodec.encode(listOf(w)))
        assertEquals(1, decoded.size)
        assertEquals("a b c", decoded[0].label)
    }

    @Test
    fun emptyListEncodesToEmptyString() {
        assertEquals("", WindowCodec.encode(emptyList()))
        assertEquals(emptyList<BlockWindow>(), WindowCodec.decode(""))
    }
}
