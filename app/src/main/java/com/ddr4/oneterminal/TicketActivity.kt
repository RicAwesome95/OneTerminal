package com.ddr4.oneterminal

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.CalendarContract
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * E-ticket for one booking (booking code sent with an Intent extra).
 * Real QR code, trip details, Track bus, Add to calendar, Share, rating.
 */
class TicketActivity : BaseActivity() {

    private lateinit var booking: Booking

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ticket)

        val found = BookingStore.find(intent.getStringExtra(Extras.BOOKING)) ?: BookingStore.upcoming().firstOrNull()
        if (found == null) { finish(); return }
        booking = found

        setupToolbar("E-ticket", booking.code)
        setupBottomNav(R.id.nav_trips)
        fillTicket()
        setupActions()
    }

    private fun fillTicket() {
        val b = booking
        findViewById<TextView>(R.id.tk_operator).text = "${b.operator} · ${b.busClass}"
        findViewById<TextView>(R.id.tk_origin).text = b.terminalCode
        findViewById<TextView>(R.id.tk_depart).text = "Departs ${formatTime(b.departAt)}"
        findViewById<TextView>(R.id.tk_dest).text = b.destination.uppercase(Locale.US)
        findViewById<TextView>(R.id.tk_arrive).text = "Arrives about ${formatTime(b.arriveAt)}"
        findViewById<TextView>(R.id.tk_date).text = SimpleDateFormat("EEE, MMM d", Locale.US).format(Date(b.departAt))
        findViewById<TextView>(R.id.tk_gate).text = b.gate
        findViewById<TextView>(R.id.tk_seats).text = b.seatsText
        findViewById<TextView>(R.id.tk_pax).text = b.passengersText
        findViewById<TextView>(R.id.tk_bus).text = b.busNo
        findViewById<TextView>(R.id.tk_plate).text = b.plate
        findViewById<TextView>(R.id.tk_paid).text = peso(b.total)
        findViewById<TextView>(R.id.tk_paid_with).text = b.paidWith
        findViewById<TextView>(R.id.tk_code).text = b.code
        findViewById<View>(R.id.tk_discount).visibility = if (b.passengers.any { it.discounted }) View.VISIBLE else View.GONE

        // Real QR code the conductor can scan
        val qrText = "ONETERMINAL|${b.code}|${b.terminalCode}>${b.destination}|${b.departAt}|seats ${b.seatsText}"
        findViewById<ImageView>(R.id.tk_qr).setImageBitmap(QrCode.bitmap(qrText, dp(224)))

        val status = findViewById<TextView>(R.id.tk_status)
        when (b.status) {
            TripStatus.ON_THE_ROAD -> {
                status.text = "On the road"; status.setBackgroundResource(R.drawable.bg_pill_success); status.setTextColor(color(R.color.ot_success))
            }
            TripStatus.UPCOMING -> {
                status.text = "Upcoming"; status.setBackgroundResource(R.drawable.bg_pill_soft); status.setTextColor(color(R.color.ot_accent))
            }
            TripStatus.COMPLETED -> {
                status.text = "Completed"; status.setBackgroundResource(R.drawable.bg_pill_soft); status.setTextColor(color(R.color.ot_text_secondary))
            }
        }
    }

    private fun setupActions() {
        val b = booking
        val track = findViewById<View>(R.id.btn_track)
        val row = findViewById<View>(R.id.row_calendar_share)
        val rating = findViewById<View>(R.id.card_rating)

        track.visibility = if (b.status == TripStatus.ON_THE_ROAD) View.VISIBLE else View.GONE
        row.visibility = if (b.status == TripStatus.COMPLETED) View.GONE else View.VISIBLE
        rating.visibility = if (b.status == TripStatus.COMPLETED) View.VISIBLE else View.GONE

        // Track bus -> TrackActivity (explicit Intent)
        track.setOnClickListener { startActivity(Intent(this, TrackActivity::class.java)) }

        // Add to calendar -> implicit Intent (opens the calendar app with the trip filled in)
        findViewById<View>(R.id.btn_calendar).setOnClickListener {
            val calendar = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, "Bus trip: ${b.terminalCode} → ${b.destination}")
                putExtra(CalendarContract.Events.EVENT_LOCATION, TerminalRepository.find(b.terminalCode).name)
                putExtra(CalendarContract.Events.DESCRIPTION,
                    "OneTerminal ${b.code} · ${b.operator} ${b.busClass} · Seat ${b.seatsText} · ${b.gate}\n" +
                        "Be at the gate 30 minutes before departure.")
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, b.departAt)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, b.arriveAt)
            }
            try {
                startActivity(calendar)
            } catch (e: ActivityNotFoundException) {
                setToolbarSubtitle("No calendar app found on this phone")
            }
        }

        // Share -> implicit Intent (share sheet: Messenger, Gmail, ...)
        findViewById<View>(R.id.btn_share).setOnClickListener {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT,
                    "My OneTerminal trip ${b.code}: ${b.terminalCode} → ${b.destination}, " +
                        "${SimpleDateFormat("EEE, MMM d", Locale.US).format(Date(b.departAt))} ${formatTime(b.departAt)}, " +
                        "${b.operator}, seat ${b.seatsText}. Arrives about ${formatTime(b.arriveAt)}.")
            }
            startActivity(Intent.createChooser(share, "Share trip via"))
        }

        // Book another trip -> back to Home
        findViewById<View>(R.id.btn_book_another).setOnClickListener {
            val home = Intent(this, MainActivity::class.java)
            home.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            startActivity(home)
        }

        if (b.status == TripStatus.COMPLETED) buildStars()
    }

    /** 5 stars; tapping one saves the rating. */
    private fun buildStars() {
        val stars = findViewById<LinearLayout>(R.id.stars)
        val text = findViewById<TextView>(R.id.tk_rating_text)
        val labels = listOf("Tap a star to rate", "Poor", "Fair", "Good", "Very good", "Excellent")
        fun paint() {
            for (i in 0 until stars.childCount) {
                (stars.getChildAt(i) as ImageView).setColorFilter(
                    color(if (i < booking.rating) R.color.ot_warning else R.color.ot_border))
            }
            text.text = if (booking.rating == 0) labels[0] else "${labels[booking.rating]} · thanks for rating!"
        }
        for (i in 1..5) {
            val star = ImageView(this)
            star.setImageResource(R.drawable.ic_star)
            star.contentDescription = "$i star"
            star.setPadding(dp(4), dp(4), dp(4), dp(4))
            star.setOnClickListener {
                BookingStore.rate(booking.code, i)
                paint()
            }
            stars.addView(star, LinearLayout.LayoutParams(dp(52), dp(52)))
        }
        paint()
    }
}
