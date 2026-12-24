package com.sapuseven.untis.calendar

import android.content.Context
import com.sapuseven.untis.R
import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.api.model.untis.enumeration.PeriodState
import com.sapuseven.untis.api.model.untis.timetable.Period
import com.sapuseven.untis.data.database.entities.HolidayEntity
import com.sapuseven.untis.data.repository.MasterDataRepository
import com.sapuseven.untis.models.PeriodItem
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Maps Untis timetable periods and holidays to [CalendarEventData] objects.
 * Follows the exact title/description/location rules from the feature spec.
 */
class CalendarEventMapper(
	private val context: Context,
	private val masterDataRepository: MasterDataRepository,
) {
	companion object {
		private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

		fun buildStableKey(profileId: Long, calendarKey: String, startTime: LocalDateTime, endTime: LocalDateTime): String =
			"${profileId}_${calendarKey}_${startTime.toLocalDate()}_${startTime.toLocalTime()}_${endTime.toLocalTime()}"

		fun buildCalendarKey(profileId: Long, elementId: Long, elementType: ElementType): String =
			"${profileId}_${elementType.id}_${elementId}"
	}

	/**
	 * Maps a list of (already merged) periods to calendar events.
	 *
	 * @param mergedPeriods The periods after merging (as shown in the timetable view)
	 * @param originalPeriods The periods before merging, used to list original time segments
	 * @param profileId The Untis profile (user) ID
	 * @param calendarKey The calendar identifier for the timetable element
	 */
	fun mapPeriodsToEvents(
		mergedPeriods: List<Period>,
		originalPeriods: List<Period>,
		profileId: Long,
		calendarKey: String,
	): List<CalendarEventData> {
		return mergedPeriods.map { merged ->
			val periodItem = PeriodItem(masterDataRepository, merged)
			val originalSegments = findOriginalSegments(merged, originalPeriods)

			mapSinglePeriodToEvent(periodItem, originalSegments, profileId, calendarKey)
		}
	}

	/** Maps a holiday to an all-day calendar event. */
	fun mapHolidayToEvent(
		holiday: HolidayEntity,
		profileId: Long,
		calendarKey: String,
	): CalendarEventData? {
		val startDate = holiday.startDate ?: return null
		val endDate = holiday.endDate ?: startDate

		val startDateTime = startDate.atStartOfDay()
		// CalendarContract all-day events use an exclusive end date
		val endDateTime = endDate.plusDays(1).atStartOfDay()

		return CalendarEventData(
			stableKey = buildStableKey(profileId, calendarKey, startDateTime, endDateTime),
			calendarKey = calendarKey,
			title = holiday.longName.ifBlank { holiday.name },
			description = "",
			location = "",
			startTime = startDateTime,
			endTime = endDateTime,
			allDay = true,
		)
	}

	private fun mapSinglePeriodToEvent(
		periodItem: PeriodItem,
		originalSegments: List<Period>,
		profileId: Long,
		calendarKey: String,
	): CalendarEventData {
		val period = periodItem.originalPeriod

		val title = buildTitle(periodItem)
		val location = buildLocation(periodItem)
		val description = buildDescription(periodItem, originalSegments)

		return CalendarEventData(
			stableKey = buildStableKey(profileId, calendarKey, period.startDateTime, period.endDateTime),
			calendarKey = calendarKey,
			title = title,
			description = description,
			location = location,
			startTime = period.startDateTime,
			endTime = period.endDateTime,
			allDay = false,
		)
	}

	private fun buildTitle(periodItem: PeriodItem): String {
		val period = periodItem.originalPeriod
		val prefix = when {
			periodItem.isCancelled() -> context.getString(R.string.calendar_sync_event_cancelled_prefix)
			periodItem.isExam() -> context.getString(R.string.calendar_sync_event_exam_prefix)
			else -> ""
		}

		val subjectShort = periodItem.getShort(ElementType.SUBJECT)
		val teacherShort = periodItem.getShort(ElementType.TEACHER)

		return if (teacherShort.isNotBlank() && teacherShort != PeriodItem.ELEMENT_NAME_UNKNOWN) {
			"$prefix$subjectShort - $teacherShort"
		} else {
			"$prefix$subjectShort"
		}
	}

	private fun buildLocation(periodItem: PeriodItem): String {
		return periodItem.getShort(ElementType.ROOM)
	}

	private fun buildDescription(periodItem: PeriodItem, originalSegments: List<Period>): String {
		val period = periodItem.originalPeriod
		val lines = mutableListOf<String>()

		// Teacher long name(s)
		val teacherLong = periodItem.getLong(ElementType.TEACHER)
		if (teacherLong.isNotBlank() && teacherLong != PeriodItem.ELEMENT_NAME_UNKNOWN) {
			lines.add(context.getString(R.string.calendar_sync_event_teacher, teacherLong))
		}

		// Class long name(s)
		val classLong = periodItem.getLong(ElementType.CLASS)
		if (classLong.isNotBlank() && classLong != PeriodItem.ELEMENT_NAME_UNKNOWN) {
			lines.add(context.getString(R.string.calendar_sync_event_class, classLong))
		}

		// Original time segments for merged lessons
		if (originalSegments.size > 1) {
			originalSegments.forEach { segment ->
				lines.add("${segment.startDateTime.toLocalTime().format(TIME_FORMATTER)} - ${segment.endDateTime.toLocalTime().format(TIME_FORMATTER)}")
			}
		}

		// Status
		when {
			periodItem.isCancelled() -> lines.add(context.getString(R.string.calendar_sync_event_status_cancelled))
			periodItem.isExam() -> lines.add(context.getString(R.string.calendar_sync_event_status_exam))
		}

		// Untis info/message text
		val info = period.text.info
		if (info.isNotBlank()) {
			lines.add(info)
		}

		return lines.joinToString("\n")
	}

	/**
	 * Finds the original (unmerged) periods that were merged into the given merged period.
	 * A original period belongs to a merged period if it is on the same day, its time range
	 * falls within the merged period's range, and it equals the merged period ignoring time.
	 */
	private fun findOriginalSegments(merged: Period, originals: List<Period>): List<Period> {
		return originals.filter { original ->
			val sameDay = original.startDateTime.toLocalDate() == merged.startDateTime.toLocalDate()
			val withinRange = !original.startDateTime.isBefore(merged.startDateTime)
					&& !original.endDateTime.isAfter(merged.endDateTime)
			val equalsIgnoringTime = original.equalsIgnoreTime(merged)
			sameDay && withinRange && equalsIgnoringTime
		}.sortedBy { it.startDateTime }
	}
}
