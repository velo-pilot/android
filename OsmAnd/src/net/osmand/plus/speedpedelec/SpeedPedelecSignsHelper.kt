package net.osmand.plus.speedpedelec

import net.osmand.Location
import net.osmand.PlatformUtil
import net.osmand.binary.RouteDataObject
import net.osmand.plus.OsmAndLocationProvider.OsmAndLocationListener
import net.osmand.plus.OsmandApplication
import net.osmand.plus.routing.ProfileRouterCache
import net.osmand.plus.settings.backend.ApplicationMode
import net.osmand.router.GeneralRouter
import net.osmand.router.SpeedPedelecSigns
import net.osmand.router.SpeedPedelecSigns.Country

/**
 * Keeps the road signs for the rider of a speed pedelec up to date with the location, with or without a route: see
 * [SpeedPedelecSigns]. The speedometer and the cycle path sign on the map show them.
 */
class SpeedPedelecSignsHelper(private val app: OsmandApplication) : OsmAndLocationListener {

	val ways = SpeedPedelecWaysHelper(app)

	// Walking beside the bike opens cycle paths where riding isn't allowed, and the signs know themselves which rules
	// go for the country, whatever the rider chose for routes
	private val routers = ProfileRouterCache(app, setOf(WALKING_WITH_BIKE_PARAMETER, OTHER_COUNTRIES_PARAMETER))

	/** What to show now. */
	var signs: SpeedPedelecSigns = SpeedPedelecSigns.NONE
		private set

	private var mode: ApplicationMode? = null
	private var lastLocation: Location? = null

	// Only used in the background
	private var country: Country? = null
	private var countryRoadId: Long? = null

	/** Other signs than the ones shown, to be confirmed by the next location */
	private var unconfirmed: SpeedPedelecSigns? = null

	/** Goes up with each lookup, to recognise a result that comes too late */
	private var lookup = 0
	private var lookingUp = false

	/** Called at startup when the maps are loaded. */
	fun start() {
		ways.start()
		app.runInUIThread { app.locationProvider.addLocationListener(this) }
	}

	override fun updateLocation(location: Location?) {
		val currentMode = app.settings.applicationMode
		if (currentMode != mode) {
			reset()
			mode = currentMode
			if (isSpeedPedelec(currentMode)) {
				ways.onSettingChanged() // the rider may have just added this profile
			}
		}
		if (!isSpeedPedelec(currentMode)) {
			return
		}
		if (location == null || (location.hasAccuracy() && location.accuracy > MAX_ACCURACY_METERS)) {
			reset()
			return
		}
		val last = lastLocation
		if (lookingUp || (last != null && unconfirmed == null && last.distanceTo(location) < MIN_DISTANCE_METERS)) {
			return
		}
		val router = routers.getRouter(currentMode) ?: return
		val routeRoadId = getRouteRoadId()
		lastLocation = location
		lookingUp = true
		val number = ++lookup
		app.locationProvider.findNearbyRoads(location, currentMode, SEARCH_RADIUS_METERS) { nearby ->
			val found = try {
				findSigns(location, nearby, routeRoadId, router)
			} catch (e: Exception) {
				LOG.error("Failed to find the road signs", e)
				SpeedPedelecSigns.NONE
			}
			app.runInUIThread {
				if (number == lookup) {
					lookingUp = false
					onSignsFound(found)
				}
			}
			true
		}
	}

	/** Runs in the background. */
	private fun findSigns(
		location: Location, nearby: List<RouteDataObject>, routeRoadId: Long?, router: GeneralRouter
	): SpeedPedelecSigns {
		// The GPS doesn't point to a direction when standing still
		val moving = location.hasSpeed() && location.speed >= MIN_SPEED_MPS
		val bearing = if (location.hasBearing() && moving) location.bearing else Float.NaN
		val road = nearby.firstOrNull { it.id == routeRoadId }
			?: SpeedPedelecSigns.findCurrent(nearby, location.latitude, location.longitude, bearing, router)
		return SpeedPedelecSigns.get(
			road?.let { getCountry(it) }, road, nearby, location.latitude, location.longitude, bearing, router, ways
		)
	}

	/** The country a road is in, null if that isn't certain or if the rules there aren't known. */
	private fun getCountry(road: RouteDataObject): Country? {
		if (countryRoadId != road.id) {
			country = Country.ofMaps(app.locationProvider.getMapNames(road))
			countryRoadId = road.id
		}
		return country
	}

	/** The road of the route the rider is on, null when they aren't following one. */
	private fun getRouteRoadId(): Long? {
		val routingHelper = app.routingHelper
		return if (routingHelper.isFollowingMode && !routingHelper.isDeviatedFromRoute) {
			routingHelper.route.currentSegmentResult?.`object`?.id
		} else {
			null
		}
	}

	/** Other signs have to come up twice in a row, so that they don't flicker when a location is a bit off. */
	private fun onSignsFound(found: SpeedPedelecSigns) {
		if (found.isSame(signs)) {
			unconfirmed = null
		} else if (unconfirmed?.let { found.isSame(it) } == true) {
			signs = found
			unconfirmed = null
		} else {
			unconfirmed = found
		}
	}

	private fun reset() {
		signs = SpeedPedelecSigns.NONE
		lastLocation = null
		unconfirmed = null
		lookup++
		lookingUp = false
	}

	companion object {
		private val LOG = PlatformUtil.getLog(SpeedPedelecSignsHelper::class.java)

		private const val PROFILE = "speed_pedelec"
		private const val WALKING_WITH_BIKE_PARAMETER = "allow_walking_with_bike"
		private const val OTHER_COUNTRIES_PARAMETER = "moped_rules"

		private const val MAX_ACCURACY_METERS = 50f
		private const val MIN_DISTANCE_METERS = 10f
		private const val MIN_SPEED_MPS = 1f
		private const val SEARCH_RADIUS_METERS = 50

		@JvmStatic
		fun isSpeedPedelec(mode: ApplicationMode): Boolean = ProfileRouterCache.getProfileName(mode) == PROFILE
	}
}
