package net.osmand.plus.speedpedelec

import net.osmand.binary.ObfConstants
import net.osmand.binary.RouteDataObject
import net.osmand.plus.BuildConfig
import net.osmand.plus.OsmandApplication
import net.osmand.plus.helpers.CountryDataHelper
import net.osmand.plus.settings.backend.ApplicationMode
import net.osmand.router.SpeedPedelecSigns
import net.osmand.router.SpeedPedelecSigns.Access
import net.osmand.shared.routing.SpeedPedelecData

/**
 * On which ways speed pedelecs may, must or may not ride according to OpenStreetMap, for [SpeedPedelecSignsHelper].
 * The offline maps don't have that, so without this data the signs only follow the rules for cycle paths.
 */
class SpeedPedelecWaysHelper(app: OsmandApplication) : CountryDataHelper<Map<Long, Access>>(
	app, BuildConfig.SPEED_PEDELEC_WAYS_URL, "speed_pedelec",
	app.settings.SPEED_PEDELEC_WAYS_CHECKED_TIME, app.settings.SPEED_PEDELEC_WAYS_CHECKED_REGIONS
), SpeedPedelecSigns.WayData {

	override fun isWanted(): Boolean = ApplicationMode.values(app).any {
		SpeedPedelecSignsHelper.isSpeedPedelec(it) && app.settings.SHOW_CYCLE_PATH_SIGNS.getModeValue(it)
	}

	override fun decode(text: String): Map<Long, Access>? = SpeedPedelecData.decode(text)?.ways?.let { ways ->
		HashMap<Long, Access>().apply {
			ways.yes.forEach { put(it, Access.YES) }
			ways.no.forEach { put(it, Access.NO) }
			ways.must.forEach { put(it, Access.MUST) }
			ways.trackNo.forEach { put(it, Access.TRACK_NO) }
		}
	}

	override fun getAccess(way: RouteDataObject): Access? {
		val osmId = ObfConstants.getOsmObjectId(way)
		return countries.firstNotNullOfOrNull { it[osmId] }
	}
}
