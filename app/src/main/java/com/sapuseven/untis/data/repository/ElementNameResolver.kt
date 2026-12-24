package com.sapuseven.untis.data.repository

import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.models.PeriodItem.Companion.ELEMENT_NAME_UNKNOWN

/**
 * Resolves short and long names for Untis master data elements.
 * Implemented by [MasterDataRepository] (active user) and by simple
 * UserWithData-backed resolvers (arbitrary users, e.g. calendar sync).
 */
interface ElementNameResolver {
	fun getShortName(id: Long, type: ElementType?, default: String = ELEMENT_NAME_UNKNOWN): String
	fun getLongName(id: Long, type: ElementType, default: String = ELEMENT_NAME_UNKNOWN): String
}
