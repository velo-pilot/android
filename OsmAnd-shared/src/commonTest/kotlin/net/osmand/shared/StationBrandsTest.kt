package net.osmand.shared

import net.osmand.shared.transport.RailBrand
import net.osmand.shared.transport.StationBrands
import net.osmand.shared.transport.StationLogos
import net.osmand.shared.transport.StationRoute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StationBrandsTest {

	private val sncbOnly = StationLogos(RailBrand.SNCB, main = true, suburban = false)
	private val sOnly = StationLogos(RailBrand.SNCB, main = false, suburban = true)
	private val sncbAndS = StationLogos(RailBrand.SNCB, main = true, suburban = true)

	private fun routes(operator: String, vararg refs: String) = refs.map { StationRoute(it, operator) }

	@Test
	fun sncbStationWithSTrains() {
		// Leuven in the map of Flanders
		val leuven = routes("NMBS/SNCB", "IC-01", "IC-24", "S2", "S20")
		assertEquals(sncbAndS, StationBrands.resolve(leuven))
	}

	@Test
	fun sncbStationWithoutSTrains() {
		val brugge = routes("NMBS/SNCB", "IC-01", "IC-03", "L-02")
		assertEquals(sncbOnly, StationBrands.resolve(brugge))
		assertEquals(sncbOnly, StationBrands.resolve(routes("NMBS/SNCB", "IC-03")))
		assertEquals(sncbOnly, StationBrands.resolve(routes("NMBS/SNCB", "L-02")))
		assertEquals(sncbOnly, StationBrands.resolve(routes("NMBS/SNCB", "P")))
	}

	@Test
	fun sncbStationWithOnlySTrains() {
		assertEquals(sOnly, StationBrands.resolve(routes("NMBS/SNCB", "S4")))
		assertEquals(sOnly, StationBrands.resolve(routes("NMBS/SNCB", "S63;K82")))
	}

	@Test
	fun localTrainsDoNotAddTheSncbLogoToSTrains() {
		val geraardsbergen = routes("NMBS/SNCB", "S3", "L-29")
		assertEquals(sOnly, StationBrands.resolve(geraardsbergen))
		assertEquals(sOnly, StationBrands.resolve(routes("NMBS/SNCB", "S3", "P", "P 8008", "L.66")))
		// Routes without a line in OpenStreetMap: L Kortrijk - Zottegem and P De Panne - Gent-Sint-Pieters
		assertEquals(sOnly, StationBrands.resolve(routes("NMBS/SNCB", "S3", "LK-Z", "PDP-G")))
		assertEquals(sOnly, StationBrands.resolve(routes("NMBS/SNCB", "S41") + StationRoute(null, "NMBS/SNCB")))
	}

	@Test
	fun trainNumbersAreMainLineTrains() {
		// Oostende - Eupen at Waremme
		val waremme = routes("NMBS/SNCB", "S44", "527", "545") + StationRoute(null, "NMBS/SNCB")
		assertEquals(sncbAndS, StationBrands.resolve(waremme))
	}

	@Test
	fun trainsOfOthersDoNotAddTheSncbLogoToSTrains() {
		val station = routes("NMBS/SNCB", "S1", "S5") + routes("NS International", "9200")
		assertEquals(sOnly, StationBrands.resolve(station))
	}

	@Test
	fun dashedSTrainRef() {
		val antwerpen = routes("NMBS/SNCB", "IC-04", "S-34")
		assertEquals(sncbAndS, StationBrands.resolve(antwerpen))
	}

	@Test
	fun foreignTrainsDoNotChangeTheBrand() {
		val mechelen = routes("NMBS/SNCB", "IC-05", "IC-07", "S1") + routes("NS International", "9200")
		assertEquals(RailBrand.SNCB, StationBrands.resolve(mechelen)?.brand)
	}

	@Test
	fun sncbTrainsAbroadDoNotChangeTheBrand() {
		val roosendaal = routes("Nederlandse Spoorwegen", "IC-A", "IC-B", "SPR-C") + routes("NMBS/SNCB", "S1")
		assertEquals(StationLogos(RailBrand.NS, main = true, suburban = false), StationBrands.resolve(roosendaal))
	}

	@Test
	fun dutchAndFrenchSLinesHaveNoLogo() {
		assertEquals(StationLogos(RailBrand.NS, main = true, suburban = false),
			StationBrands.resolve(routes("Nederlandse Spoorwegen", "S1")))
		assertEquals(StationLogos(RailBrand.SNCF, main = true, suburban = false),
			StationBrands.resolve(routes("SNCF Voyageurs", "S1")))
	}

	@Test
	fun germanOperators() {
		val koeln = routes("DB Fernverkehr", "ICE 10", "IC 55") + routes("DB Regio NRW", "RE 1", "S 12")
		assertEquals(StationLogos(RailBrand.DB, main = true, suburban = true), StationBrands.resolve(koeln))
		assertEquals(StationLogos(RailBrand.DB, main = true, suburban = true),
			StationBrands.resolve(routes("DB Regio AG", "S 1", "RB 40")))
		assertEquals(StationLogos(RailBrand.DB, main = false, suburban = true),
			StationBrands.resolve(routes("S-Bahn Berlin GmbH", "S1")))
		assertEquals(StationLogos(RailBrand.DB, main = true, suburban = false),
			StationBrands.resolve(routes("DB Regio AG", "ICE 1", "SWEG")))
	}

	@Test
	fun sharedRouteCountsForBothOperators() {
		val ice = StationRoute("ICE 121", "DB Fernverkehr;NS International")
		assertEquals(RailBrand.NS, StationBrands.resolve(listOf(ice))?.brand)
	}

	@Test
	fun sBahnOfAnotherOperatorIsNotDb() {
		val station = routes("DB Regio AG", "RE 1", "RB 2") + routes("Nordwestbahn", "S1")
		assertEquals(StationLogos(RailBrand.DB, main = true, suburban = false), StationBrands.resolve(station))
	}

	@Test
	fun stationOfAnotherOperatorHasNoLogo() {
		val luxembourg = routes("CFL", "RE 1", "RB 10", "IC 2", "RE 11") +
				routes("NMBS/SNCB", "IC-16") + routes("SNCF Voyageurs", "TER 88") + routes("DB Regio AG", "RE 11b")
		assertNull(StationBrands.resolve(luxembourg))
		assertNull(StationBrands.resolve(routes("Le Petit Train à Vapeur de Forest", "1")))
	}

	@Test
	fun routesWithoutOperator() {
		assertNull(StationBrands.resolve(emptyList()))
		assertNull(StationBrands.resolve(listOf(StationRoute("S1", null), StationRoute("S2", " "))))
	}

	@Test
	fun similarNamesAreNotOperators() {
		assertNull(RailBrand.ofOperator("Arriva"))
		assertNull(RailBrand.ofOperator("NSB"))
		assertNull(RailBrand.ofOperator("SNCFT"))
		assertNull(RailBrand.ofOperator("ADBahn"))
	}
}
