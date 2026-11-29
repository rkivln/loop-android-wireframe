package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

object LocationHelper {
    private const val TAG = "LocationHelper"
    private const val MAX_CACHED_FIX_AGE_MS = 10 * 60 * 1000L

    fun hasLocationPermission(context: Context): Boolean {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return hasFine || hasCoarse
    }

    fun isDeviceLocationEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return false
        return runCatching {
            LocationManagerCompat.isLocationEnabled(manager)
        }.getOrDefault(false)
    }

    suspend fun checkLocationSettingsResolvable(context: Context): PendingIntent? {
        return withTimeoutOrNull(2_500L) {
            suspendCancellableCoroutine { cont ->
                val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3_000L)
                    .build()
                val settingsRequest = LocationSettingsRequest.Builder()
                    .addLocationRequest(request)
                    .setAlwaysShow(true)
                    .build()
                LocationServices.getSettingsClient(context)
                    .checkLocationSettings(settingsRequest)
                    .addOnSuccessListener {
                        if (cont.isActive) cont.resume(null)
                    }
                    .addOnFailureListener { exception ->
                        val pendingIntent = (exception as? ResolvableApiException)?.resolution
                        if (cont.isActive) cont.resume(pendingIntent)
                    }
            }
        }
    }

    fun openDeviceLocationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure { e ->
            Log.w(TAG, "Unable to open device location settings: ${e.message}")
        }
    }

    fun fetchCurrentLocation(
        context: Context,
        onLocationReceived: (lat: Double, lng: Double) -> Unit,
        onLocationUnavailable: () -> Unit = {}
    ) {
        if (!hasLocationPermission(context)) {
            onLocationUnavailable()
            return
        }

        try {
            val client = LocationServices.getFusedLocationProviderClient(context)
            val cts = CancellationTokenSource()
            client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                .addOnSuccessListener { location ->
                    if (location != null) {
                        onLocationReceived(location.latitude, location.longitude)
                    } else {
                        client.lastLocation.addOnSuccessListener { lastLoc ->
                            if (lastLoc != null) {
                                onLocationReceived(lastLoc.latitude, lastLoc.longitude)
                            } else {
                                onLocationUnavailable()
                            }
                        }.addOnFailureListener {
                            onLocationUnavailable()
                        }
                    }
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Unable to fetch GPS location: ${e.message}")
                    onLocationUnavailable()
                }
        } catch (se: SecurityException) {
            Log.w(TAG, "Location permission missing: ${se.message}")
            onLocationUnavailable()
        }
    }

    /**
     * Tiered high-accuracy location resolver for Discovery Map:
     * 1. Play Services CurrentLocationRequest (PRIORITY_HIGH_ACCURACY)
     * 2. Fresh Fused lastLocation or platform LocationManager provider cache
     * 3. Bounded single-shot active LocationUpdates fallback when cold-starting GPS
     */
    @SuppressLint("MissingPermission")
    suspend fun fetchHighAccuracyMapLocation(context: Context): Pair<Double, Double>? {
        if (!hasLocationPermission(context) || !isDeviceLocationEnabled(context)) {
            return null
        }

        val client = LocationServices.getFusedLocationProviderClient(context)

        // Step 1: Active high-accuracy current location
        val freshCurrent = awaitCurrentHighAccuracyLocation(client)
        if (freshCurrent != null) {
            return freshCurrent.latitude to freshCurrent.longitude
        }

        // Step 2: Bounded single-shot active update (handles cold-start GPS after toggle on)
        val activeSingleUpdate = awaitSingleHighAccuracyUpdate(client)
        if (activeSingleUpdate != null) {
            return activeSingleUpdate.latitude to activeSingleUpdate.longitude
        }

        // Step 3: Cached Fused or platform LocationManager fix as last GPS resort
        val fusedLast = awaitFusedLastLocation(client)
        if (fusedLast != null && isUsableCoordinate(fusedLast.latitude, fusedLast.longitude)) {
            return fusedLast.latitude to fusedLast.longitude
        }

        val platformLast = getBestPlatformLastLocation(context)
        if (platformLast != null && isUsableCoordinate(platformLast.latitude, platformLast.longitude)) {
            return platformLast.latitude to platformLast.longitude
        }

        return null
    }

    @SuppressLint("MissingPermission")
    private suspend fun awaitCurrentHighAccuracyLocation(
        client: FusedLocationProviderClient
    ): Location? = withTimeoutOrNull(4_500L) {
        suspendCancellableCoroutine { cont ->
            val cts = CancellationTokenSource()
            cont.invokeOnCancellation { cts.cancel() }
            val request = CurrentLocationRequest.Builder()
                .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                .setMaxUpdateAgeMillis(15_000L)
                .setDurationMillis(4_000L)
                .build()
            try {
                client.getCurrentLocation(request, cts.token)
                    .addOnSuccessListener { loc ->
                        if (cont.isActive) {
                            cont.resume(loc?.takeIf { isUsableCoordinate(it.latitude, it.longitude) })
                        }
                    }
                    .addOnFailureListener { e ->
                        Log.w(TAG, "High-accuracy getCurrentLocation failed: ${e.message}")
                        if (cont.isActive) cont.resume(null)
                    }
            } catch (se: SecurityException) {
                Log.w(TAG, "SecurityException in getCurrentLocation: ${se.message}")
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun awaitSingleHighAccuracyUpdate(
        client: FusedLocationProviderClient
    ): Location? = withTimeoutOrNull(3_800L) {
        suspendCancellableCoroutine { cont ->
            val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000L)
                .setMinUpdateIntervalMillis(500L)
                .setMaxUpdates(1)
                .setWaitForAccurateLocation(false)
                .build()

            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    runCatching { client.removeLocationUpdates(this) }
                    val loc = result.lastLocation?.takeIf {
                        isUsableCoordinate(it.latitude, it.longitude)
                    }
                    if (cont.isActive) cont.resume(loc)
                }
            }

            cont.invokeOnCancellation {
                runCatching { client.removeLocationUpdates(callback) }
            }

            try {
                client.requestLocationUpdates(locationRequest, callback, Looper.getMainLooper())
                    .addOnFailureListener { e ->
                        Log.w(TAG, "Single high-accuracy update request failed: ${e.message}")
                        runCatching { client.removeLocationUpdates(callback) }
                        if (cont.isActive) cont.resume(null)
                    }
            } catch (se: SecurityException) {
                Log.w(TAG, "SecurityException in requestLocationUpdates: ${se.message}")
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun awaitFusedLastLocation(
        client: FusedLocationProviderClient
    ): Location? = withTimeoutOrNull(1_500L) {
        suspendCancellableCoroutine { cont ->
            try {
                client.lastLocation
                    .addOnSuccessListener { loc ->
                        val valid = loc?.takeIf {
                            isUsableCoordinate(it.latitude, it.longitude) &&
                                (System.currentTimeMillis() - it.time <= MAX_CACHED_FIX_AGE_MS || it.time == 0L)
                        }
                        if (cont.isActive) cont.resume(valid)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            } catch (_: SecurityException) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun getBestPlatformLastLocation(context: Context): Location? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        return providers.mapNotNull { provider ->
            runCatching {
                if (manager.isProviderEnabled(provider)) {
                    manager.getLastKnownLocation(provider)
                } else {
                    null
                }
            }.getOrNull()
        }
            .filter { isUsableCoordinate(it.latitude, it.longitude) }
            .maxByOrNull { it.time }
    }

    internal fun isUsableCoordinate(lat: Double, lng: Double): Boolean {
        if (lat.isNaN() || lng.isNaN()) return false
        if (lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) return false
        return !(lat == 0.0 && lng == 0.0)
    }

    internal fun formatAddressLabel(addr: Address): String? {
        val primary = addr.subLocality?.takeIf { it.isNotBlank() }
            ?: addr.thoroughfare?.takeIf { it.isNotBlank() }
            ?: addr.featureName?.takeIf { it.isNotBlank() && !it.all { ch -> ch.isDigit() || ch == '-' } }
        val secondary = addr.locality?.takeIf { it.isNotBlank() }
            ?: addr.subAdminArea?.takeIf { it.isNotBlank() }
            ?: addr.adminArea?.takeIf { it.isNotBlank() }

        val parts = listOfNotNull(primary, secondary).distinct()
        return when {
            parts.isNotEmpty() -> parts.joinToString(", ")
            !addr.countryName.isNullOrBlank() -> addr.countryName
            else -> null
        }
    }

    suspend fun reverseGeocodeLocation(
        context: Context,
        latitude: Double,
        longitude: Double
    ): String? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent() || !isUsableCoordinate(latitude, longitude)) {
            return@withContext null
        }

        val geocoder = Geocoder(context, Locale.getDefault())
        for (attempt in 0 until 2) {
            val addresses = queryReverseGeocodeOnce(geocoder, latitude, longitude)
            val label = addresses.firstOrNull()?.let { formatAddressLabel(it) }
            if (!label.isNullOrBlank()) {
                return@withContext label
            }
        }
        null
    }

    private suspend fun queryReverseGeocodeOnce(
        geocoder: Geocoder,
        latitude: Double,
        longitude: Double
    ): List<Address> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(3_000L) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(
                            latitude,
                            longitude,
                            1,
                            object : Geocoder.GeocodeListener {
                                override fun onGeocode(addresses: MutableList<Address>) {
                                    if (cont.isActive) cont.resume(addresses)
                                }

                                override fun onError(errorMessage: String?) {
                                    Log.w(TAG, "Reverse geocode error: $errorMessage")
                                    if (cont.isActive) cont.resume(emptyList())
                                }
                            }
                        )
                    }
                } ?: emptyList()
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(latitude, longitude, 1) ?: emptyList()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Reverse geocode failed: ${e.message}")
            emptyList()
        }
    }

    suspend fun forwardGeocodeArea(
        context: Context,
        areaQuery: String
    ): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        val trimmed = areaQuery.trim()
        if (trimmed.isBlank() || !Geocoder.isPresent()) return@withContext null

        val geocoder = Geocoder(context, Locale.getDefault())
        try {
            val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(3_000L) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocationName(
                            trimmed,
                            1,
                            object : Geocoder.GeocodeListener {
                                override fun onGeocode(addresses: MutableList<Address>) {
                                    if (cont.isActive) cont.resume(addresses)
                                }

                                override fun onError(errorMessage: String?) {
                                    Log.w(TAG, "Forward geocode error: $errorMessage")
                                    if (cont.isActive) cont.resume(emptyList())
                                }
                            }
                        )
                    }
                } ?: emptyList()
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocationName(trimmed, 1) ?: emptyList()
            }

            val addr = addresses.firstOrNull { isUsableCoordinate(it.latitude, it.longitude) }
            addr?.let { it.latitude to it.longitude }
        } catch (e: Exception) {
            Log.w(TAG, "Forward geocode failed: ${e.message}")
            null
        }
    }

    fun openNavigationIntent(
        context: Context,
        latitude: Double,
        longitude: Double,
        label: String
    ) {
        val encodedLabel = Uri.encode(label)
        val geoUri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude($encodedLabel)")
        val intent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "No navigation app available: ${e.message}")
        }
    }
}
