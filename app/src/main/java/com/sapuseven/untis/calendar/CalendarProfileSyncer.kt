package com.sapuseven.untis.calendar

import android.accounts.Account
import android.content.ContentProviderClient
import android.content.Context
import android.util.Log
import com.sapuseven.untis.R
import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.api.model.untis.timetable.Period
import com.sapuseven.untis.api.model.untis.timetable.PeriodElement
import com.sapuseven.untis.data.database.entities.User
import com.sapuseven.untis.data.database.entities.UserWithData
import com.sapuseven.untis.data.repository.TimetableRepository
import com.sapuseven.untis.data.settings.model.CalendarSyncTimeRange
import com.sapuseven.untis.data.settings.model.UserSettings
import com.sapuseven.untis.mappers.PeriodMerger
import com.sapuseven.untis.ui.preferences.toPeriodElement
import crocodile8.universal_cache.FromCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CalendarProfileSyncer @Inject constructor(
	@ApplicationContext private val context: Context,
	private val timetableRepository: TimetableRepository,
) {
	private val writer = CalendarContractWriter(context)

	companion object {
		private const val TAG = "CalendarProfileSyncer"
		private const val FETCH_TIMEOUT_MS = 15_000L
		private val CACHE_MAX_AGE_MS = TimeUnit.HOURS.toMillis(1)
	}

	suspend fun syncProfile(
		userWithData: UserWithData,
		userSettings: UserSettings,
		account: Account,
		provider: ContentProviderClient,
	) {
		val user = userWithData.user
		val nameResolver = UserWithDataNameResolver(userWithData)
		val mapper = CalendarEventMapper(context, nameResolver)

		val (rangeStart, rangeEnd) = computeTimeRange(userSettings, userWithData)

		val desiredCalendars = buildDesiredCalendars(user, userSettings, userWithData)

		val existingCalendars = writer.getCalendars(provider, account)
		val desiredKeys = desiredCalendars.map { it.key }.toSet()
		existingCalendars.forEach { existing ->
			if (existing.calendarKey !in desiredKeys) {
				writer.deleteCalendar(provider, account, existing.id)
			}
		}

		supervisorScope {
			desiredCalendars.map { desired ->
				async {
					val calendar = ensureCalendar(provider, account, desired) ?: return@async
					when (desired.type) {
						CalendarType.HOLIDAYS -> syncHolidays(
							user, userWithData, mapper, provider, account, calendar.id, desired, rangeStart, rangeEnd
						)
						CalendarType.PERSONAL, CalendarType.BOOKMARK -> syncCalendarEvents(
							user, userWithData, mapper, provider, account,
							calendar.id, desired, rangeStart, rangeEnd
						)
					}
				}
			}.awaitAll()
		}
	}

	private enum class CalendarType { PERSONAL, BOOKMARK, HOLIDAYS }

	private data class DesiredCalendar(
		val key: String,
		val element: PeriodElement?,
		val displayName: String,
		val color: Int,
		val type: CalendarType,
	)

	private fun buildDesiredCalendars(
		user: User,
		userSettings: UserSettings,
		userWithData: UserWithData,
	): List<DesiredCalendar> {
		val result = mutableListOf<DesiredCalendar>()

		val personalElement = userSettings.timetablePersonalTimetable?.toPeriodElement()
			?: user.userData.getPeriodElement()

		if (personalElement != null) {
			result.add(DesiredCalendar(
				key = CalendarEventMapper.buildCalendarKey(user.id, personalElement.id, personalElement.type),
				element = personalElement,
				displayName = resolveElementShortName(userWithData, personalElement),
				color = userSettings.calendarSyncPersonalColor.takeIf { it != 0 }
					?: resolveDefaultColor(userWithData, personalElement),
				type = CalendarType.PERSONAL,
			))
		}

		val bookmarkConfigs = userSettings.calendarSyncBookmarksList.associateBy { it.element }
		userSettings.bookmarksList.forEach { bookmark ->
			val element = bookmark.toPeriodElement() ?: return@forEach
			val config = bookmarkConfigs[bookmark]
			val enabled = config?.enabled ?: true
			if (enabled) {
				result.add(DesiredCalendar(
					key = CalendarEventMapper.buildCalendarKey(user.id, element.id, element.type),
					element = element,
					displayName = resolveElementShortName(userWithData, element),
					color = config?.color?.takeIf { it != 0 }
						?: resolveDefaultColor(userWithData, element),
					type = CalendarType.BOOKMARK,
				))
			}
		}

		result.add(DesiredCalendar(
			key = "${user.id}_holidays",
			element = null,
			displayName = context.getString(R.string.calendar_sync_holidays_calendar),
			color = CalendarSyncDefaults.HOLIDAYS_COLOR,
			type = CalendarType.HOLIDAYS,
		))

		return result
	}

	private fun ensureCalendar(
		provider: ContentProviderClient,
		account: Account,
		desired: DesiredCalendar,
	): CalendarContractWriter.CalendarInfo? {
		val existing = writer.findCalendarByKey(provider, account, desired.key)
		if (existing != null) {
			writer.updateCalendar(provider, account, existing.id, desired.displayName, desired.color)
			return existing
		}
		val id = writer.createCalendar(provider, account, desired.displayName, desired.color, desired.key)
		return id?.let { writer.getCalendars(provider, account).firstOrNull { cal -> cal.id == it } }
	}

	private fun syncHolidays(
		user: User,
		userWithData: UserWithData,
		mapper: CalendarEventMapper,
		provider: ContentProviderClient,
		account: Account,
		calendarId: Long,
		desired: DesiredCalendar,
		rangeStart: LocalDate,
		rangeEnd: LocalDate,
	) {
		val holidayEvents = userWithData.holidays.mapNotNull { holiday ->
			mapper.mapHolidayToEvent(holiday, user.id, desired.key)
		}.filter { event ->
			!event.startTime.toLocalDate().isBefore(rangeStart)
				&& !event.startTime.toLocalDate().isAfter(rangeEnd)
		}

		writer.syncEvents(
			provider, account, calendarId,
			rangeStart.atStartOfDay(),
			rangeEnd.atStartOfDay().plusDays(1),
			holidayEvents
		)
	}

	private suspend fun syncCalendarEvents(
		user: User,
		userWithData: UserWithData,
		mapper: CalendarEventMapper,
		provider: ContentProviderClient,
		account: Account,
		calendarId: Long,
		desired: DesiredCalendar,
		rangeStart: LocalDate,
		rangeEnd: LocalDate,
	) {
		val element = desired.element ?: return

		val originalPeriods = fetchTimetable(user, element, rangeStart, rangeEnd, CACHE_MAX_AGE_MS)
			?: fetchTimetable(user, element, rangeStart, rangeEnd, Long.MAX_VALUE)
			?: return

		val mergedPeriods = PeriodMerger.mergePeriods(originalPeriods, user.timeGrid.days)

		val events = mapper.mapPeriodsToEvents(
			mergedPeriods = mergedPeriods,
			profileId = user.id,
			calendarKey = desired.key,
		)

		writer.syncEvents(
			provider, account, calendarId,
			rangeStart.atStartOfDay(),
			rangeEnd.atStartOfDay().plusDays(1),
			events
		)
	}

	private suspend fun fetchTimetable(
		user: User,
		element: PeriodElement,
		rangeStart: LocalDate,
		rangeEnd: LocalDate,
		maxAge: Long,
	): List<Period>? {
		return try {
			withTimeoutOrNull(FETCH_TIMEOUT_MS) {
				timetableRepository.timetableSource(user, notifyOnUpdate = false).get(
					params = TimetableRepository.TimetableParams(
						elementId = element.id,
						elementType = element.type,
						startDate = rangeStart,
						endDate = rangeEnd,
					),
					fromCache = FromCache.IF_HAVE,
					maxAge = maxAge,
					additionalKey = user.id,
				).first()
			} ?: run {
				Log.w(TAG, "Timetable fetch timed out for element ${element.id}")
				null
			}
		} catch (e: Exception) {
			Log.e(TAG, "Failed to fetch timetable for element ${element.id}", e)
			null
		}
	}

	private fun computeTimeRange(
		userSettings: UserSettings,
		userWithData: UserWithData,
	): Pair<LocalDate, LocalDate> {
		val today = LocalDate.now()
		val weekStart = today.with(DayOfWeek.MONDAY)
		return when (userSettings.calendarSyncTimeRange) {
			CalendarSyncTimeRange.CALENDAR_SYNC_RANGE_1_WEEK -> weekStart to weekStart.plusWeeks(1)
			CalendarSyncTimeRange.CALENDAR_SYNC_RANGE_2_WEEKS -> weekStart to weekStart.plusWeeks(2)
			CalendarSyncTimeRange.CALENDAR_SYNC_RANGE_4_WEEKS -> weekStart to weekStart.plusWeeks(4)
			CalendarSyncTimeRange.CALENDAR_SYNC_RANGE_8_WEEKS -> weekStart to weekStart.plusWeeks(8)
			CalendarSyncTimeRange.CALENDAR_SYNC_RANGE_SCHOOL_YEAR -> {
				val currentSchoolYear = userWithData.schoolYears
					.filter { !today.isBefore(it.startDate) && !today.isAfter(it.endDate) }
					.maxByOrNull { it.startDate }
				if (currentSchoolYear != null) {
					currentSchoolYear.startDate to currentSchoolYear.endDate
				} else {
					today.withDayOfYear(1) to today.withDayOfYear(1).plusYears(1).minusDays(1)
				}
			}
			else -> weekStart to weekStart.plusWeeks(4)
		}
	}

	private fun resolveElementShortName(userWithData: UserWithData, element: PeriodElement): String {
		return when (element.type) {
			ElementType.CLASS -> userWithData.klassen.find { it.id == element.id }?.name
			ElementType.TEACHER -> userWithData.teachers.find { it.id == element.id }?.name
			ElementType.SUBJECT -> userWithData.subjects.find { it.id == element.id }?.name
			ElementType.ROOM -> userWithData.rooms.find { it.id == element.id }?.name
			else -> null
		} ?: element.id.toString()
	}

	private fun resolveDefaultColor(userWithData: UserWithData, element: PeriodElement): Int {
		return when (element.type) {
			ElementType.SUBJECT -> userWithData.subjects.find { it.id == element.id }?.backColor
				?.removePrefix("#")?.toLongOrNull(16)?.toInt()
			else -> null
		} ?: CalendarSyncDefaults.DEFAULT_COLOR
	}
}
