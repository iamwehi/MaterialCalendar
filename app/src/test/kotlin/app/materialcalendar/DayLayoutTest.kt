package app.materialcalendar

import app.materialcalendar.data.Slot
import app.materialcalendar.ui.Placed
import app.materialcalendar.ui.coveredFrom
import app.materialcalendar.ui.layer
import org.junit.Assert.assertEquals
import org.junit.Test

class DayLayoutTest {
    private fun slot(title: String, start: Int, end: Int) = Slot(event(title, TODAY, start, end), start, end, false)
    private fun List<Placed>.of(title: String) = single { it.slot.entry.title == title }

    @Test fun `events apart take the full width`() {
        val placed = layer(listOf(slot("a", 600, 660), slot("b", 660, 720)), 24f, 14, true)
        assertEquals(listOf(1f, 1f), placed.map { it.part })
        assertEquals(listOf(0, 0), placed.map { it.inset })
    }

    @Test fun `a later event lies indented over an earlier one`() {
        val placed = layer(listOf(slot("plan", 840, 930), slot("bank", 900, 930)), 24f, 14, true)
        assertEquals(1f, placed.of("plan").part)
        assertEquals(14, placed.of("bank").inset)
    }

    @Test fun `events that start together share the width`() {
        val placed = layer(listOf(slot("a", 600, 660), slot("b", 600, 660)), 24f, 28, false)
        assertEquals(listOf(0f to 0.5f, 0.5f to 0.5f), placed.map { it.from to it.part })
    }

    @Test fun `in narrow columns the longer title moves below the shorter event`() {
        val placed = layer(listOf(slot("notes", 660, 750), slot("parcel", 660, 705)), 24f, 14, true)
        assertEquals(45, placed.of("notes").push)
        assertEquals(14, placed.of("parcel").inset)
    }

    @Test fun `a later event covers the one below from its start`() {
        val placed = layer(listOf(slot("plan", 840, 930), slot("bank", 900, 930)), 24f, 14, true)
        assertEquals(900, placed.of("plan").coveredFrom(placed))
        assertEquals(null, placed.of("bank").coveredFrom(placed))
    }

    @Test fun `events without a length do not hang it`() {
        assertEquals(2, layer(listOf(slot("a", 600, 600), slot("b", 600, 600)), 24f, 8, true).size)
    }
}
