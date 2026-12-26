package com.sapuseven.untis.data.repository

import javax.inject.Inject
import javax.inject.Singleton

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
