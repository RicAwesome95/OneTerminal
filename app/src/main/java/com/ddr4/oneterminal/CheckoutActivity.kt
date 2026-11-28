package com.ddr4.oneterminal

import android.content.Intent
import android.os.Bundle
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import java.util.Locale

/**
 * Checkout: one card per seat with its fare type (Regular / Student / Senior / PWD),
 * contact number, payment method, rules checkbox and the fare summary.
 */
class CheckoutActivity : BaseActivity() {

    private lateinit var terminal: Terminal
    private lateinit var route: Route
    private lateinit var dep: Departure
    private var routeIndex = 0
    private var depIndex = 0
    private var dayOffset = 0
    private lateinit var seats: IntArray
    private lateinit var types: Array<String>
    private var method = "QR Ph"
    private val fareTypes = listOf("Regular", "Student", "Senior", "PWD")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_checkout)

        terminal = TerminalRepository.find(intent.getStringExtra(Extras.TERMINAL) ?: "ACBP")
        routeIndex = intent.getIntExtra(Extras.ROUTE, 0)
        depIndex = intent.getIntExtra(Extras.DEPARTURE, 0)
        dayOffset = intent.getIntExtra(Extras.DAY, 0)
        seats = intent.getIntArrayExtra(Extras.SEATS) ?: intArrayOf(1)
        route = terminal.routes[routeIndex]
        dep = route.departures[depIndex]
        types = Array(seats.size) { "Regular" }

        setupToolbar("Checkout", "${terminal.code} → ${route.destination}")
        findViewById<TextView>(R.id.co_route).text = "${terminal.code} → ${route.destination.uppercase(Locale.US)}"
        val arrive = (dep.hour * 60 + dep.minute + route.minutes) % 1440
        findViewById<TextView>(R.id.co_when).text =
            "${SeatsActivity.dayLabel(dayOffset)} · ${dep.timeText} · arrives about ${formatTime(arrive / 60, arrive % 60)}"
        findViewById<TextView>(R.id.co_bus).text = "${dep.operator} · ${dep.busClass} · ${dep.gate}"

        buildPassengers()

        // Payment method
        val qr = findViewById<View>(R.id.pay_qrph)
        val card = findViewById<View>(R.id.pay_card)
        qr.isSelected = true
        qr.setOnClickListener { method = "QR Ph"; qr.isSelected = true; card.isSelected = false }
        card.setOnClickListener { method = "Card"; card.isSelected = true; qr.isSelected = false }

        // Pay is enabled only after the rules are accepted
        val rules = findViewById<CheckBox>(R.id.check_rules)
        val pay = findViewById<TextView>(R.id.btn_pay)
        pay.isEnabled = false
        rules.setOnCheckedChangeListener { _, checked -> pay.isEnabled = checked }
        pay.setOnClickListener { goToPayment() }

        updateFare()
    }

    private fun buildPassengers() {
        val container = findViewById<LinearLayout>(R.id.passengers_container)
        seats.forEachIndexed { i, seat ->
            val card = LayoutInflater.from(this).inflate(R.layout.item_passenger, container, false)
            card.findViewById<TextView>(R.id.pax_seat).text = "Seat $seat"
            val col = (seat - 1) % dep.seatsPerRow
            card.findViewById<TextView>(R.id.pax_position).text =
                if (col == 0 || col == dep.seatsPerRow - 1) "Window seat" else "Aisle seat"
            val fareView = card.findViewById<TextView>(R.id.pax_fare)
            val chips = card.findViewById<LinearLayout>(R.id.pax_types)

            fareTypes.forEach { type ->
                val chip = TextView(this)
                chip.text = if (type == "Regular") type else "$type −20%"
                chip.textSize = 14f
                chip.setPadding(dp(14), dp(8), dp(14), dp(8))
                chip.setBackgroundResource(R.drawable.bg_chip)
                chip.setTextColor(getColorStateList(R.color.chip_text))
                chip.isSelected = types[i] == type
                val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                params.marginEnd = dp(8)
                chip.setOnClickListener {
                    types[i] = type
                    for (c in 0 until chips.childCount) chips.getChildAt(c).isSelected = fareTypes[c] == type
                    fareView.text = peso(seatFare(type))
                    updateFare()
                }
                chips.addView(chip, params)
            }
            fareView.text = peso(seatFare(types[i]))
            container.addView(card)
        }
    }

    private fun seatFare(type: String): Int = if (type == "Regular") dep.fare else dep.fare - dep.fare / 5

    private fun total(): Int = types.sumOf { seatFare(it) } + BOOKING_FEE * seats.size

    /** Fare summary table: fares, discounts, booking fee, total. */
    private fun updateFare() {
        val table = findViewById<LinearLayout>(R.id.fare_table)
        table.removeAllViews()
        val discounted = types.count { it != "Regular" }
        addFareRow(table, "Fare · ${seats.size} × ${peso(dep.fare)}", peso(dep.fare * seats.size), false)
        if (discounted > 0) addFareRow(table, "20% discount · $discounted ${if (discounted == 1) "passenger" else "passengers"}", "−" + peso(discounted * (dep.fare / 5)), false)
        addFareRow(table, "Booking fee · ${seats.size} × ${peso(BOOKING_FEE)}", peso(BOOKING_FEE * seats.size), false)
        addFareRow(table, "Total", peso(total()), true)
        findViewById<TextView>(R.id.btn_pay).text = "Pay ${peso(total())}"
    }

    private fun addFareRow(table: LinearLayout, label: String, value: String, bold: Boolean) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(if (bold) 12 else 4), 0, dp(4))
        val l = TextView(this)
        l.text = label
        l.textSize = if (bold) 17f else 15f
        l.setTextColor(color(if (bold) R.color.ot_text else R.color.ot_text_secondary))
        val v = TextView(this)
        v.text = value
        v.textSize = if (bold) 19f else 15f
        v.setTextColor(color(R.color.ot_text))
        if (bold) {
            l.typeface = ResourcesCompat.getFont(this, R.font.figtree_semibold)
            v.typeface = ResourcesCompat.getFont(this, R.font.figtree_semibold)
        }
        row.addView(l, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(v)
        table.addView(row)
    }

    private fun goToPayment() {
        val phoneView = findViewById<EditText>(R.id.input_phone)
        val emailView = findViewById<EditText>(R.id.input_email)
        val phone = phoneView.text.toString().replace(" ", "")
        val email = emailView.text.toString().trim()

        // Input checks
        if (phone.length != 10 || !phone.startsWith("9") || !phone.all { it.isDigit() }) {
            phoneView.error = "Enter your 10-digit mobile number, e.g. 9171234567"
            phoneView.requestFocus()
            return
        }
        if (email.isNotEmpty() && !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailView.error = "Enter a valid email or leave it blank"
            emailView.requestFocus()
            return
        }

        // Explicit Intent with all booking details -> Payment
        val intent = Intent(this, PaymentActivity::class.java)
        intent.putExtra(Extras.TERMINAL, terminal.code)
        intent.putExtra(Extras.ROUTE, routeIndex)
        intent.putExtra(Extras.DEPARTURE, depIndex)
        intent.putExtra(Extras.DAY, dayOffset)
        intent.putExtra(Extras.SEATS, seats)
        intent.putExtra(Extras.TYPES, types)
        intent.putExtra(Extras.METHOD, method)
        intent.putExtra(Extras.PHONE, "+63$phone")
        intent.putExtra(Extras.TOTAL, total())
        startActivity(intent)
    }

    companion object {
        const val BOOKING_FEE = 20
    }
}
