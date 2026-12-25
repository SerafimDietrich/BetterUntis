package com.sapuseven.untis.calendar

import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentProviderClient
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.CalendarContract
import android.util.Log
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Low-level writer for the Android CalendarContract provider.
 * Handles account, calendar, and event CRUD operations.
 *
 * IMPORTANT: All calendar/event writes MUST go through a ContentProviderClient
 * obtained from the sync adapter (onPerformSync). The CalendarContract provider
 * rejects direct ContentResolver writes with "Only sync adapters may write to
 * account_name".
 *
 * Stable keys:
 * - Calendars: mapped via SharedPreferences (calendarId → calendarKey)
 * - Events: stored in Events.ORIGINAL_SYNC_ID (stable key from CalendarEventData)
 *
 * All calendars and events are created read-only (CAL_ACCESS_READ).
 */
class CalendarContractWriter(private val context: Context) {

	companion object {
		private const val TAG = "CalendarContractWriter"
		const val ACCOUNT_TYPE: String = "${com.sapuseven.untis.BuildConfig.APPLICATION_ID}.calendar"
		const val AUTHORITY: String = "com.android.calendar"
		private const val PREFS_NAME = "calendar_sync_keys"
		private const val PREF_CALENDAR_KEY_PREFIX = "cal_"
	}

	private val accountManager: AccountManager = AccountManager.get(context)
	private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

	// ---------- Accounts ----------

	fun getAccount(profileId: Long, profileName: String): Account? {
		return accountManager.getAccountsByType(ACCOUNT_TYPE)
			.firstOrNull { it.name == buildAccountName(profileName) }
	}

	fun getAllAccounts(): Array<Account> = accountManager.getAccountsByType(ACCOUNT_TYPE)

	fun createAccount(profileId: Long, profileName: String): Account {
		val account = Account(buildAccountName(profileName), ACCOUNT_TYPE)
		accountManager.addAccountExplicitly(account, null, null)
		accountManager.setUserData(account, "profileId", profileId.toString())
		return account
	}

	fun deleteAccount(account: Account) {
		// Note: SharedPreferences calendar key mappings are not cleaned up here
		// because getCalendars requires a ContentProviderClient which is not
		// available when deleting an account from the app. Orphaned entries
		// are harmless (keyed by calendar ID, overwritten on recreation).
		accountManager.removeAccountExplicitly(account)
	}

	fun getProfileId(account: Account): Long? =
		accountManager.getUserData(account, "profileId")?.toLongOrNull()

	private fun buildAccountName(profileName: String): String = "BetterUntis: $profileName"

	// ---------- Calendar key mapping (SharedPreferences) ----------

	private fun storeCalendarKey(calendarId: Long, calendarKey: String) {
		prefs.edit().putString(PREF_CALENDAR_KEY_PREFIX + calendarId, calendarKey).apply()
	}

	private fun getCalendarKey(calendarId: Long): String? =
		prefs.getString(PREF_CALENDAR_KEY_PREFIX + calendarId, null)

	private fun clearCalendarKey(calendarId: Long) {
		prefs.edit().remove(PREF_CALENDAR_KEY_PREFIX + calendarId).apply()
	}

	fun findCalendarByKey(provider: ContentProviderClient, account: Account, calendarKey: String): CalendarInfo? {
		return getCalendars(provider, account).firstOrNull { getCalendarKey(it.id) == calendarKey }
	}

	// ---------- Calendars ----------

	data class CalendarInfo(
		val id: Long,
		val account: Account,
		val name: String,
		val calendarKey: String?,
	)

	fun getCalendars(provider: ContentProviderClient, account: Account): List<CalendarInfo> {
		val projection = arrayOf(
			CalendarContract.Calendars._ID,
			CalendarContract.Calendars.ACCOUNT_NAME,
			CalendarContract.Calendars.NAME,
		)
		val selection = "${CalendarContract.Calendars.ACCOUNT_NAME} = ? AND ${CalendarContract.Calendars.ACCOUNT_TYPE} = ?"
		val selectionArgs = arrayOf(account.name, account.type)

		return try {
			provider.query(
				CalendarContract.Calendars.CONTENT_URI,
				projection, selection, selectionArgs, null
			)?.use { cursor ->
				buildList {
					while (cursor.moveToNext()) {
						val id = cursor.getLong(0)
						add(CalendarInfo(
							id = id,
							account = Account(cursor.getString(1), account.type),
							name = cursor.getString(2) ?: "",
							calendarKey = getCalendarKey(id),
						))
					}
				}
			} ?: emptyList()
		} catch (e: Exception) {
			Log.e(TAG, "Failed to query calendars", e)
			emptyList()
		}
	}

	fun createCalendar(
		provider: ContentProviderClient,
		account: Account,
		name: String,
		color: Int,
		calendarKey: String,
	): Long? {
		val values = ContentValues().apply {
			put(CalendarContract.Calendars.ACCOUNT_NAME, account.name)
			put(CalendarContract.Calendars.ACCOUNT_TYPE, account.type)
			put(CalendarContract.Calendars.NAME, name)
			put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, name)
			put(CalendarContract.Calendars.CALENDAR_COLOR, color)
			put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_READ)
			put(CalendarContract.Calendars.CALENDAR_LOCATION, "")
			put("calendar_timezone", ZoneId.systemDefault().id)
			put(CalendarContract.Calendars.VISIBLE, 1)
			put(CalendarContract.Calendars.SYNC_EVENTS, 1)
		}

		return try {
			val uri = provider.insert(CalendarContract.Calendars.CONTENT_URI, values)
			uri?.let { id ->
				val calendarId = ContentUris.parseId(id)
				storeCalendarKey(calendarId, calendarKey)
				calendarId
			}
		} catch (e: Exception) {
			Log.e(TAG, "Failed to create calendar: $name", e)
			null
		}
	}

	fun updateCalendar(provider: ContentProviderClient, calendarId: Long, name: String? = null, color: Int? = null) {
		val values = ContentValues().apply {
			name?.let { put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, it) }
			color?.let { put(CalendarContract.Calendars.CALENDAR_COLOR, it) }
		}
		if (values.size() > 0) {
			try {
				provider.update(
					ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendarId),
					values, null, null
				)
			} catch (e: Exception) {
				Log.e(TAG, "Failed to update calendar $calendarId", e)
			}
		}
	}

	fun deleteCalendar(provider: ContentProviderClient, calendarId: Long) {
		clearCalendarKey(calendarId)
		try {
			provider.delete(
				ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendarId),
				null, null
			)
		} catch (e: Exception) {
			Log.e(TAG, "Failed to delete calendar $calendarId", e)
		}
	}

	// ---------- Events ----------

	data class ExistingEvent(
		val id: Long,
		val stableKey: String?,
		val startTime: LocalDateTime,
		val endTime: LocalDateTime,
		val allDay: Boolean,
	)

	fun getExistingEvents(provider: ContentProviderClient, calendarId: Long, startTime: LocalDateTime, endTime: LocalDateTime): List<ExistingEvent> {
		val projection = arrayOf(
			CalendarContract.Events._ID,
			CalendarContract.Events.ORIGINAL_SYNC_ID,
			CalendarContract.Events.DTSTART,
			CalendarContract.Events.DTEND,
			CalendarContract.Events.ALL_DAY,
		)
		val selection = "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.DTSTART} <= ? AND ${CalendarContract.Events.DTEND} >= ?"
		val selectionArgs = arrayOf(
			calendarId.toString(),
			startTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().toString(),
			endTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().toString(),
		)

		return try {
			provider.query(
				CalendarContract.Events.CONTENT_URI,
				projection, selection, selectionArgs, null
			)?.use { cursor ->
				buildList {
					while (cursor.moveToNext()) {
						val startMillis = cursor.getLong(2)
						val endMillis = cursor.getLong(3)
						add(ExistingEvent(
							id = cursor.getLong(0),
							stableKey = cursor.getString(1),
							startTime = LocalDateTime.ofInstant(
								java.time.Instant.ofEpochMilli(startMillis),
								ZoneId.systemDefault()
							),
							endTime = LocalDateTime.ofInstant(
								java.time.Instant.ofEpochMilli(endMillis),
								ZoneId.systemDefault()
							),
							allDay = cursor.getInt(4) == 1,
						))
					}
				}
			} ?: emptyList()
		} catch (e: Exception) {
			Log.e(TAG, "Failed to query events for calendar $calendarId", e)
			emptyList()
		}
	}

	fun upsertEvent(provider: ContentProviderClient, calendarId: Long, event: CalendarEventData): Long? {
		val values = ContentValues().apply {
			put(CalendarContract.Events.CALENDAR_ID, calendarId)
			put(CalendarContract.Events.TITLE, event.title)
			put(CalendarContract.Events.DESCRIPTION, event.description)
			put(CalendarContract.Events.EVENT_LOCATION, event.location)
			put(CalendarContract.Events.ALL_DAY, if (event.allDay) 1 else 0)
			put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
			put(CalendarContract.Events.HAS_ALARM, 0)
			put(CalendarContract.Events.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_READ)
			put(CalendarContract.Events.ORIGINAL_SYNC_ID, event.stableKey)
			put(CalendarContract.Events.DTSTART, event.startTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
			put(CalendarContract.Events.DTEND, event.endTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
		}

		val existing = getExistingEvents(provider, calendarId, event.startTime, event.endTime)
			.firstOrNull { it.stableKey == event.stableKey }

		return try {
			if (existing != null) {
				provider.update(
					ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existing.id),
					values, null, null
				)
				existing.id
			} else {
				provider.insert(CalendarContract.Events.CONTENT_URI, values)?.let { ContentUris.parseId(it) }
			}
		} catch (e: Exception) {
			Log.e(TAG, "Failed to upsert event: ${event.title}", e)
			null
		}
	}

	fun deleteEvent(provider: ContentProviderClient, eventId: Long) {
		try {
			provider.delete(
				ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
				null, null
			)
		} catch (e: Exception) {
			Log.e(TAG, "Failed to delete event $eventId", e)
		}
	}

	fun deleteEventsInRange(provider: ContentProviderClient, calendarId: Long, startTime: LocalDateTime, endTime: LocalDateTime, keepStableKeys: Set<String>) {
		getExistingEvents(provider, calendarId, startTime, endTime)
			.filter { it.stableKey !in keepStableKeys }
			.forEach { deleteEvent(provider, it.id) }
	}
}
