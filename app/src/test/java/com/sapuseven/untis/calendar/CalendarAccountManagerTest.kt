package com.sapuseven.untis.calendar

import com.sapuseven.untis.data.settings.model.CalendarSyncInterval
import org.hamcrest.CoreMatchers.`is`
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test

class CalendarAccountManagerTest {

	@Test
	fun toMinutes_15min_returns15() {
		assertThat(CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_15.toMinutes(), `is`(15))
	}

	@Test
	fun toMinutes_30min_returns30() {
		assertThat(CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_30.toMinutes(), `is`(30))
	}

	@Test
	fun toMinutes_60min_returns60() {
		assertThat(CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_60.toMinutes(), `is`(60))
	}

	@Test
	fun toMinutes_4hours_returns240() {
		assertThat(CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_240.toMinutes(), `is`(240))
	}

	@Test
	fun toMinutes_unknown_fallsBackTo60() {
		// UNRECOGNIZED or any other value falls back to 60
		assertThat(CalendarSyncInterval.UNRECOGNIZED.toMinutes(), `is`(60))
	}
}
