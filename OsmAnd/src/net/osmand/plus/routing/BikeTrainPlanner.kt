package net.osmand.plus.routing

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import net.osmand.Location
import net.osmand.ResultMatcher
import net.osmand.binary.BinaryMapIndexReader.SearchPoiTypeFilter
import net.osmand.data.LatLon
import net.osmand.data.TransportStop
import net.osmand.osm.PoiCategory
import net.osmand.plus.OsmandApplication
import net.osmand.plus.settings.backend.ApplicationMode
import net.osmand.router.RouteCalculationProgress
import net.osmand.shared.data.KLatLon
import net.osmand.shared.transport.*
import net.osmand.shared.util.KMapUtils
import net.osmand.util.MapUtils

internal fun KLatLon.androidPoint() = LatLon(latitude, longitude)
internal fun LatLon.sharedPoint() = KLatLon(latitude, longitude)

internal class BikeTrainPlanner(
	private val app: OsmandApplication, val mode: ApplicationMode,
	val start: LatLon, val end: LatLon
) {
	data class Ride(val seconds: Int, val meters: Int, val path: List<KLatLon>)
	data class Option(val trip: BikeTrainTrip, val first: Ride, val last: Ride)

	private val lines = mutableMapOf<RailStation, List<TrainLine>>()
	private val rides = mutableMapOf<Pair<LatLon, LatLon>, Ride?>()
	private val provider = RouteProvider()
	@Volatile var progress: RouteCalculationProgress? = null

	private fun allowed(s: RailStation) =
		app.stationAccessHelper.findStation(s.point.latitude, s.point.longitude)?.station?.easy != BikeBoarding.BANNED

	fun stations(point: LatLon): List<RailStation> {
		val bounds = MapUtils.calculateLatLonBbox(point.latitude, point.longitude, 40000)
		val filter = object : SearchPoiTypeFilter {
			override fun accept(type: PoiCategory, subcategory: String) =
				subcategory == "railway_station" || subcategory == "halt"
			override fun isEmpty() = false
		}
		return app.resourceManager.amenitySearcher.searchAmenities(filter, bounds, false, null, null)
			.filter { it.name.isNotBlank() && MapUtils.getDistance(point, it.location) <= 40000 }
			.map { RailStation(it.name, it.location.sharedPoint()) }.distinct().filter(::allowed)
			.sortedBy { KMapUtils.getDistance(point.sharedPoint(), it.point) }
	}

	private fun trains(station: RailStation) = lines.getOrPut(station) {
		val box = MapUtils.calculateLatLonBbox(station.point.latitude, station.point.longitude, 450)
		val matcher = object : ResultMatcher<TransportStop> {
			override fun publish(stop: TransportStop) = true
			override fun isCancelled() = false
		}
		app.resourceManager.searchTransportSync(box.top, box.left, box.bottom, box.right, matcher)
			.flatMap { it.routes.orEmpty() }.filter { it.type == "train" || it.type == "railway" }
			.distinctBy { it.id }.filter { !it.isIncomplete }
			.map { route -> TrainLine(route.ref.orEmpty().ifBlank { route.name },
				route.forwardStops.map { RailStation(it.name, it.location.sharedPoint()) }) }
	}

	private fun ride(a: LatLon, b: LatLon): Ride? {
		val key = a to b
		if (key in rides) return rides[key]
		if (MapUtils.getDistance(a, b) < 100) return Ride(0, 0, listOf(a.sharedPoint(), b.sharedPoint()))
		val params = RouteCalculationParams().apply {
			ctx = app
			mode = this@BikeTrainPlanner.mode
			start = Location("bike").apply { latitude = a.latitude; longitude = a.longitude }
			end = b
			calculationProgress = RouteCalculationProgress()
			RoutingHelper.applyApplicationSettings(this, app.settings, mode)
		}
		progress = params.calculationProgress
		val result = provider.calculateRouteImpl(params)
		val ride = if (result.isCalculated) Ride(result.getLeftTime(null), result.wholeDistance,
			result.immutableAllLocations.map { KLatLon(it.latitude, it.longitude) }) else null
		rides[key] = ride
		return ride
	}

	suspend fun search(origins: List<RailStation>, destinations: List<RailStation>): List<Option> {
		val candidates = mutableListOf<BikeTrainTrip>()
		// Include direct services throughout the radius, even beyond the transfer shortlist.
		val departures = origins.take(5)
		val stops = departures.flatMap {
			currentCoroutineContext().ensureActive()
			trains(it).flatMap { line -> line.stops }
		}.distinct()
		val arrivals = destinations.filterIndexed { index, station ->
			index < 12 || stops.any { kotlin.math.abs(it.point.latitude - station.point.latitude) < 0.004 &&
				KMapUtils.getDistance(it.point, station.point) <= 400 }
		}
		for (a in departures) for (b in arrivals) {
			currentCoroutineContext().ensureActive()
			val distance = KMapUtils.getDistance(start.sharedPoint(), a.point) +
				KMapUtils.getDistance(end.sharedPoint(), b.point)
			for (legs in BikeTrain.connections(a, trains(a), b, trains(b), ::allowed)) {
				candidates.add(BikeTrainTrip(legs, (distance / 5).toInt(), distance.toInt()))
			}
		}
		val sorted = BikeTrain.rank(candidates, BikeTrain.Order.TIME)
		val direct = sorted.filter { it.legs.size == 1 }.distinctBy { it.legs.last().to }.take(4)
		val shortlist = direct + sorted.distinctBy { it.legs.last().to }.take(6) +
			BikeTrain.Order.entries.flatMap { BikeTrain.rank(sorted, it).take(3) }
		return shortlist.distinct().mapNotNull { candidate ->
			currentCoroutineContext().ensureActive()
			val first = ride(start, candidate.legs.first().from.point.androidPoint()) ?: return@mapNotNull null
			currentCoroutineContext().ensureActive()
			val last = ride(candidate.legs.last().to.point.androidPoint(), end) ?: return@mapNotNull null
			Option(candidate.copy(cyclingSeconds = first.seconds + last.seconds,
				cyclingMeters = first.meters + last.meters), first, last)
		}
	}
}
