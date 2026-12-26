package com.sapuseven.untis.mappers

import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.api.model.untis.enumeration.PeriodState
import com.sapuseven.untis.api.model.untis.masterdata.timegrid.Day
import com.sapuseven.untis.api.model.untis.masterdata.timegrid.Unit
import com.sapuseven.untis.api.model.untis.timetable.Period
import com.sapuseven.untis.api.model.untis.timetable.PeriodElement
import com.sapuseven.untis.api.model.untis.timetable.PeriodText
import org.hamcrest.CoreMatchers.`is`
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime

class PeriodMergerTest {

	private val mondayGrid = listOf(
		Day(
			day = DayOfWeek.MONDAY,
			units = listOf(
				Unit(label = "1", startTime = LocalTime.of(8, 0), endTime = LocalTime.of(8, 45)),
				Unit(label = "2", startTime = LocalTime.of(8, 50), endTime = LocalTime.of(9, 35)),
				Unit(label = "3", startTime = LocalTime.of(9, 40), endTime = LocalTime.of(10, 25)),
			)
		)
	)

	private fun createPeriod(
		id: Long = 1L,
		day: Int = 15, // 2024-01-15 is a Monday
		startHour: Int = 8,
		startMinute: Int = 0,
		endHour: Int = 8,
		endMinute: Int = 45,
		subjectId: Long = 1L,
		teacherId: Long = 2L,
		info: String = "",
	): Period {
		return Period(
			id = id,
			lessonId = 100L,
			startDateTime = LocalDateTime.of(2024, 1, day, startHour, startMinute),
			endDateTime = LocalDateTime.of(2024, 1, day, endHour, endMinute),
			foreColor = "#000000",
			backColor = "#FFFFFF",
			innerForeColor = "#000000",
			innerBackColor = "#FFFFFF",
			text = PeriodText(lesson = "", substitution = "", info = info),
			elements = listOf(
				PeriodElement(ElementType.SUBJECT, subjectId),
				PeriodElement(ElementType.TEACHER, teacherId),
			),
			`is` = listOf(PeriodState.REGULAR),
			homeWorks = null,
		)
	}

	@Test
	fun mergePeriods_consecutiveIdenticalPeriods_merges() {
		val p1 = createPeriod(id = 1L, startHour = 8, startMinute = 0, endHour = 8, endMinute = 45)
		val p2 = createPeriod(id = 2L, startHour = 8, startMinute = 50, endHour = 9, endMinute = 35)

		val result = PeriodMerger.mergePeriods(listOf(p1, p2), mondayGrid)

		assertThat(result.size, `is`(1))
		assertThat(result[0].startDateTime, `is`(LocalDateTime.of(2024, 1, 15, 8, 0)))
		assertThat(result[0].endDateTime, `is`(LocalDateTime.of(2024, 1, 15, 9, 35)))
	}

	@Test
	fun mergePeriods_threeConsecutiveIdenticalPeriods_mergesAll() {
		val p1 = createPeriod(id = 1L, startHour = 8, startMinute = 0, endHour = 8, endMinute = 45)
		val p2 = createPeriod(id = 2L, startHour = 8, startMinute = 50, endHour = 9, endMinute = 35)
		val p3 = createPeriod(id = 3L, startHour = 9, startMinute = 40, endHour = 10, endMinute = 25)

		val result = PeriodMerger.mergePeriods(listOf(p1, p2, p3), mondayGrid)

		assertThat(result.size, `is`(1))
		assertThat(result[0].startDateTime, `is`(LocalDateTime.of(2024, 1, 15, 8, 0)))
		assertThat(result[0].endDateTime, `is`(LocalDateTime.of(2024, 1, 15, 10, 25)))
	}

	@Test
	fun mergePeriods_differentSubjects_notMerged() {
		val p1 = createPeriod(id = 1L, startHour = 8, startMinute = 0, endHour = 8, endMinute = 45, subjectId = 1L)
		val p2 = createPeriod(id = 2L, startHour = 8, startMinute = 50, endHour = 9, endMinute = 35, subjectId = 2L)

		val result = PeriodMerger.mergePeriods(listOf(p1, p2), mondayGrid)

		assertThat(result.size, `is`(2))
	}

	@Test
	fun mergePeriods_differentInfo_notMerged() {
		val p1 = createPeriod(id = 1L, startHour = 8, startMinute = 0, endHour = 8, endMinute = 45, info = "Room A")
		val p2 = createPeriod(id = 2L, startHour = 8, startMinute = 50, endHour = 9, endMinute = 35, info = "Room B")

		val result = PeriodMerger.mergePeriods(listOf(p1, p2), mondayGrid)

		assertThat(result.size, `is`(2))
	}

	@Test
	fun mergePeriods_differentDays_notMerged() {
		val grid = listOf(
			Day(
				day = DayOfWeek.MONDAY,
				units = listOf(Unit(label = "1", startTime = LocalTime.of(8, 0), endTime = LocalTime.of(8, 45)))
			),
			Day(
				day = DayOfWeek.TUESDAY,
				units = listOf(Unit(label = "1", startTime = LocalTime.of(8, 0), endTime = LocalTime.of(8, 45)))
			),
		)
		// 2024-01-15 is Monday, 2024-01-16 is Tuesday
		val p1 = createPeriod(id = 1L, day = 15, startHour = 8, startMinute = 0, endHour = 8, endMinute = 45)
		val p2 = createPeriod(id = 2L, day = 16, startHour = 8, startMinute = 0, endHour = 8, endMinute = 45)

		val result = PeriodMerger.mergePeriods(listOf(p1, p2), grid)

		assertThat(result.size, `is`(2))
	}

	@Test
	fun mergePeriods_outsideTimeGrid_goesToLeftover() {
		// Period starts at 7:30 which doesn't match any unit start time
		val p1 = createPeriod(id = 1L, startHour = 7, startMinute = 30, endHour = 8, endMinute = 15)

		val result = PeriodMerger.mergePeriods(listOf(p1), mondayGrid)

		assertThat(result.size, `is`(1))
		assertThat(result[0].id, `is`(1L))
		assertThat(result[0].startDateTime, `is`(LocalDateTime.of(2024, 1, 15, 7, 30)))
	}

	@Test
	fun mergePeriods_singlePeriod_unchanged() {
		val p1 = createPeriod(id = 1L, startHour = 8, startMinute = 0, endHour = 8, endMinute = 45)

		val result = PeriodMerger.mergePeriods(listOf(p1), mondayGrid)

		assertThat(result.size, `is`(1))
		assertThat(result[0].id, `is`(1L))
		assertThat(result[0].endDateTime, `is`(LocalDateTime.of(2024, 1, 15, 8, 45)))
	}

	@Test
	fun mergePeriods_emptyInput_returnsEmpty() {
		val result = PeriodMerger.mergePeriods(emptyList(), mondayGrid)

		assertThat(result.size, `is`(0))
	}

	@Test
	fun mergePeriods_dayOutsideGrid_goesToLeftover() {
		// Grid only has Monday; period is on Tuesday
		val grid = listOf(
			Day(
				day = DayOfWeek.MONDAY,
				units = listOf(Unit(label = "1", startTime = LocalTime.of(8, 0), endTime = LocalTime.of(8, 45)))
			)
		)
		// 2024-01-16 is a Tuesday
		val p1 = createPeriod(id = 1L, day = 16, startHour = 8, startMinute = 0, endHour = 8, endMinute = 45)

		val result = PeriodMerger.mergePeriods(listOf(p1), grid)

		assertThat(result.size, `is`(1))
		assertThat(result[0].id, `is`(1L))
	}

	@Test
	fun mergePeriods_weekendPeriodWithWeekdayGrid_goesToLeftover() {
		// Weekday-only grid (Mon-Fri)
		val grid = listOf(
			Day(DayOfWeek.MONDAY, listOf(Unit("1", LocalTime.of(8, 0), LocalTime.of(8, 45)))),
			Day(DayOfWeek.TUESDAY, listOf(Unit("1", LocalTime.of(8, 0), LocalTime.of(8, 45)))),
			Day(DayOfWeek.WEDNESDAY, listOf(Unit("1", LocalTime.of(8, 0), LocalTime.of(8, 45)))),
			Day(DayOfWeek.THURSDAY, listOf(Unit("1", LocalTime.of(8, 0), LocalTime.of(8, 45)))),
			Day(DayOfWeek.FRIDAY, listOf(Unit("1", LocalTime.of(8, 0), LocalTime.of(8, 45)))),
		)
		// 2024-01-20 is a Saturday
		val p1 = createPeriod(id = 1L, day = 20, startHour = 8, startMinute = 0, endHour = 8, endMinute = 45)

		val result = PeriodMerger.mergePeriods(listOf(p1), grid)

		assertThat(result.size, `is`(1))
		assertThat(result[0].id, `is`(1L))
	}

	@Test
	fun mergePeriods_emptyGrid_allPeriodsGoToLeftover() {
		val p1 = createPeriod(id = 1L, startHour = 8, startMinute = 0, endHour = 8, endMinute = 45)

		val result = PeriodMerger.mergePeriods(listOf(p1), emptyList())

		assertThat(result.size, `is`(1))
		assertThat(result[0].id, `is`(1L))
	}

	@Test
	fun mergePeriods_nonConsecutiveNotMerged() {
		val p1 = createPeriod(id = 1L, startHour = 8, startMinute = 0, endHour = 8, endMinute = 45)
		val p2 = createPeriod(id = 2L, startHour = 9, startMinute = 40, endHour = 10, endMinute = 25)
		// Gap at unit 2 (8:50-9:35) — periods are not adjacent

		val result = PeriodMerger.mergePeriods(listOf(p1, p2), mondayGrid)

		assertThat(result.size, `is`(2))
	}
}
