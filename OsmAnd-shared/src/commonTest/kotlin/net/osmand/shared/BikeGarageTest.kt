package net.osmand.shared

import net.osmand.shared.vehicle.battery.Bike
import net.osmand.shared.vehicle.battery.BikeBattery
import net.osmand.shared.vehicle.battery.BikeGarage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BikeGarageTest {

	private val powerTube = BikeBattery("battery_1", "Bosch PowerTube 625", 625.0)
	private val spare = BikeBattery("battery_2", "Spare 500", 500.0)
	private val stromer = Bike("bike_1", "Stromer", "speed_pedelec", Bike.USAGE_TRAVEL, listOf("battery_1", "battery_2"))
	private val riese = Bike("bike_2", "Riese & Müller", "speed_pedelec", Bike.USAGE_LEISURE, listOf("battery_1"))
	private val gazelle = Bike("bike_3", "Gazelle", "e_bike", Bike.USAGE_LEISURE, listOf("battery_1"), 7.5)
	private val garage = BikeGarage(listOf(stromer, riese, gazelle), listOf(powerTube, spare))

	@Test
	fun encodeAndDecode() {
		assertEquals(garage, BikeGarage.decode(garage.encode()))
	}

	@Test
	fun brokenOrEmptyValuesGiveAnEmptyGarage() {
		assertEquals(BikeGarage(), BikeGarage.decode(null))
		assertEquals(BikeGarage(), BikeGarage.decode(""))
		assertEquals(BikeGarage(), BikeGarage.decode("not json"))
		val zeroCapacity = """{"batteries":[{"id":"battery_1","name":"x","capacityWh":0}]}"""
		assertEquals(BikeGarage(), BikeGarage.decode(zeroCapacity))
	}

	@Test
	fun oneBatteryServesSeveralBikes() {
		assertEquals(listOf(powerTube, spare), garage.batteriesOf(stromer))
		assertEquals(listOf(powerTube), garage.batteriesOf(gazelle))
		assertEquals(listOf(stromer, riese, gazelle), garage.bikesUsing(powerTube))
		assertEquals(listOf(stromer), garage.bikesUsing(spare))
	}

	@Test
	fun editingABatteryChangesItForEveryBike() {
		val worn = powerTube.copy(capacityWh = 560.0)
		val edited = garage.saveBattery(worn)
		assertEquals(listOf(worn, spare), edited.batteriesOf(stromer))
		assertEquals(listOf(worn), edited.batteriesOf(gazelle))
	}

	@Test
	fun deletingABatteryTakesItOffItsBikes() {
		val edited = garage.deleteBattery(powerTube)
		assertEquals(listOf(spare), edited.batteriesOf(stromer))
		assertEquals(emptyList(), edited.getBike("bike_3")!!.batteryIds)
		// a new battery may get a free id but never shows up on a bike by itself
		val added = edited.saveBattery(BikeBattery(edited.newBatteryId(), "New", 750.0))
		assertEquals(listOf(spare), added.batteriesOf(added.getBike("bike_1")!!))
	}

	@Test
	fun currentBikeFollowsTheProfile() {
		// selected bike of the profile
		assertEquals(riese, garage.currentBike("bike_2", "speed_pedelec"))
		// profile switched elsewhere: first bike of that type
		assertEquals(gazelle, garage.currentBike("bike_2", "e_bike"))
		assertEquals(stromer, garage.currentBike(null, "speed_pedelec"))
		assertNull(garage.currentBike("bike_1", "bicycle"))
	}

	@Test
	fun saveAndDeleteBikes() {
		val renamed = stromer.copy(name = "Stromer ST3")
		assertEquals(listOf(renamed, riese, gazelle), garage.saveBike(renamed).bikes)
		val added = Bike(garage.newBikeId(), "Cargo", "cargo_bike")
		assertTrue(added.id.startsWith("bike_"))
		assertNull(garage.getBike(added.id))
		assertEquals(listOf(stromer, riese, gazelle, added), garage.saveBike(added).bikes)
		assertEquals(listOf(stromer, gazelle), garage.deleteBike(riese).bikes)
	}

	@Test
	fun newNamesAndIds() {
		val batteryId = garage.newBatteryId()
		assertTrue(batteryId.startsWith("battery_"))
		assertNull(garage.getBattery(batteryId))
		assertEquals("E-bike", garage.newBikeName("E-bike"))
		val twoEbikes = garage.saveBike(Bike("bike_9", "E-bike", "e_bike"))
		assertEquals("E-bike 2", twoEbikes.newBikeName("E-bike"))
		// random ids, so two devices adding a bike before they sync don't clash
		assertNotEquals(twoEbikes.newBikeId(), twoEbikes.newBikeId())
	}

	@Test
	fun mergeKeepsChangesOfBothDevices() {
		val cargo = Bike("bike_a1", "Cargo", "cargo_bike")
		val trek = Bike("bike_b2", "Trek", "bicycle")
		val local = garage.saveBike(cargo).saveBike(stromer.copy(name = "Stromer ST3"))
		val remote = garage.saveBike(trek).saveBike(gazelle.copy(consumptionWhPerKm = 8.0))
		val merged = BikeGarage.merge(garage, local, remote)
		assertEquals(
			listOf(stromer.copy(name = "Stromer ST3"), riese, gazelle.copy(consumptionWhPerKm = 8.0), trek, cargo),
			merged.bikes
		)
	}

	@Test
	fun mergeDeletions() {
		// deleted here, untouched there: gone
		assertEquals(listOf(stromer, gazelle), BikeGarage.merge(garage, garage.deleteBike(riese), garage).bikes)
		assertEquals(listOf(stromer, gazelle), BikeGarage.merge(garage, garage, garage.deleteBike(riese)).bikes)
		// deleted here, changed there: the change wins
		val renamed = riese.copy(name = "Load 75")
		assertEquals(listOf(stromer, renamed, gazelle),
			BikeGarage.merge(garage, garage.deleteBike(riese), garage.saveBike(renamed)).bikes)
		// a battery deleted on one device leaves the bikes of the other
		val merged = BikeGarage.merge(garage, garage.deleteBattery(spare), garage)
		assertEquals(listOf(powerTube), merged.batteries)
		assertEquals(listOf("battery_1"), merged.getBike("bike_1")!!.batteryIds)
	}

	@Test
	fun mergeConflictTakesRemote() {
		val local = garage.saveBike(stromer.copy(name = "Mine"))
		val remote = garage.saveBike(stromer.copy(name = "Theirs"))
		assertEquals("Theirs", BikeGarage.merge(garage, local, remote).getBike("bike_1")!!.name)
	}

	@Test
	fun mergeWithoutBaseIsUnion() {
		val phone = BikeGarage(listOf(stromer), listOf(powerTube, spare))
		val tablet = BikeGarage(listOf(Bike("bike_c3", "Brompton", "bicycle")), listOf(powerTube))
		val merged = BikeGarage.merge(BikeGarage(), phone, tablet)
		assertEquals(listOf("bike_c3", "bike_1"), merged.bikes.map { it.id })
		assertEquals(listOf(powerTube, spare), merged.batteries)
	}

	@Test
	fun symbolAndColourSurviveSaving() {
		val styled = stromer.copy(iconName = "ic_action_speed_pedelec", color = 0xFF1582DE.toInt())
		val saved = BikeGarage.decode(garage.saveBike(styled).encode())
		assertEquals(styled, saved.getBike("bike_1"))
		// garages saved before bikes had a symbol still load
		val old = """{"bikes":[{"id":"bike_1","name":"Stromer","profileKey":"speed_pedelec"}]}"""
		assertEquals(Bike("bike_1", "Stromer", "speed_pedelec"), BikeGarage.decode(old).getBike("bike_1"))
	}

	@Test
	fun newBikesOfATypeGetAnUnusedColour() {
		val palette = listOf(1, 2, 3)
		val withColour = garage.saveBike(stromer.copy(color = 1))
		assertEquals(2, withColour.freeColor("speed_pedelec", palette))
		assertEquals(1, withColour.freeColor("e_bike", palette))
	}

	@Test
	fun oneBikeCanBeUsedInSeveralWays() {
		val both = stromer.withUsages(listOf(Bike.USAGE_TRAVEL, Bike.USAGE_LEISURE))
		assertEquals(listOf(Bike.USAGE_TRAVEL, Bike.USAGE_LEISURE), both.allUsages)
		assertEquals(Bike.USAGE_TRAVEL, both.usage)
		assertEquals(both, BikeGarage.decode(garage.saveBike(both).encode()).getBike("bike_1"))
	}

	@Test
	fun bikesSavedWithOneUsageKeepIt() {
		val old = """{"bikes":[{"id":"bike_1","name":"Stromer","profileKey":"speed_pedelec","usage":"leisure"}]}"""
		assertEquals(listOf(Bike.USAGE_LEISURE), BikeGarage.decode(old).getBike("bike_1")!!.allUsages)
	}

	@Test
	fun removingTheCurrentUsageMovesToARemainingOne() {
		val both = stromer.withUsages(listOf(Bike.USAGE_TRAVEL, Bike.USAGE_LEISURE))
		val leisure = both.withUsages(listOf(Bike.USAGE_LEISURE, Bike.USAGE_SPORT))
		assertEquals(Bike.USAGE_LEISURE, leisure.usage)
		// a bike always keeps at least one way of use
		assertEquals(both, both.withUsages(emptyList()))
	}
}
