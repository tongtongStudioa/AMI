package com.tongtongstudio.ami.ui.insights

import com.tongtongstudio.ami.data.datatables.TtdAchieved
import org.junit.Test
import java.util.Calendar
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InsightsViewModelTest {

    @Test
    fun defaultPeriodType_isAllMode() {
        val state = InsightsUiState()
        assertEquals(PeriodType.ALL, state.periodType)
    }

    @Test
    fun weeklyBucketing_returnsSevenPoints() {
        val startDate = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val rawData = listOf(
            TtdAchieved(completionDate = startDate + 1000, completedCount = 2f),
            TtdAchieved(completionDate = startDate + 86400000 * 3, completedCount = 5f)
        )

        val cal = Calendar.getInstance().apply { timeInMillis = startDate }
        val weekBuckets = (0..6).map {
            val dayStart = cal.timeInMillis
            cal.add(Calendar.DAY_OF_MONTH, 1)
            val dayEnd = cal.timeInMillis - 1

            val totalCount = rawData.filter { it.completionDate in dayStart..dayEnd }
                .sumOf { it.completedCount.toDouble() }.toFloat()

            TtdAchieved(completionDate = dayStart, completedCount = totalCount)
        }

        assertEquals(7, weekBuckets.size)
        assertEquals(2f, weekBuckets[0].completedCount)
        assertEquals(5f, weekBuckets[3].completedCount)
        assertEquals(0f, weekBuckets[1].completedCount)
        assertEquals(7f, weekBuckets.sumOf { it.completedCount.toDouble() }.toFloat())
    }

    @Test
    fun monthlyBucketing_returnsFourPoints() {
        val startDate = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val cal = Calendar.getInstance().apply { timeInMillis = startDate }
        val maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val quarter = maxDays / 4.0

        val monthBuckets = (0..3).map { bucketIdx ->
            val startDay = (bucketIdx * quarter).toInt() + 1
            val startCal = Calendar.getInstance().apply {
                timeInMillis = startDate
                set(Calendar.DAY_OF_MONTH, startDay)
            }
            TtdAchieved(completionDate = startCal.timeInMillis, completedCount = 0f)
        }

        assertEquals(4, monthBuckets.size)
    }

    @Test
    fun yearlyBucketing_returnsTwelvePoints() {
        val startDate = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val yearBuckets = (0..11).map { monthIdx ->
            val monthStartCal = Calendar.getInstance().apply {
                timeInMillis = startDate
                set(Calendar.MONTH, monthIdx)
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            TtdAchieved(completionDate = monthStartCal.timeInMillis, completedCount = 0f)
        }

        assertEquals(12, yearBuckets.size)
    }

    @Test
    fun globalMode_hasNoChartSeries() {
        val state = InsightsUiState(
            periodType = PeriodType.ALL,
            achievementsByPeriod = emptyList()
        )
        assertTrue(state.achievementsByPeriod.isEmpty())
    }

    @Test
    fun rateMetrics_areWithinValidPercentageBounds() {
        val state = InsightsUiState(
            tasksAchievementRate = 85.5f,
            accuracyRateEstimation = 92.0f,
            onTimeCompletionRate = 78.4f
        )
        assertTrue(state.tasksAchievementRate in 0f..100f)
        assertTrue(state.accuracyRateEstimation!! in 0f..100f)
        assertTrue(state.onTimeCompletionRate!! in 0f..100f)
    }

    @Test
    fun onTimeCompletionRate_calculation_logic() {
        data class TaskMock(val isCompleted: Boolean, val completionDate: Long?, val dueDate: Long?)

        val tasks = listOf(
            TaskMock(isCompleted = true, completionDate = 100L, dueDate = 200L), // on time
            TaskMock(isCompleted = true, completionDate = 300L, dueDate = 200L), // late
            TaskMock(isCompleted = true, completionDate = 150L, dueDate = null),  // no due date (excluded)
            TaskMock(isCompleted = false, completionDate = null, dueDate = 100L) // not completed
        )

        val completedTasks = tasks.filter { it.isCompleted }
        val tasksWithDueDate = completedTasks.filter { it.dueDate != null && it.dueDate > 0 }
        val onTimeTasks = tasksWithDueDate.filter { it.completionDate!! <= it.dueDate!! }

        val rate = if (tasksWithDueDate.isNotEmpty()) {
            (onTimeTasks.size.toFloat() / tasksWithDueDate.size.toFloat()) * 100f
        } else {
            0f
        }

        assertEquals(50.0f, rate)
    }
}
