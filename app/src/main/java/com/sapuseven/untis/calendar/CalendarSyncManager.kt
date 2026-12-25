package com.sapuseven.untis.calendar

import android.accounts.Account
import android.content.ContentProviderClient
import android.content.Context
import android.content.SyncResult
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sapuseven.untis.R
import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.api.model.untis.timetable.PeriodElement
import com.sapuseven.untis.data.database.entities.User
import com.sapuseven.untis.data.database.entities.UserDao
import com.sapuseven.untis.data.database.entities.UserWithData
import com.sapuseven.untis.data.repository.TimetableRepository
import com.sapuseven.untis.data.repository.UserSettingsRepository
import com.sapuseven.untis.data.settings.model.CalendarSyncTimeRange
import com.sapuseven.untis.data.settings.model.UserSettings
import com.sapuseven.untis.mappers.PeriodMerger
import com.sapuseven.untis.ui.preferences.toPeriodElement
import crocodile8.universal_cache.FromCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrates calendar synchronization for all BetterUntis profiles.
 *
 * ALL calendar/event writes MUST go through a ContentProviderClient obtained
 * from the sync adapter. Direct ContentResolver writes are rejected by the
 * CalendarContract provider ("Only sync adapters may write to account_name").
 *
 * The app triggers syncs via ContentResolver.requestSync(); the sync adapter
 * receives a ContentProviderClient and performs all writes through it.
 */
@Singleton
class CalendarSyncManager @Inject constructor(
	@ApplicationContext private val context: Context,
	private val userDao: UserDao,
	private val userSettingsRepository: UserSettingsRepository,
	private val timetableRepository: TimetableRepository,
) {
	private val writer = CalendarContractWriter(context)

	/** Tracks consecutive sync failures per profile. Reset on success. */
	private val failureCounts = ConcurrentHashMap<Long, Int>()

	companion object {
		private const val TAG = "CalendarSyncManager"
		private const val MAX_CONSECUTIVE_FAILURES = 3
		private const val CHANNEL_ID_CALENDAR_SYNC_ERROR = "notifications.calendar_sync_error"
	}

	/**
	 * Entry point called by [CalendarSyncAdapter]. Syncs a single account (profile).
	 * All writes go through the provided [provider] (sync adapter context).
	 */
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
				failureCounts.remove(profileId)
				return
			}

			val userSettings = userSettingsRepository.getSettings(profileId).first()

			if (!userSettings.calendarSyncEnabled) {
				Log.d(TAG, "Calendar sync disabled for profile $profileId, deleting account")
				writer.deleteAccount(account)
				failureCounts.remove(profileId)
				return
			}

			syncProfile(userWithData.user, userWithData, userSettings, account, provider)
			failureCounts.remove(profileId) // Reset on success
			result.stats.numUpdates = 1
		} catch (e: Exception) {
			Log.e(TAG, "Sync failed for account ${account.name}", e)
			result.stats.numIoExceptions = 1

			val count = failureCounts.merge(profileId, 1, Int::plus) ?: 1
			if (count >= MAX_CONSECUTIVE_FAILURES) {
				showFailureNotification(profileId, account.name)
			}
		}
	}

	/**
	 * Full sync of a single profile. All writes go through [provider].
	 */
	private suspend fun syncProfile(
		user: User,
		userWithData: UserWithData,
		userSettings: UserSettings,
		account: Account,
		provider: ContentProviderClient,
	) {
		Log.d(TAG, "syncProfile: user=${user.id} account=${account.name}")
		val nameResolver = UserWithDataNameResolver(userWithData)
		val mapper = CalendarEventMapper(context, nameResolver)

		val (rangeStart, rangeEnd) = computeTimeRange(userSettings, userWithData)
		Log.d(TAG, "syncProfile: range=$rangeStart to $rangeEnd")

		val desiredCalendars = buildDesiredCalendars(user, userSettings, userWithData)
		Log.d(TAG, "syncProfile: desired calendars=${desiredCalendars.map { "${it.displayName}(${it.key})" }}")

		// Reconcile calendars: delete stale ones (matched by stable calendar key)
		val existingCalendars = writer.getCalendars(provider, account)
		Log.d(TAG, "syncProfile: existing calendars=${existingCalendars.map { "${it.name}[key=${it.calendarKey}]" }}")
		val desiredKeys = desiredCalendars.map { it.key }.toSet()
		existingCalendars.forEach { existing ->
			if (existing.calendarKey !in desiredKeys) {
				Log.d(TAG, "syncProfile: deleting stale calendar ${existing.name} (key=${existing.calendarKey})")
				writer.deleteCalendar(provider, existing.id)
			}
		}

		// For each desired calendar, ensure it exists and sync its events
		desiredCalendars.forEach { desired ->
			val calendar = ensureCalendar(provider, account, desired)
			if (calendar != null) {
				when (desired.type) {
					CalendarType.HOLIDAYS -> syncHolidays(
						user, userWithData, mapper, provider, calendar.id, desired, rangeStart, rangeEnd
					)
					CalendarType.PERSONAL, CalendarType.FAVORITE -> syncCalendarEvents(
						user, userWithData, mapper, provider,
						calendar.id, desired, rangeStart, rangeEnd
					)
				}
			}
		}
	}

	private enum class CalendarType { PERSONAL, FAVORITE, HOLIDAYS }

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
		val profileShortName = user.getDisplayedName(context)

		val personalElement = userSettings.timetablePersonalTimetable?.toPeriodElement()
			?: user.userData.getPeriodElement()

		if (personalElement != null) {
			val elementLongName = resolveElementLongName(userWithData, personalElement)
			result.add(DesiredCalendar(
				key = CalendarEventMapper.buildCalendarKey(user.id, personalElement.id, personalElement.type),
				element = personalElement,
				displayName = context.getString(R.string.calendar_sync_calendar_name, elementLongName, profileShortName),
				color = userSettings.calendarSyncPersonalColor.takeIf { it != 0 }
					?: resolveDefaultColor(userWithData, personalElement),
				type = CalendarType.PERSONAL,
			))
		}

		// Favorite timetables: iterate bookmarks, look up config from calendarSyncFavorites
		val favoriteConfigs = userSettings.calendarSyncFavoritesList.associateBy { it.element }
		userSettings.bookmarksList.forEach { bookmark ->
			val element = bookmark.toPeriodElement() ?: return@forEach
			val config = favoriteConfigs[bookmark]
			val enabled = config?.enabled ?: true
			if (enabled) {
				val elementLongName = resolveElementLongName(userWithData, element)
				result.add(DesiredCalendar(
					key = CalendarEventMapper.buildCalendarKey(user.id, element.id, element.type),
					element = element,
					displayName = context.getString(R.string.calendar_sync_calendar_name, elementLongName, profileShortName),
					color = config?.color?.takeIf { it != 0 }
						?: resolveDefaultColor(userWithData, element),
					type = CalendarType.FAVORITE,
				))
			}
		}

		// Holidays calendar
		result.add(DesiredCalendar(
			key = "${user.id}_holidays",
			element = null,
			displayName = context.getString(R.string.calendar_sync_holidays_calendar, profileShortName),
			color = 0xFF4CAF50.toInt(),
			type = CalendarType.HOLIDAYS,
		))

		return result
	}

	private fun ensureCalendar(
		provider: ContentProviderClient,
		account: Account,
		desired: DesiredCalendar,
	): CalendarContractWriter.CalendarInfo? {
		Log.d(TAG, "ensureCalendar: key=${desired.key} name=${desired.displayName}")
		val existing = writer.findCalendarByKey(provider, account, desired.key)
		if (existing != null) {
			Log.d(TAG, "ensureCalendar: found existing calendar id=${existing.id}")
			writer.updateCalendar(provider, existing.id, desired.displayName, desired.color)
			return existing
		}
		Log.d(TAG, "ensureCalendar: creating new calendar")
		val id = writer.createCalendar(provider, account, desired.displayName, desired.color, desired.key)
		if (id == null) {
			Log.e(TAG, "ensureCalendar: createCalendar returned null for ${desired.displayName}")
		}
		return id?.let { writer.getCalendars(provider, account).firstOrNull { cal -> cal.id == it } }
	}

	private fun syncHolidays(
		user: User,
		userWithData: UserWithData,
		mapper: CalendarEventMapper,
		provider: ContentProviderClient,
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

		val keptStableKeys = mutableSetOf<String>()
		holidayEvents.forEach { event ->
			keptStableKeys.add(event.stableKey)
			writer.upsertEvent(provider, calendarId, event)
		}

		writer.deleteEventsInRange(
			provider, calendarId,
			rangeStart.atStartOfDay(),
			rangeEnd.atStartOfDay().plusDays(1),
			keptStableKeys
		)
	}

	private suspend fun syncCalendarEvents(
		user: User,
		userWithData: UserWithData,
		mapper: CalendarEventMapper,
		provider: ContentProviderClient,
		calendarId: Long,
		desired: DesiredCalendar,
		rangeStart: LocalDate,
		rangeEnd: LocalDate,
	) {
		Log.d(TAG, "syncCalendarEvents: calendarId=$calendarId element=${desired.element?.id}")
		val element = desired.element ?: return

		val originalPeriods = try {
			timetableRepository.timetableSource(user).get(
				params = TimetableRepository.TimetableParams(
					elementId = element.id,
					elementType = element.type,
					startDate = rangeStart,
					endDate = rangeEnd,
				),
				fromCache = FromCache.IF_HAVE,
				maxAge = 60 * 60 * 1000,
				additionalKey = user.id,
			).first()
		} catch (e: Exception) {
			Log.e(TAG, "Failed to fetch timetable for element ${element.id}", e)
			return
		}

		val mergedPeriods = PeriodMerger.mergePeriods(originalPeriods, user.timeGrid.days)

		val events = mapper.mapPeriodsToEvents(
			mergedPeriods = mergedPeriods,
			originalPeriods = originalPeriods,
			profileId = user.id,
			calendarKey = desired.key,
		)
		Log.d(TAG, "syncCalendarEvents: mapped ${events.size} events from ${originalPeriods.size} periods")

		val keptStableKeys = mutableSetOf<String>()
		events.forEach { event ->
			keptStableKeys.add(event.stableKey)
			writer.upsertEvent(provider, calendarId, event)
		}
		Log.d(TAG, "syncCalendarEvents: upserted ${events.size} events")

		writer.deleteEventsInRange(
			provider, calendarId,
			rangeStart.atStartOfDay(),
			rangeEnd.atStartOfDay().plusDays(1),
			keptStableKeys
		)
	}

	private fun computeTimeRange(
		userSettings: UserSettings,
		userWithData: UserWithData,
	): Pair<LocalDate, LocalDate> {
		val today = LocalDate.now()
		return when (userSettings.calendarSyncTimeRange) {
			CalendarSyncTimeRange.CALENDAR_SYNC_RANGE_1_WEEK -> today to today.plusWeeks(1)
			CalendarSyncTimeRange.CALENDAR_SYNC_RANGE_2_WEEKS -> today to today.plusWeeks(2)
			CalendarSyncTimeRange.CALENDAR_SYNC_RANGE_4_WEEKS -> today to today.plusWeeks(4)
			CalendarSyncTimeRange.CALENDAR_SYNC_RANGE_8_WEEKS -> today to today.plusWeeks(8)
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
			else -> today to today.plusWeeks(4)
		}
	}

	private fun resolveElementLongName(userWithData: UserWithData, element: PeriodElement): String {
		return when (element.type) {
			ElementType.CLASS -> userWithData.klassen.find { it.id == element.id }?.longName
			ElementType.TEACHER -> userWithData.teachers.find { it.id == element.id }?.let { "${it.firstName} ${it.lastName}" }
			ElementType.SUBJECT -> userWithData.subjects.find { it.id == element.id }?.longName
			ElementType.ROOM -> userWithData.rooms.find { it.id == element.id }?.longName
			else -> null
		} ?: element.id.toString()
	}

	private fun resolveDefaultColor(userWithData: UserWithData, element: PeriodElement): Int {
		return when (element.type) {
			ElementType.SUBJECT -> userWithData.subjects.find { it.id == element.id }?.backColor
				?.removePrefix("#")?.toLongOrNull(16)?.toInt()
			else -> null
		} ?: 0xFF2196F3.toInt()
	}

	// ---------- Public API for app-initiated actions ----------
	// These methods do NOT write to the calendar provider directly.
	// Instead, they trigger a sync via ContentResolver.requestSync(),
	// which routes through the sync adapter (which has write access).

	/**
	 * Ensures an Android account exists for the given profile.
	 * Account creation via AccountManager does NOT require sync adapter context.
	 */
	suspend fun ensureAccountForProfile(user: User): Account? {
		if (!CalendarPermissions.hasPermissions(context)) {
			Log.w(TAG, "Calendar permissions not granted, cannot create account for profile ${user.id}")
			return null
		}
		val existing = writer.getAllAccounts().firstOrNull { writer.getProfileId(it) == user.id }
		return existing ?: writer.createAccount(user.id, user.getDisplayedName(context))
	}

	/**
	 * Deletes the Android account. AccountManager.removeAccountExplicitly
	 * does NOT require sync adapter context.
	 */
	fun deleteAccountForProfile(profileId: Long) {
		writer.getAllAccounts().firstOrNull { writer.getProfileId(it) == profileId }?.let {
			writer.deleteAccount(it)
		}
	}

	/**
	 * Triggers an immediate sync for a profile via the sync framework.
	 * The sync adapter performs all writes through its ContentProviderClient.
	 */
	fun requestSync(userId: Long) {
		val account = writer.getAllAccounts().firstOrNull { writer.getProfileId(it) == userId } ?: run {
			Log.w(TAG, "requestSync: no account found for profile $userId")
			return
		}
		android.content.ContentResolver.requestSync(
			account,
			CalendarContractWriter.AUTHORITY,
			android.os.Bundle()
		)
		Log.d(TAG, "requestSync: requested sync for ${account.name}")
	}

	/**
	 * Called when calendar sync settings change for a profile.
	 * Creates/removes the account, reschedules periodic sync, and triggers a sync.
	 */
	suspend fun onSettingsChanged(userId: Long) {
		Log.d(TAG, "onSettingsChanged: userId=$userId")
		val userWithData = userDao.getByIdWithData(userId) ?: run {
			Log.w(TAG, "onSettingsChanged: user $userId not found")
			return
		}
		val userSettings = userSettingsRepository.getSettings(userId).first()
		Log.d(TAG, "onSettingsChanged: calendarSyncEnabled=${userSettings.calendarSyncEnabled}")

		if (userSettings.calendarSyncEnabled) {
			val account = ensureAccountForProfile(userWithData.user) ?: run {
				Log.w(TAG, "onSettingsChanged: could not ensure account")
				return
			}
			Log.d(TAG, "onSettingsChanged: account=${account.name} type=${account.type}")
			val intervalMinutes = when (userSettings.calendarSyncInterval) {
				com.sapuseven.untis.data.settings.model.CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_15 -> 15
				com.sapuseven.untis.data.settings.model.CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_30 -> 30
				com.sapuseven.untis.data.settings.model.CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_60 -> 60
				com.sapuseven.untis.data.settings.model.CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_240 -> 240
				else -> 60
			}
			schedulePeriodicSync(account, intervalMinutes)
			Log.d(TAG, "onSettingsChanged: scheduled periodic sync every $intervalMinutes min")
			requestSync(userId)
		} else {
			Log.d(TAG, "onSettingsChanged: sync disabled, deleting account")
			deleteAccountForProfile(userId)
		}
	}

	/**
	 * Schedules periodic sync for an account based on the user's interval setting.
	 */
	fun schedulePeriodicSync(account: Account, intervalMinutes: Int) {
		val intervalMillis = intervalMinutes * 60 * 1000L
		android.content.ContentResolver.setSyncAutomatically(account, CalendarContractWriter.AUTHORITY, true)
		android.content.ContentResolver.addPeriodicSync(
			account,
			CalendarContractWriter.AUTHORITY,
			android.os.Bundle(),
			intervalMillis
		)
	}

	private fun showFailureNotification(profileId: Long, accountName: String) {
		ensureNotificationChannel()

		val profileName = accountName.removePrefix("BetterUntis: ")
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
		if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
			val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
			val channel = android.app.NotificationChannel(
				CHANNEL_ID_CALENDAR_SYNC_ERROR,
				context.getString(R.string.notifications_channel_backgrounderrors),
				android.app.NotificationManager.IMPORTANCE_LOW
			).apply {
				description = context.getString(R.string.notifications_channel_backgrounderrors_desc)
			}
			notificationManager.createNotificationChannel(channel)
		}
	}
}
