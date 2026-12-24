package com.sapuseven.untis.calendar

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Helper for checking and requesting calendar permissions.
 */
object CalendarPermissions {
	val REQUIRED_PERMISSIONS = arrayOf(
		Manifest.permission.READ_CALENDAR,
		Manifest.permission.WRITE_CALENDAR,
	)

	fun hasPermissions(context: Context): Boolean {
		return REQUIRED_PERMISSIONS.all { permission ->
			ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
		}
	}

	fun requestPermissions(activity: Activity, requestCode: Int = 1001) {
		ActivityCompat.requestPermissions(activity, REQUIRED_PERMISSIONS, requestCode)
	}
}
