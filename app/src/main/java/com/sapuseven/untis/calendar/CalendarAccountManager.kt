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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CalendarAccountManager @Inject constructor(
	@ApplicationContext private val context: Context,
	private val userDao: UserDao,
	private val userSettingsRepository: UserSettingsRepository,
) {
	private val writer = CalendarContractWriter(context)
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
	private val pendingSyncs = ConcurrentHashMap<Long, Job>()

	companion object {
		private const val TAG = "CalendarAccountManager"
		private const val SYNC_DEBOUNCE_MS = 10_000L
	}

	fun getProfileId(account: Account): Long? = writer.getProfileId(account)

	suspend fun ensureAccountForProfile(user: User): Account? {
		return withContext(Dispatchers.IO) {
			if (!CalendarPermissions.hasPermissions(context)) {
				Log.w(TAG, "Calendar permissions not granted, cannot create account for profile ${user.id}")
				return@withContext null
			}
			val existing = writer.getAllAccounts().firstOrNull { writer.getProfileId(it) == user.id }
			existing ?: writer.createAccount(user.id, user.getDisplayedName(context))
		}
	}

	suspend fun deleteAccountForProfile(profileId: Long) {
		withContext(Dispatchers.IO) {
			writer.getAllAccounts().firstOrNull { writer.getProfileId(it) == profileId }?.let {
				writer.deleteAccount(it)
			}
		}
	}

	suspend fun requestSync(userId: Long) {
		withContext(Dispatchers.IO) {
			val account = writer.getAllAccounts().firstOrNull { writer.getProfileId(it) == userId } ?: run {
				Log.w(TAG, "requestSync: no account found for profile $userId")
				return@withContext
			}
			ContentResolver.requestSync(
				account,
				CalendarContractWriter.AUTHORITY,
				Bundle()
			)
		}
	}

	fun requestSyncDebounced(userId: Long) {
		pendingSyncs[userId]?.cancel()
		pendingSyncs[userId] = scope.launch {
			delay(SYNC_DEBOUNCE_MS)
			requestSync(userId)
		}
	}

	suspend fun onSettingsChanged(userId: Long) {
		withContext(Dispatchers.IO) {
			val userWithData = userDao.getByIdWithData(userId) ?: run {
				Log.w(TAG, "onSettingsChanged: user $userId not found")
				return@withContext
			}
			val userSettings = userSettingsRepository.getSettings(userId).first()

			if (userSettings.calendarSyncEnabled) {
				val account = ensureAccountForProfile(userWithData.user) ?: run {
					Log.w(TAG, "onSettingsChanged: could not ensure account")
					return@withContext
				}
				schedulePeriodicSync(account, userSettings.calendarSyncInterval.toMinutes())
				requestSync(userId)
			} else {
				deleteAccountForProfile(userId)
			}
		}
	}

	private fun schedulePeriodicSync(account: Account, intervalMinutes: Int) {
		val intervalMillis = TimeUnit.MINUTES.toMillis(intervalMinutes.toLong())
		ContentResolver.setSyncAutomatically(account, CalendarContractWriter.AUTHORITY, true)
		ContentResolver.addPeriodicSync(
			account,
			CalendarContractWriter.AUTHORITY,
			Bundle(),
			intervalMillis
		)
	}
}

fun CalendarSyncInterval.toMinutes(): Int = when (this) {
	CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_15 -> 15
	CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_30 -> 30
	CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_60 -> 60
	CalendarSyncInterval.CALENDAR_SYNC_INTERVAL_240 -> 240
	else -> 60
}
