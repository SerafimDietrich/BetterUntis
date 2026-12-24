package com.sapuseven.untis.ui.pages.settings.fragments

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ElementItem
import com.sapuseven.untis.R
import com.sapuseven.untis.api.model.untis.timetable.PeriodElement
import com.sapuseven.untis.data.settings.model.CalendarSyncFavorite
import com.sapuseven.untis.data.settings.model.TimetableElement
import com.sapuseven.untis.data.settings.model.UserSettings
import com.sapuseven.untis.ui.common.ColorPickerDialog
import com.sapuseven.untis.ui.pages.settings.SettingsScreenViewModel
import com.sapuseven.untis.ui.preferences.toPeriodElement
import kotlinx.coroutines.launch

@Composable
fun CalendarSyncFavoritesList(viewModel: SettingsScreenViewModel) {
	val scope = rememberCoroutineScope()
	val settings by viewModel.userSettingsRepository.getSettings().collectAsStateWithLifecycle(initialValue = UserSettings.getDefaultInstance())
	val masterDataRepository = viewModel.masterDataRepository

	val bookmarks = settings.bookmarksList

	// Clean up orphaned calendarSyncFavorites (bookmarks that were removed)
	LaunchedEffect(bookmarks, settings.calendarSyncFavoritesList) {
		val bookmarkSet = bookmarks.toSet()
		val orphaned = settings.calendarSyncFavoritesList.filter { it.element !in bookmarkSet }
		if (orphaned.isNotEmpty()) {
			scope.launch {
				viewModel.userSettingsRepository.updateSettings {
					orphaned.forEach { removeCalendarSyncFavorites(it) }
				}
			}
		}
	}

	if (bookmarks.isEmpty()) {
		Text(
			text = stringResource(R.string.calendar_sync_no_favorites),
			modifier = Modifier.padding(16.dp)
		)
		return
	}

	val favoriteConfigs = settings.calendarSyncFavoritesList.associateBy { it.element }

	bookmarks.forEach { bookmark ->
		val element = bookmark.toPeriodElement()
		if (element != null) {
			val config = favoriteConfigs[bookmark]
			val enabled = config?.enabled ?: true
			val color = config?.color ?: 0

			FavoriteRow(
				element = element,
				enabled = enabled,
				color = color,
				masterDataRepository = masterDataRepository,
				onEnabledChange = { newEnabled ->
					scope.launch {
						viewModel.userSettingsRepository.updateSettings {
							updateCalendarSyncFavorite(bookmark, newEnabled, color)
						}
						viewModel.onCalendarSyncSettingsChanged()
					}
				},
				onColorChange = { newColor ->
					scope.launch {
						viewModel.userSettingsRepository.updateSettings {
							updateCalendarSyncFavorite(bookmark, enabled, newColor ?: 0)
						}
						viewModel.onCalendarSyncSettingsChanged()
					}
				}
			)
		}
	}
}

@Composable
private fun FavoriteRow(
	element: PeriodElement,
	enabled: Boolean,
	color: Int,
	masterDataRepository: com.sapuseven.untis.data.repository.MasterDataRepository,
	onEnabledChange: (Boolean) -> Unit,
	onColorChange: (Int?) -> Unit,
) {
	var showColorPicker by remember { mutableStateOf(false) }

	ListItem(
		headlineContent = {
			ElementItem(element, masterDataRepository) { shortName, _, _ ->
				Text(shortName)
			}
		},
		leadingContent = {
			Switch(
				checked = enabled,
				onCheckedChange = onEnabledChange
			)
		},
		trailingContent = {
			Row {
				Icon(
					painter = painterResource(id = R.drawable.settings_styling),
					contentDescription = stringResource(R.string.preferences_default_color),
					tint = Color(color.takeIf { it != 0 } ?: 0xFF2196F3.toInt()),
					modifier = Modifier
						.clickable { showColorPicker = true }
						.width(48.dp)
				)
			}
		}
	)

	if (showColorPicker) {
		ColorPickerDialog(
			initialColor = color.takeIf { it != 0 },
			onColorSelected = { newColor ->
				showColorPicker = false
				onColorChange(newColor)
			},
			onDismiss = { showColorPicker = false }
		)
	}
}

/**
 * Adds or updates a CalendarSyncFavorite entry in the settings builder.
 */
private fun UserSettings.Builder.updateCalendarSyncFavorite(
	element: TimetableElement,
	enabled: Boolean,
	color: Int,
) {
	val existingIndex = calendarSyncFavoritesList.indexOfFirst { it.element == element }
	if (existingIndex >= 0) {
		val existing = getCalendarSyncFavorites(existingIndex)
		setCalendarSyncFavorites(
			existingIndex,
			CalendarSyncFavorite.newBuilder(existing)
				.setEnabled(enabled)
				.setColor(color)
				.build()
		)
	} else {
		addCalendarSyncFavorites(
			CalendarSyncFavorite.newBuilder()
				.setElement(element)
				.setEnabled(enabled)
				.setColor(color)
				.build()
		)
	}
}

/**
 * Removes a CalendarSyncFavorite entry from the settings builder.
 */
private fun UserSettings.Builder.removeCalendarSyncFavorites(favorite: CalendarSyncFavorite) {
	val index = calendarSyncFavoritesList.indexOfFirst { it.element == favorite.element }
	if (index >= 0) {
		removeCalendarSyncFavorites(index)
	}
}
