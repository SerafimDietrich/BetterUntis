package com.sapuseven.untis.ui.pages.settings.fragments

import android.Manifest
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.sapuseven.compose.protostore.ui.preferences.ColorPreference
import com.sapuseven.compose.protostore.ui.preferences.ListPreference
import com.sapuseven.compose.protostore.ui.preferences.PreferenceGroup
import com.sapuseven.compose.protostore.ui.preferences.SwitchPreference
import com.sapuseven.untis.R
import com.sapuseven.untis.calendar.CalendarPermissions
import com.sapuseven.untis.data.settings.model.CalendarSyncInterval
import com.sapuseven.untis.data.settings.model.CalendarSyncTimeRange
import com.sapuseven.untis.ui.common.MessageBubble
import com.sapuseven.untis.ui.pages.settings.SettingsScreenViewModel

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun SettingsCategoryCalendarSync(viewModel: SettingsScreenViewModel) {
	val context = LocalContext.current
	val permissionsState = rememberMultiplePermissionsState(CalendarPermissions.REQUIRED_PERMISSIONS.toList())

	// Show permission request banner if not granted
	if (!permissionsState.allPermissionsGranted) {
		MessageBubble(
			messageText = R.string.calendar_sync_permission_required,
			messageTextRaw = stringResource(R.string.calendar_sync_permission_required_desc),
			icon = {
				Icon(
					painter = painterResource(id = R.drawable.all_warning),
					contentDescription = stringResource(R.string.all_warning)
				)
			},
			modifier = androidx.compose.ui.Modifier.clickable {
				permissionsState.launchMultiplePermissionRequest()
			}
		)
	}

	SwitchPreference(
		title = { Text(stringResource(R.string.calendar_sync_enabled)) },
		summary = { Text(stringResource(R.string.calendar_sync_enabled_desc)) },
		leadingContent = {
			Icon(
				painter = painterResource(id = R.drawable.settings_timetable),
				contentDescription = null
			)
		},
		settingsRepository = viewModel.userSettingsRepository,
		value = { it.calendarSyncEnabled },
		onValueChange = {
			calendarSyncEnabled = it
			viewModel.onCalendarSyncSettingsChanged()
		}
	)

	PreferenceGroup(stringResource(id = R.string.calendar_sync_category)) {
		ColorPreference(
			title = { Text(stringResource(R.string.calendar_sync_personal_timetable)) },
			enabledCondition = { it.calendarSyncEnabled && permissionsState.allPermissionsGranted },
			settingsRepository = viewModel.userSettingsRepository,
			value = { it.calendarSyncPersonalColor },
			onValueChange = {
				calendarSyncPersonalColor = it ?: 0
				viewModel.onCalendarSyncSettingsChanged()
			},
			defaultColorLabel = stringResource(R.string.preferences_default_color)
		)

		ListPreference(
			title = { Text(stringResource(R.string.calendar_sync_interval)) },
			enabledCondition = { it.calendarSyncEnabled && permissionsState.allPermissionsGranted },
			entries = stringArrayResource(id = R.array.calendar_sync_interval_labels),
			entryLabels = stringArrayResource(id = R.array.calendar_sync_interval_labels),
			settingsRepository = viewModel.userSettingsRepository,
			value = { it.calendarSyncInterval.number.toString() },
			onValueChange = {
				calendarSyncInterval = CalendarSyncInterval.forNumber(it.toInt())
				viewModel.onCalendarSyncSettingsChanged()
			}
		)

		ListPreference(
			title = { Text(stringResource(R.string.calendar_sync_time_range)) },
			enabledCondition = { it.calendarSyncEnabled && permissionsState.allPermissionsGranted },
			entries = stringArrayResource(id = R.array.calendar_sync_time_range_labels),
			entryLabels = stringArrayResource(id = R.array.calendar_sync_time_range_labels),
			settingsRepository = viewModel.userSettingsRepository,
			value = { it.calendarSyncTimeRange.number.toString() },
			onValueChange = {
				calendarSyncTimeRange = CalendarSyncTimeRange.forNumber(it.toInt())
				viewModel.onCalendarSyncSettingsChanged()
			}
		)
	}

	PreferenceGroup(stringResource(id = R.string.calendar_sync_favorites)) {
		CalendarSyncFavoritesList(viewModel)
	}
}
