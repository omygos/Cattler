package com.example.cattler

// This is the blueprint for a single cow's data on the dashboard.


data class Cattle(
    val id: String,
    val temperature: Double,
    val distance: Double,
    val last_updated: String?
)