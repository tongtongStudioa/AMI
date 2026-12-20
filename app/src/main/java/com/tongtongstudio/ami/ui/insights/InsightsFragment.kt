package com.tongtongstudio.ami.ui.insights

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableString
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.ui.setupWithNavController
import com.github.mikephil.charting.animation.Easing
import com.github.mikephil.charting.components.LimitLine
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.components.YAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.github.mikephil.charting.formatter.PercentFormatter
import com.github.mikephil.charting.highlight.Highlight
import com.github.mikephil.charting.listener.OnChartValueSelectedListener
import com.google.android.material.color.MaterialColors
import com.google.android.material.transition.MaterialFadeThrough
import com.tongtongstudio.ami.R
import com.tongtongstudio.ami.data.datatables.Category
import com.tongtongstudio.ami.data.datatables.PriorityDistribution
import com.tongtongstudio.ami.data.datatables.TimeWorkedDistribution
import com.tongtongstudio.ami.data.datatables.TtdAchieved
import com.tongtongstudio.ami.databinding.FragmentInsightsBinding
import com.tongtongstudio.ami.timer.TrackingTimeUtility
import com.tongtongstudio.ami.ui.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

@AndroidEntryPoint
class InsightsFragment : Fragment() {

    private var _binding: FragmentInsightsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: InsightsViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentInsightsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setUpToolbar()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { uiState ->
                    updateUi(uiState)
                }
            }
        }

        initCombinedChart()
        initPieChart()
        initPriorityChart()
        initLineChart(binding.lateCompletionLineChart)
        initLineChart(binding.estimationAccuracyLineChart)

        binding.apply {
            btnPrevPeriod.setOnClickListener { viewModel.previousPeriod() }
            btnNextPeriod.setOnClickListener { viewModel.nextPeriod() }
            chipWeek.setOnClickListener { viewModel.setPeriodType(PeriodType.WEEK) }
            chipMonth.setOnClickListener { viewModel.setPeriodType(PeriodType.MONTH) }
            chipYear.setOnClickListener { viewModel.setPeriodType(PeriodType.YEAR) }
            chipAll.setOnClickListener { viewModel.setPeriodType(PeriodType.ALL) }

            ivInfoOnTime.setOnClickListener {
                showInfoDialog(
                    getString(R.string.on_time_completion_rate_information),
                    "Ce pourcentage indique la proportion de tâches que vous avez accomplies avant ou à la date d'échéance prévue."
                )
            }
            ivInfoAccuracy.setOnClickListener {
                showInfoDialog(
                    getString(R.string.estimation_time_accuracy_information),
                    "Ce taux mesure la justesse entre le temps estimé et le temps réel passé sur vos tâches."
                )
            }
        }
    }

    private fun showInfoDialog(title: String, message: String) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun getPeriodLabels(listTtdAchieved: List<TtdAchieved?>, periodType: PeriodType): List<String> {
        return when (periodType) {
            PeriodType.WEEK -> listTtdAchieved.mapNotNull { it?.completionDate }
                .map { SimpleDateFormat("E", Locale.getDefault()).format(it) }
            PeriodType.MONTH -> listOf("Sem 1", "Sem 2", "Sem 3", "Sem 4")
            PeriodType.YEAR -> listOf(
                "Janv", "Févr", "Mars", "Avr", "Mai", "Juin",
                "Juil", "Août", "Sept", "Oct", "Nov", "Déc"
            )
            PeriodType.ALL -> listTtdAchieved.mapNotNull { it?.completionDate }
                .map { SimpleDateFormat("dd MMM yy", Locale.getDefault()).format(it) }
        }
    }

    private fun setAverageLimitLine(
        axisLeft: YAxis,
        averageValue: Float,
        label: String
    ) {
        axisLeft.removeAllLimitLines()
        if (averageValue > 0f) {
            val limitLine = LimitLine(averageValue, label).apply {
                enableDashedLine(10f, 10f, 0f)
                lineWidth = 1.5f
                lineColor = MaterialColors.getColor(requireView(), com.google.android.material.R.attr.colorSecondary)
                textColor = ContextCompat.getColor(requireContext(), R.color.pie_chart_text_color)
                textSize = 9f
            }
            axisLeft.addLimitLine(limitLine)
        }
    }

    fun updateUi(uiState: InsightsUiState) {
        binding.apply {
            tvPeriodLabel.text = uiState.periodLabel
            when (uiState.periodType) {
                PeriodType.WEEK -> chipWeek.isChecked = true
                PeriodType.MONTH -> chipMonth.isChecked = true
                PeriodType.YEAR -> chipYear.isChecked = true
                PeriodType.ALL -> chipAll.isChecked = true
            }

            val isAll = uiState.periodType == PeriodType.ALL
            btnPrevPeriod.isVisible = !isAll
            btnNextPeriod.isVisible = !isAll

            initPopUpMenuCategory(btnChangeCategory1, uiState.categories)
            initPopUpMenuCategory(btnChangeCategory2, uiState.categories)
            tvTaskAchievementRate.text = getString(
                R.string.completion_rate_value,
                uiState.tasksAchievementRate
            )

            tvNbTasksCompleted.text = uiState.completedTasksCount.toString()
            tvNbTasksCreated.text = getString(R.string.nb_tasks_created, uiState.createdTasksCount)
            tvFutureWorkload.text = getString(R.string.future_workload_count, uiState.futureWorkloadCount)
            showPriorityBarChart(uiState.priorityDistribution)

            tvProjectsAchievementRate.text = getString(
                R.string.completion_rate_value,
                uiState.projectsAchievementRate
            )
            tvNbProjectsCompleted.text = uiState.completedProjectsCount.toString()
            tvTimeWorked.text = TrackingTimeUtility.getFormattedTimeWorked(uiState.timeWorked)

            val chartLabels = getPeriodLabels(uiState.achievementsByPeriod, uiState.periodType)

            // Estimation accuracy view visibility & chart
            val hasAccuracy = uiState.accuracyRateEstimation != null
            timeEstimationAccuracyView.isVisible = hasAccuracy
            if (hasAccuracy) {
                val accuracyDefaultText = getString(
                    R.string.completion_rate_value,
                    uiState.accuracyRateEstimation
                )
                tvEstimationTimeAccuracy.text = accuracyDefaultText

                val realEntries = uiState.achievementsByPeriod.mapIndexedNotNull { index, item ->
                    item?.let { Entry(index.toFloat(), it.completedCount) }
                }
                val showChart = !isAll && realEntries.size >= 2
                estimationAccuracyLineChart.isVisible = showChart
                if (showChart) {
                    val avgVal = uiState.accuracyRateEstimation
                    setAverageLimitLine(
                        estimationAccuracyLineChart.axisLeft,
                        avgVal,
                        "Moyenne: ${avgVal.toInt()}%"
                    )
                    showLineChart(
                        estimationAccuracyLineChart,
                        realEntries.map { Entry(it.x, (it.y * 10).coerceIn(0f, 100f)) },
                        getString(R.string.estimation_time_accuracy_information),
                        chartLabels,
                        isPercentage = true,
                        targetTextView = tvEstimationTimeAccuracy,
                        defaultValue = accuracyDefaultText
                    )
                }
            }

            // On-time completion view visibility & chart
            val hasOnTime = uiState.onTimeCompletionRate != null
            onTimeCompletionRateView.isVisible = hasOnTime
            if (hasOnTime) {
                val onTimeDefaultText = getString(
                    R.string.completion_rate_value,
                    uiState.onTimeCompletionRate
                )
                tvOnTimeCompletionTime.text = onTimeDefaultText

                val realEntries = uiState.achievementsByPeriod.mapIndexedNotNull { index, item ->
                    item?.let { Entry(index.toFloat(), it.completedCount) }
                }
                val showChart = !isAll && realEntries.size >= 2
                lateCompletionLineChart.isVisible = showChart
                if (showChart) {
                    val avgVal = uiState.onTimeCompletionRate
                    setAverageLimitLine(
                        lateCompletionLineChart.axisLeft,
                        avgVal,
                        "Moyenne: ${avgVal.toInt()}%"
                    )
                    showLineChart(
                        lateCompletionLineChart,
                        realEntries,
                        getString(R.string.on_time_completion_rate_information),
                        chartLabels,
                        isPercentage = true,
                        targetTextView = tvOnTimeCompletionTime,
                        defaultValue = onTimeDefaultText
                    )
                }
            }

            tvCurrentMaxStreak.text =
                uiState.ttdCurrentMaxStreak?.streak?.toString() ?: getString(R.string.no_information)
            tvMaxStreak.text =
                uiState.ttdMaxStreak?.streak?.toString() ?: getString(R.string.no_information)

            tvHabitCompletionRate.text = if (uiState.habitCompletionRate != null)
                getString(
                    R.string.completion_rate_value,
                    uiState.habitCompletionRate
                ) else getString(R.string.no_information)

            // Task achievements by period (Bar chart container) visibility
            val showBarChart = !isAll && uiState.achievementsByPeriod.size >= 2
            tasksAchievementByPeriod.isVisible = showBarChart
            if (showBarChart) {
                showCombinedChart(
                    uiState.achievementsByPeriod,
                    uiState.periodType,
                    targetTextView = tvNbTasksCompleted,
                    defaultValue = uiState.completedTasksCount.toString()
                )
            }

            // Time worked distribution section visibility: hidden in ALL mode or if timeWorked == 0
            val showPieChart = !isAll && uiState.timeWorked > 0L && uiState.timeWorkedDistribution.isNotEmpty()
            workTimeCommittementSection.isVisible = showPieChart
            if (showPieChart) {
                showPieChart(uiState.timeWorkedDistribution)
            }
        }
    }

    private fun initPopUpMenuCategory(button: ImageButton, categories: List<Category>) {
        val dropDownMenu = PopupMenu(requireContext(), button)
        dropDownMenu.menu.clear()
        dropDownMenu.menu.add(getString(R.string.all))
        for (category in categories) {
            dropDownMenu.menu.add(category.title)
        }
        button.setOnClickListener {
            dropDownMenu.show()
        }
        dropDownMenu.setOnMenuItemClickListener {
            viewModel.updateCategoryId(it.title.toString())
            true
        }
    }

    private fun initCombinedChart() {
        binding.apply {
            achievementCombinedChart.description.isEnabled = false
            achievementCombinedChart.setDrawGridBackground(false)
            achievementCombinedChart.setDrawBarShadow(false)

            achievementCombinedChart.xAxis.setDrawGridLines(false)
            achievementCombinedChart.xAxis.granularity = 1f
            achievementCombinedChart.xAxis.isGranularityEnabled = true

            achievementCombinedChart.axisLeft.setDrawGridLines(true)
            achievementCombinedChart.axisLeft.axisMinimum = 0f
            achievementCombinedChart.axisLeft.valueFormatter = object : com.github.mikephil.charting.formatter.ValueFormatter() {
                override fun getFormattedValue(value: Float): String {
                    return value.toInt().toString()
                }
            }
            achievementCombinedChart.axisRight.isEnabled = false

            binding.achievementCombinedChart.axisLeft.textColor =
                ContextCompat.getColor(requireContext(), R.color.pie_chart_text_color)
            achievementCombinedChart.isScaleYEnabled = false
            achievementCombinedChart.isScaleXEnabled = false

            achievementCombinedChart.legend.textColor =
                ContextCompat.getColor(requireContext(), R.color.pie_chart_text_color)

            val xAxis = binding.achievementCombinedChart.xAxis
            xAxis.labelRotationAngle = -45F
            xAxis.position = XAxis.XAxisPosition.BOTTOM
            xAxis.textSize = 9F
            xAxis.textColor = ContextCompat.getColor(requireContext(), R.color.pie_chart_text_color)

            binding.achievementCombinedChart.legend.isEnabled = false
        }
    }

    private fun initBarDataSet(barDataSet: BarDataSet) {
        barDataSet.setDrawValues(true)
        barDataSet.color = MaterialColors.getColor(requireView(), R.attr.colorPrimary)
    }

    private fun showCombinedChart(
        listTtdAchieved: List<TtdAchieved?>,
        periodType: PeriodType,
        targetTextView: TextView,
        defaultValue: String
    ) {
        val entries = listTtdAchieved.mapIndexedNotNull { index, value ->
            value?.let { BarEntry(index.toFloat(), it.completedCount) }
        }
        val labels = getPeriodLabels(listTtdAchieved, periodType)

        binding.achievementCombinedChart.xAxis.valueFormatter = IndexAxisValueFormatter(labels)
        binding.achievementCombinedChart.xAxis.labelCount = entries.size

        val maxVal = entries.maxOfOrNull { it.y } ?: 0f
        binding.achievementCombinedChart.axisLeft.axisMinimum = 0f
        binding.achievementCombinedChart.axisLeft.axisMaximum = (maxVal * 1.25f).coerceAtLeast(5f)

        val avgCount = if (entries.isNotEmpty()) entries.map { it.y }.average().toFloat() else 0f
        setAverageLimitLine(
            binding.achievementCombinedChart.axisLeft,
            avgCount,
            "Moyenne: ${String.format(Locale.getDefault(), "%.1f", avgCount)}"
        )

        val barDataSet = BarDataSet(entries, "")
        barDataSet.valueTextColor =
            ContextCompat.getColor(requireContext(), R.color.pie_chart_text_color)
        barDataSet.valueFormatter = object : com.github.mikephil.charting.formatter.ValueFormatter() {
            override fun getFormattedValue(value: Float): String {
                return value.toInt().toString()
            }
        }
        initBarDataSet(barDataSet)

        binding.achievementCombinedChart.setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
            override fun onValueSelected(e: Entry?, h: Highlight?) {
                if (e != null) {
                    val formattedVal = e.y.toInt().toString()
                    val span = SpannableString(formattedVal)
                    span.setSpan(
                        StyleSpan(Typeface.BOLD),
                        0,
                        span.length,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    targetTextView.text = span
                }
            }

            override fun onNothingSelected() {
                targetTextView.text = defaultValue
            }
        })

        val barData = BarData(barDataSet)
        barData.barWidth = 0.3F
        binding.achievementCombinedChart.animateY(800, Easing.EaseInOutQuad)
        binding.achievementCombinedChart.data = barData
        binding.achievementCombinedChart.invalidate()
    }

    private fun initPriorityChart() {
        binding.priorityBarChart.apply {
            description.isEnabled = false
            setDrawGridBackground(false)
            setDrawBarShadow(false)
            xAxis.setDrawGridLines(false)
            xAxis.granularity = 1f
            xAxis.isGranularityEnabled = true
            xAxis.position = XAxis.XAxisPosition.BOTTOM
            xAxis.textSize = 9F
            xAxis.textColor = ContextCompat.getColor(requireContext(), R.color.pie_chart_text_color)
            xAxis.valueFormatter = IndexAxisValueFormatter(listOf("Élevée (7-9)", "Moyenne (4-6)", "Faible (1-3)"))

            axisLeft.setDrawGridLines(true)
            axisLeft.axisMinimum = 0f
            axisLeft.axisMaximum = 100f
            axisLeft.textColor = ContextCompat.getColor(requireContext(), R.color.pie_chart_text_color)
            axisLeft.valueFormatter = object : com.github.mikephil.charting.formatter.ValueFormatter() {
                override fun getFormattedValue(value: Float): String {
                    return "${value.toInt()}%"
                }
            }
            axisRight.isEnabled = false
            legend.isEnabled = false
            isScaleYEnabled = false
            isScaleXEnabled = false
        }
    }

    private fun showPriorityBarChart(distribution: PriorityDistribution) {
        val total = distribution.totalCount.toFloat()
        val highPct = if (total > 0f) (distribution.highCount * 100f) / total else 0f
        val medPct = if (total > 0f) (distribution.mediumCount * 100f) / total else 0f
        val lowPct = if (total > 0f) (distribution.lowCount * 100f) / total else 0f

        val entries = listOf(
            BarEntry(0f, highPct),
            BarEntry(1f, medPct),
            BarEntry(2f, lowPct)
        )

        val barDataSet = BarDataSet(entries, "").apply {
            valueTextColor = ContextCompat.getColor(requireContext(), R.color.pie_chart_text_color)
            valueFormatter = object : com.github.mikephil.charting.formatter.ValueFormatter() {
                override fun getFormattedValue(value: Float): String {
                    return "${value.toInt()}%"
                }
            }
            color = MaterialColors.getColor(requireView(), R.attr.colorPrimary)
        }

        val barData = BarData(barDataSet)
        barData.barWidth = 0.4f
        binding.priorityBarChart.data = barData
        binding.priorityBarChart.animateY(800, Easing.EaseInOutQuad)
        binding.priorityBarChart.invalidate()
    }

    private fun getTimeWorkedDistributionEntries(listTimeWorkedDistribution: List<TimeWorkedDistribution>): List<PieEntry> {
        val arrayListEntries = ArrayList<PieEntry>()
        for (detail in listTimeWorkedDistribution) {
            if (detail.totalTimeWorked != null)
                arrayListEntries.add(
                    PieEntry(
                        detail.totalTimeWorked.toFloat(),
                        detail.title ?: getString(R.string.others)
                    )
                )
        }
        return arrayListEntries
    }

    private fun showPieChart(listTimeWorkedDistribution: List<TimeWorkedDistribution>) {
        val pieEntries = getTimeWorkedDistributionEntries(listTimeWorkedDistribution)
        val colors: ArrayList<Int> = ArrayList()
        colors.add(ContextCompat.getColor(requireContext(), R.color.pie_chart_color_1))
        colors.add(ContextCompat.getColor(requireContext(), R.color.pie_chart_color_2))
        colors.add(ContextCompat.getColor(requireContext(), R.color.pie_chart_color_3))
        colors.add(ContextCompat.getColor(requireContext(), R.color.pie_chart_color_4))
        colors.add(ContextCompat.getColor(requireContext(), R.color.pie_chart_color_5))
        colors.add(ContextCompat.getColor(requireContext(), R.color.pie_chart_color_6))
        colors.add(ContextCompat.getColor(requireContext(), R.color.pie_chart_color_7))

        val pieDataSet = PieDataSet(pieEntries, getString(R.string.distribution_of_time_worked))
        pieDataSet.valueTextSize = 9f
        pieDataSet.colors = colors
        val pieData = PieData(pieDataSet)
        pieData.setDrawValues(true)
        pieData.setValueFormatter(PercentFormatter(binding.pieChart))
        pieData.setValueTextColor(
            ContextCompat.getColor(
                requireContext(),
                R.color.pie_chart_text_color
            )
        )
        binding.pieChart.animateY(850, Easing.EaseInOutQuad)
        binding.pieChart.data = pieData
        binding.pieChart.invalidate()
    }

    private fun initPieChart() {
        binding.apply {
            pieChart.setUsePercentValues(true)
            pieChart.description.isEnabled = false
            binding.pieChart.isRotationEnabled = false
            pieChart.dragDecelerationFrictionCoef = 0.9f
            pieChart.rotationAngle = 0F
            pieChart.legend.textColor =
                ContextCompat.getColor(requireContext(), R.color.pie_chart_text_color)
            pieChart.setEntryLabelColor(
                ContextCompat.getColor(
                    requireContext(),
                    R.color.pie_chart_text_color
                )
            )
            pieChart.setDrawEntryLabels(false)

            pieChart.setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
                override fun onValueSelected(e: Entry?, h: Highlight?) {
                    val pieEntry = e as? PieEntry
                    if (pieEntry != null) {
                        val formattedTime = TrackingTimeUtility.getFormattedTimeWorked(pieEntry.value.toLong())
                        val labelText = "${pieEntry.label} : $formattedTime"
                        Toast.makeText(requireContext(), labelText, Toast.LENGTH_SHORT).show()
                        pieChart.centerText = labelText
                        pieChart.setCenterTextSize(12f)
                        pieChart.setCenterTextColor(
                            ContextCompat.getColor(requireContext(), R.color.pie_chart_text_color)
                        )
                    }
                }

                override fun onNothingSelected() {
                    pieChart.centerText = ""
                }
            })

            pieChart.isHighlightPerTapEnabled = true
            pieChart.setHoleColor(Color.TRANSPARENT)
        }
    }

    private fun initLineChart(lineChart: com.github.mikephil.charting.charts.LineChart) {
        lineChart.apply {
            description.isEnabled = false
            setDrawGridBackground(false)
            xAxis.setDrawGridLines(false)
            xAxis.position = XAxis.XAxisPosition.BOTTOM
            xAxis.textSize = 9F
            xAxis.textColor = ContextCompat.getColor(requireContext(), R.color.pie_chart_text_color)
            xAxis.granularity = 1f
            xAxis.isGranularityEnabled = true

            axisLeft.setDrawGridLines(true)
            axisLeft.textColor = ContextCompat.getColor(requireContext(), R.color.pie_chart_text_color)
            axisLeft.axisMinimum = 0f

            axisRight.isEnabled = false
            legend.isEnabled = false
            isScaleYEnabled = false
            isScaleXEnabled = false
        }
    }

    private fun showLineChart(
        lineChart: com.github.mikephil.charting.charts.LineChart,
        entries: List<Entry>,
        label: String,
        labels: List<String> = emptyList(),
        isPercentage: Boolean = true,
        targetTextView: TextView,
        defaultValue: String
    ) {
        if (labels.isNotEmpty()) {
            lineChart.xAxis.valueFormatter = IndexAxisValueFormatter(labels)
            lineChart.xAxis.labelCount = labels.size
            lineChart.xAxis.labelRotationAngle = -45F
        }

        if (isPercentage) {
            lineChart.axisLeft.axisMinimum = 0f
            lineChart.axisLeft.axisMaximum = 100f
        }

        val dataSet = LineDataSet(entries, label).apply {
            color = MaterialColors.getColor(requireView(), R.attr.colorPrimary)
            setCircleColor(MaterialColors.getColor(requireView(), R.attr.colorPrimary))
            lineWidth = 2.5f
            circleRadius = 4f
            setDrawValues(false)
            mode = LineDataSet.Mode.LINEAR
            setDrawFilled(true)
            fillColor = MaterialColors.getColor(requireView(), R.attr.colorPrimary)
            fillAlpha = 35

            // Remove crosshair pointers/lines
            setDrawHighlightIndicators(false)
        }

        lineChart.setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
            override fun onValueSelected(e: Entry?, h: Highlight?) {
                if (e != null) {
                    val formattedVal = if (isPercentage) "${e.y.toInt()}%" else e.y.toString()
                    val span = SpannableString(formattedVal)
                    span.setSpan(
                        StyleSpan(Typeface.BOLD),
                        0,
                        span.length,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    targetTextView.text = span
                }
            }

            override fun onNothingSelected() {
                targetTextView.text = defaultValue
            }
        })

        lineChart.data = LineData(dataSet)
        lineChart.animateX(800, Easing.EaseInOutQuad)
        lineChart.invalidate()
    }

    private fun setUpToolbar() {
        val mainActivity = activity as MainActivity
        mainActivity.setSupportActionBar(binding.toolbar)

        val navController = findNavController()
        val appBarConfiguration = mainActivity.appBarConfiguration

        binding.toolbar.setupWithNavController(navController, appBarConfiguration).apply {
            exitTransition = MaterialFadeThrough().apply {
                duration = resources.getInteger(R.integer.middle_duration).toLong()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
