package com.sapuseven.untis.calendar

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Notifies listeners when a user profile is deleted.
 * Decouples UserRepository from CalendarSyncManager to avoid circular dependencies.
 */
@Singleton
class ProfileDeletionNotifier @Inject constructor() {
	private val listeners = mutableListOf<(Long) -> Unit>()

	fun register(listener: (Long) -> Unit) {
		listeners.add(listener)
	}

	fun notify(userId: Long) {
		listeners.forEach { it(userId) }
	}
}
