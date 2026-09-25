package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.domain.location.addressName
import io.github.fowles.stochastic_strength.platform.LocationProvider
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreLocation.CLGeocoder
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.CLPlacemark
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.Foundation.NSError
import platform.darwin.NSObject
import kotlin.coroutines.resume

/**
 * One CoreLocation fix per call, and CLGeocoder for the name. Without permission the fix is null
 * ("unknown location"), exactly as a denied permission reads on Android. LocationResolver bounds
 * both calls with its timeouts. This provider never prompts for permission itself — `NotDetermined`
 * reads the same as denied, i.e. unavailable; the prompt lives in the UiPlatform permission requester.
 */
@OptIn(ExperimentalForeignApi::class)
class IosLocationProvider : LocationProvider {
    // CLLocationManager holds its delegate weakly; keep a strong reference to both manager and
    // delegate per in-flight request so a concurrent second call can't collect the first's
    // delegate before its callback fires. All access happens on Dispatchers.Main, so no locking.
    private val inFlight = mutableSetOf<Pair<CLLocationManager, OneShotDelegate>>()

    override suspend fun currentCoords(): Pair<Double, Double>? = withContext(Dispatchers.Main) {
        val manager = CLLocationManager()
        val status = manager.authorizationStatus
        if (status != kCLAuthorizationStatusAuthorizedWhenInUse && status != kCLAuthorizationStatusAuthorizedAlways) {
            return@withContext null
        }
        lateinit var entry: Pair<CLLocationManager, OneShotDelegate>
        try {
            suspendCancellableCoroutine { cont ->
                val delegate = OneShotDelegate { coords -> if (cont.isActive) cont.resume(coords) }
                entry = manager to delegate
                inFlight += entry
                manager.delegate = delegate
                manager.requestLocation()
            }
        } finally {
            manager.stopUpdatingLocation()
            manager.delegate = null
            inFlight.remove(entry)
        }
    }

    override suspend fun reverseGeocode(lat: Double, lng: Double): String? = suspendCancellableCoroutine { cont ->
        val geocoder = CLGeocoder()
        cont.invokeOnCancellation { geocoder.cancelGeocode() }
        geocoder.reverseGeocodeLocation(CLLocation(latitude = lat, longitude = lng)) { placemarks, _ ->
            val p = placemarks?.firstOrNull() as? CLPlacemark
            if (cont.isActive) {
                cont.resume(p?.let { addressName(it.subThoroughfare, it.thoroughfare, it.locality, it.administrativeArea) })
            }
        }
    }

    private class OneShotDelegate(private val done: (Pair<Double, Double>?) -> Unit) :
        NSObject(), CLLocationManagerDelegateProtocol {
        override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
            val location = didUpdateLocations.lastOrNull() as? CLLocation
            done(location?.coordinate?.useContents { latitude to longitude })
        }

        override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) = done(null)
    }
}
