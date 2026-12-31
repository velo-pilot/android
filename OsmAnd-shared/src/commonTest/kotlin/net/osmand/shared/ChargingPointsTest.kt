package net.osmand.shared

import net.osmand.shared.vehicle.battery.ChargingPoint
import net.osmand.shared.vehicle.battery.ChargingPoint.Kind
import net.osmand.shared.vehicle.battery.ChargingPoints
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChargingPointsTest {

	private fun resolve(vararg tags: String) = ChargingPoints.resolve { it in tags }

	@Test
	fun bikePoints() {
		assertEquals(ChargingPoint(Kind.BIKE, free = true), resolve("bicycle_yes", "fee_no"))
		assertEquals(ChargingPoint(Kind.BIKE, free = false), resolve("bicycle_designated", "fee_yes"))
	}

	@Test
	fun unknownCostIsNotFree() {
		assertEquals(ChargingPoint(Kind.BIKE, free = false), resolve("bicycle_yes"))
	}

	@Test
	fun householdSocketsAreForBikes() {
		assertEquals(ChargingPoint(Kind.BIKE, free = false), resolve("osmand_socket_schuko_yes"))
		assertEquals(ChargingPoint(Kind.BIKE, free = true), resolve("osmand_socket_typee_yes", "motorcar_yes", "fee_no"))
	}

	@Test
	fun householdSocketClosedToBikes() {
		assertEquals(ChargingPoint(Kind.CAR, free = false), resolve("osmand_socket_schuko_yes", "bicycle_no"))
	}

	@Test
	fun carPoints() {
		assertEquals(ChargingPoint(Kind.CAR, free = false), resolve("motorcar_yes", "osmand_socket_type2_yes", "fee_yes"))
		assertEquals(ChargingPoint(Kind.CAR, free = true), resolve("motorcar_yes", "fee_no"))
	}

	@Test
	fun withoutTagsProbablyForCars() {
		assertEquals(ChargingPoint(Kind.CAR, free = false), resolve())
	}

	@Test
	fun onlyPublicPoints() {
		assertNull(resolve("bicycle_yes", "fee_no", "access_private"))
		assertNull(resolve("motorcar_yes", "access_no"))
		assertEquals(ChargingPoint(Kind.BIKE, free = true), resolve("bicycle_yes", "fee_no", "access_customers"))
		assertEquals(ChargingPoint(Kind.BIKE, free = false), resolve("bicycle_yes", "access_yes"))
	}
}
