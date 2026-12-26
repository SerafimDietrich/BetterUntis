package com.sapuseven.untis.services

import com.sapuseven.untis.api.model.untis.UserData
import com.sapuseven.untis.api.model.untis.masterdata.TimeGrid
import com.sapuseven.untis.data.database.entities.User
import com.sapuseven.untis.data.repository.UserRepository
import com.sapuseven.untis.data.repository.UserSettingsRepository
import com.sapuseven.untis.data.settings.model.UserSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.hamcrest.CoreMatchers.`is`
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import java.time.Clock

class WeekLogicServiceTest {

	private fun createUser(id: Long = 1L): User = User(
		id = id,
		apiHost = "example.com",
		timeGrid = TimeGrid(days = emptyList()),
		masterDataTimestamp = 0L,
		userData = UserData(
			elemId = id,
			elemType = null,
			displayName = "Test",
			schoolName = "Test School",
			departmentId = 0L,
		),
	)

	private suspend fun waitForWeekLength(service: WeekLogicService, expected: Int, timeoutMs: Long = 2000) {
		val start = System.currentTimeMillis()
		while (service.weekLength != expected && System.currentTimeMillis() - start < timeoutMs) {
			delay(10)
		}
	}

	@Test
	fun weekLength_defaultsTo5() = runBlocking {
		val userState = MutableStateFlow<UserRepository.UserState>(UserRepository.UserState.NoUsers)
		val userRepository = mock(UserRepository::class.java)
		`when`(userRepository.userState).thenReturn(userState)

		val settingsFlow = MutableStateFlow(UserSettings.getDefaultInstance())
		val settingsRepository = mock(UserSettingsRepository::class.java)
		`when`(settingsRepository.getSettings(1L)).thenReturn(settingsFlow)

		val service = WeekLogicServiceImpl(Clock.systemUTC(), userRepository, settingsRepository)

		userState.value = UserRepository.UserState.User(createUser(1L))

		waitForWeekLength(service, 5)
		assertThat(service.weekLength, `is`(5))
	}

	@Test
	fun weekLength_7WhenSettingIs7() = runBlocking {
		val userState = MutableStateFlow<UserRepository.UserState>(UserRepository.UserState.NoUsers)
		val userRepository = mock(UserRepository::class.java)
		`when`(userRepository.userState).thenReturn(userState)

		val settings = UserSettings.newBuilder().setWeekCustomLength(7.0f).build()
		val settingsFlow = MutableStateFlow(settings)
		val settingsRepository = mock(UserSettingsRepository::class.java)
		`when`(settingsRepository.getSettings(1L)).thenReturn(settingsFlow)

		val service = WeekLogicServiceImpl(Clock.systemUTC(), userRepository, settingsRepository)

		userState.value = UserRepository.UserState.User(createUser(1L))

		waitForWeekLength(service, 7)
		assertThat(service.weekLength, `is`(7))
	}

	@Test
	fun weekLength_updatesWhenSettingsChange() = runBlocking {
		val userState = MutableStateFlow<UserRepository.UserState>(UserRepository.UserState.NoUsers)
		val userRepository = mock(UserRepository::class.java)
		`when`(userRepository.userState).thenReturn(userState)

		val settingsFlow = MutableStateFlow(UserSettings.getDefaultInstance())
		val settingsRepository = mock(UserSettingsRepository::class.java)
		`when`(settingsRepository.getSettings(1L)).thenReturn(settingsFlow)

		val service = WeekLogicServiceImpl(Clock.systemUTC(), userRepository, settingsRepository)

		userState.value = UserRepository.UserState.User(createUser(1L))
		waitForWeekLength(service, 5)
		assertThat(service.weekLength, `is`(5))

		settingsFlow.value = UserSettings.newBuilder().setWeekCustomLength(7.0f).build()
		waitForWeekLength(service, 7)
		assertThat(service.weekLength, `is`(7))

		settingsFlow.value = UserSettings.getDefaultInstance()
		waitForWeekLength(service, 5)
		assertThat(service.weekLength, `is`(5))
	}

	@Test
	fun weekLength_5ForAnyValueOtherThan7() = runBlocking {
		val userState = MutableStateFlow<UserRepository.UserState>(UserRepository.UserState.NoUsers)
		val userRepository = mock(UserRepository::class.java)
		`when`(userRepository.userState).thenReturn(userState)

		val settings = UserSettings.newBuilder().setWeekCustomLength(5.0f).build()
		val settingsFlow = MutableStateFlow(settings)
		val settingsRepository = mock(UserSettingsRepository::class.java)
		`when`(settingsRepository.getSettings(1L)).thenReturn(settingsFlow)

		val service = WeekLogicServiceImpl(Clock.systemUTC(), userRepository, settingsRepository)

		userState.value = UserRepository.UserState.User(createUser(1L))

		waitForWeekLength(service, 5)
		assertThat(service.weekLength, `is`(5))
	}
}
