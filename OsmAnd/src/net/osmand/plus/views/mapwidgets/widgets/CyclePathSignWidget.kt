package net.osmand.plus.views.mapwidgets.widgets

import android.graphics.Bitmap
import android.view.View
import android.widget.ImageView
import androidx.core.graphics.drawable.toBitmap
import net.osmand.plus.OsmandApplication
import net.osmand.plus.R
import net.osmand.plus.activities.MapActivity
import net.osmand.plus.helpers.AndroidUiHelper
import net.osmand.plus.settings.enums.WidgetSize
import net.osmand.plus.speedpedelec.CyclePathSignDrawable
import net.osmand.plus.speedpedelec.SpeedPedelecSignsHelper
import net.osmand.router.SpeedPedelecSigns
import net.osmand.router.SpeedPedelecSigns.PathSign

/**
 * Shows the rider of a speed pedelec whether they may, must or may not use the cycle path, as a road sign as big as
 * the speedometer: a view on the map, or a bitmap for Android Auto when there is no [mapActivity].
 */
class CyclePathSignWidget(private val app: OsmandApplication, mapActivity: MapActivity?) {

	private val settings = app.settings
	private val visibilityHelper = mapActivity?.widgetsVisibilityHelper
	private val view: View? = mapActivity?.findViewById(R.id.cycle_path_sign_widget)
	private val imageView: ImageView? = mapActivity?.findViewById(R.id.cycle_path_sign)

	private var shownSigns = SpeedPedelecSigns.NONE
	private var shownSize = 0

	var widgetBitmap: Bitmap? = null
		private set

	/** @param density pixels per dp */
	fun updateInfo(density: Float) {
		val signs = getSigns()
		val sign = signs.pathSign
		val size = (getSizeDp() * density).toInt()
		if (sign != PathSign.NONE && (!signs.isSame(shownSigns) || size != shownSize)) {
			val drawable = CyclePathSignDrawable(app, signs, size)
			if (imageView != null) {
				imageView.setImageDrawable(drawable)
				imageView.contentDescription = CyclePathSignDrawable.getDescriptionId(sign)?.let { app.getString(it) }
			} else {
				widgetBitmap = drawable.toBitmap()
			}
		} else if (sign == PathSign.NONE) {
			widgetBitmap = null
		}
		shownSigns = signs
		shownSize = size
		AndroidUiHelper.updateVisibility(view, sign != PathSign.NONE)
	}

	private fun getSigns(): SpeedPedelecSigns {
		val mode = settings.applicationMode
		val show = SpeedPedelecSignsHelper.isSpeedPedelec(mode) && settings.SHOW_CYCLE_PATH_SIGNS.getModeValue(mode)
				&& visibilityHelper?.shouldShowSpeedometer() != false
		return if (show) app.speedPedelecSignsHelper.signs else SpeedPedelecSigns.NONE
	}

	private fun getSizeDp(): Int = when (settings.SPEEDOMETER_SIZE.getModeValue(settings.applicationMode)) {
		WidgetSize.SMALL -> 56
		WidgetSize.LARGE -> 96
		else -> 72
	}
}
