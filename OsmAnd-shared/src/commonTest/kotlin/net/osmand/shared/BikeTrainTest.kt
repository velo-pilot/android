package net.osmand.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import net.osmand.shared.data.KLatLon
import net.osmand.shared.transport.*

class BikeTrainTest {
	private val start = RailStation("Leuven", KLatLon(50.88, 4.71))
	private val change = RailStation("Hasselt", KLatLon(50.93, 5.33))
	private val end = RailStation("Genk", KLatLon(50.97, 5.50))
	private val direct = TrainLine("A", listOf(start, change, end))
	private val first = TrainLine("B", listOf(start, change))
	private val last = TrainLine("C", listOf(change, end))

	@Test
	fun directedServices() {
		val lines = listOf(direct)
		assertEquals(1, BikeTrain.connections(start, lines, end, lines) { true }.single().size)
		assertTrue(BikeTrain.connections(end, lines, start, lines) { true }.isEmpty())
		assertTrue(BikeTrain.connections(start, lines, start, lines) { true }.isEmpty())
		assertTrue(BikeTrain.connections(start, lines, end, lines) { it != end }.isEmpty())
	}

	@Test
	fun transferAndBoardingRestrictions() {
		val routes = BikeTrain.connections(start, listOf(first), end, listOf(last)) { true }
		assertEquals(listOf("B", "C"), routes.single().map { it.line.ref })
		assertTrue(BikeTrain.connections(start, listOf(first), end, listOf(last)) { it != change }.isEmpty())
		assertTrue(BikeTrain.connections(start, listOf(first), end, listOf(last.copy(stops = last.stops.reversed()))) { true }.isEmpty())
	}

	@Test
	fun comparesWholeTrips() {
		val nonstop = BikeTrainTrip(listOf(RailLeg(start, end, direct)), 3600, 10000)
		val transfer = BikeTrainTrip(listOf(RailLeg(start, change, first), RailLeg(change, end, last)), 600, 2000)
		val trips = listOf(nonstop, transfer)
		assertEquals(transfer, BikeTrain.rank(trips, BikeTrain.Order.TIME).first())
		assertEquals(transfer, BikeTrain.rank(trips, BikeTrain.Order.CYCLING).first())
		assertEquals(nonstop, BikeTrain.rank(trips, BikeTrain.Order.CHANGES).first())
	}
}
