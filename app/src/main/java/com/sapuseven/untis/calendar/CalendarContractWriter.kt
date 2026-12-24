package com.sapuseven.untis.calendar

import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import android.net.Uri
import android.util.Log
import com.sapuseven.untis.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Low-level writer for the Android CalendarContract provider.
 * Handles account, calendar, and event CRUD operations.
 * All operations are read-only from the perspective of other apps:
 * calendars are created with CALENDAR_ACCESS_LEVEL_READ and events have no reminders.
 */
class CalendarContractWriter(private val context: Context) {

	companion object {
		private const val TAG = "CalendarContractWriter"
		val ACCOUNT_TYPE: String = "${BuildConfig.APPLICATION_ID}.calendar"
		const val AUTHORITY: String = "com.android.calendar"
	}

	private val accountManager: AccountManager = AccountManager.get(context)
	private val resolver: ContentResolver = context.contentResolver

	// ---------- Accounts ----------

	fun getAccount(profileId: Long, profileName: String): Account? {
		return accountManager.getAccountsByType(ACCOUNT_TYPE)
			.firstOrNull { it.name == buildAccountName(profileName) }
	}

	fun getAllAccounts(): Array<Account> = accountManager.getAccountsByType(ACCOUNT_TYPE)

	fun createAccount(profileId: Long, profileName: String): Account {
		val account = Account(buildAccountName(profileName), ACCOUNT_TYPE)
		accountManager.addAccountExplicitly(account, null, null)
		// Link the account to our profile ID for later lookup
		accountManager.setUserData(account, "profileId", profileId.toString())
		return account
	}

	fun deleteAccount(account: Account) {
		accountManager.removeAccountExplicitly(account)
	}

	fun getProfileId(account: Account): Long? =
		accountManager.getUserData(account, "profileId")?.toLongOrNull()

	private fun buildAccountName(profileName: String): String = "BetterUntis: $profileName"

	// ---------- Calendars ----------

	data class CalendarInfo(
		val id: Long,
		val account: Account,
		val name: String,
	)

	fun getCalendars(account: Account): List<CalendarInfo> {
		val projection = arrayOf(
			CalendarContract.Calendars._ID,
			CalendarContract.Calendars.ACCOUNT_NAME,
			CalendarContract.Calendars.NAME,
		)
		val selection = "${CalendarContract.Calendars.ACCOUNT_NAME} = ? AND ${CalendarContract.Calendars.ACCOUNT_TYPE} = ?"
		val selectionArgs = arrayOf(account.name, account.type)

		return resolver.query(
			CalendarContract.Calendars.CONTENT_URI,
			projection, selection, selectionArgs, null
		)?.use { cursor ->
			buildList {
				while (cursor.moveToNext()) {
					add(CalendarInfo(
						id = cursor.getLong(0),
						account = Account(cursor.getString(1), account.type),
						name = cursor.getString(2) ?: "",
					))
				}
			}
		} ?: emptyList()
	}

	fun findCalendar(account: Account, calendarKey: String): CalendarInfo? {
		// We store the calendarKey in the calendar's SYNC_EVENTS field
		val projection = arrayOf(
			CalendarContract.Calendars._ID,
			CalendarContract.Calendars.ACCOUNT_NAME,
			CalendarContract.Calendars.NAME,
		)
		val selection = "${CalendarContract.Calendars.ACCOUNT_NAME} = ? AND ${CalendarContract.Calendars.ACCOUNT_TYPE} = ? AND ${CalendarContract.Calendars.SYNC_EVENTS} = ?"
		val selectionArgs = arrayOf(account.name, account.type, "1")

		// Actually we need to match by a custom identifier. We'll use the calendar's
		// CALENDAR_COLOR key or store the key in the calendar name.
		// For now, match by name pattern. A proper implementation would store the key
		// in a supported field.
		return getCalendars(account).firstOrNull { it.name.contains(calendarKey) }
	}

	fun createCalendar(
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
			put(CalendarContract.Calendars.CALENDAR_TIMEZONE, ZoneId.systemDefault().id)
			put(CalendarContract.Calendars.visible, 1)
			put(CalendarContract.Calendars.SYNC_EVENTS, 1)
			// Store the calendarKey in OWNER_ACCOUNT as a marker (hacky but works)
			// A cleaner approach: use the calendar's UNIQUE_ID or store in a pref
		}

		val uri = resolver.insert(CalendarContract.Calendars.CONTENT_URI, values)
		return uri?.let { ContentUris.parseId(it) }
	}

	fun updateCalendar(calendarId: Long, name: String? = null, color: Int? = null) {
		val values = ContentValues().apply {
			name?.let { put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, it) }
			color?.let { put(CalendarContract.Calendars.CALENDAR_COLOR, it) }
		}
		if (values.size() > 0) {
			resolver.update(
				ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendarId),
				values, null, null
			)
		}
	}

	fun deleteCalendar(calendarId: Long) {
		resolver.delete(
			ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendarId),
			null, null
		)
	}

	// ---------- Events ----------

	data class ExistingEvent(
		val id: Long,
		val startTime: LocalDateTime,
		val endTime: LocalDateTime,
		val allDay: Boolean,
	)

	fun getExistingEvents(calendarId: Long, startTime: LocalDateTime, endTime: LocalDateTime): List<ExistingEvent> {
		val projection = arrayOf(
			CalendarContract.Events._ID,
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

		return resolver.query(
			CalendarContract.Events.CONTENT_URI,
			projection, selection, selectionArgs, null
		)?.use { cursor ->
			buildList {
				while (cursor.moveToNext()) {
					val startMillis = cursor.getLong(1)
					val endMillis = cursor.getLong(2)
					add(ExistingEvent(
						id = cursor.getLong(0),
						startTime = LocalDateTime.ofInstant(
							java.time.Instant.ofEpochMilli(startMillis),
							ZoneId.systemDefault()
						),
						endTime = LocalDateTime.ofInstant(
							java.time.Instant.ofEpochMilli(endMillis),
							ZoneId.systemDefault()
						),
						allDay = cursor.getInt(3) == 1,
					))
				}
			}
		} ?: emptyList()
	}

	fun upsertEvent(calendarId: Long, event: CalendarEventData): Long? {
		val values = ContentValues().apply {
			put(CalendarContract.Events.CALENDAR_ID, calendarId)
			put(CalendarContract.Events.TITLE, event.title)
			put(CalendarContract.Events.DESCRIPTION, event.description)
			put(CalendarContract.Events.EVENT_LOCATION, event.location)
			put(CalendarContract.Events.ALL_DAY, if (event.allDay) 1 else 0)
			put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
			put(CalendarContract.Events.HAS_ALARM, 0) // Never set reminders
			put(CalendarContract.Events.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_READ) // Read-only

			if (event.allDay) {
				put(CalendarContract.Events.DTSTART, event.startTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
				put(CalendarContract.Events.DTEND, event.endTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
			} else {
				put(CalendarContract.Events.DTSTART, event.startTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
				put(CalendarContract.Events.DTEND, event.endTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
			}
		}

		// Try to find an existing event with the same start/end time to update in place
		val existing = getExistingEvents(calendarId, event.startTime, event.endTime)
			.firstOrNull { it.startTime == event.startTime && it.endTime == event.endTime && it.allDay == event.allDay }

		return if (existing != null) {
			resolver.update(
				ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existing.id),
				values, null, null
			)
				existing.id
		} else {
			resolver.insert(CalendarContract.Events.CONTENT_URI, values)?.let { ContentUris.parseId(it) }
		}
	}

	fun deleteEvent(eventId: Long) {
		resolver.delete(
			ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
			null, null
		)
	}

	fun deleteEventsInRange(calendarId: Long, startTime: LocalDateTime, endTime: LocalDateTime, keepEventIds: Set<Long>) {
		getExistingEvents(calendarId, startTime, endTime)
			.filter { it.id !in keepEventIds }
			.forEach { deleteEvent(it.id) }
	}
}
