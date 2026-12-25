package com.sapuseven.untis.calendar

import java.time.LocalDateTime

data class CalendarEventData(
	val stableKey: String,
	val calendarKey: String,
	val title: String,
	val description: String,
	val location: String,
	val startTime: LocalDateTime,
	val endTime: LocalDateTime,
	val allDay: Boolean = false,
)
