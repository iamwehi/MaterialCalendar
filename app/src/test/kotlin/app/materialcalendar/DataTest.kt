package app.materialcalendar

import app.materialcalendar.data.Clock
import app.materialcalendar.data.DAY_MINUTES
import app.materialcalendar.data.Draft
import app.materialcalendar.data.Entry
import app.materialcalendar.data.Repeat
import app.materialcalendar.data.Source
import app.materialcalendar.data.describeRule
import app.materialcalendar.data.durationMillis
import app.materialcalendar.data.matchUntil
import app.materialcalendar.data.on
import app.materialcalendar.data.reminder
import app.materialcalendar.data.reminderChoices
import app.materialcalendar.data.taskGroups
import app.materialcalendar.data.utcMillis
import app.materialcalendar.data.utcStamp
import app.materialcalendar.reminder.reminded
import app.materialcalendar.ui.cardHeight
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

val TODAY: LocalDate = LocalDate.of(2026, 12, 29)
private val calendar = Source(1, "Work", 0, "me", tasks = false, writable = true)
private val list = calendar.copy(tasks = true)

fun event(title: String, day: LocalDate, start: Int, end: Int, allDay: Boolean = false) = Entry(1, 1, null, calendar, title, day, start, end, allDay)
fun task(title: String, day: LocalDate?, doneOn: LocalDate? = null) = Entry(1, 1, null, list, title, day, 0, DAY_MINUTES, true, doneOn = doneOn)

class DataTest {
    @Test fun `an event past midnight is on both days`() {
        val eve = listOf(event("Eve", TODAY, 21 * 60, 26 * 60))
        assertEquals(21 * 60 to DAY_MINUTES, eve.on(TODAY, TODAY).single().let { it.start to it.end })
        assertEquals(0 to 120, eve.on(TODAY.plusDays(1), TODAY).single().let { it.start to it.end })
        assertTrue(eve.on(TODAY.plusDays(2), TODAY).isEmpty())
    }

    @Test fun `an event that ends at midnight is not on the next day`() {
        val late = listOf(event("Late", TODAY, 23 * 60, 24 * 60), event("Off", TODAY, 0, DAY_MINUTES, true))
        assertEquals(2, late.on(TODAY, TODAY).size)
        assertTrue(late.on(TODAY.plusDays(1), TODAY).isEmpty())
    }

    @Test fun `an open task moves with today and a done one stays`() {
        val yesterday = TODAY.minusDays(1)
        val open = listOf(task("Open", yesterday))
        assertTrue(open.on(yesterday, TODAY).isEmpty())
        assertTrue(open.on(TODAY, TODAY).single().late)
        val done = listOf(task("Done", yesterday.minusDays(3), yesterday))
        assertEquals(1, done.on(yesterday, TODAY).size)
        assertTrue(done.on(TODAY, TODAY).isEmpty())
    }

    @Test fun `tasks are grouped`() {
        val groups = listOf(task("a", TODAY), task("b", TODAY.minusDays(1)), task("c", null), task("d", TODAY.plusDays(2)), task("e", TODAY, TODAY)).taskGroups(TODAY)
        assertEquals(listOf("Late", "Today", "Next", "No day set", "Done"), groups.map { it.name })
        assertTrue(groups.all { it.slots.size == 1 })
    }

    @Test fun `an all-day event of more days says which day`() {
        val trip = event("Trip", TODAY, 0, 3 * DAY_MINUTES, true)
        val day = TODAY.plusDays(1)
        assertEquals("All day, day 2 of 3", Clock(true).meta(listOf(trip).on(day, TODAY).single(), day))
    }

    @Test fun `rules are recognised`() {
        assertEquals(Repeat.Weekly, Repeat.of("FREQ=WEEKLY;BYDAY=TU;WKST=MO", TODAY))
        assertEquals(Repeat.Custom, Repeat.of("FREQ=WEEKLY;BYDAY=WE", TODAY))
        assertEquals(Repeat.Weekdays, Repeat.of("FREQ=WEEKLY;BYDAY=FR,MO,TU,WE,TH", TODAY))
        assertEquals(Repeat.Monthly, Repeat.of("FREQ=MONTHLY;BYMONTHDAY=29", TODAY))
        assertEquals(Repeat.Custom, Repeat.of("FREQ=DAILY;UNTIL=20270101", TODAY))
        assertEquals("Every 2 weeks on Monday and Thursday, 5 times", describeRule("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,TH;COUNT=5", TODAY))
        assertEquals("Every day, until Fri 1 Jan 2027", describeRule("FREQ=DAILY;UNTIL=20270101T000000Z", TODAY))
    }

    @Test fun `an unknown rule survives an edit`() {
        val rule = "FREQ=WEEKLY;INTERVAL=2;UNTIL=20270301T120000Z"
        val draft = Draft(id = 1, start = TODAY.atTime(9, 0), rule = rule, repeat = Repeat.Custom).let { it.copy(original = it) }
        assertEquals(rule, draft.copy(title = "x").ruleToSave())
        assertEquals("FREQ=WEEKLY;INTERVAL=2;UNTIL=20270301", draft.copy(allDay = true).ruleToSave())
        assertNull(draft.copy(repeat = Repeat.Never).ruleToSave())
        assertEquals("FREQ=DAILY;UNTIL=20270301T235959Z", matchUntil("FREQ=DAILY;UNTIL=20270301", false))
    }

    @Test fun `a weekly rule follows the start`() {
        val draft = Draft(id = 1, start = TODAY.atTime(9, 0), rule = "FREQ=WEEKLY;BYDAY=TU", repeat = Repeat.Weekly).let { it.copy(original = it) }
        assertEquals("FREQ=WEEKLY;BYDAY=TU", draft.ruleToSave())
        assertEquals("FREQ=WEEKLY", draft.withStartDay(TODAY.plusDays(1)).ruleToSave())
    }

    @Test fun `moving the start keeps the length`() {
        val moved = Draft(start = TODAY.atTime(23, 0)).withStartDay(TODAY.plusDays(3))
        assertEquals(TODAY.plusDays(4).atStartOfDay(), moved.end)
        assertTrue(moved.copy(end = TODAY.atTime(9, 0)).endsBeforeStart)
        assertFalse(moved.endsBeforeStart)
    }

    @Test fun `weekdays start on a weekday`() {
        val saturday = LocalDate.of(2027, 1, 2)
        assertEquals(LocalDate.of(2027, 1, 4), Draft(start = saturday.atTime(9, 0), repeat = Repeat.Weekdays).settled().start.toLocalDate())
    }

    @Test fun `durations are read`() {
        assertEquals(3_600_000, durationMillis("P3600S", false))
        assertEquals(5_400_000, durationMillis("PT1H30M", false))
        assertEquals(2 * 86_400_000L, durationMillis("P2D", true))
        assertEquals(7 * 86_400_000L, durationMillis("P1W", true))
        assertEquals(86_400_000, durationMillis(null, true))
    }

    @Test fun `an event is over from the minute it ends`() {
        val slot = listOf(event("Call", TODAY, 600, 630)).on(TODAY, TODAY).single()
        assertFalse(slot.over(629))
        assertTrue(slot.over(630))
    }

    @Test fun `all-day events and open tasks are never over`() {
        assertFalse(listOf(event("Trip", TODAY, 0, DAY_MINUTES, allDay = true)).on(TODAY, TODAY).single().over(DAY_MINUTES))
        val timed = task("Pay", TODAY).copy(start = 540, end = 540, allDay = false)
        assertFalse(listOf(timed).on(TODAY, TODAY).single().over(600))
        assertTrue(listOf(timed.copy(doneOn = TODAY)).on(TODAY, TODAY).single().over(600))
    }

    @Test fun `longer events have taller cards, within limits`() {
        assertEquals(listOf(48f, 48f, 60f, 84f, 180f, 180f), listOf(0, 30, 60, 120, 360, DAY_MINUTES).map(::cardHeight))
    }

    @Test fun `reminders are described`() {
        val clock = Clock(true)
        assertEquals(
            listOf("At the start", "10 min before", "1 hour 30 min before", "2 days before", "5 min after the start"),
            listOf(0, 10, 90, 2 * DAY_MINUTES, -5).map { clock.reminder(it, false) },
        )
        assertEquals(
            listOf("On the day, 09:00", "On the day, 00:00", "The day before, 18:00", "The day before, 00:00", "A week before, 09:00", "1 day after, 09:00"),
            listOf(-540, 0, 360, DAY_MINUTES, 7 * DAY_MINUTES - 540, -DAY_MINUTES - 540).map { clock.reminder(it, true) },
        )
    }

    @Test fun `an unusual reminder stays on offer`() {
        val draft = Draft(id = 1, start = TODAY.atTime(9, 0), reminders = setOf(45)).let { it.copy(original = it) }
        assertTrue(45 in reminderChoices(draft.copy(reminders = emptySet())))
        assertFalse(45 in reminderChoices(draft.withAllDay(true)))
    }

    @Test fun `reminders follow the all-day switch and come back`() {
        val draft = Draft(id = 1, start = TODAY.atTime(9, 0), reminders = setOf(45)).let { it.copy(original = it) }
        assertEquals(setOf(-540), draft.withAllDay(true).reminders)
        assertEquals(setOf(45), draft.withAllDay(true).withAllDay(false).reminders)
        assertTrue(Draft(start = TODAY.atTime(9, 0)).withAllDay(true).reminders.isEmpty())
    }

    @Test fun `a notification says when and where`() {
        val call = event("Call", TODAY, 600, 630).copy(place = "Room 4\nSecond floor")
        assertEquals("10:00 – 10:30, Room 4", Clock(true).reminded(call, TODAY))
        assertEquals("Tomorrow, 10:00 – 10:30, Room 4", Clock(true).reminded(call, TODAY.minusDays(1)))
        assertEquals("Today", Clock(true).reminded(event("Off", TODAY, 0, DAY_MINUTES, true), TODAY))
    }

    @Test fun `an excluded occurrence is written in UTC`() {
        assertEquals("20261229T000000Z", utcStamp(TODAY.utcMillis()))
        assertEquals("20261229T183000Z", utcStamp(TODAY.utcMillis() + (18 * 60 + 30) * 60_000L))
    }
}
