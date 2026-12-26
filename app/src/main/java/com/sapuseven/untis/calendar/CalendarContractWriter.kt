package com.sapuseven.untis.calendar

import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentProviderClient
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.CalendarContract
import android.util.Log
import com.sapuseven.untis.BuildConfig
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * All calls must go through a ContentProviderClient from the sync adapter and
 * use [asSyncAdapter] URIs. Direct ContentResolver writes are rejected by
 * CalendarContract ("Only sync adapters may write to account_name").
 */
class CalendarContractWriter(private val context: Context) {

	companion object {
		private const val TAG = "CalendarContractWriter"
		const val ACCOUNT_TYPE: String = "${BuildConfig.APPLICATION_ID}.calendar"
		const val AUTHORITY: String = "com.android.calendar"
		const val ACCOUNT_NAME_PREFIX: String = "BetterUntis: "
		const val USER_DATA_PROFILE_ID: String = "profileId"
		private const val USER_DATA_CALENDAR_KEY_PREFIX = "cal_"
		private const val CALENDAR_TIMEZONE_COLUMN = "calendar_timezone"
	}

	private val accountManager: AccountManager = AccountManager.get(context)


	fun getAllAccounts(): Array<Account> = accountManager.getAccountsByType(ACCOUNT_TYPE)

	fun createAccount(profileId: Long, profileName: String): Account {
		val account = Account(buildAccountName(profileId, profileName), ACCOUNT_TYPE)
		accountManager.addAccountExplicitly(account, null, null)
		accountManager.setUserData(account, USER_DATA_PROFILE_ID, profileId.toString())
		return account
	}

	fun deleteAccount(account: Account) {
		accountManager.removeAccountExplicitly(account)
	}

	fun getProfileId(account: Account): Long? =
		accountManager.getUserData(account, USER_DATA_PROFILE_ID)?.toLongOrNull()

	private fun buildAccountName(profileId: Long, profileName: String): String = "$ACCOUNT_NAME_PREFIX$profileName ($profileId)"

	private fun asSyncAdapter(uri: Uri, account: Account): Uri = uri.buildUpon()
		.appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
		.appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, account.name)
		.appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, account.type)
		.build()


	private fun storeCalendarKey(account: Account, calendarId: Long, calendarKey: String) {
		accountManager.setUserData(account, USER_DATA_CALENDAR_KEY_PREFIX + calendarId, calendarKey)
	}

	private fun getCalendarKey(account: Account, calendarId: Long): String? =
		accountManager.getUserData(account, USER_DATA_CALENDAR_KEY_PREFIX + calendarId)

	fun findCalendarByKey(provider: ContentProviderClient, account: Account, calendarKey: String): CalendarInfo? {
		return getCalendars(provider, account).firstOrNull { getCalendarKey(account, it.id) == calendarKey }
	}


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
				asSyncAdapter(CalendarContract.Calendars.CONTENT_URI, account),
				projection, selection, selectionArgs, null
			)?.use { cursor ->
				buildList {
					while (cursor.moveToNext()) {
						val id = cursor.getLong(0)
						add(CalendarInfo(
							id = id,
							account = Account(cursor.getString(1), account.type),
							name = cursor.getString(2) ?: "",
							calendarKey = getCalendarKey(account, id),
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
			put(CALENDAR_TIMEZONE_COLUMN, ZoneId.systemDefault().id)
			put(CalendarContract.Calendars.VISIBLE, 1)
			put(CalendarContract.Calendars.SYNC_EVENTS, 1)
		}

		return try {
			val uri = provider.insert(asSyncAdapter(CalendarContract.Calendars.CONTENT_URI, account), values)
			uri?.let { id ->
				val calendarId = ContentUris.parseId(id)
				storeCalendarKey(account, calendarId, calendarKey)
				calendarId
			}
		} catch (e: Exception) {
			Log.e(TAG, "Failed to create calendar: $name", e)
			null
		}
	}

	fun updateCalendar(provider: ContentProviderClient, account: Account, calendarId: Long, name: String? = null, color: Int? = null) {
		val values = ContentValues().apply {
			name?.let { put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, it) }
			color?.let { put(CalendarContract.Calendars.CALENDAR_COLOR, it) }
		}
		if (values.size() > 0) {
			try {
				provider.update(
					asSyncAdapter(ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendarId), account),
					values, null, null
				)
			} catch (e: Exception) {
				Log.e(TAG, "Failed to update calendar $calendarId", e)
			}
		}
	}

	fun deleteCalendar(provider: ContentProviderClient, account: Account, calendarId: Long) {
		try {
			provider.delete(
				asSyncAdapter(ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendarId), account),
				null, null
			)
		} catch (e: Exception) {
			Log.e(TAG, "Failed to delete calendar $calendarId", e)
		}
	}


	private data class ExistingEvent(
		val id: Long,
		val stableKey: String?,
	)

	fun syncEvents(
		provider: ContentProviderClient,
		account: Account,
		calendarId: Long,
		startTime: LocalDateTime,
		endTime: LocalDateTime,
		events: List<CalendarEventData>,
	) {
		val existingEvents = getExistingEvents(provider, account, calendarId, startTime, endTime)
		val existingByKey = existingEvents.filter { it.stableKey != null }.groupBy { it.stableKey }
		val keptStableKeys = events.mapTo(mutableSetOf()) { it.stableKey }
		val duplicateIds = mutableListOf<Long>()

		events.forEach { event ->
			val zone = if (event.allDay) ZoneOffset.UTC else ZoneId.systemDefault()
			val values = ContentValues().apply {
				put(CalendarContract.Events.CALENDAR_ID, calendarId)
				put(CalendarContract.Events.TITLE, event.title)
				put(CalendarContract.Events.DESCRIPTION, event.description)
				put(CalendarContract.Events.EVENT_LOCATION, event.location)
				put(CalendarContract.Events.ALL_DAY, if (event.allDay) 1 else 0)
				put(CalendarContract.Events.EVENT_TIMEZONE, zone.id)
				put(CalendarContract.Events.HAS_ALARM, 0)
				put(CalendarContract.Events.ORIGINAL_SYNC_ID, event.stableKey)
				put(CalendarContract.Events.DTSTART, event.startTime.atZone(zone).toInstant().toEpochMilli())
				put(CalendarContract.Events.DTEND, event.endTime.atZone(zone).toInstant().toEpochMilli())
			}

			try {
				val matches = existingByKey[event.stableKey].orEmpty()
				val existing = matches.firstOrNull()
				if (existing != null) {
					duplicateIds.addAll(matches.drop(1).map { it.id })
					provider.update(
						asSyncAdapter(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existing.id), account),
						values, null, null
					)
				} else {
					provider.insert(asSyncAdapter(CalendarContract.Events.CONTENT_URI, account), values)
				}
			} catch (e: Exception) {
				Log.e(TAG, "Failed to upsert event: ${event.title}", e)
			}
		}

		existingEvents.filter { it.stableKey !in keptStableKeys }
			.forEach { deleteEvent(provider, account, it.id) }
		duplicateIds.forEach { deleteEvent(provider, account, it) }
	}

	private fun getExistingEvents(provider: ContentProviderClient, account: Account, calendarId: Long, startTime: LocalDateTime, endTime: LocalDateTime): List<ExistingEvent> {
		val projection = arrayOf(
			CalendarContract.Events._ID,
			CalendarContract.Events.ORIGINAL_SYNC_ID,
		)
		val selection = "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.DTSTART} <= ? AND ${CalendarContract.Events.DTEND} >= ?"
		val selectionArgs = arrayOf(
			calendarId.toString(),
			endTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().toString(),
			startTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().toString(),
		)

		return try {
			provider.query(
				asSyncAdapter(CalendarContract.Events.CONTENT_URI, account),
				projection, selection, selectionArgs, null
			)?.use { cursor ->
				buildList {
					while (cursor.moveToNext()) {
						add(ExistingEvent(
							id = cursor.getLong(0),
							stableKey = cursor.getString(1),
						))
					}
				}
			} ?: emptyList()
		} catch (e: Exception) {
			Log.e(TAG, "Failed to query events for calendar $calendarId", e)
			emptyList()
		}
	}

	private fun deleteEvent(provider: ContentProviderClient, account: Account, eventId: Long) {
		try {
			provider.delete(
				asSyncAdapter(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId), account),
				null, null
			)
		} catch (e: Exception) {
			Log.e(TAG, "Failed to delete event $eventId", e)
		}
	}
}
