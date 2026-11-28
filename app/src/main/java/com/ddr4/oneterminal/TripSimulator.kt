package com.ddr4.oneterminal

import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Simulated position of the live trip (ACBP -> Baguio).
 * Shared by the Home card and the Track screen so both show the same progress.
 */
object TripSimulator {

    // Stops of the live trip: name, latitude, longitude
    val stops = listOf(
        Triple("ACBP Cubao", 14.6206, 121.0530),
        Triple("Balintawak", 14.6574, 121.0006),
        Triple("San Fernando, Pampanga", 15.0286, 120.6898),
        Triple("Tarlac City", 15.4755, 120.5963),
        Triple("Urdaneta", 15.9761, 120.5711),
        Triple("Rosario, La Union", 16.2304, 120.4876),
        Triple("Baguio", 16.4023, 120.5960)
    )

    var progress = 0.55          // 0.0 = at ACBP, 1.0 = arrived in Baguio
        private set
    var paused = false
    var speedMultiplier = 1      // 1x, 2x or 4x
    var speedKmh = 45
        private set

    /** Fraction of the trip at which each stop is reached (by distance along the stops). */
    val stopFractions: List<Double> by lazy {
        val legs = stops.zipWithNext { a, b -> distanceKm(a.second, a.third, b.second, b.third) }
        val total = legs.sum()
        var run = 0.0
        listOf(0.0) + legs.map { run += it; run / total }
    }

    /** Moves the bus forward; called once a second by the Track screen. */
    fun tick() {
        if (paused || progress >= 1.0) return
        progress = (progress + 0.0015 * speedMultiplier).coerceAtMost(1.0)
        speedKmh = (speedKmh + Random.nextInt(-3, 4)).coerceIn(35, 62)
    }

    fun cycleSpeed(): Int {
        speedMultiplier = when (speedMultiplier) { 1 -> 2; 2 -> 4; else -> 1 }
        return speedMultiplier
    }

    /** Index of the next stop the bus has not reached yet. */
    fun nextStopIndex(): Int = stopFractions.indexOfFirst { it > progress }.let { if (it == -1) stops.size - 1 else it }

    fun percent(): Int = (progress * 100).roundToInt()

    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2)
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
    }
}
