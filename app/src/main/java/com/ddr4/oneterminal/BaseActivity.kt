package com.ddr4.oneterminal

import android.content.Intent
import android.content.res.Configuration
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/**
 * Shared code for every screen: the top toolbar (back, title, light/dark button)
 * and the bottom bar (Terminals / My trips / Track) with its explicit Intents.
 */
abstract class BaseActivity : AppCompatActivity() {

    private var currentTab = 0

    fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    fun color(id: Int): Int = ContextCompat.getColor(this, id)
    fun isNight(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /** title = null shows the ONETERMINAL logo (home screen). */
    protected fun setupToolbar(title: String?, subtitle: String? = null, showBack: Boolean = true) {
        val back = findViewById<View>(R.id.tb_back)
        back.visibility = if (showBack) View.VISIBLE else View.GONE
        back.setOnClickListener { finish() }

        findViewById<View>(R.id.tb_logo).visibility = if (title == null) View.VISIBLE else View.GONE
        findViewById<View>(R.id.tb_titles).visibility = if (title == null) View.GONE else View.VISIBLE
        findViewById<TextView>(R.id.tb_title).text = title ?: ""
        val sub = findViewById<TextView>(R.id.tb_subtitle)
        sub.text = subtitle ?: ""
        sub.visibility = if (subtitle.isNullOrEmpty()) View.GONE else View.VISIBLE

        // Light / dark mode button
        val theme = findViewById<ImageButton>(R.id.tb_theme)
        theme.setImageResource(if (isNight()) R.drawable.ic_sun else R.drawable.ic_moon)
        theme.contentDescription = if (isNight()) "Switch to light mode" else "Switch to dark mode"
        theme.setOnClickListener { OneTerminalApp.toggleNight(this, isNight()) }
    }

    protected fun setToolbarSubtitle(subtitle: String) {
        val sub = findViewById<TextView>(R.id.tb_subtitle)
        sub.text = subtitle
        sub.visibility = View.VISIBLE
    }

    /** Bottom bar: each tab opens its screen with an explicit Intent. */
    @Suppress("DEPRECATION")
    protected fun setupBottomNav(current: Int) {
        currentTab = current
        val tabs = mapOf(
            R.id.nav_terminals to MainActivity::class.java,
            R.id.nav_trips to TripsActivity::class.java,
            R.id.nav_track to TrackActivity::class.java
        )
        for ((id, target) in tabs) {
            val tab = findViewById<View>(id)
            tab.isSelected = id == current
            tab.setOnClickListener {
                if (id != currentTab) {
                    val intent = Intent(this, target)
                    intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    startActivity(intent)
                    overridePendingTransition(0, 0)
                }
            }
        }
        refreshBadge()
    }

    /** The red number on My trips = upcoming trips. */
    protected fun refreshBadge() {
        val badge = findViewById<TextView>(R.id.nav_badge) ?: return
        val count = BookingStore.upcomingCount()
        badge.text = count.toString()
        badge.visibility = if (count > 0) View.VISIBLE else View.GONE
    }

    override fun onResume() {
        super.onResume()
        if (currentTab != 0) refreshBadge()
    }
}
