package com.sapuseven.untis.data.repository

import com.sapuseven.untis.api.client.TimetableApi
import com.sapuseven.untis.api.model.response.PeriodDataResult
import com.sapuseven.untis.api.model.untis.absence.StudentAbsence
import com.sapuseven.untis.api.model.untis.enumeration.ElementType
import com.sapuseven.untis.api.model.untis.timetable.Period
import com.sapuseven.untis.data.cache.DiskCache
import com.sapuseven.untis.data.database.entities.User
import com.sapuseven.untis.data.database.entities.UserDao
import crocodile8.universal_cache.CachedSource
import crocodile8.universal_cache.time.TimeProvider
import kotlinx.serialization.serializer
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Named

interface TimetableRepository {
	fun timetableSource(user: User, notifyOnUpdate: Boolean = true): CachedSource<TimetableParams, List<Period>>
	fun periodDataSource(user: User): CachedSource<Set<Period>, PeriodDataResult>

	suspend fun postLessonTopic(user: User, periodId: Long, lessonTopic: String): Result<Boolean>

	suspend fun postAbsence(
		user: User, periodId: Long, studentId: Long, startTime: LocalTime, endTime: LocalTime
	): Result<List<StudentAbsence>>

	suspend fun deleteAbsence(user: User, absenceId: Long): Result<Boolean>

	suspend fun postAbsencesChecked(user: User, periodIds: Set<Long>): Result<Unit>

	data class TimetableParams(
		val elementId: Long,
		val elementType: ElementType,
		val startDate: LocalDate,
		val endDate: LocalDate = startDate.plusDays(5 /*TODO*/)
	)
}

class UntisTimetableRepository @Inject constructor(
	private val api: TimetableApi,
	@Named("cacheDir") private val cacheDir: File,
	private val timeProvider: TimeProvider,
	private val userDao: UserDao,
	private val timetableUpdateNotifier: TimetableUpdateNotifier,
) : TimetableRepository {
	private val timetableCache: DiskCache<TimetableRepository.TimetableParams, List<Period>> by lazy {
		DiskCache(File(cacheDir, "timetable"), serializer())
	}
	private val periodDataCache: DiskCache<Set<Period>, PeriodDataResult> by lazy {
		DiskCache(File(cacheDir, "periodData"), serializer())
	}
	private val timetableSources = ConcurrentHashMap<Pair<Long, Boolean>, CachedSource<TimetableRepository.TimetableParams, List<Period>>>()
	private val periodDataSources = ConcurrentHashMap<Long, CachedSource<Set<Period>, PeriodDataResult>>()

	override fun timetableSource(user: User, notifyOnUpdate: Boolean): CachedSource<TimetableRepository.TimetableParams, List<Period>> {
		val key = user.id to notifyOnUpdate
		timetableSources[key]?.let { return it }
		val source = CachedSource(
			source = { params ->
				val currentUser = userDao.getByIdWithData(user.id)?.user ?: user
				val timetableResponse = api.getTimetable(
					id = params.elementId,
					type = params.elementType,
					startDate = params.startDate,
					endDate = params.endDate,
					masterDataTimestamp = currentUser.masterDataTimestamp,
					apiUrl = currentUser.jsonRpcApiUrl.toString(),
					user = currentUser.user,
					key = currentUser.key
				)
				userDao.upsertMasterData(currentUser.id, timetableResponse.masterData)
				if (notifyOnUpdate) timetableUpdateNotifier.notify(currentUser)
				return@CachedSource timetableResponse.timetable.periods
			},
			cache = timetableCache,
			timeProvider = timeProvider
		)
		return timetableSources.putIfAbsent(key, source) ?: source
	}

	override fun periodDataSource(user: User): CachedSource<Set<Period>, PeriodDataResult> {
		periodDataSources[user.id]?.let { return it }
		val source = CachedSource(
			source = { params ->
				val currentUser = userDao.getByIdWithData(user.id)?.user ?: user
				api.getPeriodData(
					periodIds = params.map { it.id }.toSet(),
					apiUrl = currentUser.jsonRpcApiUrl.toString(),
					user = currentUser.user,
					key = currentUser.key
				)
			},
			cache = periodDataCache,
			timeProvider = timeProvider
		)
		return periodDataSources.putIfAbsent(user.id, source) ?: source
	}

	override suspend fun postLessonTopic(user: User, periodId: Long, lessonTopic: String): Result<Boolean> {
		return runCatching {
			api.postLessonTopic(
				periodId = periodId,
				lessonTopic = lessonTopic,
				apiUrl = user.jsonRpcApiUrl.toString(),
				user = user.user,
				key = user.key
			)
		}
	}

	override suspend fun postAbsence(user: User, periodId: Long, studentId: Long, startTime: LocalTime, endTime: LocalTime): Result<List<StudentAbsence>> {
		return runCatching {
			api.postAbsence(
				periodId = periodId,
				studentId = studentId,
				startTime = startTime,
				endTime = endTime,
				apiUrl = user.jsonRpcApiUrl.toString(),
				user = user.user,
				key = user.key
			)
		}
	}

	override suspend fun deleteAbsence(user: User, absenceId: Long): Result<Boolean> {
		return runCatching {
			api.deleteAbsence(
				absenceId = absenceId, apiUrl = user.jsonRpcApiUrl.toString(), user = user.user, key = user.key
			)
		}
	}

	override suspend fun postAbsencesChecked(user: User, periodIds: Set<Long>): Result<Unit> {
		return runCatching {
			api.postAbsencesChecked(
				periodIds = periodIds, apiUrl = user.jsonRpcApiUrl.toString(), user = user.user, key = user.key
			)
		}
	}
}
