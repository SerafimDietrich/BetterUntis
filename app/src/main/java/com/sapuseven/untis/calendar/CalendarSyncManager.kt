package com.sapuseven.untis.calendar

import android.accounts.Account
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentProviderClient
import android.content.Context
import android.content.SyncResult
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sapuseven.untis.R
import com.sapuseven.untis.data.database.entities.UserDao
import com.sapuseven.untis.data.repository.UserSettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.io.IOException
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
	private val accountManager: CalendarAccountManager,
	private val syncer: CalendarProfileSyncer,
) {
	private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

	companion object {
		private const val TAG = "CalendarSyncManager"
		private const val MAX_CONSECUTIVE_FAILURES = 3
		private const val CHANNEL_ID_CALENDAR_SYNC_ERROR = "notifications.calendar_sync_error"
		private const val PREFS_NAME = "calendar_sync_state"
		private const val PREF_FAILURE_COUNT_PREFIX = "failures_"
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

		val profileId = accountManager.getProfileId(account) ?: run {
			Log.w(TAG, "Account ${account.name} has no profileId, skipping")
			return
		}

		try {
			val userWithData = userDao.getByIdWithData(profileId) ?: run {
				Log.w(TAG, "Profile $profileId not found, deleting account")
				accountManager.deleteAccountForProfile(profileId)
				clearFailureCount(profileId)
				return
			}

			val userSettings = userSettingsRepository.getSettings(profileId).first()

			if (!userSettings.calendarSyncEnabled) {
				accountManager.deleteAccountForProfile(profileId)
				clearFailureCount(profileId)
				return
			}

			syncer.syncProfile(userWithData, userSettings, account, provider)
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
