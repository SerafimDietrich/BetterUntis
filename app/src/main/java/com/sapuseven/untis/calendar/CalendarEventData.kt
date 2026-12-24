package com.sapuseven.untis.calendar

import java.time.LocalDateTime

/**
 * Pure data class representing a single event to be synced to the Android calendar provider.
 * Contains everything needed to upsert the event without further lookups.
 */
data class CalendarEventData(
	/** Stable key: profile + timetable element + date + start/end time. Used for idempotent upserts. */
	val stableKey: String,
	/** Identifier of the calendar (timetable element) this event belongs to. */
	val calendarKey: String,
	val title: String,
	val description: String,
	val location: String,
	val startTime: LocalDateTime,
	val endTime: LocalDateTime,
	val allDay: Boolean = false,
)
