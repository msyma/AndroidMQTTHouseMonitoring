package com.example.myhouse

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.example.myhouse.databinding.FragmentSecondBinding
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.ValueFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

class SecondFragment : Fragment() {

    private var _binding: FragmentSecondBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSecondBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        configureEmptyChart()
        setupClickListeners()
        observeMqttState()
    }

    private fun configureEmptyChart() {
        val chart = binding.lineChart
        chart.description.isEnabled = false
        chart.setNoDataText(getString(R.string.chart_no_data_placeholder))
        chart.setNoDataTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
        chart.setTouchEnabled(true)
        chart.isDragEnabled = true
        chart.setScaleEnabled(true)
        chart.setPinchZoom(true)
        chart.setExtraOffsets(4f, 8f, 12f, 12f)
    }

    private fun setupClickListeners() {
        binding.buttonChart.setOnClickListener {
            drawChart(showEmptyToast = true)
        }

        binding.buttonMemory.setOnClickListener {
            if (!MqttClientManager.isConnected()) {
                Toast.makeText(requireContext(), getString(R.string.no_mqtt_connection), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val currentDiskUsage = MqttClientManager.diskUsage.value
            binding.textviewMemory.text = currentDiskUsage.ifBlank {
                getString(R.string.waiting_for_data)
            }

            viewLifecycleOwner.lifecycleScope.launch {
                // NOTE (Security): Server request details are not available in the public repository.
                MqttClientManager.requestDiskUsage()
            }
        }

        binding.refreshSession.setOnClickListener {
            binding.refreshSession.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                MqttClientManager.disconnect()
                if (_binding != null) {
                    findNavController().navigate(R.id.action_SecondFragment_to_FirstFragment)
                }
            }
        }

        binding.buttonFront.setOnClickListener { openCamera("front") }
        binding.buttonFront2.setOnClickListener { openCamera("front2") }
        binding.buttonEast.setOnClickListener { openCamera("east") }
        binding.buttonWest.setOnClickListener { openCamera("west") }
        binding.buttonEnter.setOnClickListener { openCamera("enter") }
    }

    private fun observeMqttState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    MqttClientManager.connectionState.collect { state ->
                        val connected = state == ConnectionState.CONNECTED
                        setControlsEnabled(connected)
                        updateConnectionBadge(state)
                    }
                }
                launch {
                    MqttClientManager.diskUsage.collect { usage ->
                        if (usage.isNotBlank()) {
                            binding.textviewMemory.text = usage.trim()
                        }
                    }
                }
                launch {
                    MqttClientManager.isStdListReady.collect { ready ->
                        if (ready) {
                            drawChart(showEmptyToast = false)
                        }
                    }
                }
            }
        }
    }

    private fun updateConnectionBadge(state: ConnectionState) {
        val (labelRes, dotColorRes) = when (state) {
            ConnectionState.CONNECTED -> R.string.status_connected to R.color.accent_emerald
            ConnectionState.CONNECTING -> R.string.status_connecting to R.color.accent_amber
            ConnectionState.CONNECTION_LOST -> R.string.status_reconnecting to R.color.accent_amber
            ConnectionState.DISCONNECTED -> R.string.status_disconnected to R.color.accent_danger
        }
        val color = ContextCompat.getColor(requireContext(), dotColorRes)
        binding.textviewConnectionStatus.text = getString(labelRes)
        binding.textviewConnectionStatus.setTextColor(color)
        binding.statusDot.backgroundTintList = ColorStateList.valueOf(color)
    }

    private fun setControlsEnabled(isEnabled: Boolean) {
        val alpha = if (isEnabled) 1.0f else 0.45f
        listOf(
            binding.buttonMemory,
            binding.buttonChart,
            binding.buttonFront,
            binding.buttonFront2,
            binding.buttonEast,
            binding.buttonWest,
            binding.buttonEnter
        ).forEach { button ->
            button.isEnabled = isEnabled
            button.alpha = alpha
        }
    }

    private fun openCamera(cameraName: String) {
        if (!MqttClientManager.isConnected()) {
            Toast.makeText(requireContext(), getString(R.string.no_mqtt_connection), Toast.LENGTH_SHORT).show()
            return
        }

        val stdFile = MqttClientManager.getStorageDir(requireContext())?.let {
            File(it, Constants.FILE_NAME_STD)
        }
        if (!MqttClientManager.isStdListReady.value && (stdFile == null || !stdFile.exists())) {
            Toast.makeText(requireContext(), getString(R.string.waiting_for_data), Toast.LENGTH_SHORT).show()
            return
        }

        val args = bundleOf("cameraName" to cameraName)
        findNavController().navigate(R.id.action_SecondFragment_to_ThirdFragment, args)
    }

    private fun drawChart(showEmptyToast: Boolean = true) {
        val storageDir = MqttClientManager.getStorageDir(requireContext())
        if (storageDir == null) {
            if (showEmptyToast) {
                Toast.makeText(requireContext(), getString(R.string.no_chart_data), Toast.LENGTH_SHORT).show()
            }
            return
        }
        val file = File(storageDir, Constants.FILE_NAME_STD)

        viewLifecycleOwner.lifecycleScope.launch {
            val chartResult = withContext(Dispatchers.IO) {
                parseChartData(file)
            }

            if (_binding == null) return@launch

            if (chartResult == null || chartResult.labels.isEmpty()) {
                if (showEmptyToast) {
                    Toast.makeText(requireContext(), getString(R.string.no_chart_data), Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            renderChart(chartResult)
        }
    }

    private data class ChartDataResult(
        val frontEntries: List<Entry>,
        val otherEntries: List<Entry>,
        val labels: List<String>
    )

    private fun parseChartData(file: File): ChartDataResult? {
        if (!file.exists()) return null

        val frontMap = mutableMapOf<String, Int>()
        val otherMap = mutableMapOf<String, Int>()
        val regex = Regex("""\d{8}-\d{2}""")

        try {
            file.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    val match = regex.find(line)?.value ?: return@forEach
                    if (line.contains("front", ignoreCase = true)) {
                        frontMap[match] = (frontMap[match] ?: 0) + 1
                    } else {
                        otherMap[match] = (otherMap[match] ?: 0) + 1
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }

        val allKeys = (frontMap.keys + otherMap.keys).toSortedSet().toList()
        if (allKeys.isEmpty()) return null

        val frontEntries = ArrayList<Entry>(allKeys.size)
        val otherEntries = ArrayList<Entry>(allKeys.size)

        allKeys.forEachIndexed { index, key ->
            frontEntries.add(Entry(index.toFloat(), frontMap[key]?.toFloat() ?: 0f))
            otherEntries.add(Entry(index.toFloat(), otherMap[key]?.toFloat() ?: 0f))
        }

        val labels = allKeys.map { key ->
            if (key.length >= 11) {
                val day = key.substring(6, 8)
                val month = key.substring(4, 6)
                val hour = key.substring(9, 11)
                val monthName = MONTH_MAP[month] ?: month
                "$day $monthName ${hour}h"
            } else {
                key
            }
        }

        return ChartDataResult(frontEntries, otherEntries, labels)
    }

    private fun renderChart(result: ChartDataResult) {
        val ctx = requireContext()
        val emeraldLine = ContextCompat.getColor(ctx, R.color.chart_front_line)
        val emeraldFill = ContextCompat.getColor(ctx, R.color.chart_front_fill)
        val skyLine = ContextCompat.getColor(ctx, R.color.chart_other_line)
        val skyFill = ContextCompat.getColor(ctx, R.color.chart_other_fill)
        val textSecondary = ContextCompat.getColor(ctx, R.color.text_secondary)
        val gridColor = ContextCompat.getColor(ctx, R.color.chart_grid)

        val dataSetFront = LineDataSet(result.frontEntries, "Front").apply {
            color = emeraldLine
            lineWidth = 2.4f
            mode = LineDataSet.Mode.CUBIC_BEZIER
            cubicIntensity = 0.16f
            setDrawCircles(false)
            setDrawValues(false)
            setDrawFilled(true)
            fillColor = emeraldFill
            fillAlpha = 90
            highLightColor = emeraldLine
        }

        val dataSetOther = LineDataSet(result.otherEntries, "Pozostałe").apply {
            color = skyLine
            lineWidth = 2.4f
            mode = LineDataSet.Mode.CUBIC_BEZIER
            cubicIntensity = 0.16f
            setDrawCircles(false)
            setDrawValues(false)
            setDrawFilled(true)
            fillColor = skyFill
            fillAlpha = 90
            highLightColor = skyLine
        }

        val chart = binding.lineChart
        chart.data = LineData(dataSetFront, dataSetOther)

        chart.xAxis.apply {
            position = XAxis.XAxisPosition.BOTTOM
            textColor = textSecondary
            textSize = 10f
            granularity = 1f
            setDrawGridLines(false)
            setDrawAxisLine(false)
            labelRotationAngle = -20f
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String {
                    val index = value.roundToInt()
                    return if (index in result.labels.indices) result.labels[index] else ""
                }
            }
        }

        chart.axisLeft.apply {
            textColor = textSecondary
            textSize = 10f
            axisMinimum = 0f
            gridColor.let { this.gridColor = it }
            setDrawAxisLine(false)
            enableGridDashedLine(8f, 8f, 0f)
        }

        chart.axisRight.isEnabled = false

        chart.legend.apply {
            textColor = textSecondary
            textSize = 12f
            form = Legend.LegendForm.CIRCLE
            verticalAlignment = Legend.LegendVerticalAlignment.TOP
            horizontalAlignment = Legend.LegendHorizontalAlignment.RIGHT
        }

        chart.animateX(350)
        chart.invalidate()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private val MONTH_MAP = mapOf(
            "01" to "Sty",
            "02" to "Lut",
            "03" to "Mar",
            "04" to "Kwi",
            "05" to "Maj",
            "06" to "Cze",
            "07" to "Lip",
            "08" to "Sie",
            "09" to "Wrz",
            "10" to "Paź",
            "11" to "Lis",
            "12" to "Gru"
        )
    }
}
