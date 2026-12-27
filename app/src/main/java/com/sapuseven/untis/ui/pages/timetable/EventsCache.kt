package com.sapuseven.untis.ui.pages.timetable

import java.time.LocalDate

class EventsCache<T>(
	private val maxSize: Int = 10,
	private val ttlMillis: Long = 5 * 60 * 1000L,
	private val clock: () -> Long = System::currentTimeMillis,
) {
	private val map = LinkedHashMap<LocalDate, Pair<T, Long>>(16, 0.75f, true)

	@Synchronized
	fun get(key: LocalDate): T? {
		val entry = map[key] ?: return null
		if (clock() - entry.second > ttlMillis) {
			map.remove(key)
			return null
		}
		return entry.first
	}

	@Synchronized
	fun put(key: LocalDate, value: T) {
		map.put(key, value to clock())
		while (map.size > maxSize) {
			val eldest = map.keys.first()
			map.remove(eldest)
		}
	}

	@Synchronized
	fun contains(key: LocalDate): Boolean = get(key) != null

	@Synchronized
	fun asMap(): Map<LocalDate, T> {
		val now = clock()
		return map.filter { now - it.value.second <= ttlMillis }.mapValues { it.value.first }
	}

	@Synchronized
	fun clear() = map.clear()

	@Synchronized
	fun size(): Int = map.size
}
