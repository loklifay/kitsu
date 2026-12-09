package dev.loklifay.kitsu.service.cast

import android.content.Context
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn

data class CastDevice(val id: String, val name: String, val kind: CastDeviceKind)

enum class CastDeviceKind { TV, SPEAKER, GROUP, OTHER }

sealed interface CastConnection {
    data object None : CastConnection

    data class Connecting(val device: CastDevice) : CastConnection

    /** [volume] is null for a device whose volume the phone cannot set. */
    data class Connected(val device: CastDevice, val volume: Int?, val maxVolume: Int) : CastConnection
}

/** How hard to look for devices while a [CastRoutes.state] flow is collected. */
enum class CastDiscovery(internal val routerFlags: Int) {
    /** Only the connected device: what is in range is not needed. */
    NONE(0),

    /** For a picker on screen: finds devices faster and costs battery. */
    ACTIVE(MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN),
}

/** [supported] is false without a working Cast SDK; devices in range say nothing about it. */
data class CastRoutesState(
    val supported: Boolean = false,
    val devices: List<CastDevice> = emptyList(),
    val connection: CastConnection = CastConnection.None,
)

/** Cast devices in range and the one playback is on, from MediaRouter. Main thread only, as MediaRouter is. */
@Singleton
class CastRoutes @Inject constructor(@param:ApplicationContext private val context: Context) {

    private val selector: MediaRouteSelector? by lazy(::resolveSelector)

    private val router: MediaRouter by lazy { MediaRouter.getInstance(context) }

    fun state(discovery: CastDiscovery): Flow<CastRoutesState> {
        val selector = selector ?: return flowOf(CastRoutesState())
        return callbackFlow {
            val callback = object : MediaRouter.Callback() {
                override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = publish()

                override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = publish()

                override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = publish()

                override fun onRouteVolumeChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = publish()

                override fun onRouteSelected(
                    router: MediaRouter,
                    route: MediaRouter.RouteInfo,
                    reason: Int,
                    requestedRoute: MediaRouter.RouteInfo,
                ) = publish()

                override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) =
                    publish()

                private fun publish() {
                    trySend(read(selector))
                }
            }
            router.addCallback(selector, callback, discovery.routerFlags)
            trySend(read(selector))
            awaitClose { router.removeCallback(callback) }
        }.distinctUntilChanged().flowOn(Dispatchers.Main.immediate)
    }

    /** True also while a Cast route is selected but not yet connected. */
    fun isCasting(): Boolean = selector?.let { castRoute(router.selectedRoute, it) } != null

    fun connect(deviceId: String) {
        router.routes.firstOrNull { it.id == deviceId }?.select()
    }

    /** Playback returns to the phone at the receiver's position. */
    fun disconnect() {
        router.unselect(MediaRouter.UNSELECT_REASON_STOPPED)
    }

    fun setVolume(volume: Int) {
        router.selectedRoute.requestSetVolume(volume)
    }

    private fun read(selector: MediaRouteSelector): CastRoutesState {
        val selected = castRoute(router.selectedRoute, selector)
        val devices = router.routes
            .filter { it.isEnabled && it != selected && castRoute(it, selector) != null }
            .map { it.toDevice() }
        val connection = when {
            selected == null -> CastConnection.None

            selected.connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTING ->
                CastConnection.Connecting(selected.toDevice())

            else -> CastConnection.Connected(
                device = selected.toDevice(),
                volume = selected.volume.takeIf {
                    selected.volumeHandling == MediaRouter.RouteInfo.PLAYBACK_VOLUME_VARIABLE
                },
                maxVolume = selected.volumeMax,
            )
        }
        return CastRoutesState(supported = true, devices = devices, connection = connection)
    }

    private fun castRoute(route: MediaRouter.RouteInfo, selector: MediaRouteSelector): MediaRouter.RouteInfo? =
        route.takeIf { !it.isDefault && !it.isBluetooth && it.matchesSelector(selector) }

    // Every Cast SDK initialisation failure means "no devices".
    @Suppress("TooGenericExceptionCaught")
    private fun resolveSelector(): MediaRouteSelector? {
        if (!context.hasPlayServices()) return null
        return try {
            CastContext.getSharedInstance(context).mergedSelector
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Cast is unavailable; no devices will be offered", e, category = ErrorCategory.PLAYBACK)
            null
        }
    }

    private companion object {
        const val TAG = "CastRoutes"
    }
}

private fun MediaRouter.RouteInfo.toDevice() = CastDevice(
    id = id,
    name = name,
    kind = when (deviceType) {
        MediaRouter.RouteInfo.DEVICE_TYPE_TV -> CastDeviceKind.TV

        MediaRouter.RouteInfo.DEVICE_TYPE_GROUP -> CastDeviceKind.GROUP

        MediaRouter.RouteInfo.DEVICE_TYPE_REMOTE_SPEAKER,
        MediaRouter.RouteInfo.DEVICE_TYPE_AUDIO_VIDEO_RECEIVER,
        -> CastDeviceKind.SPEAKER

        else -> CastDeviceKind.OTHER
    },
)

/** A broken Play Services install must not crash here; the device just plays locally. */
@Suppress("TooGenericExceptionCaught")
internal fun Context.hasPlayServices(): Boolean = try {
    GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this) == ConnectionResult.SUCCESS
} catch (e: Exception) {
    KitsuLog.w("CastRoutes", "Play Services could not be checked", e, category = ErrorCategory.PLAYBACK)
    false
}
