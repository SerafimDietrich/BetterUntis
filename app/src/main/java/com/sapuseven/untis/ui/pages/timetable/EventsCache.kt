package com.sapuseven.untis.ui.pages.timetable

import java.time.LocalDate

class EventsCache<T>(
	private val maxSize: Int = 10,
	private val ttlMillis: Long = 5 * 60 * 1000L,
	private val clock: () -> Long = System::currentTimeMillis,
) {
	private data class Entry<T>(val value: T, val timestamp: Long)

	private val map = LinkedHashMap<LocalDate, Entry<T>>(accessOrder = true)

	@Synchronized
	fun get(key: LocalDate): T? {
		val entry = map[key] ?: return null
		if (clock() - entry.timestamp > ttlMillis) {
			map.remove(key)
			return null
		}
		return entry.value
	}

	@Synchronized
	fun put(key: LocalDate, value: T) {
		map.put(key, Entry(value, clock()))
		while (map.size > maxSize) {
			val eldest = map.keys.first()
			map.remove(eldest)
		}
	}

	@Synchronized
	fun contains(key: LocalDate): Boolean = get(key) != null

	@Synchronized
	fun asMap(): Map<LocalDate, T> = map.mapValues { it.value.value }

	@Synchronized
	fun clear() = map.clear()

	@Synchronized
	fun size(): Int = map.size
}
