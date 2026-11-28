package com.ddr4.oneterminal

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import java.util.Calendar
import java.util.Locale

/**
 * Home screen (launcher activity in AndroidManifest.xml).
 * Search, region filter, the trip on the road, quick actions, stats and the terminal list.
 */
class MainActivity : BaseActivity() {

    private var region: Region? = null
    private val chips by lazy {
        mapOf(
            R.id.chip_all to null,
            R.id.chip_metro to Region.METRO_MANILA,
            R.id.chip_visayas to Region.VISAYAS,
            R.id.chip_mindanao to Region.MINDANAO
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        setupToolbar(title = null, showBack = false)
        setupBottomNav(R.id.nav_terminals)

        // Search: filters the terminal list while typing (terminal or destination)
        val search = findViewById<EditText>(R.id.et_search)
        search.doAfterTextChanged { showTerminals() }
        search.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard(search)
                scrollToTerminals()
                true
            } else false
        }

        // Region chips
        chips.forEach { (id, r) ->
            findViewById<View>(id).setOnClickListener {
                region = r
                chips.keys.forEach { other -> findViewById<View>(other).isSelected = other == id }
                showTerminals()
            }
        }
        findViewById<View>(R.id.chip_all).isSelected = true

        // Trip on the road -> Track screen (explicit Intent)
        findViewById<View>(R.id.link_track_bus).setOnClickListener { openTrack() }
        findViewById<View>(R.id.card_active).setOnClickListener { openTrack() }

        setupQuickActions()
    }

    override fun onResume() {
        super.onResume()
        findViewById<TextView>(R.id.tv_greeting).text = "${greeting()}, John Mark"
        showActiveTrip()
        showStats()
        showTerminals()
    }

    private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 4..11 -> "Magandang umaga"
        in 12..17 -> "Magandang hapon"
        else -> "Magandang gabi"
    }

    private fun showActiveTrip() {
        val card = findViewById<View>(R.id.card_active)
        val live = BookingStore.live()
        if (live == null) { card.visibility = View.GONE; return }
        card.visibility = View.VISIBLE
        findViewById<TextView>(R.id.tv_active_seat).text = "Seat ${live.seatsText} · ${live.busClass}"
        findViewById<TextView>(R.id.tv_active_route).text = "${live.terminalCode} → ${live.destination.uppercase(Locale.US)}"
        findViewById<ProgressBar>(R.id.progress_active).progress = TripSimulator.percent()
        findViewById<TextView>(R.id.tv_active_times).text =
            "Departed ${formatTime(live.departAt)} · ETA ${formatTime(live.arriveAt)}"
    }

    private fun showStats() {
        findViewById<TextView>(R.id.tv_stat_upcoming).text = BookingStore.upcoming().count { it.status == TripStatus.UPCOMING }.toString()
        findViewById<TextView>(R.id.tv_stat_taken).text = BookingStore.past().size.toString()
        findViewById<TextView>(R.id.tv_stat_hours).text = "%.1f".format(BookingStore.hoursSaved())
    }

    private fun setupQuickActions() {
        val container = findViewById<LinearLayout>(R.id.quick_actions)
        val actions = listOf(
            Triple(R.drawable.ic_seat, "Book a seat") { scrollToTerminals() },
            Triple(R.drawable.ic_ticket, "My trips") { startActivity(Intent(this, TripsActivity::class.java)) },
            Triple(R.drawable.ic_pin, "Track bus") { openTrack() },
            Triple(R.drawable.ic_qr, "E-ticket") { openNextTicket() }
        )
        actions.forEachIndexed { i, (icon, label, action) ->
            val tile = LayoutInflater.from(this).inflate(R.layout.item_quick_action, container, false)
            tile.findViewById<ImageView>(R.id.qa_icon).setImageResource(icon)
            tile.findViewById<TextView>(R.id.qa_label).text = label
            tile.setOnClickListener { action() }
            val params = tile.layoutParams as LinearLayout.LayoutParams
            if (i > 0) params.marginStart = dp(10)
            container.addView(tile, params)
        }
    }

    /** Fills the terminal list using the search text and the selected region. */
    private fun showTerminals() {
        val query = findViewById<EditText>(R.id.et_search).text.toString()
        val list = TerminalRepository.search(query, region)
        val container = findViewById<LinearLayout>(R.id.terminals_container)
        container.removeAllViews()
        list.forEach { t ->
            val card = LayoutInflater.from(this).inflate(R.layout.item_terminal, container, false)
            card.findViewById<TextView>(R.id.term_code).text = t.code
            card.findViewById<TextView>(R.id.term_routes).text = "${t.routes.size} routes"
            card.findViewById<TextView>(R.id.term_name).text = t.name
            card.findViewById<TextView>(R.id.term_area).text = t.area
            val line = card.findViewById<TextView>(R.id.term_line)
            line.text = "Counter line right now: about ${t.counterLineMin} min"
            line.setTextColor(color(if (t.counterLineMin >= 30) R.color.ot_warning else R.color.ot_text_secondary))
            card.findViewById<TextView>(R.id.term_next).text = TerminalRepository.nextDepartureText(t)
            // Explicit Intent with data: open this terminal
            card.setOnClickListener {
                val intent = Intent(this, TerminalActivity::class.java)
                intent.putExtra(Extras.TERMINAL, t.code)
                startActivity(intent)
            }
            container.addView(card)
        }
        findViewById<TextView>(R.id.tv_terminal_count).text = "${list.size} of ${TerminalRepository.terminals.size}"
        val empty = findViewById<TextView>(R.id.empty_state)
        empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        empty.text = if (query.isBlank()) "No terminals in this region yet." else "No terminals go to \"${query.trim()}\" yet."
    }

    private fun scrollToTerminals() {
        val scroll = findViewById<ScrollView>(R.id.home_scroll)
        val label = findViewById<View>(R.id.lbl_terminals)
        scroll.post { scroll.smoothScrollTo(0, label.top - dp(8)) }
    }

    private fun openTrack() = startActivity(Intent(this, TrackActivity::class.java))

    /** E-ticket tile: the next upcoming (or live) trip's ticket; My trips if there is none. */
    private fun openNextTicket() {
        val next = BookingStore.upcoming().firstOrNull()
        if (next == null) {
            startActivity(Intent(this, TripsActivity::class.java))
        } else {
            startActivity(Intent(this, TicketActivity::class.java).putExtra(Extras.BOOKING, next.code))
        }
    }

    private fun hideKeyboard(view: View) {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(view.windowToken, 0)
    }
}
