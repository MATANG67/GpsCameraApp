package com.me.gpscam.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.me.gpscam.model.GpsLocationData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class GpsLocationRepository(
    private val context: Context,
    private val mapsApiKeyProvider: () -> String
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fusedClient: FusedLocationProviderClient? = runCatching {
        LocationServices.getFusedLocationProviderClient(context)
    }.getOrNull()
    private val locationManager: LocationManager? = runCatching {
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    }.getOrNull()

    private val _locationFlow = MutableStateFlow(GpsLocationData())
    val locationFlow: StateFlow<GpsLocationData> = _locationFlow.asStateFlow()

    private var lastGeocodedLat: Double = Double.NaN
    private var lastGeocodedLon: Double = Double.NaN
    private var lastGeocodeTimeMs: Long = 0L
    private var isRunning = false
    private var usingNativeFallback = false

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            handleLocation(loc)
        }
    }

    private val nativeListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleLocation(location)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    @SuppressLint("MissingPermission")
    fun start() {
        val hasFine = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val hasCoarse = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            isRunning = false
            return
        }
        if (isRunning) return

        val fusedStarted = fusedClient?.let { client ->
            runCatching {
                client.lastLocation.addOnSuccessListener { loc ->
                    if (loc != null) handleLocation(loc)
                }
                val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
                    .setMinUpdateIntervalMillis(800L)
                    .setWaitForAccurateLocation(false)
                    .build()
                client.requestLocationUpdates(request, callback, Looper.getMainLooper())
                true
            }.getOrDefault(false)
        } ?: false

        val nativeStarted = if (!fusedStarted) {
            startNativeLocationManager()
        } else false

        isRunning = fusedStarted || nativeStarted
    }

    @SuppressLint("MissingPermission")
    private fun startNativeLocationManager(): Boolean {
        val mgr = locationManager ?: return false
        return runCatching {
            var any = false
            val lastGps = mgr.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            val lastNet = mgr.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            (lastGps ?: lastNet)?.let { handleLocation(it) }

            if (mgr.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                mgr.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 1f, nativeListener, Looper.getMainLooper())
                any = true
            }
            if (mgr.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                mgr.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 5f, nativeListener, Looper.getMainLooper())
                any = true
            }
            usingNativeFallback = any
            any
        }.getOrDefault(false)
    }

    fun stop() {
        if (!isRunning) return
        isRunning = false
        runCatching { fusedClient?.removeLocationUpdates(callback) }
        if (usingNativeFallback) {
            runCatching { locationManager?.removeUpdates(nativeListener) }
            usingNativeFallback = false
        }
    }

    @SuppressLint("MissingPermission")
    fun forceRefreshAddress() {
        val current = _locationFlow.value
        val lat = current.latitude
        val lon = current.longitude
        if (lat == null || lon == null) {
            start()
            runCatching {
                fusedClient?.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                    ?.addOnSuccessListener { loc -> if (loc != null) handleLocation(loc) }
            }
            return
        }
        lastGeocodeTimeMs = 0L
        scope.launch { reverseGeocode(lat, lon) }
    }

    private fun handleLocation(loc: Location) {
        val current = _locationFlow.value
        _locationFlow.value = current.copy(
            latitude = loc.latitude,
            longitude = loc.longitude,
            altitudeMeters = if (loc.hasAltitude()) loc.altitude else current.altitudeMeters,
            accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else current.accuracyMeters,
            timestampMillis = System.currentTimeMillis()
        )

        val shouldGeocode = shouldFetchAddress(loc.latitude, loc.longitude)
        if (shouldGeocode) {
            lastGeocodedLat = loc.latitude
            lastGeocodedLon = loc.longitude
            lastGeocodeTimeMs = System.currentTimeMillis()
            scope.launch { reverseGeocode(loc.latitude, loc.longitude) }
        }
    }

    private fun shouldFetchAddress(lat: Double, lon: Double): Boolean {
        if (lastGeocodedLat.isNaN() || lastGeocodedLon.isNaN()) return true
        val elapsed = System.currentTimeMillis() - lastGeocodeTimeMs
        if (elapsed < 10_000L) return false
        val results = FloatArray(1)
        Location.distanceBetween(lastGeocodedLat, lastGeocodedLon, lat, lon, results)
        return results[0] >= 12f || elapsed > 60_000L
    }

    private suspend fun reverseGeocode(lat: Double, lon: Double) {
        val apiKey = mapsApiKeyProvider().trim()
        val parsed = if (apiKey.isNotBlank()) {
            fetchFromGoogleMaps(lat, lon, apiKey) ?: fetchFromAndroidGeocoder(lat, lon)
        } else {
            fetchFromAndroidGeocoder(lat, lon)
        }

        if (parsed != null) {
            _locationFlow.value = _locationFlow.value.copy(
                city = parsed.city,
                state = parsed.state,
                country = parsed.country,
                countryCode = parsed.countryCode,
                fullAddress = parsed.fullAddress,
                source = parsed.source
            )
        }
    }

    private suspend fun fetchFromGoogleMaps(lat: Double, lon: Double, apiKey: String): GeocodeResult? =
        withContext(Dispatchers.IO) {
            runCatching {
                val encodedKey = java.net.URLEncoder.encode(apiKey, "UTF-8")
                val urlStr = "https://maps.googleapis.com/maps/api/geocode/json" +
                    "?latlng=$lat,$lon&key=$encodedKey&language=en"
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                try {
                    if (conn.responseCode != 200) return@runCatching null
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    if (json.optString("status") != "OK") return@runCatching null
                    val results = json.optJSONArray("results") ?: return@runCatching null
                    if (results.length() == 0) return@runCatching null

                    val first = results.getJSONObject(0)
                    val formatted = first.optString("formatted_address", "")
                    val components = first.optJSONArray("address_components")
                    var city = ""
                    var state = ""
                    var country = ""
                    var countryCode = ""

                    if (components != null) {
                        for (i in 0 until components.length()) {
                            val comp = components.getJSONObject(i)
                            val types = comp.optJSONArray("types") ?: continue
                            val typeList = (0 until types.length()).map { types.getString(it) }
                            val longName = comp.optString("long_name")
                            val shortName = comp.optString("short_name")
                            when {
                                "locality" in typeList && city.isBlank() -> city = longName
                                "administrative_area_level_2" in typeList && city.isBlank() -> city = longName
                                "administrative_area_level_1" in typeList && state.isBlank() -> state = longName
                                "country" in typeList && country.isBlank() -> {
                                    country = longName
                                    countryCode = shortName
                                }
                            }
                        }
                    }

                    // Prepend plus code if available for precise Pic-1 style address
                    val plusCode = json.optJSONObject("plus_code")?.optString("compound_code")
                        ?.substringBefore(" ")?.takeIf { it.contains("+") }
                    val finalAddress = if (!plusCode.isNullOrBlank() && !formatted.startsWith(plusCode)) {
                        "$plusCode, $formatted"
                    } else {
                        formatted
                    }

                    GeocodeResult(
                        city = city,
                        state = state,
                        country = country,
                        countryCode = countryCode,
                        fullAddress = finalAddress.ifBlank { "$lat, $lon" },
                        source = "Google Maps"
                    )
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }

    @Suppress("DEPRECATION")
    private suspend fun fetchFromAndroidGeocoder(lat: Double, lon: Double): GeocodeResult? =
        withContext(Dispatchers.IO) {
            runCatching {
                val geocoder = Geocoder(context, Locale.getDefault())
                val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    kotlinx.coroutines.withTimeoutOrNull(3500L) {
                        kotlinx.coroutines.suspendCancellableCoroutine<android.location.Address?> { cont ->
                            geocoder.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                                override fun onGeocode(addresses: MutableList<android.location.Address>) {
                                    if (cont.isActive) cont.resumeWith(Result.success(addresses.firstOrNull()))
                                }

                                override fun onError(errorMessage: String?) {
                                    if (cont.isActive) cont.resumeWith(Result.success(null))
                                }
                            })
                        }
                    }
                } else {
                    geocoder.getFromLocation(lat, lon, 1)?.firstOrNull()
                } ?: return@runCatching null

                val city = addr.locality ?: addr.subAdminArea ?: addr.featureName ?: ""
                val state = addr.adminArea ?: ""
                val country = addr.countryName ?: ""
                val countryCode = addr.countryCode ?: ""
                val full = (0..addr.maxAddressLineIndex).mapNotNull { addr.getAddressLine(it) }
                    .joinToString(", ")
                    .ifBlank { listOf(city, state, country).filter { it.isNotBlank() }.joinToString(", ") }

                GeocodeResult(
                    city = city,
                    state = state,
                    country = country,
                    countryCode = countryCode,
                    fullAddress = full.ifBlank { "$lat, $lon" },
                    source = "GPS"
                )
            }.getOrNull()
        }

    private data class GeocodeResult(
        val city: String,
        val state: String,
        val country: String,
        val countryCode: String,
        val fullAddress: String,
        val source: String
    )
}
