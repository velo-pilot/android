package net.osmand.plus.mapcontextmenu

import android.view.View
import androidx.annotation.StringRes
import net.osmand.data.Amenity
import net.osmand.data.TransportStop
import net.osmand.plus.OsmandApplication
import net.osmand.plus.R
import net.osmand.plus.stations.StationAccessHelper
import net.osmand.shared.transport.BikeBoarding
import net.osmand.shared.transport.BoardingStep
import net.osmand.shared.transport.PlatformAccess
import net.osmand.shared.transport.StationPlatforms

/** Row in the context menu of a railway station: whether you can roll a bike onto the train, per platform. */
object StationAccessRow {

	private val STATION_TYPES = setOf("railway_station", "halt")
	private val TRAIN_ROUTE_TYPES = setOf("train", "railway", "light_rail")

	@JvmStatic
	fun build(builder: MenuBuilder, view: View, amenity: Amenity?, menuObject: Any?) {
		val latLon = builder.latLon ?: return
		if (!StationAccessHelper.isSupported() || !isTrainStation(amenity, menuObject)) {
			return
		}
		val app = builder.application
		val result = app.stationAccessHelper.findStation(latLon.latitude, latLon.longitude) ?: return
		val lines = result.station.platforms.map { describe(app, it) } +
				app.getString(R.string.station_access_note, result.credits.joinToString(", "))
		builder.buildRow(view, BuildRowAttrs.Builder()
			.setIconId(R.drawable.ic_action_train)
			.setTextPrefix(app.getString(R.string.station_access))
			.setText(app.getString(summaryId(result.station.easy)))
			.setCollapsable(true)
			.setCollapsableView(builder.getCollapsableTextView(view.context, true, lines.joinToString("\n")))
			.build())
	}

	/** Not for bus, tram and metro stops, which can be close to a station. */
	private fun isTrainStation(amenity: Amenity?, menuObject: Any?): Boolean {
		if (menuObject is TransportStop) {
			return menuObject.routes?.any { it.type in TRAIN_ROUTE_TYPES } == true
		}
		return amenity != null && amenity.subType.orEmpty().split(";").any { it in STATION_TYPES }
				&& amenity.getAdditionalInfo("subway_station") == null
				&& amenity.getAdditionalInfo("station") != "subway"
	}

	private fun describe(app: OsmandApplication, platforms: StationPlatforms): String {
		val tracks = app.getString(
			if (platforms.tracks.size == 1) R.string.station_access_track else R.string.station_access_tracks,
			platforms.tracks.joinToString(", "))
		val height = platforms.height
		val step = platforms.step
		val boarding = if (height == null || step == null) {
			app.getString(R.string.boarding_step_unknown)
		} else {
			app.getString(stepId(step), height)
		}
		return app.getString(R.string.station_access_platform, tracks, app.getString(accessId(platforms.access)), boarding)
	}

	@StringRes
	private fun summaryId(easy: BikeBoarding): Int = when (easy) {
		BikeBoarding.ALL -> R.string.station_access_all
		BikeBoarding.SOME -> R.string.station_access_some
		BikeBoarding.NONE -> R.string.station_access_none
		BikeBoarding.BANNED -> R.string.station_access_banned
		BikeBoarding.UNKNOWN -> R.string.station_access_unknown
	}

	@StringRes
	private fun accessId(access: PlatformAccess): Int = when (access) {
		PlatformAccess.LEVEL -> R.string.platform_access_level
		PlatformAccess.LIFT -> R.string.platform_access_lift
		PlatformAccess.GUTTER -> R.string.platform_access_gutter
		PlatformAccess.STAIRS -> R.string.platform_access_stairs
		PlatformAccess.UNKNOWN -> R.string.platform_access_unknown
	}

	@StringRes
	private fun stepId(step: BoardingStep): Int = when (step) {
		BoardingStep.LEVEL -> R.string.boarding_step_level
		BoardingStep.SMALL -> R.string.boarding_step_small
		BoardingStep.HIGH -> R.string.boarding_step_high
	}
}
