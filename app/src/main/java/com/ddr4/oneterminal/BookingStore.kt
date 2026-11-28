package com.ddr4.oneterminal

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.random.Random

/** Passenger on one seat. type = "Regular", "Student", "Senior" or "PWD" (the last three get 20% off). */
data class Passenger(val seat: Int, val type: String) {
    val discounted: Boolean get() = type != "Regular"
}

enum class TripStatus { UPCOMING, ON_THE_ROAD, COMPLETED }

data class Booking(
    val code: String,
    val terminalCode: String,
    val destination: String,
    val operator: String,
    val busClass: String,
    val departAt: Long,
    val minutes: Int,
    val gate: String,
    val busNo: String,
    val plate: String,
    val passengers: List<Passenger>,
    val total: Int,
    val paidWith: String,
    var rating: Int = 0,
    val live: Boolean = false     // the demo trip that is "on the road" right now
) {
    val arriveAt: Long get() = departAt + minutes * 60_000L
    val seatsText: String get() = passengers.joinToString(", ") { it.seat.toString() }
    val passengersText: String get() {
        val n = passengers.size
        val off = passengers.count { it.discounted }
        return when {
            off > 0 -> "$n (${off} with 20% off)"
            n == 1 -> "1 passenger"
            else -> "$n passengers"
        }
    }
    val status: TripStatus get() = when {
        live -> TripStatus.ON_THE_ROAD
        System.currentTimeMillis() < arriveAt -> TripStatus.UPCOMING
        else -> TripStatus.COMPLETED
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("code", code); put("terminal", terminalCode); put("destination", destination)
        put("operator", operator); put("busClass", busClass); put("departAt", departAt)
        put("minutes", minutes); put("gate", gate); put("busNo", busNo); put("plate", plate)
        put("total", total); put("paidWith", paidWith); put("rating", rating); put("live", live)
        put("passengers", JSONArray().apply {
            passengers.forEach { put(JSONObject().put("seat", it.seat).put("type", it.type)) }
        })
    }

    companion object {
        fun fromJson(o: JSONObject): Booking {
            val p = o.getJSONArray("passengers")
            return Booking(
                o.getString("code"), o.getString("terminal"), o.getString("destination"),
                o.getString("operator"), o.getString("busClass"), o.getLong("departAt"),
                o.getInt("minutes"), o.getString("gate"), o.getString("busNo"), o.getString("plate"),
                (0 until p.length()).map { Passenger(p.getJSONObject(it).getInt("seat"), p.getJSONObject(it).getString("type")) },
                o.getInt("total"), o.getString("paidWith"), o.optInt("rating", 0), o.optBoolean("live", false)
            )
        }
    }
}

/**
 * Keeps the user's bookings and saves them on the phone (SharedPreferences),
 * so a booked trip is still in My trips after the app is closed.
 */
object BookingStore {
    private const val PREFS = "oneterminal"
    private const val KEY = "bookings"
    private val bookings = mutableListOf<Booking>()
    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
        bookings.clear()
        val saved = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        if (saved != null) {
            val arr = JSONArray(saved)
            for (i in 0 until arr.length()) bookings.add(Booking.fromJson(arr.getJSONObject(i)))
        }
        // The demo bus on the road is rebuilt on every launch so its times always match "now"
        bookings.removeAll { it.live }
        bookings.add(0, demoLiveTrip())
        if (bookings.none { it.status == TripStatus.COMPLETED }) bookings.add(demoPastTrip())
        save()
    }

    fun all(): List<Booking> = bookings.sortedBy { it.departAt }
    fun upcoming(): List<Booking> = all().filter { it.status != TripStatus.COMPLETED }
    fun past(): List<Booking> = all().filter { it.status == TripStatus.COMPLETED }.reversed()
    fun live(): Booking? = bookings.firstOrNull { it.live }
    fun find(code: String?): Booking? = bookings.firstOrNull { it.code == code }
    fun upcomingCount(): Int = upcoming().size

    /** Hours saved: about 1.5 hours of counter line skipped per trip taken or on the road. */
    fun hoursSaved(): Double = bookings.count { it.status != TripStatus.UPCOMING } * 1.5

    fun add(b: Booking) { bookings.add(b); save() }

    fun rate(code: String, stars: Int) {
        find(code)?.rating = stars
        save()
    }

    private fun save() {
        val arr = JSONArray().apply { bookings.forEach { put(it.toJson()) } }
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    fun newCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return "OT-" + (1..6).map { chars[Random.nextInt(chars.length)] }.joinToString("")
    }

    fun newPlate(): String {
        val letters = "ABCDEFGHJKLMNPRSTUVWXYZ"
        return (1..3).map { letters[Random.nextInt(letters.length)] }.joinToString("") + " " + Random.nextInt(1000, 9999)
    }

    // ----- demo trips so the app is never empty -----
    private fun at(daysFromToday: Int, hour: Int, minute: Int): Long = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_MONTH, daysFromToday)
        set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Left ACBP long enough ago to be at TripSimulator's starting point (55% of 5 hours). */
    private fun liveDeparture(): Long {
        val minutesAgo = (TripSimulator.progress * 300).toLong()
        val departed = System.currentTimeMillis() - minutesAgo * 60_000L
        return departed - departed % (5 * 60_000L)     // round down to a 5-minute mark
    }

    private fun demoLiveTrip() = Booking(
        "OT-7KQ2MX", "ACBP", "Baguio", "Bagwis Transit", "Deluxe", liveDeparture(), 300,
        "Bay 16", "Bus 155", "EEM 2000", listOf(Passenger(12, "Regular")), 905, "QR Ph", live = true
    )

    private fun demoPastTrip() = Booking(
        "OT-3TGY8B", "PITX", "Tagaytay", "Silangan Liner", "Regular Aircon", at(-6, 8, 0), 90,
        "Gate 1", "Bus 116", "HHW 3359", listOf(Passenger(7, "Regular"), Passenger(8, "Student")), 344, "QR Ph"
    )
}
