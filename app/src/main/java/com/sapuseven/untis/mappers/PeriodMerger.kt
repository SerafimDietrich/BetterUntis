package com.sapuseven.untis.mappers

import com.sapuseven.untis.api.model.untis.masterdata.timegrid.Day
import com.sapuseven.untis.api.model.untis.timetable.Period
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * Merges multi-hour periods using the same logic as the timetable view.
 * Extracted from [TimetableMapper] so it can be shared with other consumers
 * (e.g. the calendar sync) without a parallel implementation.
 */
object PeriodMerger {

	fun mergePeriods(periods: List<Period>, days: List<Day>): List<Period> {
		val maxUnits = days.maxOfOrNull { it.units.size } ?: 0
		val itemGrid: Array<Array<MutableList<Period>>> =
			Array(days.size) { Array(maxUnits) { mutableListOf() } }
		val leftover: MutableList<Period> = mutableListOf()

		val firstDayOfWeek = DayOfWeek.MONDAY
		val unitStartIndices = days.map { day -> unitIndices(day, start = true) }
		val unitEndIndices = days.map { day -> unitIndices(day, start = false) }

		periods.forEach { item ->
			val startDateTime = item.startDateTime
			val endDateTime = item.endDateTime

			val day = endDateTime.dayOfWeek.value - firstDayOfWeek.value

			if (day < 0 || day >= days.size) {
				leftover.add(item)
				return@forEach
			}

			val thisUnitStartIndex = unitStartIndices[day][startDateTime.toLocalTime().truncatedTo(ChronoUnit.MINUTES)] ?: -1
			val thisUnitEndIndex = unitEndIndices[day][endDateTime.toLocalTime().truncatedTo(ChronoUnit.MINUTES)] ?: -1

			if (thisUnitStartIndex != -1 && thisUnitEndIndex != -1) itemGrid[day][thisUnitStartIndex].add(item)
			else leftover.add(item)
		}

		val newItems = itemGrid.flatMap { unitsOfDay ->
			unitsOfDay.flatMapIndexed { unitIndex, items ->
				items.onEach { item ->
					var i = 1
					while (unitIndex + i < unitsOfDay.size && item.mergeWith(unitsOfDay[unitIndex + i])) i++
				}
			}
		}.toMutableList()

		newItems.addAll(leftover) // Add items that didn't fit inside the timegrid. These will always be single lessons.

		return newItems
	}

	private fun unitIndices(day: Day, start: Boolean): Map<LocalTime, Int> {
		val indices = mutableMapOf<LocalTime, Int>()
		day.units.forEachIndexed { index, unit ->
			val time = (if (start) unit.startTime else unit.endTime).truncatedTo(ChronoUnit.MINUTES)
			if (!indices.containsKey(time)) indices[time] = index
		}
		return indices
	}

	private fun Period.mergeWith(items: MutableList<Period>): Boolean {
		var i = 0
		while (i < items.size) {
			val candidate = items[i]
			if (candidate.startDateTime.dayOfYear == startDateTime.dayOfYear && this.equalsIgnoreTime(candidate)) {
				endDateTime = candidate.endDateTime
				items.removeAt(i)
				return true
			}
			i++
		}
		return false
	}
}
