package com.sapuseven.untis.calendar

import android.content.Context
import com.sapuseven.untis.R
import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.api.model.untis.enumeration.PeriodState
import com.sapuseven.untis.api.model.untis.timetable.Period
import com.sapuseven.untis.data.database.entities.HolidayEntity
import com.sapuseven.untis.data.repository.ElementNameResolver
import com.sapuseven.untis.models.PeriodItem
import java.time.format.DateTimeFormatter

class CalendarEventMapper(
	private val context: Context,
	private val nameResolver: ElementNameResolver,
) {
	companion object {
		fun buildStableKey(profileId: Long, calendarKey: String, elementId: Long): String =
			"${profileId}_${calendarKey}_$elementId"

		fun buildCalendarKey(profileId: Long, elementId: Long, elementType: ElementType): String =
			"${profileId}_${elementType.id}_${elementId}"
	}

	fun mapPeriodsToEvents(
		mergedPeriods: List<Period>,
		profileId: Long,
		calendarKey: String,
	): List<CalendarEventData> {
		return mergedPeriods.map { merged ->
			mapSinglePeriodToEvent(PeriodItem(nameResolver, merged), profileId, calendarKey)
		}
	}

	fun mapHolidayToEvent(
		holiday: HolidayEntity,
		profileId: Long,
		calendarKey: String,
	): CalendarEventData? {
		val startDate = holiday.startDate ?: return null
		val endDate = holiday.endDate ?: startDate

		val startDateTime = startDate.atStartOfDay()
		val endDateTime = endDate.plusDays(1).atStartOfDay()

		return CalendarEventData(
			stableKey = buildStableKey(profileId, calendarKey, holiday.id),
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
		profileId: Long,
		calendarKey: String,
	): CalendarEventData {
		val period = periodItem.originalPeriod

		val title = buildTitle(periodItem)
		val location = buildLocation(periodItem)
		val description = buildDescription(periodItem)

		return CalendarEventData(
			stableKey = buildStableKey(profileId, calendarKey, period.id),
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

	private fun buildDescription(periodItem: PeriodItem): String {
		val period = periodItem.originalPeriod
		val lines = mutableListOf<String>()

		val subjectLong = periodItem.getLong(ElementType.SUBJECT)
		if (subjectLong.isNotBlank() && subjectLong != PeriodItem.ELEMENT_NAME_UNKNOWN) {
			lines.add(context.getString(R.string.calendar_sync_event_subject, subjectLong))
		}

		val roomLong = periodItem.getLong(ElementType.ROOM)
		if (roomLong.isNotBlank() && roomLong != PeriodItem.ELEMENT_NAME_UNKNOWN) {
			lines.add(context.getString(R.string.calendar_sync_event_room, roomLong))
		}

		val teacherLong = periodItem.getLong(ElementType.TEACHER)
		if (teacherLong.isNotBlank() && teacherLong != PeriodItem.ELEMENT_NAME_UNKNOWN) {
			lines.add(context.getString(R.string.calendar_sync_event_teacher, teacherLong))
		}

		val classLong = periodItem.getLong(ElementType.CLASS)
		if (classLong.isNotBlank() && classLong != PeriodItem.ELEMENT_NAME_UNKNOWN) {
			lines.add(context.getString(R.string.calendar_sync_event_class, classLong))
		}

		when {
			periodItem.isCancelled() -> lines.add(context.getString(R.string.calendar_sync_event_status_cancelled))
			periodItem.isExam() -> lines.add(context.getString(R.string.calendar_sync_event_status_exam))
		}

		period.text.lesson.takeIf { it.isNotBlank() }?.let {
			lines.add(context.getString(R.string.calendar_sync_event_lesson, it))
		}
		period.text.substitution.takeIf { it.isNotBlank() }?.let {
			lines.add(context.getString(R.string.calendar_sync_event_substitution, it))
		}
		period.text.info.takeIf { it.isNotBlank() }?.let {
			lines.add(context.getString(R.string.calendar_sync_event_info, it))
		}

		period.homeWorks?.forEach { homeWork ->
			homeWork.text.takeIf { it.isNotBlank() }?.let {
				lines.add(context.getString(R.string.calendar_sync_event_homework, it))
			}
			lines.add(
				context.getString(
					R.string.homeworks_due_time,
					homeWork.endDate.format(
						DateTimeFormatter.ofPattern(context.getString(R.string.homeworks_due_time_format))
					)
				)
			)
		}

		period.exam?.let { exam ->
			lines.add(
				context.getString(
					R.string.calendar_sync_event_exam,
					exam.name ?: context.getString(R.string.all_exam)
				)
			)
			exam.text?.takeIf { it.isNotBlank() }?.let {
				lines.add(context.getString(R.string.calendar_sync_event_info, it))
			}
		}

		if (period.isOnlinePeriod == true) {
			lines.add(context.getString(R.string.all_lesson_online))
			period.onlinePeriodLink?.takeIf { it.isNotBlank() }?.let { lines.add(it) }
		}

		return lines.joinToString("\n")
	}
}
