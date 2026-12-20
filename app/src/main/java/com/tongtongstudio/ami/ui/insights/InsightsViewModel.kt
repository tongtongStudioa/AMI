package com.tongtongstudio.ami.ui.insights

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tongtongstudio.ami.data.Repository
import com.tongtongstudio.ami.data.datatables.TtdAchieved
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class InsightsViewModel @Inject constructor(
    val repository: Repository,
) : ViewModel() {

    private val _uiState: MutableStateFlow<InsightsUiState> = MutableStateFlow(InsightsUiState())
    val uiState: StateFlow<InsightsUiState>
        get() = _uiState

    private var periodType: PeriodType = PeriodType.ALL
    private var periodOffset: Int = 0 // 0 = current period, -1 = previous, etc.

    private val _categoryId = MutableLiveData<Long?>(null)
    val categoryId: LiveData<Long?>
        get() = _categoryId

    init {
        viewModelScope.launch {
            repository.getCategories().collect { categories ->
                _uiState.update {
                    it.copy(categories = categories)
                }
            }
        }
        loadInsights()
    }

    private fun calculateDateRange(): Pair<Long, Long> {
        val calendar = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
        }
        val startDate: Long
        val endDate: Long

        when (periodType) {
            PeriodType.WEEK -> {
                calendar.add(Calendar.WEEK_OF_YEAR, periodOffset)
                calendar.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                calendar.set(Calendar.HOUR_OF_DAY, 0)
                calendar.set(Calendar.MINUTE, 0)
                calendar.set(Calendar.SECOND, 0)
                calendar.set(Calendar.MILLISECOND, 0)
                startDate = calendar.timeInMillis

                calendar.add(Calendar.DAY_OF_MONTH, 6)
                calendar.set(Calendar.HOUR_OF_DAY, 23)
                calendar.set(Calendar.MINUTE, 59)
                calendar.set(Calendar.SECOND, 59)
                calendar.set(Calendar.MILLISECOND, 999)
                endDate = calendar.timeInMillis
            }
            PeriodType.MONTH -> {
                calendar.add(Calendar.MONTH, periodOffset)
                calendar.set(Calendar.DAY_OF_MONTH, 1)
                calendar.set(Calendar.HOUR_OF_DAY, 0)
                calendar.set(Calendar.MINUTE, 0)
                calendar.set(Calendar.SECOND, 0)
                calendar.set(Calendar.MILLISECOND, 0)
                startDate = calendar.timeInMillis

                calendar.set(Calendar.DAY_OF_MONTH, calendar.getActualMaximum(Calendar.DAY_OF_MONTH))
                calendar.set(Calendar.HOUR_OF_DAY, 23)
                calendar.set(Calendar.MINUTE, 59)
                calendar.set(Calendar.SECOND, 59)
                calendar.set(Calendar.MILLISECOND, 999)
                endDate = calendar.timeInMillis
            }
            PeriodType.YEAR -> {
                calendar.add(Calendar.YEAR, periodOffset)
                calendar.set(Calendar.DAY_OF_YEAR, 1)
                calendar.set(Calendar.HOUR_OF_DAY, 0)
                calendar.set(Calendar.MINUTE, 0)
                calendar.set(Calendar.SECOND, 0)
                calendar.set(Calendar.MILLISECOND, 0)
                startDate = calendar.timeInMillis

                calendar.set(Calendar.DAY_OF_YEAR, calendar.getActualMaximum(Calendar.DAY_OF_YEAR))
                calendar.set(Calendar.HOUR_OF_DAY, 23)
                calendar.set(Calendar.MINUTE, 59)
                calendar.set(Calendar.SECOND, 59)
                calendar.set(Calendar.MILLISECOND, 999)
                endDate = calendar.timeInMillis
            }
            PeriodType.ALL -> {
                startDate = 0L
                endDate = Long.MAX_VALUE
            }
        }
        return Pair(startDate, endDate)
    }

    private fun bucketAchievementsByPeriod(
        rawList: List<TtdAchieved?>,
        periodType: PeriodType,
        startDate: Long,
        endDate: Long
    ): List<TtdAchieved> {
        val nonNullRaw = rawList.filterNotNull()

        return when (periodType) {
            PeriodType.WEEK -> {
                // Exactly 7 points (Monday to Sunday)
                val cal = Calendar.getInstance().apply {
                    timeInMillis = startDate
                }
                (0..6).map {
                    val dayStart = cal.timeInMillis
                    cal.add(Calendar.DAY_OF_MONTH, 1)
                    val dayEnd = cal.timeInMillis - 1

                    val totalCount = nonNullRaw.filter { it.completionDate in dayStart..dayEnd }
                        .sumOf { it.completedCount.toDouble() }.toFloat()

                    TtdAchieved(completionDate = dayStart, completedCount = totalCount)
                }
            }
            PeriodType.MONTH -> {
                // Exactly 4 points (4 quarters of month)
                val cal = Calendar.getInstance().apply {
                    timeInMillis = startDate
                }
                val maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                val quarter = maxDays / 4.0

                (0..3).map { bucketIdx ->
                    val startDay = (bucketIdx * quarter).toInt() + 1
                    val endDay = if (bucketIdx == 3) maxDays else ((bucketIdx + 1) * quarter).toInt()

                    val startCal = Calendar.getInstance().apply {
                        timeInMillis = startDate
                        set(Calendar.DAY_OF_MONTH, startDay)
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    val endCal = Calendar.getInstance().apply {
                        timeInMillis = startDate
                        set(Calendar.DAY_OF_MONTH, endDay)
                        set(Calendar.HOUR_OF_DAY, 23)
                        set(Calendar.MINUTE, 59)
                        set(Calendar.SECOND, 59)
                        set(Calendar.MILLISECOND, 999)
                    }

                    val totalCount = nonNullRaw.filter { it.completionDate in startCal.timeInMillis..endCal.timeInMillis }
                        .sumOf { it.completedCount.toDouble() }.toFloat()

                    TtdAchieved(completionDate = startCal.timeInMillis, completedCount = totalCount)
                }
            }
            PeriodType.YEAR -> {
                // Exactly 12 points (1 per month)
                (0..11).map { monthIdx ->
                    val monthStartCal = Calendar.getInstance().apply {
                        timeInMillis = startDate
                        set(Calendar.MONTH, monthIdx)
                        set(Calendar.DAY_OF_MONTH, 1)
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    val monthEndCal = Calendar.getInstance().apply {
                        timeInMillis = startDate
                        set(Calendar.MONTH, monthIdx)
                        set(Calendar.DAY_OF_MONTH, monthStartCal.getActualMaximum(Calendar.DAY_OF_MONTH))
                        set(Calendar.HOUR_OF_DAY, 23)
                        set(Calendar.MINUTE, 59)
                        set(Calendar.SECOND, 59)
                        set(Calendar.MILLISECOND, 999)
                    }

                    val totalCount = nonNullRaw.filter { it.completionDate in monthStartCal.timeInMillis..monthEndCal.timeInMillis }
                        .sumOf { it.completedCount.toDouble() }.toFloat()

                    TtdAchieved(completionDate = monthStartCal.timeInMillis, completedCount = totalCount)
                }
            }
            PeriodType.ALL -> {
                emptyList()
            }
        }
    }

    private fun getPeriodLabel(startDate: Long, endDate: Long): String {
        if (periodType == PeriodType.ALL) {
            return "Global (Tout l'historique)"
        }
        val dateFormat = when (periodType) {
            PeriodType.WEEK -> SimpleDateFormat("dd MMM", Locale.getDefault())
            PeriodType.MONTH -> SimpleDateFormat("MMMM yyyy", Locale.getDefault())
            PeriodType.YEAR -> SimpleDateFormat("yyyy", Locale.getDefault())
            PeriodType.ALL -> SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        }
        return "${dateFormat.format(startDate)} - ${dateFormat.format(endDate)}"
    }

    fun setPeriodType(type: PeriodType) {
        periodType = type
        periodOffset = 0
        loadInsights(_categoryId.value)
    }

    fun previousPeriod() {
        if (periodType != PeriodType.ALL) {
            periodOffset--
            loadInsights(_categoryId.value)
        }
    }

    fun nextPeriod() {
        if (periodType != PeriodType.ALL) {
            periodOffset++
            loadInsights(_categoryId.value)
        }
    }

    fun loadInsights(categoryId: Long? = null) = viewModelScope.launch(Dispatchers.IO) {
        val (startDate, endDate) = calculateDateRange()
        val periodLabel = getPeriodLabel(startDate, endDate)

        val isAllTime = periodType == PeriodType.ALL
        val startParam: Long? = if (isAllTime) null else startDate
        val endParam: Long? = if (isAllTime) null else endDate

        val tasksAchievementRate = repository.getTasksAchievementRate(categoryId, startParam, endParam)
        val completedTasksCount = repository.getCompletedTasksCount(categoryId, startParam, endParam)
        val createdTasksCount = repository.getCreatedTasksCount(categoryId, startParam, endParam)
        val projectsAchievementRate = repository.getProjectsAchievementRate(categoryId, startParam, endParam)
        val completedProjectsCount = repository.getCompletedProjectsCount(categoryId, startParam, endParam)
        val timeWorked = repository.getTimeWorked(categoryId, startParam, endParam)
        val ttdMaxStreak = repository.getMaxStreak(categoryId)
        val ttdCurrentMaxStreak = repository.getCurrentMaxStreak(categoryId)
        val accuracyRateEstimation = repository.getAccuracyRateEstimation(categoryId, startDate = startParam, endDate = endParam)
        val onTimeCompletionRate = repository.getOnTimeCompletionRate(categoryId, startParam, endParam)
        val habitCompletionRate = repository.getHabitCompletionRate(categoryId, startParam, endParam)
        val priorityDistribution = repository.getPriorityDistribution(categoryId, startParam, endParam)
        val futureWorkloadCount = repository.getFutureWorkloadCount()
        val timeWorkedDistribution = repository.getTimeWorkedGrouped(categoryId, startParam, endParam)
        val rawAchievements = repository.getCompletedTasksCountByPeriod(categoryId, startDate, endDate)
        val achievementsByPeriod = bucketAchievementsByPeriod(rawAchievements, periodType, startDate, endDate)

        _uiState.update {
            it.copy(
                tasksAchievementRate = tasksAchievementRate,
                completedTasksCount = completedTasksCount,
                createdTasksCount = createdTasksCount,
                completedProjectsCount = completedProjectsCount,
                projectsAchievementRate = projectsAchievementRate,
                timeWorked = timeWorked,
                ttdMaxStreak = ttdMaxStreak,
                ttdCurrentMaxStreak = ttdCurrentMaxStreak,
                accuracyRateEstimation = accuracyRateEstimation,
                onTimeCompletionRate = onTimeCompletionRate,
                habitCompletionRate = habitCompletionRate,
                priorityDistribution = priorityDistribution,
                futureWorkloadCount = futureWorkloadCount,
                timeWorkedDistribution = timeWorkedDistribution,
                achievementsByPeriod = achievementsByPeriod,
                periodType = periodType,
                periodLabel = periodLabel
            )
        }
    }

    fun updateCategoryId(title: String) = viewModelScope.launch {
        val category = repository.getCategoryByTitle(title)
        _categoryId.value = category?.id
        loadInsights(category?.id)
    }

    fun updateCategoryId(id: Long) = viewModelScope.launch {
        val category = repository.getCategoryById(id)
        _categoryId.value = category.id
        loadInsights(category.id)
    }
}
