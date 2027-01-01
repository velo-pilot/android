package net.osmand.plus.speedpedelec

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.content.res.AppCompatResources
import net.osmand.plus.R
import net.osmand.plus.utils.FontCache
import net.osmand.router.SpeedPedelecSigns
import net.osmand.router.SpeedPedelecSigns.Country
import net.osmand.router.SpeedPedelecSigns.PathSign
import net.osmand.router.SpeedPedelecSigns.PathType

/**
 * The road sign for a cycle path in the country where the rider is, or the number of their cycle highway, with a panel below it that tells whether they must
 * use the path, may choose between it and the road, or may not use it. The panel is there even where the real sign
 * doesn't have one, so that it means the same in each country.
 *
 * @param signs with a sign to show
 * @param size width in pixels
 */
class CyclePathSignDrawable(context: Context, signs: SpeedPedelecSigns, private val size: Int) : Drawable() {

	private val icon = getIconId(signs)?.let { AppCompatResources.getDrawable(context, it)?.mutate() }
	private val symbol = AppCompatResources.getDrawable(context, R.drawable.ic_sign_be_speed_pedelec)?.mutate()
	private val font = FontCache.getRoadSignFont(context)
	private val panelText = getPanelTextId(signs.pathSign)?.let { context.getString(it) }
	private val cycleHighway = signs.cycleHighway

	/** Class of moped that speed pedelecs are, only on Belgian panels */
	private val vehicleClass = if (signs.country == Country.BELGIUM) "P" else ""

	private val signHeight = icon?.let {
		if (it.intrinsicHeight > it.intrinsicWidth) size * 1.2f else size.toFloat() * it.intrinsicHeight / it.intrinsicWidth
	} ?: 0f
	private val panelTop = signHeight + size * 0.04f
	private val panelHeight = size * 0.58f

	private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

	override fun getIntrinsicWidth(): Int = size

	override fun getIntrinsicHeight(): Int =
		(if (panelText == null) signHeight else panelTop + panelHeight).toInt()

	override fun draw(canvas: Canvas) {
		canvas.save()
		canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
		icon?.let {
			val width = signHeight * it.intrinsicWidth / it.intrinsicHeight
			val left = (size - width) / 2
			it.setBounds(left.toInt(), 0, (left + width).toInt(), signHeight.toInt())
			it.draw(canvas)
		}
		if (cycleHighway != null) {
			drawNumber(canvas, cycleHighway)
		}
		if (panelText != null) {
			drawPanel(canvas, panelText)
		}
		canvas.restore()
	}

	/** The number of a cycle highway as on the real sign: a big F with the rest of it below. */
	private fun drawNumber(canvas: Canvas, number: String) {
		paint.color = Color.WHITE
		paint.typeface = font
		drawCentered(canvas, number.take(1), signHeight * 0.405f, signHeight * 0.41f)
		drawCentered(canvas, number.drop(1), signHeight * 0.81f, signHeight * 0.23f)
	}

	/** @param height of the capitals */
	private fun drawCentered(canvas: Canvas, text: String, center: Float, height: Float) {
		paint.textSize = height / CAPITALS_HEIGHT
		canvas.drawText(text, (size - paint.measureText(text)) / 2, getBaseline(center), paint)
	}

	/** The symbol of speed pedelecs above a word, like "compulsory" and "forbidden" on the Belgian M55a and M55b. */
	private fun drawPanel(canvas: Canvas, text: String) {
		val border = size * 0.02f
		val radius = size * 0.08f
		val panel = RectF(0f, panelTop, size.toFloat(), panelTop + panelHeight)
		paint.color = Color.BLACK
		canvas.drawRoundRect(panel, radius, radius, paint)
		panel.inset(border, border)
		paint.color = Color.WHITE
		canvas.drawRoundRect(panel, radius - border, radius - border, paint)

		val rowTop = panelTop + size * 0.06f
		val rowHeight = size * 0.27f
		val symbolWidth = rowHeight * SYMBOL_RATIO
		paint.color = Color.BLACK
		paint.typeface = font
		paint.textSize = rowHeight * 0.95f
		val gap = if (vehicleClass.isEmpty()) 0f else size * 0.07f
		val letterWidth = paint.measureText(vehicleClass)
		val left = (size - symbolWidth - gap - letterWidth) / 2
		symbol?.setBounds(left.toInt(), rowTop.toInt(), (left + symbolWidth).toInt(), (rowTop + rowHeight).toInt())
		symbol?.draw(canvas)
		canvas.drawText(vehicleClass, left + symbolWidth + gap, getBaseline(rowTop + rowHeight / 2), paint)

		paint.textSize = size * 0.21f
		val maxWidth = size * 0.88f
		val width = paint.measureText(text)
		if (width > maxWidth) {
			paint.textSize *= maxWidth / width
		}
		canvas.drawText(text, (size - paint.measureText(text)) / 2, getBaseline(panelTop + size * 0.45f), paint)
	}

	/** For capitals with their middle at [center]. */
	private fun getBaseline(center: Float): Float = center + paint.textSize * CAPITALS_HEIGHT / 2

	override fun setAlpha(alpha: Int) {
	}

	override fun setColorFilter(colorFilter: ColorFilter?) {
	}

	@Deprecated("Deprecated in Java")
	override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

	companion object {
		private const val SYMBOL_RATIO = 60 / 37f
		private const val CAPITALS_HEIGHT = 0.69f

		@DrawableRes
		private fun getIconId(signs: SpeedPedelecSigns): Int? {
			val country = signs.country
			return when {
				country == null || signs.pathSign == PathSign.NONE -> null
				signs.pathSign == PathSign.CYCLE_STREET -> getCycleStreetIconId(country)
				signs.pathSign == PathSign.CYCLE_HIGHWAY -> R.drawable.ic_sign_be_cycle_highway
				else -> getPathIconId(country, signs.pathType)
			}
		}

		/** Only for countries where [SpeedPedelecSigns] gives [PathSign.CYCLE_STREET]. */
		@DrawableRes
		private fun getCycleStreetIconId(country: Country): Int? = when (country) {
			Country.BELGIUM -> R.drawable.ic_sign_be_r17
			Country.GERMANY -> R.drawable.ic_sign_de_244_1
			Country.AUSTRIA -> R.drawable.ic_sign_at_53_26
			Country.DENMARK -> R.drawable.ic_sign_dk_e47
			else -> null
		}

		@DrawableRes
		private fun getPathIconId(country: Country, type: PathType): Int {
			val shared = type == PathType.SHARED
			val segregated = type == PathType.SEGREGATED
			return when (country) {
				Country.BELGIUM ->
					if (segregated) R.drawable.ic_sign_be_d9 else if (shared) R.drawable.ic_sign_be_d11 else R.drawable.ic_sign_be_d7
				Country.NETHERLANDS ->
					if (type == PathType.MOPED) R.drawable.ic_sign_nl_g12a else R.drawable.ic_sign_nl_g11
				Country.GERMANY ->
					if (segregated) R.drawable.ic_sign_de_241 else if (shared) R.drawable.ic_sign_de_240 else R.drawable.ic_sign_de_237
				Country.AUSTRIA ->
					if (segregated) R.drawable.ic_sign_at_52_17a_b else if (shared) R.drawable.ic_sign_at_52_17a_a else R.drawable.ic_sign_at_52_16
				Country.SWITZERLAND ->
					if (segregated) R.drawable.ic_sign_ch_2_63 else if (shared) R.drawable.ic_sign_ch_2_63_1 else R.drawable.ic_sign_ch_2_60
				Country.DENMARK ->
					if (segregated) R.drawable.ic_sign_dk_d26 else if (shared) R.drawable.ic_sign_dk_d27 else R.drawable.ic_sign_dk_d21
				// A shared path is a "voie verte", and B22a looks like the Belgian D7
				Country.FRANCE -> if (shared) R.drawable.ic_sign_fr_c115 else R.drawable.ic_sign_be_d7
				Country.NORWAY -> if (shared || segregated) R.drawable.ic_sign_no_522 else R.drawable.ic_sign_no_520
				Country.SWEDEN -> if (shared || segregated) R.drawable.ic_sign_se_d6 else R.drawable.ic_sign_se_d4
			}
		}

		@StringRes
		private fun getPanelTextId(sign: PathSign): Int? = when (sign) {
			PathSign.OPTIONAL -> R.string.cycle_path_sign_panel_optional
			PathSign.COMPULSORY -> R.string.cycle_path_sign_panel_compulsory
			PathSign.FORBIDDEN -> R.string.cycle_path_sign_panel_forbidden
			else -> null
		}

		/** What the sign means, for screen readers. */
		fun getDescription(context: Context, signs: SpeedPedelecSigns): String? = when (signs.pathSign) {
			PathSign.NONE -> null
			PathSign.CYCLE_STREET -> context.getString(R.string.cycle_path_sign_cycle_street)
			PathSign.CYCLE_HIGHWAY -> context.getString(R.string.cycle_path_sign_cycle_highway, signs.cycleHighway)
			PathSign.OPEN -> context.getString(R.string.cycle_path_sign_open)
			PathSign.OPTIONAL -> context.getString(R.string.cycle_path_sign_optional)
			PathSign.COMPULSORY -> context.getString(R.string.cycle_path_sign_compulsory)
			PathSign.FORBIDDEN -> context.getString(R.string.cycle_path_sign_forbidden)
		}
	}
}
