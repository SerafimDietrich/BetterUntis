package com.sapuseven.untis.calendar

import android.accounts.Account
import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import android.util.Log
import com.sapuseven.untis.data.database.entities.User
import com.sapuseven.untis.data.database.entities.UserDao
import com.sapuseven.untis.data.repository.UserSettingsRepository
import com.sapuseven.untis.data.settings.model.CalendarSyncInterval
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CalendarAccountManager @Inject constructor(
	@ApplicationContext private val context: Context,
	private val userDao: UserDao,
	private val userSettingsRepository: UserSettingsRepository,
) {
	private val writer = CalendarContractWriter(context)

	companion object {
		private const val TAG = "CalendarAccountManager"
	}

	fun getProfileId(account: Account): Long? = writer.getProfileId(account)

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

	private fun schedulePeriodicSync(account: Account, intervalMinutes: Int) {
		val intervalMillis = intervalMinutes * 60 * 1000L
		ContentResolver.setSyncAutomatically(account, CalendarContractWriter.AUTHORITY, true)
		ContentResolver.addPeriodicSync(
			account,
			CalendarContractWriter.AUTHORITY,
			Bundle(),
			intervalMillis
		)
	}
}
