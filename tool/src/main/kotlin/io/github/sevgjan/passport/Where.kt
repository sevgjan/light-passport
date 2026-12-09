package io.github.sevgjan.passport

import com.thelightphone.sdk.callRemoteServiceMethod
import com.thelightphone.sdk.shared.LightServiceMethod
import com.thelightphone.sdk.shared.getOrNull
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Location through LightOS: the dashboard's default place, or live fixes under a renewed lease. */
object Where {
    data class Fix(val lat: Double, val lon: Double, val accuracy: Double? = null, val time: Long? = null)

    suspend fun default(): Fix? = callRemoteServiceMethod(LightServiceMethod.GetDefaultLocation, Unit).getOrNull()
        ?.let { if (it.latitude != null && it.longitude != null) Fix(it.latitude!!, it.longitude!!) else null }

    suspend fun current(): Fix? = callRemoteServiceMethod(LightServiceMethod.GetCurrentLocation, Unit).getOrNull()
        ?.let { if (it.latitude != null && it.longitude != null) Fix(it.latitude!!, it.longitude!!, it.accuracyMeters, it.timestampMs) else null }

    /** Live fixes every [everyMs] while collected; the lease is renewed and always released. */
    fun updates(everyMs: Long = 1000): Flow<Fix> = flow {
        coroutineScope {
            val lease = launch {
                while (isActive) {
                    callRemoteServiceMethod(LightServiceMethod.RequestLocationUpdates, Unit)
                    delay(20_000)
                }
            }
            try {
                var last: Fix? = null
                while (isActive) {
                    current()?.let { if (it != last) { last = it; emit(it) } }
                    delay(everyMs)
                }
            } finally {
                lease.cancel()
                withContext(NonCancellable) { callRemoteServiceMethod(LightServiceMethod.ReleaseLocationUpdates, Unit) }
            }
        }
    }

    /**
     * One fix: a short lease and the first reading taken in the last minute. A cached older fix
     * (LightOS keeps the last one) is only returned if nothing fresher arrives within [timeoutMs].
     */
    suspend fun once(timeoutMs: Long = 15_000, freshMs: Long = 60_000): Fix? {
        val start = System.currentTimeMillis()
        callRemoteServiceMethod(LightServiceMethod.RequestLocationUpdates, Unit)
        try {
            var stale: Fix? = null
            while (System.currentTimeMillis() < start + timeoutMs) {
                current()?.let { f -> if ((f.time ?: 0L) >= start - freshMs) return f else stale = f }
                delay(700)
            }
            return stale
        } finally {
            withContext(NonCancellable) { callRemoteServiceMethod(LightServiceMethod.ReleaseLocationUpdates, Unit) }
        }
    }

    private const val R = 6_371_000.0
    private const val RAD = PI / 180

    /** Great-circle distance in metres. */
    fun distance(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val dLat = (bLat - aLat) * RAD
        val dLon = (bLon - aLon) * RAD
        val h = sin(dLat / 2).let { it * it } + cos(aLat * RAD) * cos(bLat * RAD) * sin(dLon / 2).let { it * it }
        return 2 * R * atan2(sqrt(h), sqrt(1 - h))
    }

    /** Initial bearing from a to b, degrees clockwise from north. */
    fun bearing(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val y = sin((bLon - aLon) * RAD) * cos(bLat * RAD)
        val x = cos(aLat * RAD) * sin(bLat * RAD) - sin(aLat * RAD) * cos(bLat * RAD) * cos((bLon - aLon) * RAD)
        return ((atan2(y, x) / RAD) + 360) % 360
    }

    /** "80 m", "1.2 km", "12 km". */
    fun format(metres: Double): String = when {
        metres < 995 -> "${(metres / 10).toInt() * 10 + if (metres < 10) metres.toInt() % 10 else 0} m".let { if (metres < 10) "${metres.toInt()} m" else it }
        metres < 9_950 -> "%.1f km".format(metres / 1000)
        else -> "${(metres / 1000).toInt()} km"
    }
}
