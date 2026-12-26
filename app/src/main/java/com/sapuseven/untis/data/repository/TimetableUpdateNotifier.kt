package com.sapuseven.untis.data.repository

import com.sapuseven.untis.data.database.entities.User
import javax.inject.Inject
import javax.inject.Singleton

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
