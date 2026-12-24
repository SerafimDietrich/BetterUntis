package com.sapuseven.untis.calendar

import com.sapuseven.untis.data.database.entities.User
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Notifies listeners when timetable data has been updated from the server.
 * Decouples the TimetableRepository from the CalendarSyncManager to avoid
 * circular dependencies.
 */
@Singleton
class TimetableUpdateNotifier @Inject constructor() {
	private val listeners = mutableListOf<(User) -> Unit>()

	fun register(listener: (User) -> Unit) {
		listeners.add(listener)
	}

	fun notify(user: User) {
		listeners.forEach { it(user) }
	}
}
