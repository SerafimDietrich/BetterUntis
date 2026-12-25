package com.sapuseven.untis.calendar

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

object CalendarPermissions {
	const val REQUEST_CODE = 1001

	val REQUIRED_PERMISSIONS = arrayOf(
		Manifest.permission.READ_CALENDAR,
		Manifest.permission.WRITE_CALENDAR,
	)

	fun hasPermissions(context: Context): Boolean {
		return REQUIRED_PERMISSIONS.all { permission ->
			ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
		}
	}

	fun requestPermissions(activity: Activity, requestCode: Int = REQUEST_CODE) {
		ActivityCompat.requestPermissions(activity, REQUIRED_PERMISSIONS, requestCode)
	}
}
