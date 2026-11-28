package com.ddr4.oneterminal

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import java.util.Locale
import java.util.TreeSet

/**
 * Seat picker. Builds the bus seat map in code (2+1 for Deluxe, 2+2 for Regular),
 * marks taken seats, and lets the user pick up to 4.
 */
class SeatsActivity : BaseActivity() {

    private lateinit var terminal: Terminal
    private lateinit var route: Route
    private lateinit var dep: Departure
    private var routeIndex = 0
    private var depIndex = 0
    private var dayOffset = 0
    private lateinit var taken: Set<Int>
    private val picked = TreeSet<Int>()
    private val seatViews = mutableMapOf<Int, TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_seats)

        terminal = TerminalRepository.find(intent.getStringExtra(Extras.TERMINAL) ?: "ACBP")
        routeIndex = intent.getIntExtra(Extras.ROUTE, 0)
        depIndex = intent.getIntExtra(Extras.DEPARTURE, 0)
        dayOffset = intent.getIntExtra(Extras.DAY, 0)
        route = terminal.routes[routeIndex]
        dep = route.departures[depIndex]
        taken = TerminalRepository.takenSeats(terminal.code, routeIndex, depIndex, dayStart(dayOffset), dep.totalSeats)

        setupToolbar("Pick seats", "${terminal.code} → ${route.destination} · ${dep.timeText}")
        findViewById<TextView>(R.id.seats_trip).text = "${terminal.code} → ${route.destination.uppercase(Locale.US)}"
        findViewById<TextView>(R.id.seats_when).text = "${dayLabel(dayOffset)} · ${dep.timeText} · ${dep.operator}"
        findViewById<TextView>(R.id.seats_amenities).text = when (dep.busClass) {
            "Super Deluxe" -> "Super Deluxe · Aircon · Toilet · Wi-Fi · USB"
            "Deluxe" -> "Deluxe · Aircon · Reclining seats · USB"
            else -> "Regular Aircon · 2+2 seats"
        }

        buildLegend()
        buildSeatMap()
        updateSummary()

        // Continue -> Checkout with the picked seats (explicit Intent + extras)
        findViewById<View>(R.id.btn_continue).setOnClickListener {
            val intent = Intent(this, CheckoutActivity::class.java)
            intent.putExtra(Extras.TERMINAL, terminal.code)
            intent.putExtra(Extras.ROUTE, routeIndex)
            intent.putExtra(Extras.DEPARTURE, depIndex)
            intent.putExtra(Extras.DAY, dayOffset)
            intent.putExtra(Extras.SEATS, picked.toIntArray())
            startActivity(intent)
        }
    }

    private fun buildLegend() {
        val legend = findViewById<LinearLayout>(R.id.seats_legend)
        listOf("Open" to "open", "Your pick" to "picked", "Taken" to "taken", "Priority" to "priority").forEach { (label, state) ->
            val box = View(this)
            box.background = seatBackground(state)
            val boxParams = LinearLayout.LayoutParams(dp(16), dp(16))
            boxParams.marginEnd = dp(6)
            legend.addView(box, boxParams)
            val text = TextView(this)
            text.text = label
            text.textSize = 13f
            text.setTextColor(color(R.color.ot_text_secondary))
            val textParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            textParams.marginEnd = dp(14)
            legend.addView(text, textParams)
        }
    }

    private fun buildSeatMap() {
        val table = findViewById<LinearLayout>(R.id.seat_table)
        val perRow = dep.seatsPerRow
        for (row in 0 until 10) {
            val rowLayout = LinearLayout(this)
            rowLayout.orientation = LinearLayout.HORIZONTAL
            rowLayout.gravity = Gravity.CENTER
            for (col in 0 until perRow) {
                if (col == 2) rowLayout.addView(Space(this), LinearLayout.LayoutParams(dp(26), 1))   // aisle
                val seat = row * perRow + col + 1
                val view = TextView(this)
                view.text = seat.toString()
                view.gravity = Gravity.CENTER
                view.textSize = 14f
                val params = LinearLayout.LayoutParams(dp(46), dp(46))
                params.setMargins(dp(4), dp(4), dp(4), dp(4))
                rowLayout.addView(view, params)
                seatViews[seat] = view
                styleSeat(seat)
                if (seat !in taken) view.setOnClickListener { toggle(seat) }
            }
            table.addView(rowLayout)
        }
    }

    private fun toggle(seat: Int) {
        val hint = findViewById<TextView>(R.id.seats_hint)
        if (seat in picked) {
            picked.remove(seat)
        } else if (picked.size >= 4) {
            hint.text = "You can pick up to 4 seats per booking."
            hint.setTextColor(color(R.color.ot_danger))
            return
        } else {
            picked.add(seat)
        }
        hint.text = "Tap a seat to pick it. Up to 4 seats per booking."
        hint.setTextColor(color(R.color.ot_text_secondary))
        styleSeat(seat)
        updateSummary()
    }

    private fun stateOf(seat: Int): String = when {
        seat in picked -> "picked"
        seat in taken -> "taken"
        seat <= dep.seatsPerRow -> "priority"   // first row is for seniors, PWDs and pregnant women
        else -> "open"
    }

    private fun styleSeat(seat: Int) {
        val view = seatViews[seat] ?: return
        val state = stateOf(seat)
        view.background = seatBackground(state)
        view.setTextColor(color(when (state) {
            "picked" -> R.color.ot_on_accent
            "taken" -> R.color.ot_text_secondary
            "priority" -> R.color.ot_priority
            else -> R.color.ot_text
        }))
        view.contentDescription = "Seat $seat, $state"
    }

    private fun seatBackground(state: String): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(10).toFloat()
        when (state) {
            "picked" -> setColor(color(R.color.ot_accent))
            "taken" -> setColor(color(R.color.ot_seat_taken))
            "priority" -> { setColor(color(R.color.ot_priority_soft)); setStroke(dp(1), color(R.color.ot_priority)) }
            else -> { setColor(color(R.color.ot_surface)); setStroke(dp(1), color(R.color.ot_border)) }
        }
    }

    private fun updateSummary() {
        val count = picked.size
        findViewById<TextView>(R.id.seats_selected).text =
            if (count == 0) "No seat picked" else "$count ${if (count == 1) "seat" else "seats"} · ${picked.joinToString(", ")}"
        findViewById<TextView>(R.id.seats_total).text = peso(count * dep.fare)
        findViewById<View>(R.id.btn_continue).isEnabled = count > 0
    }

    companion object {
        fun dayLabel(offset: Int): String = when (offset) {
            0 -> "Today"
            1 -> "Tomorrow"
            else -> java.text.SimpleDateFormat("EEE, MMM d", Locale.US).format(java.util.Date(dayStart(offset)))
        }
    }
}
