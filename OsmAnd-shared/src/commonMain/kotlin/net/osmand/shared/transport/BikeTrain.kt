package net.osmand.shared.transport

import net.osmand.shared.data.KLatLon
import net.osmand.shared.util.KMapUtils

data class RailStation(val name: String, val point: KLatLon)
data class TrainLine(val ref: String, val stops: List<RailStation>)
data class RailLeg(val from: RailStation, val to: RailStation, val line: TrainLine) {
	// Approximate running time at 80 km/h with one minute per intermediate stop.
	val seconds = line.stops.zipWithNext().sumOf { (a, b) ->
		KMapUtils.getDistance(a.point, b.point) / (80 / 3.6)
	}.toInt() + 60 * (line.stops.size - 2)
}

data class BikeTrainTrip(val legs: List<RailLeg>, val cyclingSeconds: Int, val cyclingMeters: Int) {
	val seconds = cyclingSeconds + legs.sumOf { it.seconds } + 600 + (legs.size - 1) * 900
}

object BikeTrain {
	enum class Order { TIME, CYCLING, CHANGES }

	fun rank(trips: List<BikeTrainTrip>, order: Order) = trips.sortedWith(
		compareBy<BikeTrainTrip> {
			when (order) {
				Order.TIME -> it.seconds
				Order.CYCLING -> it.cyclingMeters
				Order.CHANGES -> it.legs.size
			}
		}.thenBy { it.seconds })

	private fun matches(a: RailStation, b: RailStation): Boolean {
		if (kotlin.math.abs(a.point.latitude - b.point.latitude) > 0.004) return false
		val distance = KMapUtils.getDistance(a.point, b.point)
		return distance < 120 || distance < 400 && a.name.equals(b.name, true)
	}

	// Both endpoint indexes contain directed lines. Only join at a common station.
	fun connections(from: RailStation, outgoing: List<TrainLine>, to: RailStation,
	                incoming: List<TrainLine>, allowed: (RailStation) -> Boolean): List<List<RailLeg>> {
		if (matches(from, to) || !allowed(from) || !allowed(to)) return emptyList()
		val paths = mutableListOf<List<RailLeg>>()
		val arrivals = incoming.mapNotNull { line ->
			val end = line.stops.indexOfLast { matches(it, to) }
			if (end > 0) line to end else null
		}
		for (first in outgoing) {
			val start = first.stops.indexOfFirst { matches(it, from) }
			if (start < 0) continue
			for (i in start + 1 until first.stops.size) {
				val stop = first.stops[i]
				fun firstLeg(end: RailStation) = RailLeg(from, end, first.copy(stops = first.stops.subList(start, i + 1)))
				if (matches(stop, to)) {
					paths.add(listOf(firstLeg(to)))
					break
				}
				for ((second, end) in arrivals) {
					if (first == second) continue
					val change = second.stops.indexOfFirst { matches(it, stop) }
					if (change !in 0 until end || !allowed(stop) || !allowed(second.stops[change])) continue
					val last = RailLeg(stop, to, second.copy(stops = second.stops.subList(change, end + 1)))
					paths.add(listOf(firstLeg(stop), last))
				}
			}
		}
		return paths.groupBy { it.size }.values.map { group -> group.minBy { legs -> legs.sumOf { it.seconds } } }
	}
}
