package com.sapuseven.untis.calendar

import android.accounts.Account
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentProviderClient
import android.content.ContentResolver
import android.content.Context
import android.content.SyncResult
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sapuseven.untis.R
import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.api.model.untis.timetable.Period
import com.sapuseven.untis.api.model.untis.timetable.PeriodElement
import com.sapuseven.untis.data.database.entities.User
import com.sapuseven.untis.data.database.entities.UserDao
import com.sapuseven.untis.data.database.entities.UserWithData
import com.sapuseven.untis.data.repository.TimetableRepository
import com.sapuseven.untis.data.repository.UserSettingsRepository
import com.sapuseven.untis.data.settings.model.CalendarSyncInterval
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
import java.io.IOException
import java.time.DayOfWeek
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * All calendar/event writes must go through a ContentProviderClient from the
 * sync adapter. Direct ContentResolver writes are rejected by CalendarContract
 * ("Only sync adapters may write to account_name"). The app triggers syncs via
 * ContentResolver.requestSync(); the sync adapter performs writes.
 */
@Singleton
class CalendarSyncManager @Inject constructor(
	@ApplicationContext private val context: Context,
	private val userDao: UserDao,
	private val userSettingsRepository: UserSettingsRepository,
	private val timetableRepository: TimetableRepository,
) {
	private val writer = CalendarContractWriter(context)
	private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

	companion object {
		private const val TAG = "CalendarSyncManager"
		private const val MAX_CONSECUTIVE_FAILURES = 3
		private const val CHANNEL_ID_CALENDAR_SYNC_ERROR = "notifications.calendar_sync_error"
		private const val PREFS_NAME = "calendar_sync_state"
		private const val PREF_FAILURE_COUNT_PREFIX = "failures_"
		private const val FETCH_TIMEOUT_MS = 15_000L
		private const val CACHE_MAX_AGE_MS = 60 * 60 * 1000L
	}

	private fun failureCount(profileId: Long): Int = prefs.getInt(PREF_FAILURE_COUNT_PREFIX + profileId, 0)

	private fun recordFailure(profileId: Long): Int {
		val count = failureCount(profileId) + 1
		prefs.edit().putInt(PREF_FAILURE_COUNT_PREFIX + profileId, count).apply()
		return count
	}

	private fun clearFailureCount(profileId: Long) {
		prefs.edit().remove(PREF_FAILURE_COUNT_PREFIX + profileId).apply()
	}

	suspend fun performSync(account: Account, result: SyncResult, provider: ContentProviderClient) {
		if (!CalendarPermissions.hasPermissions(context)) {
			Log.w(TAG, "Calendar permissions not granted, skipping sync")
			result.stats.numSkippedEntries = 1
			return
		}

		val profileId = writer.getProfileId(account) ?: run {
			Log.w(TAG, "Account ${account.name} has no profileId, skipping")
			return
		}

		try {
			val userWithData = userDao.getByIdWithData(profileId) ?: run {
				Log.w(TAG, "Profile $profileId not found, deleting account")
				writer.deleteAccount(account)
				clearFailureCount(profileId)
				return
			}

			val userSettings = userSettingsRepository.getSettings(profileId).first()

			if (!userSettings.calendarSyncEnabled) {
				writer.deleteAccount(account)
				clearFailureCount(profileId)
				return
			}

			syncProfile(userWithData.user, userWithData, userSettings, account, provider)
			clearFailureCount(profileId)
			result.stats.numUpdates = 1
		} catch (e: Exception) {
			Log.e(TAG, "Sync failed for account ${account.name}", e)
			if (e is IOException) result.stats.numIoExceptions = 1

			val count = recordFailure(profileId)
			if (count >= MAX_CONSECUTIVE_FAILURES) {
				showFailureNotification(profileId, account.name)
			}
		}
	}

	private suspend fun syncProfile(
		user: User,
		userWithData: UserWithData,
		userSettings: UserSettings,
		account: Account,
		provider: ContentProviderClient,
	) {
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

	suspend fun ensureAccountForProfile(user: User): Account? {
		if (!CalendarPermissions.hasPermissions(context)) {
			Log.w(TAG, "Calendar permissions not granted, cannot create account for profile ${user.id}")
			return null
		}
		val existing = writer.getAllAccounts().firstOrNull { writer.getProfileId(it) == user.id }
		return existing ?: writer.createAccount(user.id, user.getDisplayedName(context))
	}

	fun deleteAccountForProfile(profileId: Long) {
		writer.getAllAccounts().firstOrNull { writer.getProfileId(it) == profileId }?.let {
			writer.deleteAccount(it)
		}
	}

	fun requestSync(userId: Long) {
		val account = writer.getAllAccounts().firstOrNull { writer.getProfileId(it) == userId } ?: run {
			Log.w(TAG, "requestSync: no account found for profile $userId")
			return
		}
		ContentResolver.requestSync(
			account,
			CalendarContractWriter.AUTHORITY,
			Bundle()
		)
	}

	suspend fun onSettingsChanged(userId: Long) {
		val userWithData = userDao.getByIdWithData(userId) ?: run {
			Log.w(TAG, "onSettingsChanged: user $userId not found")
			return
		}
		val userSettings = userSettingsRepository.getSettings(userId).first()

		if (userSettings.calendarSyncEnabled) {
			val account = ensureAccountForProfile(userWithData.user) ?: run {
				Log.w(TAG, "onSettingsChanged: could not ensure account")
				return
			}
			val intervalMinutes = when (userSettings.calendarSyncInterval) {
				CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_15 -> 15
				CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_30 -> 30
				CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_60 -> 60
				CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_240 -> 240
				else -> 60
			}
			schedulePeriodicSync(account, intervalMinutes)
			requestSync(userId)
		} else {
			deleteAccountForProfile(userId)
		}
	}

	fun schedulePeriodicSync(account: Account, intervalMinutes: Int) {
		val intervalMillis = intervalMinutes * 60 * 1000L
		ContentResolver.setSyncAutomatically(account, CalendarContractWriter.AUTHORITY, true)
		ContentResolver.addPeriodicSync(
			account,
			CalendarContractWriter.AUTHORITY,
			Bundle(),
			intervalMillis
		)
	}

	private fun showFailureNotification(profileId: Long, accountName: String) {
		ensureNotificationChannel()

		val profileName = accountName.removePrefix(CalendarContractWriter.ACCOUNT_NAME_PREFIX)
		val builder = NotificationCompat.Builder(context, CHANNEL_ID_CALENDAR_SYNC_ERROR)
			.setContentTitle(context.getString(R.string.calendar_sync_notification_title))
			.setContentText(context.getString(R.string.calendar_sync_notification_text, profileName))
			.setSmallIcon(R.drawable.notification_error)
			.setAutoCancel(true)
			.setCategory(NotificationCompat.CATEGORY_ERROR)
			.setPriority(NotificationCompat.PRIORITY_LOW)

		NotificationManagerCompat.from(context).notify(profileId.toInt(), builder.build())
	}

	private fun ensureNotificationChannel() {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
			val channel = NotificationChannel(
				CHANNEL_ID_CALENDAR_SYNC_ERROR,
				context.getString(R.string.notifications_channel_backgrounderrors),
				NotificationManager.IMPORTANCE_LOW
			).apply {
				description = context.getString(R.string.notifications_channel_backgrounderrors_desc)
			}
			notificationManager.createNotificationChannel(channel)
		}
	}
}
