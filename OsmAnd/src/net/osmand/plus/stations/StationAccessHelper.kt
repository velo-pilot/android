package net.osmand.plus.stations

import net.osmand.plus.BuildConfig
import net.osmand.plus.OsmandApplication
import net.osmand.plus.helpers.CountryDataHelper
import net.osmand.shared.transport.StationAccess
import net.osmand.shared.transport.StationAccessData

/**
 * At which railway stations you can roll a bike onto the train. The map context menu of a station reads the
 * downloaded data.
 */
class StationAccessHelper(app: OsmandApplication) : CountryDataHelper<StationAccessData>(
	app, BuildConfig.STATION_ACCESS_URL, "stations",
	app.settings.STATION_ACCESS_CHECKED_TIME, app.settings.STATION_ACCESS_CHECKED_REGIONS
) {

	/** A station and the names of the sources to credit. */
	class Result(val station: StationAccess, val credits: List<String>)

	override fun isWanted(): Boolean = app.settings.STATION_ACCESS_DOWNLOAD.get()

	override fun decode(text: String): StationAccessData? = StationAccessData.decode(text)

	fun findStation(lat: Double, lon: Double): Result? {
		if (!isEnabled()) {
			return null
		}
		return countries.firstNotNullOfOrNull { data ->
			data.findStation(lat, lon)?.let { station -> Result(station, data.credits.map { it.name }) }
		}
	}

	companion object {
		@JvmStatic
		fun isSupported(): Boolean = BuildConfig.STATION_ACCESS_URL.isNotEmpty()
	}
}
