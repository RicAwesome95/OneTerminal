package com.ddr4.oneterminal

import android.content.Intent
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.TaskStackBuilder
import java.util.Calendar
import kotlin.random.Random

/**
 * Payment. QR Ph: shows a real QR code that is valid for 10 minutes.
 * Card: a simple card form with input checks. Payment is simulated (demo).
 * On success it saves the booking, shows the Toast and opens the E-ticket.
 */
class PaymentActivity : BaseActivity() {

    private lateinit var terminal: Terminal
    private lateinit var route: Route
    private lateinit var dep: Departure
    private var dayOffset = 0
    private lateinit var seats: IntArray
    private lateinit var types: Array<String>
    private var method = "QR Ph"
    private var total = 0
    private var timer: CountDownTimer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var paying = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_payment)

        terminal = TerminalRepository.find(intent.getStringExtra(Extras.TERMINAL) ?: "ACBP")
        route = terminal.routes[intent.getIntExtra(Extras.ROUTE, 0)]
        dep = route.departures[intent.getIntExtra(Extras.DEPARTURE, 0)]
        dayOffset = intent.getIntExtra(Extras.DAY, 0)
        seats = intent.getIntArrayExtra(Extras.SEATS) ?: intArrayOf(1)
        types = intent.getStringArrayExtra(Extras.TYPES) ?: Array(seats.size) { "Regular" }
        method = intent.getStringExtra(Extras.METHOD) ?: "QR Ph"
        total = intent.getIntExtra(Extras.TOTAL, dep.fare)

        setupToolbar("Payment", if (method == "Card") "Credit or debit card" else "QR Ph")
        findViewById<TextView>(R.id.pay_amount).text = peso(total)

        val simulate = findViewById<TextView>(R.id.btn_simulate)
        if (method == "Card") {
            findViewById<View>(R.id.qr_section).visibility = View.GONE
            findViewById<View>(R.id.card_section).visibility = View.VISIBLE
            findViewById<TextView>(R.id.pay_steps).text = "Enter your card details, then tap Pay."
            simulate.text = "Pay ${peso(total)}"
            simulate.setOnClickListener { if (cardIsValid()) confirmPayment() }
        } else {
            simulate.setOnClickListener { confirmPayment() }
            findViewById<View>(R.id.btn_new_qr).setOnClickListener { newQr() }
            newQr()
        }
    }

    /** Shows a fresh QR Ph code and restarts the 10-minute timer. */
    private fun newQr() {
        val reference = "OTP-" + Random.nextInt(100000, 999999)
        findViewById<TextView>(R.id.pay_reference).text = "Ref $reference"
        findViewById<ImageView>(R.id.pay_qr).setImageBitmap(
            QrCode.bitmap("ONETERMINAL|$reference|${peso(total)}", dp(224))
        )
        findViewById<View>(R.id.pay_expired_cover).visibility = View.GONE
        findViewById<View>(R.id.btn_new_qr).visibility = View.GONE
        findViewById<View>(R.id.btn_simulate).isEnabled = true

        timer?.cancel()
        timer = object : CountDownTimer(10 * 60 * 1000L, 1000L) {
            override fun onTick(msLeft: Long) {
                val s = msLeft / 1000
                findViewById<TextView>(R.id.pay_countdown).text = "Pay within %d:%02d".format(s / 60, s % 60)
            }
            override fun onFinish() {
                findViewById<TextView>(R.id.pay_countdown).text = "This QR has expired"
                findViewById<View>(R.id.pay_expired_cover).visibility = View.VISIBLE
                findViewById<View>(R.id.btn_new_qr).visibility = View.VISIBLE
                findViewById<View>(R.id.btn_simulate).isEnabled = false
            }
        }.start()
    }

    private fun cardIsValid(): Boolean {
        val name = findViewById<EditText>(R.id.card_name)
        val number = findViewById<EditText>(R.id.card_number)
        val expiry = findViewById<EditText>(R.id.card_expiry)
        val cvv = findViewById<EditText>(R.id.card_cvv)
        val digits = number.text.toString().filter { it.isDigit() }
        val exp = Regex("""(\d{2})/(\d{2})""").matchEntire(expiry.text.toString().trim())

        if (name.text.isBlank()) { name.error = "Enter the name on the card"; name.requestFocus(); return false }
        if (digits.length != 16) { number.error = "Card number must be 16 digits"; number.requestFocus(); return false }
        if (exp == null) { expiry.error = "Use MM/YY, e.g. 08/28"; expiry.requestFocus(); return false }
        val month = exp.groupValues[1].toInt()
        val year = 2000 + exp.groupValues[2].toInt()
        val now = Calendar.getInstance()
        val expired = year < now.get(Calendar.YEAR) || (year == now.get(Calendar.YEAR) && month < now.get(Calendar.MONTH) + 1)
        if (month !in 1..12 || expired) { expiry.error = "This card is expired or the date is wrong"; expiry.requestFocus(); return false }
        if (cvv.text.length != 3) { cvv.error = "CVV is the 3 digits at the back"; cvv.requestFocus(); return false }
        return true
    }

    /** Simulates the bank confirming the payment, then saves the booking. */
    private fun confirmPayment() {
        if (paying) return
        paying = true
        timer?.cancel()
        findViewById<View>(R.id.pay_progress).visibility = View.VISIBLE
        findViewById<View>(R.id.btn_simulate).isEnabled = false
        findViewById<View>(R.id.btn_new_qr).visibility = View.GONE
        handler.postDelayed({ completeBooking() }, 1500)
    }

    private fun completeBooking() {
        val cardDigits = findViewById<EditText>(R.id.card_number).text.toString().filter { it.isDigit() }
        val booking = Booking(
            code = BookingStore.newCode(),
            terminalCode = terminal.code,
            destination = route.destination,
            operator = dep.operator,
            busClass = dep.busClass,
            departAt = dayStart(dayOffset) + (dep.hour * 60 + dep.minute) * 60_000L,
            minutes = route.minutes,
            gate = dep.gate,
            busNo = "Bus " + Random.nextInt(100, 300),
            plate = BookingStore.newPlate(),
            passengers = seats.mapIndexed { i, seat -> Passenger(seat, types.getOrElse(i) { "Regular" }) },
            total = total,
            paidWith = if (method == "Card") "Card •••• ${cardDigits.takeLast(4)}" else "QR Ph"
        )
        BookingStore.add(booking)

        // ===== TOAST (Lab Activity 5) =====
        // Activity: PaymentActivity
        // Feature:  Payment / booking confirmation
        // Purpose:  Tells the user the payment went through and which seats
        //           are booked, right before the E-ticket screen opens.
        Toast.makeText(
            this,
            "Payment successful! Seat ${booking.seatsText} booked.",
            Toast.LENGTH_LONG
        ).show()

        // Open the E-ticket with Home underneath it, so Back goes Home (not back to Payment)
        val ticket = Intent(this, TicketActivity::class.java).putExtra(Extras.BOOKING, booking.code)
        TaskStackBuilder.create(this)
            .addNextIntent(Intent(this, MainActivity::class.java))
            .addNextIntent(ticket)
            .startActivities()
        finish()
    }

    override fun onDestroy() {
        timer?.cancel()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
