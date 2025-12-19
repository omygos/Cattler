package com.example.cattler

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.cattler.databinding.ActivityMainBinding
import kotlinx.coroutines.launch
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var cattleAdapter: CattleAdapter
    private lateinit var mqttClient: MqttClientHelper

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted -> if (isGranted) Log.d("Main", "Perm granted") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupRecyclerView()
        binding.swipeRefreshLayout.setOnRefreshListener { fetchCattleData() }
        fetchCattleData()
        askNotificationPermission()
        initMqtt()
    }

    private fun initMqtt() {
        mqttClient = MqttClientHelper(this)
        mqttClient.connect(
            onSuccess = {
                mqttClient.subscribe("lora/data") { payload -> updateListFromMqtt(payload) }
            },
            onFailure = { Log.e("Main", "MQTT Fail") }
        )
    }

    private fun updateListFromMqtt(payload: String) {
        try {
            val json = JSONObject(payload)
            val cowId = json.getString("id")
            val distance = json.getDouble("distance")
            // ✅ SAFE PARSING
            val temp = json.optDouble("temperature", 38.5)
            val timestamp = if(json.has("timestamp")) json.getString("timestamp") else "Live"

            runOnUiThread {
                val currentList = cattleAdapter.currentList.toMutableList()
                val index = currentList.indexOfFirst { it.id == cowId }
                if (index != -1) {
                    val updatedCow = currentList[index].copy(
                        distance = distance,
                        temperature = temp,
                        last_updated = timestamp
                    )
                    currentList[index] = updatedCow
                    cattleAdapter.submitList(currentList)
                } else {
                    fetchCattleData()
                }
            }
        } catch (e: Exception) { Log.e("Main", "Parse error", e) }
    }

    private fun fetchCattleData() {
        if (!binding.swipeRefreshLayout.isRefreshing) binding.progressBar.visibility = View.VISIBLE
        binding.recyclerViewCattle.visibility = View.INVISIBLE
        lifecycleScope.launch {
            try {
                val cattleList = RetrofitInstance.api.getAllCattle()
                cattleAdapter.submitList(cattleList)
            } catch (e: Exception) { Log.e("Main", "Fetch error", e) }
            finally {
                binding.progressBar.visibility = View.GONE
                binding.swipeRefreshLayout.isRefreshing = false
                binding.recyclerViewCattle.visibility = View.VISIBLE
            }
        }
    }

    private fun setupRecyclerView() {
        cattleAdapter = CattleAdapter()
        binding.recyclerViewCattle.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = cattleAdapter
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::mqttClient.isInitialized) mqttClient.disconnect()
    }
}