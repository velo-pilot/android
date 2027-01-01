package net.osmand.shared

import net.osmand.shared.data.CountryDataFile
import net.osmand.shared.data.CountryDataIndex
import net.osmand.shared.routing.SpeedPedelecData
import net.osmand.shared.routing.SpeedPedelecWays
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CountryDataTest {

	@Test
	fun filesOfInstalledCountries() {
		val index = assertNotNull(CountryDataIndex.decode("""{"format":1,"countries":{
			"be":{"file":"be.json","region":"europe_belgium","date":"2026-12-15","size":96410,"sha256":"aa"},
			"nl":{"file":"nl.json","region":"europe_netherlands","sha256":"bb"},
			"xx":{"file":"../xx.json","region":"europe_belgium","sha256":"cc"}}}"""))
		assertEquals(listOf(CountryDataFile("be.json", "europe_belgium", "aa")), index.filesFor(setOf("europe_belgium", "europe_spain")))
	}

	@Test
	fun countriesWithoutData() {
		val index = assertNotNull(CountryDataIndex.decode("""{"format":1,"countries":{
			"be":{"file":"be.json","region":"europe_belgium","sha256":"aa"},
			"xx":{"file":"../xx.json","region":"europe_spain","sha256":"cc"}}}"""))
		assertTrue(index.covers(setOf("europe_belgium")))
		assertTrue(index.covers(emptySet()))
		assertFalse(index.covers(setOf("europe_belgium", "europe_germany")))
		assertFalse(index.covers(setOf("europe_spain")))
	}

	@Test
	fun brokenIndex() {
		assertNull(CountryDataIndex.decode("<html>Not found</html>"))
		assertNull(CountryDataIndex.decode("""{"format":2,"countries":{}}"""))
	}

	@Test
	fun speedPedelecWays() {
		val text = """{"format":1,"country":"be","date":"2026-12-15","credits":[{"name":"OpenStreetMap"}],
			"ways":{"yes":[1,2],"no":[870500889],"track_no":[12345678901],"later":[5]}}"""
		assertEquals(
			SpeedPedelecWays(yes = listOf(1, 2), no = listOf(870500889), trackNo = listOf(12345678901)),
			SpeedPedelecData.decode(text)?.ways
		)
		val withSigns = """{"format":1,"ways":{"must":[1],"cycle_street":[2,3],"d7":[4],"d9":[5],"d10":[6],"limit_unsure":[7],
			"two_way":[8],"cycle_highway":{"F3":[9,10],"FR0":[11]}}}"""
		assertEquals(
			SpeedPedelecWays(
				must = listOf(1), cycleStreet = listOf(2, 3), d7 = listOf(4), d9 = listOf(5), d10 = listOf(6), limitUnsure = listOf(7),
				twoWay = listOf(8), cycleHighway = mapOf("F3" to listOf(9, 10), "FR0" to listOf(11))
			),
			SpeedPedelecData.decode(withSigns)?.ways
		)
		assertNull(SpeedPedelecData.decode(text.dropLast(5)))
		assertNull(SpeedPedelecData.decode(text.replace("\"format\":1", "\"format\":2")))
	}
}
