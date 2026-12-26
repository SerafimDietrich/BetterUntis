package com.sapuseven.untis.calendar

import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.data.database.entities.UserWithData
import com.sapuseven.untis.data.repository.ElementNameResolver
import com.sapuseven.untis.models.PeriodItem.Companion.ELEMENT_NAME_UNKNOWN

class UserWithDataNameResolver(
	userData: UserWithData,
) : ElementNameResolver {
	private val classes = userData.klassen.associateBy { it.id }
	private val teachers = userData.teachers.associateBy { it.id }
	private val subjects = userData.subjects.associateBy { it.id }
	private val rooms = userData.rooms.associateBy { it.id }

	override fun getShortName(id: Long, type: ElementType?, default: String): String {
		return when (type) {
			ElementType.CLASS -> classes[id]?.name
			ElementType.TEACHER -> teachers[id]?.name
			ElementType.SUBJECT -> subjects[id]?.name
			ElementType.ROOM -> rooms[id]?.name
			else -> null
		} ?: default
	}

	override fun getLongName(id: Long, type: ElementType, default: String): String {
		return when (type) {
			ElementType.CLASS -> classes[id]?.longName
			ElementType.TEACHER -> teachers[id]?.let { "${it.firstName} ${it.lastName}" }
			ElementType.SUBJECT -> subjects[id]?.longName
			ElementType.ROOM -> rooms[id]?.longName
			else -> null
		} ?: default
	}
}
