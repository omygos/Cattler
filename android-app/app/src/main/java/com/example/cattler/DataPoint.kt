package com.example.cattler

data class DataPoint(
    val timestamp: String,
    val temperature: Double,    // ✅ Must be Double
    val distance: Double        // ✅ Must be Double
)