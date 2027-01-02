package net.osmand.plus.routing

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import net.osmand.PlatformUtil
import net.osmand.data.LatLon
import net.osmand.plus.OsmandApplication
import net.osmand.plus.R
import net.osmand.plus.activities.MapActivity
import net.osmand.plus.base.ContextMenuFragment.MenuState
import net.osmand.plus.mapcontextmenu.StationAccessRow
import net.osmand.plus.routing.BikeTrainPlanner.Option
import net.osmand.plus.settings.backend.ApplicationMode
import net.osmand.plus.utils.OsmAndFormatter
import net.osmand.shared.transport.BikeTrain
import net.osmand.shared.transport.RailStation

class BikeTrainMenu private constructor(private val activity: MapActivity, private val planner: BikeTrainPlanner) {
	private val app = activity.app
	private var origins = emptyList<RailStation>()
	private var destinations = emptyList<RailStation>()
	private fun dialog() = AlertDialog.Builder(activity).setTitle(R.string.bike_train)

	private fun search(from: RailStation? = null, to: RailStation? = null) {
		val loading = dialog().setMessage(R.string.bike_train_wait).setNegativeButton(android.R.string.cancel) { d, _ ->
			d.cancel()
		}.show()
		val job = activity.lifecycleScope.launch {
			try {
				val options = withContext(Dispatchers.IO) {
					if (from == null) origins = planner.stations(planner.start)
					if (to == null) destinations = planner.stations(planner.end)
					planner.search(from?.let { listOf(it) } ?: origins, to?.let { listOf(it) } ?: destinations)
				}
				ensureActive()
				results(options, BikeTrain.Order.TIME)
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				PlatformUtil.getLog(BikeTrainMenu::class.java).error("Bike and train search failed", e)
				dialog().setMessage(R.string.bike_train_empty).show()
			} finally {
				loading.dismiss()
			}
		}
		loading.setOnCancelListener {
			job.cancel()
			planner.progress?.isCancelled = true
		}
	}

	private fun minutes(seconds: Int) = activity.getString(R.string.bike_train_minutes, (seconds + 30) / 60)

	private fun describe(option: Option, details: Boolean): String {
		fun ride(r: BikeTrainPlanner.Ride) = activity.getString(R.string.bike_train_ride,
			OsmAndFormatter.getFormattedDistance(r.meters.toFloat(), app), (r.seconds + 30) / 60)
		return buildString {
			appendLine(minutes(option.trip.seconds))
			appendLine(ride(option.first))
			for (leg in option.trip.legs) {
				appendLine("🚆 ${leg.line.ref}  ${leg.from.name} → ${leg.to.name}  ${minutes(leg.seconds)}")
			}
			append(ride(option.last))
			if (details) {
				val credits = mutableSetOf<String>()
				for (station in option.trip.legs.map { it.from } + option.trip.legs.last().to) {
					val access = app.stationAccessHelper.findStation(station.point.latitude, station.point.longitude) ?: continue
					credits.addAll(access.credits)
					append("\n${station.name} · ${activity.getString(StationAccessRow.summaryId(access.station.easy))}")
				}
				if (credits.isNotEmpty()) append("\n" + activity.getString(R.string.station_access_note, credits.joinToString()))
				append("\n\n" + activity.getString(R.string.bike_train_estimate))
			}
		}
	}

	private fun choose(title: Int, stations: List<RailStation>, selected: (RailStation) -> Unit) {
		dialog().setTitle(title).setItems(stations.map { it.name }.toTypedArray()) { _, i -> selected(stations[i]) }.show()
	}

	private fun results(options: List<Option>, order: BikeTrain.Order) {
		val builder = dialog()
		if (origins.isNotEmpty() && destinations.isNotEmpty()) {
			builder.setNeutralButton(R.string.bike_train_manual) { _, _ ->
				choose(R.string.bike_train_origin, origins) { a ->
					choose(R.string.bike_train_destination, destinations) { b -> search(a, b) }
				}
			}
		}
		if (options.isEmpty()) {
			builder.setMessage(R.string.bike_train_empty).show()
			return
		}
		val indexed = options.associateBy { it.trip }
		val sorted = BikeTrain.rank(indexed.keys.toList(), order).map { indexed.getValue(it) }
		val rows = ArrayAdapter(activity, android.R.layout.simple_list_item_1, sorted.map { describe(it, false) })
		builder.setAdapter(rows) { _, index ->
			val option = sorted[index]
			val summary = describe(option, true)
			dialog().setMessage(summary).setPositiveButton(R.string.bike_train_board) { _, _ ->
				begin(option, summary)
			}.setNegativeButton(android.R.string.cancel) { _, _ -> results(options, order) }
				.setNeutralButton(R.string.bike_train_map) { _, _ ->
					BikeTrainPreview(activity, option).show { results(options, order) }
				}.show()
		}.setPositiveButton(R.string.bike_train_sort) { _, _ ->
			val labels = arrayOf(R.string.bike_train_time, R.string.bike_train_distance, R.string.bike_train_changes)
			dialog().setItems(labels.map { activity.getString(it) }.toTypedArray()) { _, i ->
				results(options, BikeTrain.Order.entries[i])
			}.show()
		}.show()
	}

	private fun begin(option: Option, summary: String) {
		val station = option.trip.legs.first().from.point.androidPoint()
		prefs(activity).edit().clear().putString("summary", summary).putString("mode", planner.mode.stringKey)
			.putString("lat", planner.end.latitude.toString()).putString("lon", planner.end.longitude.toString())
			.putFloat("stationLat", station.latitude.toFloat()).putFloat("stationLon", station.longitude.toFloat()).putBoolean("train", option.first.meters == 0).apply()
		if (option.first.meters > 0) plan(activity, planner.mode, station, app.targetPointsHelper.pointToStart?.latLon)
		else {
			activity.mapActions.stopNavigationWithoutConfirm()
			restore(activity)
		}
	}

	companion object {
		private fun prefs(context: Context) = context.getSharedPreferences("bike_train", Context.MODE_PRIVATE)

		@JvmStatic fun addButton(activity: MapActivity, container: LinearLayout) {
			val app = activity.app
			val helper = app.routingHelper
			val mode = helper.appMode
			if (!mode.isDerivedRoutingFrom(ApplicationMode.BICYCLE) || mode.routeService != RouteService.OSMAND) return
			container.addView(Button(activity, null, android.R.attr.borderlessButtonStyle).apply {
				setText(R.string.bike_train)
				setOnClickListener {
					if (prefs(activity).contains("summary")) {
						session(activity)
						return@setOnClickListener
					}
					val targets = app.targetPointsHelper
					val start = targets.pointToStart?.latLon ?: app.locationProvider.lastKnownLocation?.let {
						LatLon(it.latitude, it.longitude)
					}
					val end = targets.pointToNavigate?.latLon
					if (start == null || end == null || targets.intermediatePoints.isNotEmpty() ||
						helper.currentGPXRoute != null || helper.isFollowingMode) {
						app.showToastMessage(R.string.bike_train_points)
					} else BikeTrainMenu(activity, BikeTrainPlanner(app, mode, start, end)).search()
				}
			}, 0)
		}

		private fun plan(activity: MapActivity, mode: ApplicationMode, end: LatLon, start: LatLon?) {
			val targets = activity.app.targetPointsHelper
			targets.navigateToPoint(end, false, -1)
			activity.mapActions.enterRoutePlanningModeGivenGpx(null, mode, start, null, true, true, MenuState.HEADER_ONLY)
		}

		@JvmStatic fun arrived(app: OsmandApplication, target: LatLon?) {
			val state = prefs(app)
			if (target != null && state.contains("stationLat") &&
				net.osmand.util.MapUtils.getDistance(target.latitude, target.longitude,
					state.getFloat("stationLat", 0f).toDouble(), state.getFloat("stationLon", 0f).toDouble()) < 50) {
				state.edit().putBoolean("train", true).apply()
			}
		}

		@JvmStatic fun onTrain(activity: MapActivity) = prefs(activity).getBoolean("train", false)

		@JvmStatic fun restore(activity: MapActivity): Boolean {
			if (!onTrain(activity)) return false
			val root = activity.findViewById<FrameLayout>(android.R.id.content)
			if (root.findViewWithTag<View>("bike_train") == null) {
				root.addView(Button(activity).apply {
					tag = "bike_train"
					setText(R.string.bike_train)
					setOnClickListener { session(activity) }
				}, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM))
				session(activity)
			}
			return true
		}

		private fun session(activity: MapActivity) {
			val state = prefs(activity)
			fun clear() {
				state.edit().clear().apply()
				val root = activity.findViewById<FrameLayout>(android.R.id.content)
				root.findViewWithTag<View>("bike_train")?.let { root.removeView(it) }
			}
			val builder = AlertDialog.Builder(activity).setTitle(R.string.bike_train)
				.setMessage(state.getString("summary", null))
				.setNegativeButton(R.string.bike_train_cancel) { _, _ -> clear() }
			if (!onTrain(activity)) builder.setPositiveButton(R.string.bike_train_at_station) { _, _ ->
				state.edit().putBoolean("train", true).apply()
				activity.mapActions.stopNavigationWithoutConfirm()
				restore(activity)
			}
			if (onTrain(activity)) builder.setPositiveButton(R.string.bike_train_resume) { _, _ ->
				if (activity.app.routingHelper.isFollowingMode || activity.app.targetPointsHelper.intermediatePoints.isNotEmpty()) {
					activity.app.showToastMessage(R.string.bike_train_busy)
					return@setPositiveButton
				}
				val end = LatLon(state.getString("lat", null)!!.toDouble(), state.getString("lon", null)!!.toDouble())
				val mode = ApplicationMode.valueOfStringKey(state.getString("mode", null), ApplicationMode.BICYCLE)
				clear()
				plan(activity, mode ?: ApplicationMode.BICYCLE, end, null)
			}
			builder.show()
		}
	}
}
