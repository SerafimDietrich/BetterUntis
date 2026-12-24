package com.sapuseven.untis.calendar

import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.data.database.entities.UserWithData
import com.sapuseven.untis.data.repository.ElementNameResolver
import com.sapuseven.untis.models.PeriodItem.Companion.ELEMENT_NAME_UNKNOWN

/**
 * Resolves element names from a specific user's master data.
 * Lightweight alternative to [MasterDataRepository] for arbitrary users.
 */
class UserWithDataNameResolver(
	private val userData: UserWithData,
) : ElementNameResolver {

	override fun getShortName(id: Long, type: ElementType?, default: String): String {
		return when (type) {
			ElementType.CLASS -> userData.klassen.find { it.id == id }?.name
			ElementType.TEACHER -> userData.teachers.find { it.id == id }?.name
			ElementType.SUBJECT -> userData.subjects.find { it.id == id }?.name
			ElementType.ROOM -> userData.rooms.find { it.id == id }?.name
			else -> null
		} ?: default
	}

	override fun getLongName(id: Long, type: ElementType, default: String): String {
		return when (type) {
			ElementType.CLASS -> userData.klassen.find { it.id == id }?.longName
			ElementType.TEACHER -> userData.teachers.find { it.id == id }?.let { "${it.firstName} ${it.lastName}" }
			ElementType.SUBJECT -> userData.subjects.find { it.id == id }?.longName
			ElementType.ROOM -> userData.rooms.find { it.id == id }?.longName
			else -> null
		} ?: default
	}
}
