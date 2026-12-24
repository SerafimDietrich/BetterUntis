package com.sapuseven.untis.ui.pages.settings.fragments

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.sapuseven.compose.protostore.ui.preferences.ColorPreference
import com.sapuseven.compose.protostore.ui.preferences.ListPreference
import com.sapuseven.compose.protostore.ui.preferences.PreferenceGroup
import com.sapuseven.untis.R
import com.sapuseven.untis.calendar.CalendarPermissions
import com.sapuseven.untis.data.settings.model.CalendarSyncInterval
import com.sapuseven.untis.data.settings.model.CalendarSyncTimeRange
import com.sapuseven.untis.data.settings.model.UserSettings
import com.sapuseven.untis.ui.pages.settings.SettingsScreenViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun SettingsCategoryCalendarSync(viewModel: SettingsScreenViewModel) {
	val permissionsState = rememberMultiplePermissionsState(CalendarPermissions.REQUIRED_PERMISSIONS.toList())
	val settings by viewModel.userSettingsRepository.getSettings().collectAsState(initial = UserSettings.getDefaultInstance())
	val scope = rememberCoroutineScope()
	var pendingEnable by remember { mutableStateOf(false) }

	// Auto-enable sync after permissions are granted
	LaunchedEffect(permissionsState.allPermissionsGranted) {
		if (permissionsState.allPermissionsGranted && pendingEnable) {
			viewModel.userSettingsRepository.updateSettings {
				calendarSyncEnabled = true
			}
			viewModel.onCalendarSyncSettingsChanged()
			pendingEnable = false
		}
	}

	ListItem(
		headlineContent = { Text(stringResource(R.string.calendar_sync_enabled)) },
		supportingContent = { Text(stringResource(R.string.calendar_sync_enabled_desc)) },
		leadingContent = {
			Icon(
				painter = painterResource(id = R.drawable.settings_timetable),
				contentDescription = null
			)
		},
		trailingContent = {
			Switch(
				checked = settings.calendarSyncEnabled,
				onCheckedChange = { enabled ->
					if (enabled && !permissionsState.allPermissionsGranted) {
						pendingEnable = true
						permissionsState.launchMultiplePermissionRequest()
					} else {
						scope.launch {
							viewModel.userSettingsRepository.updateSettings {
								calendarSyncEnabled = enabled
							}
							viewModel.onCalendarSyncSettingsChanged()
						}
					}
				}
			)
		},
		modifier = Modifier
			.fillMaxWidth()
			.clickable {
				val enabled = !settings.calendarSyncEnabled
				if (enabled && !permissionsState.allPermissionsGranted) {
					pendingEnable = true
					permissionsState.launchMultiplePermissionRequest()
				} else {
					scope.launch {
						viewModel.userSettingsRepository.updateSettings {
							calendarSyncEnabled = enabled
						}
						viewModel.onCalendarSyncSettingsChanged()
					}
				}
			}
	)

	PreferenceGroup(stringResource(id = R.string.calendar_sync_category)) {
		ColorPreference(
			title = { Text(stringResource(R.string.calendar_sync_personal_timetable)) },
			enabledCondition = { it.calendarSyncEnabled },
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
			enabledCondition = { it.calendarSyncEnabled },
			entries = stringArrayResource(id = R.array.calendar_sync_interval_values),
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
			enabledCondition = { it.calendarSyncEnabled },
			entries = stringArrayResource(id = R.array.calendar_sync_time_range_values),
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
