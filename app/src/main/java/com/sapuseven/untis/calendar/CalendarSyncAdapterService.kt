package com.sapuseven.untis.calendar

import android.app.Service
import android.content.Intent
import android.os.IBinder

/** Service that exposes [CalendarSyncAdapter] to the Android sync framework. */
class CalendarSyncAdapterService : Service() {
	private var syncAdapter: CalendarSyncAdapter? = null

	override fun onCreate() {
		super.onCreate()
		syncAdapter = CalendarSyncAdapter(this, true)
	}

	override fun onBind(intent: Intent): IBinder? = syncAdapter?.syncAdapterBinder
}
