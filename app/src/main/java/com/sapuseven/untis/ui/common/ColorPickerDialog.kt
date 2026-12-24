package com.sapuseven.untis.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sapuseven.untis.R

/**
 * Simple color picker dialog with preset colors.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerDialog(
	initialColor: Int?,
	onColorSelected: (Int?) -> Unit,
	onDismiss: () -> Unit,
) {
	val presetColors = listOf(
		0xFF2196F3.toInt(), // Blue
		0xFFF44336.toInt(), // Red
		0xFF4CAF50.toInt(), // Green
		0xFFFF9800.toInt(), // Orange
		0xFF9C27B0.toInt(), // Purple
		0xFF00BCD4.toInt(), // Cyan
		0xFFFFEB3B.toInt(), // Yellow
		0xFF795548.toInt(), // Brown
		0xFF607D8B.toInt(), // Blue Grey
		0xFFE91E63.toInt(), // Pink
		0xFF3F51B5.toInt(), // Indigo
		0xFF009688.toInt(), // Teal
	)

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(stringResource(R.string.preferences_default_color)) },
		text = {
			FlowRow(
				modifier = Modifier.padding(8.dp),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				// Default (no color) option
				Box(
					modifier = Modifier
						.size(48.dp)
						.background(Color.Gray, CircleShape)
						.clickable { onColorSelected(null) }
				)
				presetColors.forEach { colorInt ->
					Box(
						modifier = Modifier
							.size(48.dp)
							.background(Color(colorInt), CircleShape)
							.clickable { onColorSelected(colorInt) }
				)
				}
			}
		},
		confirmButton = {
			TextButton(onClick = onDismiss) {
				Text(stringResource(R.string.all_close))
			}
		}
	)
}
