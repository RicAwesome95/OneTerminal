package com.ddr4.oneterminal

import android.app.Application
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/**
 * Runs once when the app starts (declared in AndroidManifest.xml as android:name).
 * Loads the saved bookings and the saved light/dark mode.
 */
class OneTerminalApp : Application() {

    override fun onCreate() {
        super.onCreate()
        BookingStore.init(this)
        val night = getSharedPreferences("oneterminal", Context.MODE_PRIVATE).getBoolean("night", false)
        AppCompatDelegate.setDefaultNightMode(
            if (night) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )
    }

    companion object {
        /** Switches between light and dark mode and remembers the choice. */
        fun toggleNight(context: Context, currentlyNight: Boolean) {
            val night = !currentlyNight
            context.getSharedPreferences("oneterminal", Context.MODE_PRIVATE).edit().putBoolean("night", night).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (night) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            )
        }
    }
}
