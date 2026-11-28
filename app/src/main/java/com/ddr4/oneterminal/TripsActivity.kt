package com.ddr4.oneterminal

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** My trips: Upcoming and Past tabs. Tapping a trip opens its E-ticket. */
class TripsActivity : BaseActivity() {

    private var showUpcoming = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_trips)
        setupToolbar("My trips", "Your bookings and boarding passes")
        setupBottomNav(R.id.nav_trips)

        findViewById<View>(R.id.tab_upcoming).setOnClickListener { showUpcoming = true; render() }
        findViewById<View>(R.id.tab_past).setOnClickListener { showUpcoming = false; render() }
        findViewById<View>(R.id.btn_book_now).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val upcoming = BookingStore.upcoming()
        val past = BookingStore.past()
        findViewById<TextView>(R.id.tab_upcoming_text).text = "UPCOMING (${upcoming.size})"
        findViewById<TextView>(R.id.tab_past_text).text = "PAST (${past.size})"
        findViewById<View>(R.id.tab_upcoming).isSelected = showUpcoming
        findViewById<View>(R.id.tab_past).isSelected = !showUpcoming
        findViewById<View>(R.id.ind_upcoming).visibility = if (showUpcoming) View.VISIBLE else View.INVISIBLE
        findViewById<View>(R.id.ind_past).visibility = if (showUpcoming) View.INVISIBLE else View.VISIBLE

        val list = if (showUpcoming) upcoming else past
        val container = findViewById<LinearLayout>(R.id.trips_container)
        container.removeAllViews()
        list.forEach { container.addView(tripCard(container, it)) }

        findViewById<View>(R.id.trips_empty).visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.trips_empty_text).text = if (showUpcoming) "No upcoming trips" else "No past trips yet"
    }

    private fun tripCard(parent: LinearLayout, b: Booking): View {
        val card = LayoutInflater.from(this).inflate(R.layout.item_trip, parent, false)
        val date = Date(b.departAt)
        card.findViewById<TextView>(R.id.trip_month).text = SimpleDateFormat("MMM", Locale.US).format(date).uppercase(Locale.US)
        card.findViewById<TextView>(R.id.trip_day).text = SimpleDateFormat("d", Locale.US).format(date)
        card.findViewById<TextView>(R.id.trip_weekday).text = SimpleDateFormat("EEE", Locale.US).format(date)
        card.findViewById<TextView>(R.id.trip_route).text = "${b.terminalCode} → ${b.destination.uppercase(Locale.US)}"
        card.findViewById<TextView>(R.id.trip_details).text = "${formatTime(b.departAt)} · Seat ${b.seatsText} · ${b.busClass}"
        card.findViewById<TextView>(R.id.trip_operator).text = b.operator
        card.findViewById<TextView>(R.id.trip_bus).text = b.busNo

        val (label, colorRes) = when (b.status) {
            TripStatus.ON_THE_ROAD -> "On the road" to R.color.ot_success
            TripStatus.UPCOMING -> "Upcoming" to R.color.ot_accent
            TripStatus.COMPLETED -> "Completed" to R.color.ot_text_secondary
        }
        val status = card.findViewById<TextView>(R.id.trip_status)
        status.text = label
        status.setTextColor(color(colorRes))
        card.findViewById<View>(R.id.trip_dot).backgroundTintList = ColorStateList.valueOf(color(colorRes))

        // Explicit Intent with the booking code -> E-ticket
        card.setOnClickListener {
            startActivity(Intent(this, TicketActivity::class.java).putExtra(Extras.BOOKING, b.code))
        }
        return card
    }
}
