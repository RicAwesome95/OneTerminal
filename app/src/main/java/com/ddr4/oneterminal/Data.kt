package com.ddr4.oneterminal

import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random

// ===================== Data model =====================

enum class Region(val label: String) { METRO_MANILA("Metro Manila"), VISAYAS("Visayas"), MINDANAO("Mindanao") }

/** One scheduled bus leaving a terminal at a fixed time every day. */
data class Departure(
    val hour: Int,            // 0-23
    val minute: Int,
    val operator: String,
    val busClass: String,     // "Regular Aircon", "Deluxe", "Super Deluxe"
    val fare: Int,            // pesos per seat
    val gate: String
) {
    val timeText: String get() = formatTime(hour, minute)
    /** Deluxe buses are 2+1 (3 seats per row), the others 2+2 (4 per row). */
    val seatsPerRow: Int get() = if (busClass == "Regular Aircon") 4 else 3
    val totalSeats: Int get() = seatsPerRow * 10
}

data class Route(val destination: String, val minutes: Int, val departures: List<Departure>) {
    val durationText: String get() = formatDuration(minutes)
    val lowestFare: Int get() = departures.minOf { it.fare }
}

data class Terminal(
    val code: String,
    val name: String,
    val area: String,
    val region: Region,
    val hours: String,
    val counterLineMin: Int,  // how long the ticket counter line is right now
    val routes: List<Route>
)

// ===================== Sample data =====================

object TerminalRepository {

    private val operators = listOf("Bagwis Transit", "Silangan Liner", "Hilaga Express", "Timog Lines", "Dagat Bus Co.")
    private val classes = listOf("Regular Aircon", "Deluxe", "Super Deluxe")

    /** Builds the departures of a route from a list of "21:00"-style times. */
    private fun deps(seed: Int, baseFare: Int, gatePrefix: String, vararg times: String): List<Departure> =
        times.mapIndexed { i, t ->
            val (h, m) = t.split(":").map { it.toInt() }
            val busClass = classes[(seed + i) % classes.size]
            val rawFare = when (busClass) {
                "Deluxe" -> (baseFare * 1.25).toInt()
                "Super Deluxe" -> (baseFare * 1.5).toInt()
                else -> baseFare
            }
            val fare = rawFare / 5 * 5   // round down to the nearest 5 pesos
            Departure(h, m, operators[(seed + i * 2) % operators.size], busClass, fare, "$gatePrefix ${(seed * 3 + i * 4) % 20 + 1}")
        }

    val terminals: List<Terminal> = listOf(
        Terminal("PITX", "Parañaque Integrated Terminal Exchange", "Tambo, Parañaque", Region.METRO_MANILA,
            "Open 24 hours", 45, listOf(
                Route("Batangas City", 150, deps(1, 245, "Gate", "04:00", "07:30", "13:00", "19:00")),
                Route("Tagaytay", 90, deps(2, 150, "Gate", "05:00", "08:00", "11:00", "16:00")),
                Route("Naga", 540, deps(3, 870, "Gate", "18:00", "20:30", "22:00")),
                Route("Legazpi", 660, deps(4, 1050, "Gate", "17:00", "19:30", "21:00")),
                Route("Lucena", 210, deps(5, 320, "Gate", "06:00", "10:00", "15:00", "20:00")))),
        Terminal("ACBP", "Araneta City Bus Port", "Cubao, Quezon City", Region.METRO_MANILA,
            "Open 24 hours", 30, listOf(
                Route("Baguio", 300, deps(6, 725, "Bay", "03:00", "09:00", "15:00", "21:00", "23:30")),
                Route("Vigan", 540, deps(7, 900, "Bay", "19:00", "21:30", "23:00")),
                Route("San Fernando, La Union", 360, deps(8, 650, "Bay", "06:00", "13:00", "22:00")),
                Route("Dagupan", 270, deps(9, 480, "Bay", "05:00", "11:00", "17:00", "22:30")))),
        Terminal("PASAY", "EDSA–Taft Bus Terminals", "Pasay City", Region.METRO_MANILA,
            "5:00 AM – 1:00 AM", 40, listOf(
                Route("Baguio", 300, deps(10, 735, "Bay", "00:30", "08:00", "14:00", "22:00")),
                Route("Alaminos", 330, deps(11, 560, "Bay", "06:30", "12:00", "21:00")),
                Route("Olongapo", 180, deps(12, 330, "Bay", "05:30", "09:30", "14:30", "19:30")),
                Route("Iba, Zambales", 300, deps(13, 480, "Bay", "07:00", "13:30", "20:00")),
                Route("Tuguegarao", 660, deps(14, 1100, "Bay", "17:30", "20:00", "22:30")))),
        Terminal("CSBT", "Cebu South Bus Terminal", "N. Bacalso Ave, Cebu City", Region.VISAYAS,
            "Open 24 hours", 35, listOf(
                Route("Oslob", 180, deps(15, 220, "Bay", "03:00", "06:00", "10:00", "14:00")),
                Route("Moalboal", 180, deps(16, 200, "Bay", "04:30", "08:30", "12:30", "17:00")),
                Route("Bato", 210, deps(17, 240, "Bay", "05:00", "09:00", "13:00")))),
        Terminal("DCOTT", "Davao City Overland Transport Terminal", "Ecoland, Davao City", Region.MINDANAO,
            "Open 24 hours", 25, listOf(
                Route("Cagayan de Oro", 360, deps(18, 560, "Gate", "02:00", "07:00", "13:00", "20:00")),
                Route("General Santos", 210, deps(19, 300, "Gate", "04:00", "08:00", "12:00", "16:00")),
                Route("Butuan", 420, deps(20, 650, "Gate", "05:00", "11:00", "21:00")),
                Route("Tagum", 90, deps(21, 120, "Gate", "05:30", "09:00", "14:00", "18:30"))))
    )

    fun find(code: String): Terminal = terminals.first { it.code == code }

    /** Terminals whose code, name, area or any destination contains the search text. */
    fun search(query: String, region: Region?): List<Terminal> {
        val q = query.trim().lowercase(Locale.US)
        return terminals.filter { t ->
            (region == null || t.region == region) &&
                (q.isEmpty() || t.code.lowercase(Locale.US).contains(q) || t.name.lowercase(Locale.US).contains(q) ||
                    t.area.lowercase(Locale.US).contains(q) ||
                    t.routes.any { it.destination.lowercase(Locale.US).contains(q) })
        }
    }

    /** "Next: 9:00 PM to Baguio" or "Next: tomorrow 3:00 AM to Baguio". */
    fun nextDepartureText(t: Terminal, now: Calendar = Calendar.getInstance()): String {
        val nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val all = t.routes.flatMap { r -> r.departures.map { r to it } }
            .sortedBy { it.second.hour * 60 + it.second.minute }
        val today = all.firstOrNull { it.second.hour * 60 + it.second.minute > nowMin }
        return if (today != null) "Next: ${today.second.timeText} to ${today.first.destination}"
        else "Next: tomorrow ${all.first().second.timeText} to ${all.first().first.destination}"
    }

    /** Seats already taken on a departure for a given day (same answer every time for that day). */
    fun takenSeats(terminal: String, route: Int, dep: Int, dayKey: Long, total: Int): Set<Int> {
        val random = Random((terminal.hashCode() * 31 + route * 17 + dep * 7 + dayKey).toInt())
        val count = random.nextInt(total / 4, total * 3 / 4)
        return (1..total).shuffled(random).take(count).toSet()
    }
}

// ===================== Helpers =====================

fun formatTime(hour: Int, minute: Int): String {
    val h = if (hour % 12 == 0) 12 else hour % 12
    return "%d:%02d %s".format(h, minute, if (hour < 12) "AM" else "PM")
}

fun formatTime(millis: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = millis }
    return formatTime(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
}

fun formatDuration(minutes: Int): String =
    if (minutes < 60) "${minutes}m" else if (minutes % 60 == 0) "${minutes / 60}h" else "${minutes / 60}h ${minutes % 60}m"

fun peso(amount: Int): String = "₱" + NumberFormat.getIntegerInstance(Locale.US).format(amount)

/** Midnight of the day `daysFromToday` days from now, used as a date key. */
fun dayStart(daysFromToday: Int): Long = Calendar.getInstance().apply {
    add(Calendar.DAY_OF_MONTH, daysFromToday)
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

// Keys for the extras passed between screens with Intents
object Extras {
    const val TERMINAL = "extra_terminal"
    const val ROUTE = "extra_route"
    const val DEPARTURE = "extra_departure"
    const val DAY = "extra_day"
    const val SEATS = "extra_seats"
    const val TYPES = "extra_types"
    const val METHOD = "extra_method"
    const val PHONE = "extra_phone"
    const val TOTAL = "extra_total"
    const val BOOKING = "extra_booking"
}
