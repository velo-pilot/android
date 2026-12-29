package net.osmand.shared

import net.osmand.shared.transport.RailBrand
import net.osmand.shared.transport.StationBrands
import net.osmand.shared.transport.StationLogo
import net.osmand.shared.transport.StationRoute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StationBrandsTest {

	private val sncbOnly = listOf(StationLogo(RailBrand.SNCB))
	private val sOnly = listOf(StationLogo(RailBrand.SNCB, suburban = true))
	private val sncbAndS = listOf(StationLogo(RailBrand.SNCB), StationLogo(RailBrand.SNCB, suburban = true))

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
		assertEquals(sncbAndS, StationBrands.resolve(mechelen))
	}

	@Test
	fun sncbTrainsAbroadDoNotChangeTheBrand() {
		val roosendaal = routes("Nederlandse Spoorwegen", "IC-A", "IC-B", "SPR-C") + routes("NMBS/SNCB", "S1")
		assertEquals(listOf(StationLogo(RailBrand.NS)), StationBrands.resolve(roosendaal))
	}

	@Test
	fun dutchAndFrenchSLinesHaveNoLogo() {
		assertEquals(listOf(StationLogo(RailBrand.NS)),
			StationBrands.resolve(routes("Nederlandse Spoorwegen", "S1")))
		assertEquals(listOf(StationLogo(RailBrand.SNCF)),
			StationBrands.resolve(routes("SNCF Voyageurs", "S1")))
	}

	@Test
	fun sharedStationHasTheLogosOfBothOperators() {
		// The 9200 is in the map twice, with another name of NS
		val noorderkempen = routes("NMBS/SNCB", "S35") + routes("NS International", "9200") + routes("Nederlandse Spoorwegen", "9200")
		assertEquals(listOf(StationLogo(RailBrand.SNCB), StationLogo(RailBrand.NS)), StationBrands.resolve(noorderkempen))
	}

	@Test
	fun rerStations() {
		val rer = listOf(StationLogo(RailBrand.SNCF, suburban = true))
		val sncfAndRer = listOf(StationLogo(RailBrand.SNCF), StationLogo(RailBrand.SNCF, suburban = true))
		// RATP runs the RER A to Saint-Germain-en-Laye alone, and shares other parts with SNCF
		val rerA1 = StationRoute("A", "RATP", "RER A1 : Marne-la-Vallée - Chessy → Saint-Germain-en-Laye")
		val rerA3 = StationRoute("A", "RATP/SNCF", "RER A3 : Boissy-Saint-Léger → Cergy-le-Haut")
		val rerC = StationRoute("C", "SNCF Voyageurs", "RER C Tronçon C6 - Choisy-le-Roi → Saint-Martin-d'Étampes")
		val transilien = StationRoute("L", "SNCF Voyageurs", "Transilien L : Paris Saint-Lazare → Cergy-le-Haut")
		assertEquals(rer, StationBrands.resolve(listOf(rerA1)))
		assertEquals(rer, StationBrands.resolve(listOf(rerA1, rerA3)))
		assertEquals(rer, StationBrands.resolve(listOf(rerC)))
		assertEquals(sncfAndRer, StationBrands.resolve(listOf(rerA3, transilien)))
		val juvisy = routes("OSLO", "4071", "4076", "4080") + rerC
		assertEquals(sncfAndRer, StationBrands.resolve(juvisy))
	}

	@Test
	fun frenchTrainsOutsideTheRer() {
		val sncf = listOf(StationLogo(RailBrand.SNCF))
		val normandy = StationRoute("C", "SNCF Voyageurs", "TER Citi : Granville - Coutances - Saint-Lô")
		assertEquals(sncf, StationBrands.resolve(listOf(normandy)))
		assertEquals(emptyList(), StationBrands.resolve(listOf(StationRoute("Funiculaire", "RATP", "Funiculaire de Montmartre"))))
	}

	@Test
	fun variantsOfALineCountOnce() {
		val station = listOf(
			StationRoute("S1", "NMBS/SNCB", "S1 Antwerpen → Nivelles"), StationRoute("S1", "NMBS/SNCB", "S1 Nivelles → Antwerpen"),
			StationRoute("SPR 1", "Nederlandse Spoorwegen", "Sprinter 1"), StationRoute("SPR 2", "Nederlandse Spoorwegen", "Sprinter 2"))
		assertEquals(listOf(StationLogo(RailBrand.NS)), StationBrands.resolve(station))
	}

	@Test
	fun germanOperators() {
		val koeln = routes("DB Fernverkehr", "ICE 10", "IC 55") + routes("DB Regio NRW", "RE 1", "S 12")
		assertEquals(listOf(StationLogo(RailBrand.DB), StationLogo(RailBrand.DB, suburban = true)), StationBrands.resolve(koeln))
		assertEquals(listOf(StationLogo(RailBrand.DB), StationLogo(RailBrand.DB, suburban = true)),
			StationBrands.resolve(routes("DB Regio AG", "S 1", "RB 40")))
		assertEquals(listOf(StationLogo(RailBrand.DB, suburban = true)),
			StationBrands.resolve(routes("S-Bahn Berlin GmbH", "S1")))
		assertEquals(listOf(StationLogo(RailBrand.DB)),
			StationBrands.resolve(routes("DB Regio AG", "ICE 1", "SWEG")))
	}

	@Test
	fun sharedRouteCountsForBothOperators() {
		val ice = StationRoute("ICE 121", "DB Fernverkehr;NS International")
		assertEquals(listOf(StationLogo(RailBrand.NS), StationLogo(RailBrand.DB)), StationBrands.resolve(listOf(ice)))
	}

	@Test
	fun sBahnOfAnotherOperatorIsNotDb() {
		val station = routes("DB Regio AG", "RE 1", "RB 2") + routes("Nordwestbahn", "S1")
		assertEquals(listOf(StationLogo(RailBrand.DB)), StationBrands.resolve(station))
	}

	@Test
	fun stationOfAnotherOperatorHasNoLogo() {
		val luxembourg = routes("CFL", "RE 1", "RB 10", "IC 2", "RE 11") +
				routes("NMBS/SNCB", "IC-16") + routes("SNCF Voyageurs", "TER 88") + routes("DB Regio AG", "RE 11b")
		assertEquals(emptyList(), StationBrands.resolve(luxembourg))
		assertEquals(emptyList(), StationBrands.resolve(routes("Le Petit Train à Vapeur de Forest", "1")))
	}

	@Test
	fun routesWithoutOperator() {
		assertEquals(emptyList(), StationBrands.resolve(emptyList()))
		assertEquals(emptyList(), StationBrands.resolve(listOf(StationRoute("S1", null), StationRoute("S2", " "))))
	}

	@Test
	fun similarNamesAreNotOperators() {
		assertNull(RailBrand.ofOperator("Arriva"))
		assertNull(RailBrand.ofOperator("NSB"))
		assertNull(RailBrand.ofOperator("SNCFT"))
		assertNull(RailBrand.ofOperator("ADBahn"))
	}
}
