package com.sapuseven.untis.calendar

import android.content.Context
import com.sapuseven.untis.R
import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.api.model.untis.enumeration.PeriodState
import com.sapuseven.untis.api.model.untis.timetable.Period
import com.sapuseven.untis.api.model.untis.timetable.PeriodElement
import com.sapuseven.untis.api.model.untis.timetable.PeriodText
import com.sapuseven.untis.data.database.entities.HolidayEntity
import com.sapuseven.untis.data.repository.MasterDataRepository
import org.hamcrest.CoreMatchers.`is`
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import java.time.LocalDate
import java.time.LocalDateTime

class CalendarEventMapperTest {

	private lateinit var context: Context
	private lateinit var masterDataRepository: MasterDataRepository
	private lateinit var mapper: CalendarEventMapper

	@Before
	fun setup() {
		context = mock(Context::class.java)
		masterDataRepository = mock(MasterDataRepository::class.java)

		// Stub string resources
		`when`(context.getString(R.string.calendar_sync_event_cancelled_prefix)).thenReturn("[Cancelled] ")
		`when`(context.getString(R.string.calendar_sync_event_exam_prefix)).thenReturn("[Exam] ")
		`when`(context.getString(R.string.calendar_sync_event_teacher, "Teacher Long")).thenReturn("Teacher: Teacher Long")
		`when`(context.getString(R.string.calendar_sync_event_class, "Class 10A")).thenReturn("Class: Class 10A")
		`when`(context.getString(R.string.calendar_sync_event_status_cancelled)).thenReturn("Cancelled")
		`when`(context.getString(R.string.calendar_sync_event_status_exam)).thenReturn("Exam")

		// Stub master data names
		`when`(masterDataRepository.getShortName(1L, ElementType.SUBJECT)).thenReturn("MATH")
		`when`(masterDataRepository.getShortName(2L, ElementType.TEACHER)).thenReturn("SM")
		`when`(masterDataRepository.getShortName(3L, ElementType.ROOM)).thenReturn("A101")
		`when`(masterDataRepository.getShortName(4L, ElementType.CLASS)).thenReturn("10A")
		`when`(masterDataRepository.getLongName(2L, ElementType.TEACHER)).thenReturn("Teacher Long")
		`when`(masterDataRepository.getLongName(4L, ElementType.CLASS)).thenReturn("Class 10A")

		mapper = CalendarEventMapper(context, masterDataRepository)
	}

	private fun createPeriod(
		id: Long = 1L,
		start: LocalDateTime = LocalDateTime.of(2024, 1, 15, 8, 0),
		end: LocalDateTime = LocalDateTime.of(2024, 1, 15, 8, 45),
		states: List<PeriodState> = listOf(PeriodState.REGULAR),
		info: String = "",
	): Period {
		return Period(
			id = id,
			lessonId = 100L,
			startDateTime = start,
			endDateTime = end,
			foreColor = "#000000",
			backColor = "#FFFFFF",
			innerForeColor = "#000000",
			innerBackColor = "#FFFFFF",
			text = PeriodText(lesson = "", substitution = "", info = info),
			elements = listOf(
				PeriodElement(ElementType.SUBJECT, 1L),
				PeriodElement(ElementType.TEACHER, 2L),
				PeriodElement(ElementType.ROOM, 3L),
				PeriodElement(ElementType.CLASS, 4L),
			),
			`is` = states,
			homeWorks = null,
		)
	}

	@Test
	fun title_regularLesson_noPrefix() {
		val period = createPeriod()
		val events = mapper.mapPeriodsToEvents(listOf(period), listOf(period), 1L, "cal1")

		assertThat(events[0].title, `is`("MATH - SM"))
	}

	@Test
	fun title_cancelledLesson_hasPrefix() {
		val period = createPeriod(states = listOf(PeriodState.CANCELLED))
		val events = mapper.mapPeriodsToEvents(listOf(period), listOf(period), 1L, "cal1")

		assertThat(events[0].title, `is`("[Cancelled] MATH - SM"))
	}

	@Test
	fun title_exam_hasPrefix() {
		val period = createPeriod(states = listOf(PeriodState.EXAM))
		val events = mapper.mapPeriodsToEvents(listOf(period), listOf(period), 1L, "cal1")

		assertThat(events[0].title, `is`("[Exam] MATH - SM"))
	}

	@Test
	fun title_noTeacher_omitsTeacherPart() {
		val period = Period(
			id = 1L,
			lessonId = 100L,
			startDateTime = LocalDateTime.of(2024, 1, 15, 8, 0),
			endDateTime = LocalDateTime.of(2024, 1, 15, 8, 45),
			foreColor = "#000000",
			backColor = "#FFFFFF",
			innerForeColor = "#000000",
			innerBackColor = "#FFFFFF",
			text = PeriodText(lesson = "", substitution = "", info = ""),
			elements = listOf(PeriodElement(ElementType.SUBJECT, 1L)),
			`is` = listOf(PeriodState.REGULAR),
			homeWorks = null,
		)
		val events = mapper.mapPeriodsToEvents(listOf(period), listOf(period), 1L, "cal1")

		assertThat(events[0].title, `is`("MATH"))
	}

	@Test
	fun location_roomShortName() {
		val period = createPeriod()
		val events = mapper.mapPeriodsToEvents(listOf(period), listOf(period), 1L, "cal1")

		assertThat(events[0].location, `is`("A101"))
	}

	@Test
	fun description_containsTeacherAndClass() {
		val period = createPeriod()
		val events = mapper.mapPeriodsToEvents(listOf(period), listOf(period), 1L, "cal1")

		val description = events[0].description
		assertThat(description.contains("Teacher: Teacher Long"), `is`(true))
		assertThat(description.contains("Class: Class 10A"), `is`(true))
	}

	@Test
	fun description_cancelled_hasStatus() {
		val period = createPeriod(states = listOf(PeriodState.CANCELLED))
		val events = mapper.mapPeriodsToEvents(listOf(period), listOf(period), 1L, "cal1")

		assertThat(events[0].description.contains("Cancelled"), `is`(true))
	}

	@Test
	fun description_exam_hasStatus() {
		val period = createPeriod(states = listOf(PeriodState.EXAM))
		val events = mapper.mapPeriodsToEvents(listOf(period), listOf(period), 1L, "cal1")

		assertThat(events[0].description.contains("Exam"), `is`(true))
	}

	@Test
	fun description_containsInfoText() {
		val period = createPeriod(info = "Room change")
		val events = mapper.mapPeriodsToEvents(listOf(period), listOf(period), 1L, "cal1")

		assertThat(events[0].description.contains("Room change"), `is`(true))
	}

	@Test
	fun mergedPeriod_descriptionListsOriginalSegments() {
		val original1 = createPeriod(
			id = 1L,
			start = LocalDateTime.of(2024, 1, 15, 8, 0),
			end = LocalDateTime.of(2024, 1, 15, 8, 45),
		)
		val original2 = createPeriod(
			id = 2L,
			start = LocalDateTime.of(2024, 1, 15, 8, 45),
			end = LocalDateTime.of(2024, 1, 15, 9, 30),
		)
		// Simulate a merged period spanning both
		val merged = createPeriod(
			id = 1L,
			start = LocalDateTime.of(2024, 1, 15, 8, 0),
			end = LocalDateTime.of(2024, 1, 15, 9, 30),
		)

		val events = mapper.mapPeriodsToEvents(listOf(merged), listOf(original1, original2), 1L, "cal1")

		val description = events[0].description
		assertThat(description.contains("08:00 - 08:45"), `is`(true))
		assertThat(description.contains("08:45 - 09:30"), `is`(true))
	}

	@Test
	fun holiday_allDayEvent() {
		val holiday = HolidayEntity(
			id = 1L,
			userId = 1L,
			name = "Christmas",
			longName = "Christmas Holidays",
			startDate = LocalDate.of(2024, 12, 24),
			endDate = LocalDate.of(2024, 12, 26),
		)

		val event = mapper.mapHolidayToEvent(holiday, 1L, "cal1")

		assertThat(event!!.allDay, `is`(true))
		assertThat(event.title, `is`("Christmas Holidays"))
		assertThat(event.startTime, `is`(LocalDate.of(2024, 12, 24).atStartOfDay()))
		// Exclusive end date: day after endDate
		assertThat(event.endTime, `is`(LocalDate.of(2024, 12, 27).atStartOfDay()))
	}

	@Test
	fun stableKey_containsProfileElementAndTime() {
		val key = CalendarEventMapper.buildStableKey(
			1L, "cal1",
			LocalDateTime.of(2024, 1, 15, 8, 0),
			LocalDateTime.of(2024, 1, 15, 8, 45),
		)

		assertThat(key.contains("1"), `is`(true))
		assertThat(key.contains("cal1"), `is`(true))
		assertThat(key.contains("2024-01-15"), `is`(true))
	}

	@Test
	fun calendarKey_buildsCorrectly() {
		val key = CalendarEventMapper.buildCalendarKey(1L, 100L, ElementType.CLASS)

		assertThat(key, `is`("1_1_100"))
	}
}
