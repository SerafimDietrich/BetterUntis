package com.sapuseven.untis.calendar

import android.accounts.Account
import android.content.SyncResult
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrates calendar synchronization:
 * - Creates/updates Android accounts and calendars
 * - Fetches timetable data from Untis (reusing existing repositories)
 * - Maps periods to calendar events
 * - Writes events to the calendar provider (idempotent upserts)
 * - Reconciles stale data
 */
@Singleton
class CalendarSyncManager @Inject constructor() {

	fun performSync(account: Account, result: SyncResult) {
		// TODO: Implement full sync logic
	}
}
