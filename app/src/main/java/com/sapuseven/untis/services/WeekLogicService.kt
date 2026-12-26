package com.sapuseven.untis.services

import com.sapuseven.untis.data.repository.UserSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import javax.inject.Inject

interface WeekLogicService {
	val weekLength: Int

	fun currentWeekStartDate(): LocalDate
}

class WeekLogicServiceImpl @Inject constructor(
	val clock: Clock,
	settingsRepository: UserSettingsRepository,
) : WeekLogicService {
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

	@Volatile
	private var cachedWeekLength: Int = 5

	init {
		scope.launch {
			settingsRepository.getAllSettings().collect { settings ->
				val userSettings = settings.userSettingsMap.values.firstOrNull()
				cachedWeekLength = if (userSettings?.weekCustomLength == 7.0f) 7 else 5
			}
		}
	}

	override val weekLength: Int
		get() = cachedWeekLength

	override fun currentWeekStartDate(): LocalDate {
		return now().with(DayOfWeek.MONDAY).run {
			if (plusDays(weekLength.toLong() - 1).isBefore(now()))
				plusWeeks(1)
			else this
		}
	}

	private fun now() = LocalDate.now()
}
