package net.osmand.plus.speedpedelec

import net.osmand.binary.ObfConstants
import net.osmand.binary.RouteDataObject
import net.osmand.plus.BuildConfig
import net.osmand.plus.OsmandApplication
import net.osmand.plus.helpers.CountryDataHelper
import net.osmand.plus.settings.backend.ApplicationMode
import net.osmand.router.SpeedPedelecSigns
import net.osmand.router.SpeedPedelecSigns.Access
import net.osmand.router.SpeedPedelecSigns.PathType
import net.osmand.shared.routing.SpeedPedelecData
import net.osmand.shared.routing.SpeedPedelecWays

/** [SpeedPedelecWays] of a country by the id of the way. */
class SpeedPedelecWayInfo(ways: SpeedPedelecWays) {
	val access: Map<Long, Access> = HashMap<Long, Access>().apply {
		ways.yes.forEach { put(it, Access.YES) }
		ways.no.forEach { put(it, Access.NO) }
		ways.must.forEach { put(it, Access.MUST) }
		ways.trackNo.forEach { put(it, Access.TRACK_NO) }
	}
	val pathTypes: Map<Long, PathType> = HashMap<Long, PathType>().apply {
		ways.d7.forEach { put(it, PathType.CYCLE) }
		ways.d9.forEach { put(it, PathType.SEGREGATED) }
		ways.d10.forEach { put(it, PathType.SHARED) }
	}
	val cycleStreets: Set<Long> = ways.cycleStreet.toHashSet()
	val unsureLimits: Set<Long> = ways.limitUnsure.toHashSet()
	val twoWayPaths: Set<Long> = ways.twoWay.toHashSet()
	val cycleHighways: Map<Long, String> = HashMap<Long, String>().apply {
		ways.cycleHighway.forEach { (number, ids) -> ids.forEach { put(it, number) } }
	}
}

/**
 * On which ways speed pedelecs may, must or may not ride according to OpenStreetMap and the official signs, for
 * [SpeedPedelecSignsHelper]. The offline maps don't have that, so without this data the signs only follow the rules
 * for cycle paths.
 */
class SpeedPedelecWaysHelper(app: OsmandApplication) : CountryDataHelper<SpeedPedelecWayInfo>(
	app, BuildConfig.SPEED_PEDELEC_WAYS_URL, "speed_pedelec",
	app.settings.SPEED_PEDELEC_WAYS_CHECKED_TIME, app.settings.SPEED_PEDELEC_WAYS_CHECKED_REGIONS,
	contentVersion = 3 // with cycle highways and paths for both directions
), SpeedPedelecSigns.WayData {

	override fun isWanted(): Boolean = ApplicationMode.values(app).any {
		SpeedPedelecSignsHelper.isSpeedPedelec(it) && app.settings.SHOW_CYCLE_PATH_SIGNS.getModeValue(it)
	}

	override fun decode(text: String): SpeedPedelecWayInfo? =
		SpeedPedelecData.decode(text)?.let { SpeedPedelecWayInfo(it.ways) }

	override fun getAccess(way: RouteDataObject): Access? {
		val osmId = ObfConstants.getOsmObjectId(way)
		return countries.firstNotNullOfOrNull { it.access[osmId] }
	}

	override fun getPathType(path: RouteDataObject): PathType? {
		val osmId = ObfConstants.getOsmObjectId(path)
		return countries.firstNotNullOfOrNull { it.pathTypes[osmId] }
	}

	override fun isCycleStreet(road: RouteDataObject): Boolean {
		val osmId = ObfConstants.getOsmObjectId(road)
		return countries.any { osmId in it.cycleStreets }
	}

	override fun isLimitUnsure(road: RouteDataObject): Boolean {
		val osmId = ObfConstants.getOsmObjectId(road)
		return countries.any { osmId in it.unsureLimits }
	}

	override fun getCycleHighway(way: RouteDataObject): String? {
		val osmId = ObfConstants.getOsmObjectId(way)
		return countries.firstNotNullOfOrNull { it.cycleHighways[osmId] }
	}

	override fun isTwoWayPath(way: RouteDataObject): Boolean {
		val osmId = ObfConstants.getOsmObjectId(way)
		return countries.any { osmId in it.twoWayPaths }
	}
}
