package net.osmand.shared

import net.osmand.shared.transport.BikeBoarding
import net.osmand.shared.transport.BoardingStep
import net.osmand.shared.transport.PlatformAccess
import net.osmand.shared.transport.StationAccessData
import net.osmand.shared.transport.StationAccessFile
import net.osmand.shared.transport.StationAccessIndex
import net.osmand.shared.transport.StationPlatforms
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StationAccessTest {

	private val text = """{"format":1,"country":"be","credits":[{"name":"Infrabel","licence":"CC0 1.0"}],"stations":[
		{"uic":"8833001","name":"Leuven","lat":50.88137,"lon":4.71621,"easy":"all","platforms":[
			{"tracks":["1"],"access":"level","height":76,"step":"level"},
			{"tracks":["2","3"],"access":"lift","height":76,"step":"level"}]},
		{"uic":"8833126","name":"Heverlee","lat":50.8617,"lon":4.6949,"easy":"none","platforms":[
			{"tracks":["1"],"access":"level","height":28,"step":"high"},
			{"tracks":["2"],"access":"unknown","height":null,"step":null}]}]}"""

	@Test
	fun decode() {
		val data = assertNotNull(StationAccessData.decode(text))
		assertEquals(listOf("Infrabel"), data.credits.map { it.name })
		val (leuven, heverlee) = data.stations
		assertEquals(BikeBoarding.ALL, leuven.easy)
		assertEquals(StationPlatforms(listOf("2", "3"), PlatformAccess.LIFT, 76, BoardingStep.LEVEL), leuven.platforms[1])
		assertEquals(StationPlatforms(listOf("2"), PlatformAccess.UNKNOWN, null, null), heverlee.platforms[1])
	}

	@Test
	fun stationWhereBikesAreNotAllowed() {
		val data = StationAccessData.decode(text.replace("\"easy\":\"all\"", "\"easy\":\"banned\""))
		assertEquals(BikeBoarding.BANNED, data?.stations?.first()?.easy)
	}

	@Test
	fun valuesOfLaterVersionsAreUnknown() {
		val data = StationAccessData.decode(text.replace("\"lift\"", "\"escalator\""))
		assertEquals(PlatformAccess.UNKNOWN, data?.stations?.first()?.platforms?.get(1)?.access)
	}

	@Test
	fun brokenFilesAndOtherFormats() {
		assertNull(StationAccessData.decode(""))
		assertNull(StationAccessData.decode(text.dropLast(5)))
		assertNull(StationAccessData.decode(text.replace("\"format\":1", "\"format\":2")))
		assertNull(StationAccessIndex.decode("<html>Not found</html>"))
	}

	@Test
	fun nearestStation() {
		val data = assertNotNull(StationAccessData.decode(text))
		assertEquals("Leuven", data.findStation(50.8822, 4.7155)?.name)
		assertNull(data.findStation(50.8790, 4.7010)) // the centre of Leuven
	}

	@Test
	fun filesOfInstalledCountries() {
		val index = assertNotNull(StationAccessIndex.decode("""{"format":1,"countries":{
			"be":{"file":"be.json","region":"europe_belgium","date":"2026-12-15","size":96410,"sha256":"aa"},
			"nl":{"file":"nl.json","region":"europe_netherlands","sha256":"bb"},
			"xx":{"file":"../xx.json","region":"europe_belgium","sha256":"cc"}}}"""))
		assertEquals(listOf(StationAccessFile("be.json", "europe_belgium", "aa")), index.filesFor(setOf("europe_belgium", "europe_spain")))
	}

	@Test
	fun countriesWithoutData() {
		val index = assertNotNull(StationAccessIndex.decode("""{"format":1,"countries":{
			"be":{"file":"be.json","region":"europe_belgium","sha256":"aa"},
			"xx":{"file":"../xx.json","region":"europe_spain","sha256":"cc"}}}"""))
		assertTrue(index.covers(setOf("europe_belgium")))
		assertTrue(index.covers(emptySet()))
		assertFalse(index.covers(setOf("europe_belgium", "europe_germany")))
		assertFalse(index.covers(setOf("europe_spain")))
	}

	@Test
	fun platformEasy() {
		fun platform(access: PlatformAccess, height: Int?, step: BoardingStep?) =
			StationPlatforms(listOf("1"), access, height, step).easy
		assertEquals(BikeBoarding.ALL, platform(PlatformAccess.LIFT, 76, BoardingStep.LEVEL))
		assertEquals(BikeBoarding.NONE, platform(PlatformAccess.LEVEL, 28, BoardingStep.HIGH))
		assertEquals(BikeBoarding.NONE, platform(PlatformAccess.GUTTER, 76, BoardingStep.LEVEL))
		assertEquals(BikeBoarding.NONE, platform(PlatformAccess.STAIRS, null, null))
		assertEquals(BikeBoarding.NONE, platform(PlatformAccess.UNKNOWN, 55, BoardingStep.SMALL))
		assertEquals(BikeBoarding.UNKNOWN, platform(PlatformAccess.UNKNOWN, 76, BoardingStep.LEVEL))
		assertEquals(BikeBoarding.UNKNOWN, platform(PlatformAccess.LEVEL, null, null))
	}
}
