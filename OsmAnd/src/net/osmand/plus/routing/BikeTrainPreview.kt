package net.osmand.plus.routing

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import androidx.appcompat.app.AlertDialog
import net.osmand.data.RotatedTileBox
import net.osmand.plus.R
import net.osmand.plus.activities.MapActivity
import net.osmand.plus.views.layers.base.OsmandMapLayer
import net.osmand.shared.data.KLatLon

internal class BikeTrainPreview(
	private val activity: MapActivity, private val option: BikeTrainPlanner.Option
) : OsmandMapLayer(activity) {
	private val scale = activity.resources.displayMetrics.density
	private val bike = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		style = Paint.Style.STROKE
		strokeWidth = 5 * scale
		color = activity.getColor(R.color.marker_blue)
	}
	private val train = Paint(bike).apply {
		color = activity.getColor(R.color.marker_orange)
		pathEffect = DashPathEffect(floatArrayOf(12 * scale, 4 * scale), 0f)
	}
	private val rail = option.trip.legs.map { leg -> leg.line.stops.map { it.point } }

	fun show(back: () -> Unit) {
		val map = activity.mapView
		val points = option.first.path + rail.flatten() + option.last.path
		map.addLayer(this, 10f)
		map.fitRectToMap(points.minOf { it.longitude }, points.maxOf { it.longitude },
			points.maxOf { it.latitude }, points.minOf { it.latitude }, 0, map.currentRotatedTileBox.pixHeight / 2, 0)
		val dialog = AlertDialog.Builder(activity).setMessage(R.string.bike_train_legend)
			.setPositiveButton(android.R.string.ok, null).create()
		dialog.window?.apply {
			setGravity(Gravity.TOP)
			setDimAmount(0f)
		}
		dialog.setOnDismissListener {
			map.removeLayer(this)
			map.refreshMap()
			if (!activity.isFinishing && !activity.isDestroyed) back()
		}
		dialog.show()
	}

	override fun drawInScreenPixels() = true

	override fun onDraw(canvas: Canvas, tileBox: RotatedTileBox, settings: DrawSettings) {
		fun draw(points: List<KLatLon>, paint: Paint) {
			val path = Path()
			points.forEachIndexed { index, p ->
				val x = tileBox.getPixXFromLatLon(p.latitude, p.longitude)
				val y = tileBox.getPixYFromLatLon(p.latitude, p.longitude)
				if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
			}
			canvas.drawPath(path, paint)
		}
		draw(option.first.path, bike)
		rail.forEach { draw(it, train) }
		draw(option.last.path, bike)
	}
}
