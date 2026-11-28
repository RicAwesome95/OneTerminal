package com.ddr4.oneterminal

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Everything on the Track screen except the map itself:
 * the ETA / speed / done / to-go numbers, the stops list, pause and speed
 * buttons, Share, Call conductor and View e-ticket.
 * TrackActivity (Lab 5: drawn route, Lab 6: real map + API) extends this.
 */
abstract class TrackBaseActivity : BaseActivity() {

    protected var trip: Booking? = null
    private val handler = Handler(Looper.getMainLooper())
    private val stopRows = mutableListOf<View>()

    /** Total road distance in km (Lab 6 replaces this with the API's distance). */
    protected var totalKm: Double = TripSimulator.stops.zipWithNext { a, b ->
        TripSimulator.distanceKm(a.second, a.third, b.second, b.third)
    }.sum() * 1.2   // roads are about 20% longer than straight lines

    abstract fun setupMap()
    abstract fun updateMap()
    abstract fun recenterMap()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        beforeLayout()
        setContentView(R.layout.activity_track)
        setupBottomNav(R.id.nav_track)

        trip = BookingStore.live()
        val t = trip
        if (t == null) {
            setupToolbar("Track bus", "No active trip")
            findViewById<View>(R.id.track_content).visibility = View.GONE
            findViewById<View>(R.id.track_empty).visibility = View.VISIBLE
            return
        }
        setupToolbar("Track bus", "${t.terminalCode} → ${t.destination}")
        findViewById<TextView>(R.id.track_dest).text = t.destination.uppercase()
        findViewById<TextView>(R.id.track_bus_line).text = "${t.operator} · ${t.busClass} · ${t.busNo} · ${t.plate}"

        buildStops()
        setupButtons(t)
        setupMap()
        refresh()
        handler.postDelayed(ticker, 1000)
    }

    /** Lab 6 sets up osmdroid here (it must happen before setContentView). */
    protected open fun beforeLayout() {}

    private val ticker = object : Runnable {
        override fun run() {
            TripSimulator.tick()
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    private fun setupButtons(t: Booking) {
        val pause = findViewById<ImageButton>(R.id.btn_pause)
        fun paintPause() {
            pause.setImageResource(if (TripSimulator.paused) R.drawable.ic_play else R.drawable.ic_pause)
            pause.contentDescription = if (TripSimulator.paused) "Resume" else "Pause"
        }
        paintPause()
        pause.setOnClickListener {
            TripSimulator.paused = !TripSimulator.paused
            paintPause()
            refresh()
        }

        val speed = findViewById<TextView>(R.id.btn_speed)
        speed.text = "${TripSimulator.speedMultiplier}×"
        speed.setOnClickListener { speed.text = "${TripSimulator.cycleSpeed()}×" }

        findViewById<View>(R.id.btn_recenter).setOnClickListener { recenterMap() }

        // Share -> implicit Intent (share sheet)
        findViewById<View>(R.id.btn_share_trip).setOnClickListener {
            val next = TripSimulator.stops[TripSimulator.nextStopIndex()].first
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT,
                    "I'm on ${t.operator} ${t.busNo} (${t.plate}) from ${t.terminalCode} to ${t.destination}. " +
                        "${TripSimulator.percent()}% done, next stop $next. ETA ${formatTime(t.arriveAt)}.")
            }
            startActivity(Intent.createChooser(share, "Share live trip via"))
        }

        // Call conductor -> implicit Intent (opens the dialer, no call permission needed)
        findViewById<View>(R.id.btn_call).setOnClickListener {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+639171234567")))
        }

        // View e-ticket -> explicit Intent with the booking code
        findViewById<View>(R.id.btn_view_ticket).setOnClickListener {
            startActivity(Intent(this, TicketActivity::class.java).putExtra(Extras.BOOKING, t.code))
        }
    }

    private fun buildStops() {
        val container = findViewById<LinearLayout>(R.id.stops_container)
        TripSimulator.stops.forEach { stop ->
            val row = LayoutInflater.from(this).inflate(R.layout.item_stop, container, false)
            row.findViewById<TextView>(R.id.stop_name).text = stop.first
            container.addView(row)
            stopRows.add(row)
        }
    }

    /** Updates every number and the stops list from TripSimulator. */
    private fun refresh() {
        val t = trip ?: return
        val p = TripSimulator.progress
        val minutesLeft = ((1 - p) * t.minutes).roundToInt()

        findViewById<ProgressBar>(R.id.track_progress).progress = (p * 1000).roundToInt()
        findViewById<TextView>(R.id.stat_eta).text = formatTime(t.arriveAt)
        findViewById<TextView>(R.id.stat_speed).text = if (TripSimulator.paused || p >= 1.0) "0 KM/H" else "${TripSimulator.speedKmh} KM/H"
        findViewById<TextView>(R.id.stat_done).text = "${TripSimulator.percent()}%"
        findViewById<TextView>(R.id.stat_togo).text = "${((1 - p) * totalKm).roundToInt()} KM"

        val next = TripSimulator.nextStopIndex()
        val status = findViewById<TextView>(R.id.track_status)
        status.text = when {
            p >= 1.0 -> "Arrived in ${t.destination}. Thanks for riding!"
            TripSimulator.paused -> "Paused · tap play to keep the bus moving"
            next == 0 -> "Leaving ${TripSimulator.stops[0].first} · ${formatDuration(minutesLeft)} to go"
            else -> "Past ${TripSimulator.stops[next - 1].first}, heading to ${TripSimulator.stops[next].first} · ${formatDuration(minutesLeft)} to go"
        }

        // Stops: filled dot + "Passed" for reached stops, hollow dot + "Expected" for the rest
        TripSimulator.stops.indices.forEach { i ->
            val row = stopRows[i]
            val reached = TripSimulator.stopFractions[i] <= p
            val at = t.departAt + (TripSimulator.stopFractions[i] * t.minutes * 60_000L).toLong()
            row.findViewById<TextView>(R.id.stop_time).text = (if (reached) "Passed " else "Expected ") + formatTime(at)
            row.findViewById<View>(R.id.stop_dot).backgroundTintList =
                ColorStateList.valueOf(color(if (reached) R.color.ot_accent else R.color.ot_border))
            row.findViewById<TextView>(R.id.stop_name).setTextColor(
                color(if (i == next && p < 1.0) R.color.ot_accent else R.color.ot_text))
        }

        updateMap()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
