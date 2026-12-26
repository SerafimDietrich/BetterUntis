package com.sapuseven.untis.calendar

import android.content.Context
import com.sapuseven.untis.R
import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.api.model.untis.enumeration.PeriodState
import com.sapuseven.untis.api.model.untis.timetable.Period
import com.sapuseven.untis.api.model.untis.timetable.PeriodElement
import com.sapuseven.untis.api.model.untis.timetable.PeriodText
import com.sapuseven.untis.api.model.untis.classreg.HomeWork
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
		`when`(context.getString(R.string.calendar_sync_event_info, "Room change")).thenReturn("Info: Room change")
		`when`(context.getString(R.string.calendar_sync_event_subject, "Mathematics")).thenReturn("Subject: Mathematics")
		`when`(context.getString(R.string.calendar_sync_event_room, "Room A101")).thenReturn("Room: Room A101")
		`when`(context.getString(R.string.calendar_sync_event_lesson, "Algebra")).thenReturn("Lesson: Algebra")
		`when`(context.getString(R.string.calendar_sync_event_substitution, "SUB")).thenReturn("Substitution: SUB")
		`when`(context.getString(R.string.calendar_sync_event_homework, "Math homework")).thenReturn("Homework: Math homework")
		`when`(context.getString(R.string.homeworks_due_time_format)).thenReturn("yyyy-MM-dd")
		`when`(context.getString(R.string.homeworks_due_time, "2024-01-20")).thenReturn("due 2024-01-20")
		`when`(context.getString(R.string.all_lesson_online)).thenReturn("Taking place online")

		// Stub master data names
		`when`(masterDataRepository.getShortName(1L, ElementType.SUBJECT)).thenReturn("MATH")
		`when`(masterDataRepository.getShortName(2L, ElementType.TEACHER)).thenReturn("SM")
		`when`(masterDataRepository.getShortName(5L, ElementType.TEACHER)).thenReturn("JJ")
		`when`(masterDataRepository.getShortName(3L, ElementType.ROOM)).thenReturn("A101")
		`when`(masterDataRepository.getShortName(4L, ElementType.CLASS)).thenReturn("10A")
		`when`(masterDataRepository.getLongName(1L, ElementType.SUBJECT)).thenReturn("Mathematics")
		`when`(masterDataRepository.getLongName(2L, ElementType.TEACHER)).thenReturn("Teacher Long")
		`when`(masterDataRepository.getLongName(5L, ElementType.TEACHER)).thenReturn("Teacher Long")
		`when`(masterDataRepository.getLongName(3L, ElementType.ROOM)).thenReturn("Room A101")
		`when`(masterDataRepository.getLongName(4L, ElementType.CLASS)).thenReturn("Class 10A")
		`when`(context.getString(R.string.calendar_sync_event_teacher, "Teacher Long, Teacher Long")).thenReturn("Teacher: Teacher Long, Teacher Long")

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
		val events = mapper.mapPeriodsToEvents(listOf(period), 1L, "cal1")

		assertThat(events[0].title, `is`("MATH - SM"))
	}

	@Test
	fun title_cancelledLesson_hasPrefix() {
		val period = createPeriod(states = listOf(PeriodState.CANCELLED))
		val events = mapper.mapPeriodsToEvents(listOf(period), 1L, "cal1")

		assertThat(events[0].title, `is`("[Cancelled] MATH - SM"))
	}

	@Test
	fun title_exam_hasPrefix() {
		val period = createPeriod(states = listOf(PeriodState.EXAM))
		val events = mapper.mapPeriodsToEvents(listOf(period), 1L, "cal1")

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
		val events = mapper.mapPeriodsToEvents(listOf(period), 1L, "cal1")

		assertThat(events[0].title, `is`("MATH"))
	}

	@Test
	fun location_roomShortName() {
		val period = createPeriod()
		val events = mapper.mapPeriodsToEvents(listOf(period), 1L, "cal1")

		assertThat(events[0].location, `is`("A101"))
	}

	@Test
	fun description_containsTeacherAndClass() {
		val period = createPeriod()
		val events = mapper.mapPeriodsToEvents(listOf(period), 1L, "cal1")

		val description = events[0].description
		assertThat(description.contains("Teacher: Teacher Long"), `is`(true))
		assertThat(description.contains("Class: Class 10A"), `is`(true))
	}

	@Test
	fun description_containsInfoText() {
		val period = createPeriod(info = "Room change")
		val events = mapper.mapPeriodsToEvents(listOf(period), 1L, "cal1")

		assertThat(events[0].description.contains("Room change"), `is`(true))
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
	fun stableKey_containsProfileCalendarAndElement() {
		val key = CalendarEventMapper.buildStableKey(1L, "cal1", 42L)

		assertThat(key, `is`("1_cal1_42"))
	}

	@Test
	fun calendarKey_buildsCorrectly() {
		val key = CalendarEventMapper.buildCalendarKey(1L, 100L, ElementType.CLASS)

		assertThat(key, `is`("1_1_100"))
	}

	@Test
	fun description_onlinePeriodWithLink_containsOnlineInfoAndLink() {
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
			isOnlinePeriod = true,
			onlinePeriodLink = "https://meet.example.com/abc",
		)
		val events = mapper.mapPeriodsToEvents(listOf(period), 1L, "cal1")

		assertThat(events[0].description.contains("Taking place online"), `is`(true))
		assertThat(events[0].description.contains("https://meet.example.com/abc"), `is`(true))
	}

	@Test
	fun description_onlinePeriodWithoutLink_containsOnlineInfoOnly() {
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
			isOnlinePeriod = true,
			onlinePeriodLink = null,
		)
		val events = mapper.mapPeriodsToEvents(listOf(period), 1L, "cal1")

		assertThat(events[0].description.contains("Taking place online"), `is`(true))
	}

	@Test
	fun description_homework_containsHomeworkAndDueDate() {
		val homeWork = HomeWork(
			id = 1L,
			lessonId = 100L,
			startDate = LocalDate.of(2024, 1, 15),
			endDate = LocalDate.of(2024, 1, 20),
			text = "Math homework",
			completed = false,
			attachments = emptyList(),
		)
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
			homeWorks = listOf(homeWork),
		)
		val events = mapper.mapPeriodsToEvents(listOf(period), 1L, "cal1")

		assertThat(events[0].description.contains("Homework: Math homework"), `is`(true))
		assertThat(events[0].description.contains("due 2024-01-20"), `is`(true))
	}

	@Test
	fun title_multipleTeachers_joinsWithComma() {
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
			elements = listOf(
				PeriodElement(ElementType.SUBJECT, 1L),
				PeriodElement(ElementType.TEACHER, 2L),
				PeriodElement(ElementType.TEACHER, 5L),
			),
			`is` = listOf(PeriodState.REGULAR),
			homeWorks = null,
		)
		val events = mapper.mapPeriodsToEvents(listOf(period), 1L, "cal1")

		assertThat(events[0].title.contains("SM"), `is`(true))
		assertThat(events[0].title.contains("JJ"), `is`(true))
	}

	@Test
	fun holiday_nullStartDate_returnsNull() {
		val holiday = HolidayEntity(
			id = 1L,
			userId = 1L,
			name = "Christmas",
			longName = "Christmas Holidays",
			startDate = null,
			endDate = LocalDate.of(2024, 12, 26),
		)

		val event = mapper.mapHolidayToEvent(holiday, 1L, "cal1")

		assertThat(event == null, `is`(true))
	}

	@Test
	fun holiday_blankLongName_usesName() {
		val holiday = HolidayEntity(
			id = 1L,
			userId = 1L,
			name = "Christmas",
			longName = "",
			startDate = LocalDate.of(2024, 12, 24),
			endDate = LocalDate.of(2024, 12, 26),
		)

		val event = mapper.mapHolidayToEvent(holiday, 1L, "cal1")

		assertThat(event!!.title, `is`("Christmas"))
	}

	@Test
	fun holiday_nullEndDate_usesStartDate() {
		val holiday = HolidayEntity(
			id = 1L,
			userId = 1L,
			name = "Christmas",
			longName = "Christmas Holidays",
			startDate = LocalDate.of(2024, 12, 24),
			endDate = null,
		)

		val event = mapper.mapHolidayToEvent(holiday, 1L, "cal1")

		assertThat(event!!.startTime, `is`(LocalDate.of(2024, 12, 24).atStartOfDay()))
		assertThat(event.endTime, `is`(LocalDate.of(2024, 12, 25).atStartOfDay()))
	}
}
