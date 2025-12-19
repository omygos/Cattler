package com.example.cattler

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.MenuItem
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.cattler.databinding.ActivityDetailBinding
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.ValueFormatter
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

class DetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDetailBinding
    private lateinit var mqttClient: MqttClientHelper
    private var currentCowId: String? = null
    private val timestamps = mutableListOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val cowId = intent.getStringExtra("COW_ID")
        currentCowId = cowId

        if (cowId != null) {
            supportActionBar?.title = "Live: $cowId"
            fetchCattleHistory(cowId)
            initMqtt(cowId)
        } else { finish() }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun initMqtt(cowId: String) {
        mqttClient = MqttClientHelper(this)
        mqttClient.connect(
            onSuccess = { mqttClient.subscribe("lora/data") { payload -> addLiveEntry(payload) } },
            onFailure = { Log.e("Detail", "MQTT Fail") }
        )
    }

    private fun addLiveEntry(payload: String) {
        try {
            val json = JSONObject(payload)
            if (json.getString("id") != currentCowId) return

            val distance = json.getDouble("distance").toFloat()
            // ✅ SAFE PARSING
            val temp = json.optDouble("temperature", 38.5).toFloat()
            val timestamp = if(json.has("timestamp")) json.getString("timestamp")
            else SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            timestamps.add(timestamp)

            runOnUiThread {
                updateChart(binding.chartTemperature, temp, true)
                updateChart(binding.chartDistance, distance, false)
            }
        } catch (e: Exception) { Log.e("Detail", "Parse error", e) }
    }

    private fun updateChart(chart: com.github.mikephil.charting.charts.LineChart, value: Float, isTemp: Boolean) {
        val data = chart.data ?: return
        var set = data.getDataSetByIndex(0)
        if (set == null) {
            val color = if (isTemp) Color.RED else Color.BLUE
            set = LineDataSet(null, "Live").apply {
                this.color = color
                setDrawCircles(false)
                setDrawValues(false)
                mode = LineDataSet.Mode.CUBIC_BEZIER
                setDrawFilled(true)
                fillColor = color
                fillAlpha = 50
            }
            data.addDataSet(set)
        }
        data.addEntry(Entry(set.entryCount.toFloat(), value), 0)
        data.notifyDataChanged()
        chart.notifyDataSetChanged()
        chart.setVisibleXRangeMaximum(20f)
        chart.moveViewToX(data.entryCount.toFloat())
    }

    private fun fetchCattleHistory(cowId: String) {
        binding.progressBarDetail.visibility = View.VISIBLE
        binding.chartsContainer.visibility = View.INVISIBLE
        lifecycleScope.launch {
            try {
                val history = RetrofitInstance.api.getCattleHistory(cowId)
                val recent = history.takeLast(20)
                timestamps.clear()
                timestamps.addAll(recent.map { it.timestamp })
                setupChart(binding.chartTemperature, recent.map { it.temperature.toFloat() }, true)
                setupChart(binding.chartDistance, recent.map { it.distance.toFloat() }, false)
            } catch (e: Exception) {
                setupChart(binding.chartTemperature, emptyList(), true)
                setupChart(binding.chartDistance, emptyList(), false)
            } finally {
                binding.progressBarDetail.visibility = View.GONE
                binding.chartsContainer.visibility = View.VISIBLE
            }
        }
    }

    private fun setupChart(chart: com.github.mikephil.charting.charts.LineChart, dataPoints: List<Float>, isTemp: Boolean) {
        val entries = dataPoints.mapIndexed { index, value -> Entry(index.toFloat(), value) }
        val color = if (isTemp) Color.RED else Color.BLUE
        val set = LineDataSet(entries, if(isTemp) "Temp" else "Dist").apply {
            this.color = color
            setDrawCircles(false)
            setDrawValues(false)
            mode = LineDataSet.Mode.CUBIC_BEZIER
            setDrawFilled(true)
            fillColor = color
            fillAlpha = 50
        }
        chart.data = LineData(set)

        chart.description.isEnabled = false
        chart.setTouchEnabled(true)
        chart.xAxis.position = XAxis.XAxisPosition.BOTTOM
        chart.xAxis.setDrawGridLines(false)
        chart.xAxis.valueFormatter = object : ValueFormatter() {
            override fun getFormattedValue(value: Float): String {
                val index = value.toInt()
                return if (index >= 0 && index < timestamps.size) timestamps[index] else ""
            }
        }
        chart.axisRight.isEnabled = false

        // Initial Viewport
        if (entries.isNotEmpty()) {
            chart.setVisibleXRangeMaximum(20f)
            chart.moveViewToX(entries.size.toFloat())
        }
        chart.invalidate()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::mqttClient.isInitialized) mqttClient.disconnect()
    }
}