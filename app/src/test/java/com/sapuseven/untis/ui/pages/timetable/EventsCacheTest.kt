package com.sapuseven.untis.ui.pages.timetable

import org.hamcrest.CoreMatchers.`is`
import org.hamcrest.CoreMatchers.nullValue
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test
import java.time.LocalDate

class EventsCacheTest {

	private val date1 = LocalDate.of(2024, 1, 15)
	private val date2 = LocalDate.of(2024, 1, 22)
	private val date3 = LocalDate.of(2024, 1, 29)

	@Test
	fun get_existingKey_returnsValue() {
		val cache = EventsCache<String>()
		cache.put(date1, "week1")

		assertThat(cache.get(date1), `is`("week1"))
	}

	@Test
	fun get_missingKey_returnsNull() {
		val cache = EventsCache<String>()

		assertThat(cache.get(date1), nullValue())
	}

	@Test
	fun get_expiredEntry_returnsNullAndRemoves() {
		var currentTime = 1000L
		val cache = EventsCache<String>(
			ttlMillis = 500L,
			clock = { currentTime }
		)
		cache.put(date1, "week1")

		currentTime += 600L // exceed TTL

		assertThat(cache.get(date1), nullValue())
		assertThat(cache.size(), `is`(0))
	}

	@Test
	fun put_beyondMaxSize_evictsEldest() {
		val cache = EventsCache<String>(maxSize = 2)
		cache.put(date1, "week1")
		cache.put(date2, "week2")
		cache.put(date3, "week3")

		assertThat(cache.size(), `is`(2))
		assertThat(cache.get(date1), nullValue())
		assertThat(cache.get(date2), `is`("week2"))
		assertThat(cache.get(date3), `is`("week3"))
	}

	@Test
	fun get_updatesAccessOrder() {
		val cache = EventsCache<String>(maxSize = 2)
		cache.put(date1, "week1")
		cache.put(date2, "week2")
		cache.get(date1) // access date1, making date2 the eldest
		cache.put(date3, "week3")

		assertThat(cache.size(), `is`(2))
		assertThat(cache.get(date1), `is`("week1"))
		assertThat(cache.get(date2), nullValue())
		assertThat(cache.get(date3), `is`("week3"))
	}

	@Test
	fun contains_expiredEntry_returnsFalse() {
		var currentTime = 1000L
		val cache = EventsCache<String>(
			ttlMillis = 500L,
			clock = { currentTime }
		)
		cache.put(date1, "week1")

		currentTime += 600L

		assertThat(cache.contains(date1), `is`(false))
	}

	@Test
	fun asMap_returnsAllValidEntries() {
		var currentTime = 1000L
		val cache = EventsCache<String>(
			ttlMillis = 500L,
			clock = { currentTime }
		)
		cache.put(date1, "week1")
		cache.put(date2, "week2")

		currentTime += 600L // both expire

		assertThat(cache.asMap().size, `is`(0))
	}

	@Test
	fun clear_removesAllEntries() {
		val cache = EventsCache<String>()
		cache.put(date1, "week1")
		cache.put(date2, "week2")

		cache.clear()

		assertThat(cache.size(), `is`(0))
		assertThat(cache.get(date1), nullValue())
	}
}
