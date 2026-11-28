package com.ddr4.oneterminal

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar
import java.util.Locale

/**
 * Terminal screen: info, Get directions, travel date, routes and departures.
 * Receives the terminal code from MainActivity (Intent extra).
 */
class TerminalActivity : BaseActivity() {

    private lateinit var terminal: Terminal
    private var dayOffset = 0                      // 0 = today, 1 = tomorrow, ...
    private val expanded = mutableSetOf(0)         // routes whose departures are shown

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_terminal)

        terminal = TerminalRepository.find(intent.getStringExtra(Extras.TERMINAL) ?: "ACBP")
        setupToolbar(terminal.code, terminal.name)
        setupBottomNav(R.id.nav_terminals)

        findViewById<TextView>(R.id.terminal_code).text = terminal.code
        findViewById<TextView>(R.id.terminal_name).text = terminal.name
        findViewById<TextView>(R.id.terminal_area).text = terminal.area
        findViewById<TextView>(R.id.terminal_hours).text = terminal.hours
        findViewById<TextView>(R.id.terminal_line).text = "Counter line ~${terminal.counterLineMin} min"

        // Get directions -> implicit Intent with a geo: link (Google Maps, Waze, ...)
        findViewById<View>(R.id.btn_directions).setOnClickListener {
            val place = Uri.encode("${terminal.name}, ${terminal.area}")
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$place")))
            } catch (e: ActivityNotFoundException) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=$place")))
            }
        }

        buildDateStrip()
        showRoutes()
    }

    private fun buildDateStrip() {
        val strip = findViewById<LinearLayout>(R.id.date_strip)
        strip.removeAllViews()
        for (i in 0 until 7) {
            val day = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, i) }
            val chip = LayoutInflater.from(this).inflate(R.layout.item_date_chip, strip, false)
            chip.findViewById<TextView>(R.id.date_day).text = when (i) {
                0 -> "TODAY"
                else -> day.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.US)!!.uppercase(Locale.US)
            }
            chip.findViewById<TextView>(R.id.date_num).text = day.get(Calendar.DAY_OF_MONTH).toString()
            chip.isSelected = i == dayOffset
            chip.setOnClickListener {
                dayOffset = i
                for (c in 0 until strip.childCount) strip.getChildAt(c).isSelected = c == i
                showRoutes()
            }
            strip.addView(chip)
        }
    }

    private fun showRoutes() {
        val container = findViewById<LinearLayout>(R.id.routes_container)
        container.removeAllViews()
        val now = Calendar.getInstance()
        val nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        var hidden = 0

        terminal.routes.forEachIndexed { r, route ->
            // Today: hide buses that leave in less than 15 minutes
            val visible = route.departures.withIndex().filter { (_, d) ->
                dayOffset > 0 || d.hour * 60 + d.minute > nowMin + 15
            }
            hidden += route.departures.size - visible.size

            val card = LayoutInflater.from(this).inflate(R.layout.item_route, container, false)
            card.findViewById<TextView>(R.id.route_destination).text = route.destination.uppercase(Locale.US)
            card.findViewById<TextView>(R.id.route_meta).text =
                "${route.durationText} · ${visible.size} ${if (visible.size == 1) "trip" else "trips"}"
            card.findViewById<TextView>(R.id.route_from).text = peso(route.lowestFare)

            val list = card.findViewById<LinearLayout>(R.id.route_departures)
            val chevron = card.findViewById<ImageView>(R.id.route_chevron)
            fun applyExpanded() {
                val open = r in expanded
                list.visibility = if (open) View.VISIBLE else View.GONE
                chevron.rotation = if (open) 180f else 0f
            }
            card.findViewById<View>(R.id.route_header).setOnClickListener {
                if (r in expanded) expanded.remove(r) else expanded.add(r)
                applyExpanded()
            }

            if (visible.isEmpty()) {
                val none = TextView(this)
                none.text = "No more trips today. Pick another date."
                none.setTextColor(color(R.color.ot_text_secondary))
                none.setPadding(dp(8), dp(8), dp(8), dp(4))
                list.addView(none)
            }
            visible.forEach { (d, dep) -> list.addView(departureRow(r, d, dep)) }
            applyExpanded()
            container.addView(card)
        }

        val hiddenView = findViewById<TextView>(R.id.hidden_count)
        hiddenView.visibility = if (hidden > 0) View.VISIBLE else View.GONE
        hiddenView.text = "$hidden earlier ${if (hidden == 1) "departure" else "departures"} today already left."
    }

    private fun departureRow(r: Int, d: Int, dep: Departure): View {
        val row = LayoutInflater.from(this).inflate(R.layout.item_departure, null, false)
        val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        params.topMargin = dp(8)
        row.layoutParams = params

        val left = dep.totalSeats - TerminalRepository.takenSeats(terminal.code, r, d, dayStart(dayOffset), dep.totalSeats).size
        row.findViewById<TextView>(R.id.dep_time).text = dep.timeText
        row.findViewById<TextView>(R.id.dep_class).text =
            "${dep.busClass} · ${if (dep.seatsPerRow == 3) "2+1" else "2+2"} seats"
        row.findViewById<TextView>(R.id.dep_operator).text = "${dep.operator} · ${dep.gate}"
        row.findViewById<TextView>(R.id.dep_fare).text = peso(dep.fare)
        val status = row.findViewById<TextView>(R.id.dep_status)
        when {
            left == 0 -> { status.text = "Full"; status.setTextColor(color(R.color.ot_danger)); row.isEnabled = false; row.alpha = 0.5f }
            left <= 8 -> { status.text = "Only $left left"; status.setTextColor(color(R.color.ot_warning)) }
            else -> { status.text = "$left seats left"; status.setTextColor(color(R.color.ot_success)) }
        }

        // Explicit Intent with data: pick seats for this departure
        row.setOnClickListener {
            val intent = Intent(this, SeatsActivity::class.java)
            intent.putExtra(Extras.TERMINAL, terminal.code)
            intent.putExtra(Extras.ROUTE, r)
            intent.putExtra(Extras.DEPARTURE, d)
            intent.putExtra(Extras.DAY, dayOffset)
            startActivity(intent)
        }
        return row
    }
}
