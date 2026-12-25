package com.sapuseven.untis.ui.pages.settings.fragments

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ElementItem
import com.sapuseven.untis.R
import com.sapuseven.untis.api.model.untis.timetable.PeriodElement
import com.sapuseven.untis.data.settings.model.CalendarSyncBookmark
import com.sapuseven.untis.data.settings.model.TimetableElement
import com.sapuseven.untis.data.settings.model.UserSettings
import com.sapuseven.untis.ui.common.ColorPickerButton
import com.sapuseven.untis.ui.pages.settings.SettingsScreenViewModel
import com.sapuseven.untis.ui.preferences.toPeriodElement
import kotlinx.coroutines.launch

@Composable
fun CalendarSyncBookmarksList(viewModel: SettingsScreenViewModel) {
	val scope = rememberCoroutineScope()
	val settings by viewModel.userSettingsRepository.getSettings().collectAsStateWithLifecycle(initialValue = UserSettings.getDefaultInstance())
	val masterDataRepository = viewModel.masterDataRepository

	val bookmarks = settings.bookmarksList

	LaunchedEffect(bookmarks, settings.calendarSyncBookmarksList) {
		val bookmarkSet = bookmarks.toSet()
		val orphaned = settings.calendarSyncBookmarksList.filter { it.element !in bookmarkSet }
		if (orphaned.isNotEmpty()) {
			scope.launch {
				viewModel.userSettingsRepository.updateSettings {
					orphaned.forEach { removeCalendarSyncBookmark(it) }
				}
			}
		}
	}

	if (bookmarks.isEmpty()) {
		Text(
			text = stringResource(R.string.calendar_sync_no_bookmarks),
			modifier = Modifier.padding(16.dp)
		)
		return
	}

	val bookmarkConfigs = settings.calendarSyncBookmarksList.associateBy { it.element }

	bookmarks.forEach { bookmark ->
		val element = bookmark.toPeriodElement()
		if (element != null) {
			val config = bookmarkConfigs[bookmark]
			val enabled = config?.enabled ?: true
			val color = config?.color ?: 0

			BookmarkRow(
				element = element,
				enabled = enabled,
				color = color,
				masterDataRepository = masterDataRepository,
				onEnabledChange = { newEnabled ->
					scope.launch {
						viewModel.userSettingsRepository.updateSettings {
							updateCalendarSyncBookmark(bookmark, newEnabled, color)
						}
						viewModel.onCalendarSyncSettingsChanged()
					}
				},
				onColorChange = { newColor ->
					scope.launch {
						viewModel.userSettingsRepository.updateSettings {
							updateCalendarSyncBookmark(bookmark, enabled, newColor ?: 0)
						}
						viewModel.onCalendarSyncSettingsChanged()
					}
				}
			)
		}
	}
}

@Composable
private fun BookmarkRow(
	element: PeriodElement,
	enabled: Boolean,
	color: Int,
	masterDataRepository: com.sapuseven.untis.data.repository.MasterDataRepository,
	onEnabledChange: (Boolean) -> Unit,
	onColorChange: (Int?) -> Unit,
) {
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
			ColorPickerButton(color = color, onColorChange = onColorChange)
		}
	)
}

private fun UserSettings.Builder.updateCalendarSyncBookmark(
	element: TimetableElement,
	enabled: Boolean,
	color: Int,
) {
	val existingIndex = calendarSyncBookmarksList.indexOfFirst { it.element == element }
	if (existingIndex >= 0) {
		val existing = getCalendarSyncBookmarks(existingIndex)
		setCalendarSyncBookmarks(
			existingIndex,
			CalendarSyncBookmark.newBuilder(existing)
				.setEnabled(enabled)
				.setColor(color)
				.build()
		)
	} else {
		addCalendarSyncBookmarks(
			CalendarSyncBookmark.newBuilder()
				.setElement(element)
				.setEnabled(enabled)
				.setColor(color)
				.build()
		)
	}
}

private fun UserSettings.Builder.removeCalendarSyncBookmark(bookmark: CalendarSyncBookmark) {
	val index = calendarSyncBookmarksList.indexOfFirst { it.element == bookmark.element }
	if (index >= 0) {
		removeCalendarSyncBookmarks(index)
	}
}
