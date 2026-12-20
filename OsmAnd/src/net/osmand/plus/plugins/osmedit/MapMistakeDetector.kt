package net.osmand.plus.plugins.osmedit

import androidx.appcompat.app.AlertDialog
import net.osmand.Location
import net.osmand.PlatformUtil
import net.osmand.binary.ObfConstants
import net.osmand.binary.RouteDataObject
import net.osmand.data.ValueHolder
import net.osmand.plus.OsmAndLocationProvider.OsmAndLocationListener
import net.osmand.plus.OsmandApplication
import net.osmand.plus.R
import net.osmand.plus.activities.MapActivity
import net.osmand.plus.plugins.PluginsHelper
import net.osmand.plus.routing.IRouteInformationListener
import net.osmand.plus.routing.RouteProvider
import net.osmand.plus.settings.backend.ApplicationMode
import net.osmand.plus.settings.enums.ThemeUsageContext
import net.osmand.plus.utils.AndroidUtils
import net.osmand.plus.utils.UiUtilities
import net.osmand.router.GeneralRouter
import net.osmand.util.Algorithms
import net.osmand.util.MapUtils
import net.osmand.util.MapUtils.alignAngleDifference
import kotlin.math.abs

/**
 * Notices when the rider, while navigating, rides on a road that the routing profile says they may not use: a road
 * closed to them, or a one-way road in the wrong direction. That is often a mistake on the map (the reason the route
 * went around it), so once the ride ends, the app asks whether the map is wrong and offers to report it as an OSM note.
 *
 * It asks after the ride, never during it, and only for roads where the rider kept going for a while at riding speed,
 * so that GPS jumps to a nearby road and walking beside the bike don't count. A road the rider says is mapped
 * correctly is not asked about again.
 */
class MapMistakeDetector(private val app: OsmandApplication) : OsmAndLocationListener,
	IRouteInformationListener {

	enum class Reason { NO_ACCESS, ONEWAY }

	data class Finding(
		val osmId: Long,
		val roadName: String,
		val reason: Reason,
		val latitude: Double,
		val longitude: Double,
		val mode: ApplicationMode
	)

	private val settings = app.settings
	private val findings = LinkedHashMap<Long, Finding>()

	private var router: GeneralRouter? = null
	private var routerMode: ApplicationMode? = null
	private var routerParams: Map<String, String>? = null

	private var roadId = 0L
	private var roadReason: Reason? = null
	private var roadDistance = 0.0
	private var lastLocation: Location? = null

	private var asking = false

	fun init() {
		app.locationProvider.addLocationListener(this)
		app.routingHelper.addListener(this)
	}

	override fun updateLocation(location: Location?) {
		val routingHelper = app.routingHelper
		if (location == null || !routingHelper.isFollowingMode
			|| app.locationProvider.locationSimulation.isRouteAnimating
		) {
			resetRoad()
			return
		}
		val reason = getForbiddenReason(location, routingHelper.appMode)
		val road = app.locationProvider.lastKnownRouteSegment
		if (reason == null || road == null) {
			resetRoad()
			return
		}
		val previous = lastLocation
		if (road.id != roadId || reason != roadReason) {
			roadId = road.id
			roadReason = reason
			roadDistance = 0.0
		} else if (previous != null) {
			roadDistance += MapUtils.getDistance(
				previous.latitude, previous.longitude, location.latitude, location.longitude
			)
		}
		lastLocation = location
		val osmId = ObfConstants.getOsmObjectId(road)
		if (roadDistance >= MIN_DISTANCE_METERS && osmId > 0 && !findings.containsKey(osmId)
			&& !isDismissed(osmId)
		) {
			val name = road.getName(settings.MAP_PREFERRED_LOCALE.get(), settings.MAP_TRANSLITERATE_NAMES.get())
			findings[osmId] = Finding(
				osmId,
				if (Algorithms.isEmpty(name)) app.getString(R.string.shared_string_road) else name,
				reason, location.latitude, location.longitude, routingHelper.appMode
			)
			LOG.info("Rode on way $osmId although the profile forbids it ($reason)")
		}
	}

	private fun resetRoad() {
		roadId = 0
		roadReason = null
		roadDistance = 0.0
		lastLocation = null
	}

	private fun getForbiddenReason(location: Location, mode: ApplicationMode): Reason? {
		if (location.hasSpeed() && location.speed < MIN_SPEED_MPS) {
			return null
		}
		val road = app.locationProvider.lastKnownRouteSegment ?: return null
		val router = getRouter(mode) ?: return null
		if (!router.acceptLine(road)) {
			return Reason.NO_ACCESS
		}
		val oneway = router.isOneWay(road)
		if (oneway != 0 && location.hasBearing()) {
			val forward = isForward(road, location) ?: return null
			if ((oneway > 0 && !forward) || (oneway < 0 && forward)) {
				return Reason.ONEWAY
			}
		}
		return null
	}

	/** Whether the rider goes in the direction of the road's points, or null when the bearing doesn't tell. */
	private fun isForward(road: RouteDataObject, location: Location): Boolean? {
		var nearest = -1
		var nearestDistance = Double.MAX_VALUE
		for (i in 1 until road.pointsLength) {
			val d = MapUtils.getOrthogonalDistance(
				location.latitude, location.longitude,
				MapUtils.get31LatitudeY(road.getPoint31YTile(i - 1)),
				MapUtils.get31LongitudeX(road.getPoint31XTile(i - 1)),
				MapUtils.get31LatitudeY(road.getPoint31YTile(i)),
				MapUtils.get31LongitudeX(road.getPoint31XTile(i))
			)
			if (d < nearestDistance) {
				nearestDistance = d
				nearest = i
			}
		}
		if (nearest < 0) {
			return null
		}
		val segmentBearing = road.directionRoute(nearest - 1, true)
		val diff = abs(alignAngleDifference(Math.toRadians(location.bearing.toDouble()) - segmentBearing))
		return when {
			diff < Math.PI / 3 -> true
			diff > Math.PI * 2 / 3 -> false
			else -> null
		}
	}

	private fun getRouter(mode: ApplicationMode): GeneralRouter? {
		val builder = app.getRoutingConfigForMode(mode)
		val derived = mode.derivedProfile
		val profile = if (derived == null || derived == "default") mode.routingProfile else derived
		val base = builder.getRouter(profile) ?: app.getRouter(builder, mode) ?: return null
		val params = RouteProvider.getRoutingParameterValues(settings, mode, base)
		if (router == null || mode != routerMode || params != routerParams) {
			router = base.build(params)
			routerMode = mode
			routerParams = params
		}
		return router
	}

	override fun newRouteIsCalculated(newRoute: Boolean, showToast: ValueHolder<Boolean>?) {
	}

	override fun routeWasCancelled() {
		// Navigation stops after the route is cleared
		app.runInUIThread({ askPendingQuestions(false) }, 500)
	}

	override fun routeWasFinished() {
		askPendingQuestions(true)
	}

	/**
	 * Asks about the next road the rider used against the map, if any, on top of the map screen. Never while
	 * navigating, unless the rider [arrived].
	 */
	fun askPendingQuestions(arrived: Boolean) {
		if (asking || findings.isEmpty() || (!arrived && app.routingHelper.isFollowingMode)) {
			return
		}
		val mapActivity = app.osmandMap.mapView.mapActivity ?: return
		if (mapActivity.isFinishing || !AndroidUtils.isActivityNotDestroyed(mapActivity)) {
			return
		}
		val finding = findings.values.first()
		findings.remove(finding.osmId)
		asking = true
		showQuestion(mapActivity, finding)
	}

	private fun showQuestion(mapActivity: MapActivity, finding: Finding) {
		val nightMode = app.daynightHelper.isNightMode(ThemeUsageContext.OVER_MAP)
		val context = UiUtilities.getThemedContext(mapActivity, nightMode)
		val message = when (finding.reason) {
			Reason.ONEWAY -> R.string.map_mistake_question_oneway
			Reason.NO_ACCESS -> R.string.map_mistake_question_no_access
		}
		AlertDialog.Builder(context)
			.setTitle(R.string.map_mistake_question_title)
			.setMessage(app.getString(message, finding.roadName))
			.setPositiveButton(R.string.report_map_mistake) { _, _ -> report(mapActivity, finding) }
			.setNegativeButton(R.string.map_mistake_map_is_right) { _, _ -> dismiss(finding.osmId) }
			.setNeutralButton(R.string.shared_string_skip, null)
			.setOnDismissListener {
				asking = false
				app.runInUIThread { askPendingQuestions(true) }
			}
			.show()
	}

	private fun report(mapActivity: MapActivity, finding: Finding) {
		val plugin = PluginsHelper.getPlugin(OsmEditingPlugin::class.java) ?: return
		val note = when (finding.reason) {
			Reason.ONEWAY -> R.string.map_mistake_note_oneway
			Reason.NO_ACCESS -> R.string.map_mistake_note_no_access
		}
		val text = app.getString(
			note, finding.roadName, finding.mode.toHumanString(),
			"https://www.openstreetmap.org/way/${finding.osmId}"
		)
		plugin.reportMapMistake(mapActivity, finding.latitude, finding.longitude, text)
	}

	private fun isDismissed(osmId: Long): Boolean =
		settings.MAP_MISTAKE_DISMISSED_WAYS.get().split(',').contains(osmId.toString())

	private fun dismiss(osmId: Long) {
		val dismissed = settings.MAP_MISTAKE_DISMISSED_WAYS.get().split(',')
			.filter { it.isNotEmpty() }
			.takeLast(MAX_DISMISSED - 1) + osmId.toString()
		settings.MAP_MISTAKE_DISMISSED_WAYS.set(dismissed.joinToString(","))
	}

	companion object {
		private val LOG = PlatformUtil.getLog(MapMistakeDetector::class.java)

		/** How far the rider has to ride on the road: a GPS fix on a nearby road doesn't count. */
		private const val MIN_DISTANCE_METERS = 40.0

		/** Below this speed (11 km/h) the rider may be walking beside the bike, which is allowed on more roads. */
		private const val MIN_SPEED_MPS = 3f

		private const val MAX_DISMISSED = 200
	}
}
