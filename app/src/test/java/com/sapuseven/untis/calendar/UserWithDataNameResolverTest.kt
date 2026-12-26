package com.sapuseven.untis.calendar

import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.data.database.entities.KlasseEntity
import com.sapuseven.untis.data.database.entities.RoomEntity
import com.sapuseven.untis.data.database.entities.SubjectEntity
import com.sapuseven.untis.data.database.entities.TeacherEntity
import com.sapuseven.untis.data.database.entities.User
import com.sapuseven.untis.data.database.entities.UserData
import com.sapuseven.untis.data.database.entities.UserWithData
import com.sapuseven.untis.api.model.untis.masterdata.timegrid.TimeGrid
import org.hamcrest.CoreMatchers.`is`
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Before
import org.junit.Test

class UserWithDataNameResolverTest {

	private lateinit var resolver: UserWithDataNameResolver

	@Before
	fun setup() {
		val userData = UserWithData(
			user = User(
				id = 1L,
				apiHost = "example.com",
				timeGrid = TimeGrid(days = emptyList()),
				masterDataTimestamp = 0L,
				userData = UserData(
					elemId = 1L,
					elemType = null,
					displayName = "Test",
					schoolName = "Test School",
					departmentId = 0L,
				),
			),
			absenceReasons = emptyList(),
			departments = emptyList(),
			duties = emptyList(),
			eventReasons = emptyList(),
			eventReasonGroups = emptyList(),
			excuseStatuses = emptyList(),
			holidays = emptyList(),
			klassen = listOf(
				KlasseEntity(id = 10L, name = "10A", longName = "Class 10A"),
			),
			rooms = listOf(
				RoomEntity(id = 20L, name = "A101", longName = "Room A101"),
			),
			subjects = listOf(
				SubjectEntity(id = 30L, name = "MATH", longName = "Mathematics"),
			),
			teachers = listOf(
				TeacherEntity(id = 40L, name = "SM", firstName = "John", lastName = "Smith"),
			),
			teachingMethods = emptyList(),
			schoolYears = emptyList(),
		)
		resolver = UserWithDataNameResolver(userData)
	}

	@Test
	fun getShortName_existingClass_returnsName() {
		assertThat(resolver.getShortName(10L, ElementType.CLASS), `is`("10A"))
	}

	@Test
	fun getShortName_existingTeacher_returnsName() {
		assertThat(resolver.getShortName(40L, ElementType.TEACHER), `is`("SM"))
	}

	@Test
	fun getShortName_existingSubject_returnsName() {
		assertThat(resolver.getShortName(30L, ElementType.SUBJECT), `is`("MATH"))
	}

	@Test
	fun getShortName_existingRoom_returnsName() {
		assertThat(resolver.getShortName(20L, ElementType.ROOM), `is`("A101"))
	}

	@Test
	fun getShortName_unknownId_returnsDefault() {
		assertThat(resolver.getShortName(999L, ElementType.SUBJECT, "?"), `is`("?"))
	}

	@Test
	fun getShortName_nullType_returnsDefault() {
		assertThat(resolver.getShortName(30L, null, "?"), `is`("?"))
	}

	@Test
	fun getLongName_existingClass_returnsLongName() {
		assertThat(resolver.getLongName(10L, ElementType.CLASS), `is`("Class 10A"))
	}

	@Test
	fun getLongName_existingTeacher_returnsFirstLastName() {
		assertThat(resolver.getLongName(40L, ElementType.TEACHER), `is`("John Smith"))
	}

	@Test
	fun getLongName_existingSubject_returnsLongName() {
		assertThat(resolver.getLongName(30L, ElementType.SUBJECT), `is`("Mathematics"))
	}

	@Test
	fun getLongName_existingRoom_returnsLongName() {
		assertThat(resolver.getLongName(20L, ElementType.ROOM), `is`("Room A101"))
	}

	@Test
	fun getLongName_unknownId_returnsDefault() {
		assertThat(resolver.getLongName(999L, ElementType.SUBJECT, "?"), `is`("?"))
	}
}
