package com.ddr4.oneterminal

/*
 * =====================================================================
 *  LAB ACTIVITY 6 – API INTEGRATION: openrouteservice Directions API
 *  Group 8 (DDR4-6600 CL30) – OneTerminal
 * =====================================================================
 *
 *  WHAT THE API DOES IN ONETERMINAL
 *  The Track bus screen asks the openrouteservice Directions API for the
 *  real driving route of the live trip ACBP (Cubao) -> Baguio, passing
 *  through every stop. The API answers with:
 *    - the road geometry (hundreds of latitude/longitude points),
 *    - the total distance in meters, and
 *    - the travel time in seconds.
 *  The app draws the route on an OpenStreetMap map (osmdroid library),
 *  moves the bus marker along the real road, and uses the API's distance
 *  for the "TO GO" value.
 *
 *  HOW THE API WORKS (one HTTP request)
 *    POST https://api.heigit.org/openrouteservice/v2/directions/driving-car/geojson
 *    Header  Authorization: <our API key>
 *    Header  Content-Type: application/json
 *    Body    {"coordinates": [[lon,lat], [lon,lat], ...], "radiuses": [-1, ...]}
 *  The response is GeoJSON:
 *    features[0].geometry.coordinates          -> route points [lon,lat]
 *    features[0].properties.summary.distance   -> meters
 *    features[0].properties.summary.duration   -> seconds
 *  Note: openrouteservice uses [longitude, latitude] order (not lat, lon).
 *
 *  INTEGRATION PROCESS
 *  1. Signed up for a free account at openrouteservice.org
 *     (account.heigit.org) and activated it by email. No credit card.
 *  2. Copied the "Basic Key" from the API Key tab of the dashboard.
 *  3. Project root: secrets.properties  ->  ORS_API_KEY=<our key>
 *     (not uploaded to GitHub).
 *  4. app/build.gradle.kts reads secrets.properties and creates
 *     BuildConfig.ORS_API_KEY with buildConfigField(...).
 *  5. AndroidManifest.xml: INTERNET + ACCESS_NETWORK_STATE permissions.
 *  6. Added the osmdroid library for the map:
 *       implementation("org.osmdroid:osmdroid-android:6.1.20")
 *  7. view_track_map.xml: org.osmdroid.views.MapView with id "map".
 *  8. This Activity sends the request on a background thread
 *     (network is not allowed on the main thread), reads the JSON with
 *     org.json, and draws the result on the map on the UI thread.
 *  9. If the API cannot be reached, the app falls back to straight lines
 *     between the stops so the screen still works.
 *
 *  API KEY
 *  ORS_API_KEY = (our key – kept in secrets.properties, not uploaded to GitHub)
 *  (Stored in secrets.properties and read through BuildConfig.ORS_API_KEY.)
 * =====================================================================
 */

import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class TrackActivity : TrackBaseActivity() {

    private lateinit var map: MapView
    private val stops = TripSimulator.stops.map { GeoPoint(it.second, it.third) }

    // Until the API answers: straight lines between the stops
    private var route: List<GeoPoint> = stops
    private var routeFractions: List<Double> = fractionsOf(stops)   // how far along the route each point is

    private val restLine = Polyline()
    private val doneLine = Polyline()
    private lateinit var busMarker: Marker
    private var followBus = false

    /** osmdroid setup (must happen before the MapView is created). */
    override fun beforeLayout() {
        Configuration.getInstance().apply {
            userAgentValue = packageName          // OpenStreetMap asks every app for its own user agent
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(osmdroidBasePath, "tiles")
        }
    }

    override fun setupMap() {
        map = findViewById(R.id.map)
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        map.zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
        map.controller.setZoom(8.0)
        map.controller.setCenter(GeoPoint(15.5, 120.8))
        map.overlays.add(CopyrightOverlay(this))

        // Dark mode: invert the map tiles so the map is dark too
        if (isNight()) {
            val invert = android.graphics.ColorMatrix(floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            ))
            map.overlayManager.tilesOverlay.setColorFilter(android.graphics.ColorMatrixColorFilter(invert))
        }

        // The map is inside a ScrollView: let the map keep its own drag gestures
        map.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    v.parent.requestDisallowInterceptTouchEvent(true)
                    followBus = false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.parent.requestDisallowInterceptTouchEvent(false)
            }
            false
        }

        // Route lines: grey = still to go, blue = already travelled
        restLine.outlinePaint.apply { color = color(R.color.ot_border); strokeWidth = dp(6).toFloat(); strokeCap = Paint.Cap.ROUND }
        doneLine.outlinePaint.apply { color = color(R.color.ot_accent); strokeWidth = dp(6).toFloat(); strokeCap = Paint.Cap.ROUND }
        map.overlays.add(restLine)
        map.overlays.add(doneLine)

        // Stop markers
        TripSimulator.stops.forEachIndexed { i, s ->
            val m = Marker(map)
            m.position = stops[i]
            m.title = s.first
            m.icon = stopIcon()
            m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            map.overlays.add(m)
        }

        // Bus marker
        busMarker = Marker(map)
        busMarker.icon = busIcon()
        busMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        trip?.let { busMarker.title = "${it.busNo} · ${it.plate}" }
        map.overlays.add(busMarker)

        map.addOnFirstLayoutListener { _, _, _, _, _ -> zoomToRoute() }
        findViewById<TextView>(R.id.track_source).text = "Loading route…"
        fetchRouteFromApi()      // <-- the API call
    }

    /** Small white circle with a blue ring for each stop. */
    private fun stopIcon(): Drawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color(R.color.ot_surface))
        setStroke(dp(3), color(R.color.ot_accent))
        setSize(dp(14), dp(14))
    }

    /** Blue circle with a white bus icon, like the friend's design. */
    private fun busIcon(): Drawable {
        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color(R.color.ot_accent))
            setStroke(dp(3), color(R.color.ot_surface))
            setSize(dp(40), dp(40))
        }
        val bus = ContextCompat.getDrawable(this, R.drawable.ic_bus)!!.mutate()
        bus.setTint(color(R.color.ot_on_accent))
        return LayerDrawable(arrayOf(circle, bus)).apply { setLayerInset(1, dp(10), dp(10), dp(10), dp(10)) }
    }

    // ===================== API CALL: openrouteservice =====================
    private fun fetchRouteFromApi() {
        val apiKey = BuildConfig.ORS_API_KEY
        if (apiKey.isBlank()) {
            showRouteInfo("Simulated", "No openrouteservice key found, showing straight lines.")
            return
        }

        // Network must run off the main (UI) thread
        thread {
            try {
                // 1. Request body: all stops as [longitude, latitude]
                val coordinates = JSONArray()
                stops.forEach { coordinates.put(JSONArray().put(it.longitude).put(it.latitude)) }
                val radiuses = JSONArray()
                stops.forEach { _ -> radiuses.put(-1) }     // -1 = snap to the nearest road
                val body = JSONObject().put("coordinates", coordinates).put("radiuses", radiuses)

                // 2. Send the POST request with the API key in the header
                val url = URL("https://api.heigit.org/openrouteservice/v2/directions/driving-car/geojson")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 15000
                    doOutput = true
                    setRequestProperty("Authorization", apiKey)
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/geo+json, application/json")
                }
                conn.outputStream.use { it.write(body.toString().toByteArray()) }

                // 3. Read the response
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream.bufferedReader().use { it.readText() }
                conn.disconnect()
                if (code !in 200..299) throw Exception("HTTP $code")

                // 4. Parse the GeoJSON
                val feature = JSONObject(text).getJSONArray("features").getJSONObject(0)
                val coords = feature.getJSONObject("geometry").getJSONArray("coordinates")
                val points = (0 until coords.length()).map { i ->
                    val c = coords.getJSONArray(i)
                    GeoPoint(c.getDouble(1), c.getDouble(0))       // [lon, lat] -> GeoPoint(lat, lon)
                }
                val summary = feature.getJSONObject("properties").getJSONObject("summary")
                val km = summary.getDouble("distance") / 1000.0
                val minutes = summary.getDouble("duration") / 60.0

                // 5. Update the map on the UI thread
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    route = points
                    routeFractions = fractionsOf(points)
                    totalKm = km
                    updateMap()
                    zoomToRoute()
                    showRouteInfo("openrouteservice",
                        "Road route by openrouteservice: %.0f km · about %s of driving"
                            .format(km, formatDuration(minutes.toInt())))
                }
            } catch (e: Exception) {
                runOnUiThread {
                    showRouteInfo("Simulated", "Couldn't reach openrouteservice (${e.message}). Showing straight lines.")
                }
            }
        }
    }
    // =======================================================================

    private fun showRouteInfo(source: String, info: String) {
        findViewById<TextView>(R.id.track_source).text = source
        findViewById<TextView>(R.id.track_route_info).apply { text = info; visibility = View.VISIBLE }
    }

    /** For each route point: how far along the whole route it is (0.0 to 1.0). */
    private fun fractionsOf(points: List<GeoPoint>): List<Double> {
        var run = 0.0
        val dist = mutableListOf(0.0)
        points.zipWithNext { a, b -> run += a.distanceToAsDouble(b); dist.add(run) }
        return dist.map { if (run == 0.0) 0.0 else it / run }
    }

    /** Position on the road at a fraction of the trip. */
    private fun positionAt(p: Double): GeoPoint {
        val i = routeFractions.indexOfFirst { it >= p }
        if (i <= 0) return if (i == 0) route.first() else route.last()
        val a = route[i - 1]; val b = route[i]
        val span = routeFractions[i] - routeFractions[i - 1]
        val t = if (span == 0.0) 1.0 else (p - routeFractions[i - 1]) / span
        return GeoPoint(a.latitude + (b.latitude - a.latitude) * t, a.longitude + (b.longitude - a.longitude) * t)
    }

    override fun updateMap() {
        val p = TripSimulator.progress
        val bus = positionAt(p)
        val cut = routeFractions.indexOfFirst { it >= p }.let { if (it == -1) route.size else it }
        doneLine.setPoints(route.take(cut) + bus)
        restLine.setPoints(listOf(bus) + route.drop(cut))
        busMarker.position = bus
        if (followBus) map.controller.setCenter(bus)
        map.invalidate()
    }

    override fun recenterMap() {
        followBus = true
        map.controller.animateTo(busMarker.position, 11.0, 800L)
    }

    private fun zoomToRoute() {
        if (map.width == 0) return
        map.zoomToBoundingBox(BoundingBox.fromGeoPoints(route).increaseByScale(1.15f), false, dp(24))
    }

    override fun onResume() { super.onResume(); if (::map.isInitialized) map.onResume() }
    override fun onPause() { if (::map.isInitialized) map.onPause(); super.onPause() }
}
