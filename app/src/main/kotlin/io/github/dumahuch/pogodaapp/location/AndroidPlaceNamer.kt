package io.github.dumahuch.pogodaapp.location

import android.content.Context
import android.location.Address
import android.location.Geocoder
import io.github.dumahuch.pogodaapp.R
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Название места от системной службы адресов Android (на Pixel это служба Google).
 * Без сети или службы возвращает null, тогда на экране «Текущее место».
 */
class AndroidPlaceNamer(private val context: Context) : PlaceNamer {

    override suspend fun nameOf(point: GeoPoint): String? {
        val address = addressOf(point) ?: return null
        return address.locality ?: address.subAdminArea ?: address.adminArea
    }

    override suspend fun countryCodeOf(point: GeoPoint): String? = addressOf(point)?.countryCode

    override suspend fun postalCodeOf(point: GeoPoint): String? = addressOf(point)?.postalCode?.takeIf { it.isNotBlank() }

    override suspend fun diagnose(point: GeoPoint): String {
        val language = context.resources.configuration.locales[0].toLanguageTag()
        val address = addressOf(point)
            ?: return context.getString(R.string.check_place_none, language, Geocoder.isPresent().toString())
        return context.getString(
            R.string.check_place_answer,
            language,
            "${address.locality}",
            "${address.subAdminArea}",
            "${address.adminArea}",
            "${address.countryCode}",
            Locale.getDefault().toLanguageTag(),
        )
    }

    private suspend fun addressOf(point: GeoPoint): Address? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, context.resources.configuration.locales[0])
        val addresses = withTimeoutOrNull(TIMEOUT_MS) {
            suspendCancellableCoroutine<List<Address>> { continuation ->
                geocoder.getFromLocation(
                    point.latitude,
                    point.longitude,
                    1,
                    object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: List<Address>) {
                            continuation.resume(addresses)
                        }

                        override fun onError(errorMessage: String?) {
                            continuation.resume(emptyList())
                        }
                    },
                )
            }
        }
        return addresses?.firstOrNull()
    }

    private companion object {
        const val TIMEOUT_MS = 8_000L
    }
}
