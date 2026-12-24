package com.sapuseven.untis.calendar

import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.api.model.untis.timetable.PeriodElement
import com.sapuseven.untis.data.database.entities.UserWithData
import com.sapuseven.untis.data.repository.MasterDataRepository
import com.sapuseven.untis.models.PeriodItem.Companion.ELEMENT_NAME_UNKNOWN
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Adapts a [UserWithData] to the [MasterDataRepository] interface so that
 * [PeriodItem] and [CalendarEventMapper] can resolve names for arbitrary users.
 */
class UserMasterDataRepositoryAdapter(
	private val userData: UserWithData,
) : MasterDataRepository {

	override val user = userData.user
	override val userData: UserWithData? = userData

	override val allClasses: StateFlow<List<PeriodElement>> = MutableStateFlow(emptyList())
	override val allTeachers: StateFlow<List<PeriodElement>> = MutableStateFlow(emptyList())
	override val allSubjects: StateFlow<List<PeriodElement>> = MutableStateFlow(emptyList())
	override val allRooms: StateFlow<List<PeriodElement>> = MutableStateFlow(emptyList())

	override fun getShortName(id: Long, type: ElementType?, default: String): String {
		return when (type) {
			ElementType.CLASS -> userData.klassen.find { it.id == id }?.name
			ElementType.TEACHER -> userData.teachers.find { it.id == id }?.name
			ElementType.SUBJECT -> userData.subjects.find { it.id == id }?.name
			ElementType.ROOM -> userData.rooms.find { it.id == id }?.name
			else -> null
		} ?: default
	}

	override fun getShortName(periodElement: PeriodElement, default: String) =
		getShortName(periodElement.id, periodElement.type, default)

	override fun getLongName(id: Long, type: ElementType, default: String): String {
		return when (type) {
			ElementType.CLASS -> userData.klassen.find { it.id == id }?.longName
			ElementType.TEACHER -> userData.teachers.find { it.id == id }?.let { "${it.firstName} ${it.lastName}" }
			ElementType.SUBJECT -> userData.subjects.find { it.id == id }?.longName
			ElementType.ROOM -> userData.rooms.find { it.id == id }?.longName
			else -> null
		} ?: default
	}

	override fun getLongName(periodElement: PeriodElement, default: String) =
		getLongName(periodElement.id, periodElement.type, default)

	override fun isAllowed(id: Long, type: ElementType?): Boolean = true
	override fun isAllowed(periodElement: PeriodElement): Boolean = true
}
