package net.osmand.plus.mapcontextmenu

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import net.osmand.data.Amenity
import net.osmand.data.TransportStop
import net.osmand.plus.OsmandApplication
import net.osmand.plus.R
import net.osmand.plus.stations.StationAccessHelper
import net.osmand.plus.utils.AndroidUtils
import net.osmand.plus.utils.ColorUtilities
import net.osmand.shared.transport.BikeBoarding
import net.osmand.shared.transport.BoardingStep
import net.osmand.shared.transport.PlatformAccess
import net.osmand.shared.transport.StationPlatforms

/**
 * Row in the context menu of a railway station: whether you can roll a bike onto the train, per platform. The marks
 * and colours are those of velopilot.be/stations, so that the app and the site read the same.
 */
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
		val nightMode = !builder.isLightContent()
		val note = app.getString(R.string.station_access_note, result.credits.joinToString(", "))
		val details = buildDetails(view.context, app, nightMode, result.station.platforms, note)
		builder.buildRow(view, BuildRowAttrs.Builder()
			.setIcon(mark(app, result.station.easy, nightMode))
			.setTextPrefix(app.getString(R.string.station_access))
			.setText(app.getString(summaryId(result.station.easy)))
			.setClipboardText((listOf(app.getString(summaryId(result.station.easy))) +
					result.station.platforms.map { describe(app, it).joinToString("; ") } + note).joinToString("\n"))
			.setCollapsable(true)
			.setCollapsableView(CollapsableView(details, builder, true))
			.build())
	}

	/** One block per group of tracks, with its mark on the left and the text in line with the row's text. */
	private fun buildDetails(context: Context, app: OsmandApplication, nightMode: Boolean,
	                         platforms: List<StationPlatforms>, note: String): View {
		val primary = ColorUtilities.getPrimaryTextColor(app, nightMode)
		val secondary = ColorUtilities.getSecondaryTextColor(app, nightMode)
		fun dp(value: Float) = AndroidUtils.dpToPx(context, value)
		fun text(value: String, color: Int, bold: Boolean = false) = TextView(context).apply {
			text = value
			textSize = 16f
			setTextColor(color)
			if (bold) typeface = Typeface.DEFAULT_BOLD
		}

		val details = LinearLayout(context).apply {
			orientation = LinearLayout.VERTICAL
			visibility = View.GONE
			layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).also {
				AndroidUtils.setMargins(it, dp(40f), 0, dp(40f), dp(13f))
			}
		}
		for (platform in platforms) {
			val lines = describe(app, platform)
			val texts = LinearLayout(context).apply {
				orientation = LinearLayout.VERTICAL
				addView(text(lines[0], primary, bold = true))
				lines.drop(1).forEach { addView(text(it, secondary)) }
			}
			val icon = ImageView(context).apply {
				setImageDrawable(mark(app, platform.easy, nightMode))
				layoutParams = LinearLayout.LayoutParams(dp(16f), dp(16f)).also {
					AndroidUtils.setMargins(it, 0, dp(3f), dp(8f), 0)
				}
			}
			details.addView(LinearLayout(context).apply {
				orientation = LinearLayout.HORIZONTAL
				addView(icon)
				addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
				layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).also {
					AndroidUtils.setMargins(it, 0, 0, 0, dp(10f))
				}
			})
		}
		details.addView(text(note, secondary).apply {
			textSize = 14f
			layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).also {
				AndroidUtils.setMargins(it, dp(24f), 0, 0, 0)
			}
		})
		return details
	}

	private fun mark(app: OsmandApplication, easy: BikeBoarding, nightMode: Boolean): Drawable? =
		app.uiUtilities.getIcon(markId(easy), colorId(easy, nightMode))

	@DrawableRes
	private fun markId(easy: BikeBoarding): Int = when (easy) {
		BikeBoarding.ALL -> R.drawable.ic_station_access_all
		BikeBoarding.SOME -> R.drawable.ic_station_access_some
		BikeBoarding.NONE -> R.drawable.ic_station_access_none
		BikeBoarding.BANNED -> R.drawable.ic_station_access_banned
		BikeBoarding.UNKNOWN -> R.drawable.ic_station_access_unknown
	}

	@ColorRes
	private fun colorId(easy: BikeBoarding, nightMode: Boolean): Int = when (easy) {
		BikeBoarding.ALL -> if (nightMode) R.color.station_access_all_dark else R.color.station_access_all_light
		BikeBoarding.SOME -> R.color.station_access_some
		BikeBoarding.NONE, BikeBoarding.BANNED ->
			if (nightMode) R.color.station_access_none_dark else R.color.station_access_none_light
		BikeBoarding.UNKNOWN -> if (nightMode) R.color.station_access_unknown_dark else R.color.station_access_unknown_light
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

	/** The tracks, how you get there with a bike and how high the step into the train is. */
	private fun describe(app: OsmandApplication, platforms: StationPlatforms): List<String> {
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
		return listOf(
			tracks,
			app.getString(R.string.station_access_getting_there, app.getString(accessId(platforms.access))),
			app.getString(R.string.station_access_boarding, boarding))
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
