package com.sapuseven.untis.calendar

import android.accounts.Account
import android.content.AbstractThreadedSyncAdapter
import android.content.ContentProviderClient
import android.content.Context
import android.content.SyncResult
import android.os.Bundle
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class CalendarSyncAdapter(
	context: Context,
	autoInitialize: Boolean,
) : AbstractThreadedSyncAdapter(context, autoInitialize) {

	override fun onPerformSync(
		account: Account,
		extras: Bundle,
		authority: String,
		provider: ContentProviderClient,
		result: SyncResult,
	) {
		val entryPoint = EntryPointAccessors.fromApplication(
			context,
			CalendarSyncEntryPoint::class.java
		)
		runBlocking(Dispatchers.IO) {
			entryPoint.calendarSyncManager().performSync(account, result, provider)
		}
	}

	@EntryPoint
	@InstallIn(SingletonComponent::class)
	interface CalendarSyncEntryPoint {
		fun calendarSyncManager(): CalendarSyncManager
	}
}
