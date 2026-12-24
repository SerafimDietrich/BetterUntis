package com.sapuseven.untis.ui.pages.settings.fragments

import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.sapuseven.compose.protostore.ui.preferences.ColorPreference
import com.sapuseven.compose.protostore.ui.preferences.ListPreference
import com.sapuseven.compose.protostore.ui.preferences.PreferenceGroup
import com.sapuseven.compose.protostore.ui.preferences.SwitchPreference
import com.sapuseven.untis.R
import com.sapuseven.untis.data.settings.model.CalendarSyncInterval
import com.sapuseven.untis.data.settings.model.CalendarSyncTimeRange
import com.sapuseven.untis.ui.pages.settings.SettingsScreenViewModel
import com.sapuseven.untis.ui.preferences.ElementPickerPreference

@Composable
fun SettingsCategoryCalendarSync(viewModel: SettingsScreenViewModel) {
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
		onValueChange = { calendarSyncEnabled = it }
	)

	PreferenceGroup(stringResource(id = R.string.calendar_sync_category)) {
		ColorPreference(
			title = { Text(stringResource(R.string.calendar_sync_personal_timetable)) },
			enabledCondition = { it.calendarSyncEnabled },
			settingsRepository = viewModel.userSettingsRepository,
			value = { it.calendarSyncPersonalColor },
			onValueChange = { calendarSyncPersonalColor = it ?: 0 },
			defaultColorLabel = stringResource(R.string.preferences_default_color)
		)

		ListPreference(
			title = { Text(stringResource(R.string.calendar_sync_interval)) },
			enabledCondition = { it.calendarSyncEnabled },
			entries = stringArrayResource(id = R.array.calendar_sync_interval_labels),
			entryLabels = stringArrayResource(id = R.array.calendar_sync_interval_labels),
			settingsRepository = viewModel.userSettingsRepository,
			value = { it.calendarSyncInterval.number.toString() },
			onValueChange = { calendarSyncInterval = CalendarSyncInterval.forNumber(it.toInt()) }
		)

		ListPreference(
			title = { Text(stringResource(R.string.calendar_sync_time_range)) },
			enabledCondition = { it.calendarSyncEnabled },
			entries = stringArrayResource(id = R.array.calendar_sync_time_range_labels),
			entryLabels = stringArrayResource(id = R.array.calendar_sync_time_range_labels),
			settingsRepository = viewModel.userSettingsRepository,
			value = { it.calendarSyncTimeRange.number.toString() },
			onValueChange = { calendarSyncTimeRange = CalendarSyncTimeRange.forNumber(it.toInt()) }
		)
	}

	PreferenceGroup(stringResource(id = R.string.calendar_sync_favorites)) {
		// Favorite timetables are managed here. Each favorite gets a toggle + color picker.
		// The list is populated from the user's calendarSyncFavorites settings.
		// TODO: Dynamically list favorites from bookmarks and allow adding/removing
		// For now, this is a placeholder group that will be populated in a future commit.
	}
}
