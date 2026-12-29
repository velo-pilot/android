package net.osmand.plus.views.layers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.Pair
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import gnu.trove.list.array.TIntArrayList
import net.osmand.PlatformUtil
import net.osmand.ResultMatcher
import net.osmand.binary.BinaryMapDataObject
import net.osmand.binary.BinaryMapIndexReader
import net.osmand.binary.BinaryMapIndexReader.MapIndex
import net.osmand.binary.BinaryMapIndexReader.SearchFilter
import net.osmand.core.jni.MapMarker
import net.osmand.core.jni.MapMarkerBuilder
import net.osmand.core.jni.MapMarkersCollection
import net.osmand.core.jni.PointI
import net.osmand.core.jni.SingleSkImage
import net.osmand.data.QuadRect
import net.osmand.data.RotatedTileBox
import net.osmand.data.TransportStop
import net.osmand.plus.R
import net.osmand.plus.resources.ResourceManager.BinaryMapReaderResourceType
import net.osmand.plus.utils.NativeUtilities
import net.osmand.plus.views.OsmandMapTileView
import net.osmand.plus.views.layers.base.OsmandMapLayer
import net.osmand.shared.transport.RailBrand
import net.osmand.shared.transport.StationBrands
import net.osmand.shared.transport.StationLogo
import net.osmand.shared.transport.StationRoute
import net.osmand.util.MapUtils
import java.io.IOException
import kotlin.math.roundToInt

/**
 * Draws the logos of the railway operator and its suburban network over railway stations (see [StationBrands]).
 *
 * This can't be a map style: maps keep `operator` as a text that style rules can't test, and only from zoom 15. The
 * routes in the transport section of the maps know the operator and the line of every stop, so that gives the logo,
 * and the station object gives the exact place of the icon of the map style. The logo covers that icon.
 */
class StationLogosLayer(context: Context) : OsmandMapLayer(context) {

	private class Station(val x31: Int, val y31: Int, val logos: List<StationLogo>)

	/** The smallest badges that still hide the icon of the map style: 12 dp, and a shield of 20 dp from zoom 15. */
	private enum class Size(val minZoom: Int, val heightDp: Int) {
		SMALL(MIN_ZOOM, 14),
		LARGE(15, 20);

		companion object {
			fun of(zoom: Int): Size = if (zoom >= LARGE.minZoom) LARGE else SMALL
		}
	}

	private data class BadgeKey(val logos: List<StationLogo>, val size: Size, val textScale: Float)

	private val badges = mutableMapOf<BadgeKey, Bitmap>()
	private lateinit var data: MapLayerData<List<Station>>

	// OpenGL
	private var drawnStations: List<Station>? = null
	private var drawnSize: Size? = null
	private var drawnTextScale = 0f

	override fun initLayer(view: OsmandMapTileView) {
		super.initLayer(view)
		data = object : MapLayerData<List<Station>>() {
			override fun layerOnPostExecute() {
				view.refreshMap()
			}

			override fun calculateResult(latLonBounds: QuadRect, zoom: Int): Pair<List<Station>, List<Station>> {
				val stations = try {
					searchStations(latLonBounds) { isInterrupted }
				} catch (e: IOException) {
					LOG.error("Failed to read stations", e)
					emptyList()
				}
				return Pair(stations, stations)
			}
		}
	}

	private fun searchStations(bounds: QuadRect, cancelled: () -> Boolean): List<Station> {
		val objects = searchStationObjects(bounds, cancelled)
		if (objects.isEmpty() || cancelled()) {
			return emptyList()
		}
		// The stops of a station can lie outside of the map window when the station itself is inside
		val margin = STOPS_RADIUS_METERS / METERS_PER_DEGREE * 2
		val stops = application.resourceManager.searchTransportSync(
			bounds.top + margin, bounds.left - margin, bounds.bottom - margin, bounds.right + margin,
			object : ResultMatcher<TransportStop> {
				override fun publish(stop: TransportStop) = true
				override fun isCancelled() = cancelled()
			}).filter { stop -> stop.routes?.any { it.type in TRAIN_ROUTE_TYPES } == true }

		return objects.mapNotNull { station ->
			val (x31, y31) = iconPosition(station)
			val lat = MapUtils.get31LatitudeY(y31)
			val lon = MapUtils.get31LongitudeX(x31)
			val routes = stops
				.filter { MapUtils.getDistance(it.location, lat, lon) <= STOPS_RADIUS_METERS }
				.flatMap { it.routes }
				.filter { it.type in TRAIN_ROUTE_TYPES }
				.map { StationRoute(it.ref, it.operator, it.name) }
			StationBrands.resolve(routes).takeIf { it.isNotEmpty() }?.let { Station(x31, y31, it) }
		}
	}

	/** Where the map style puts the icon of [station]: the label of an area, or else the middle of its points. */
	private fun iconPosition(station: BinaryMapDataObject): kotlin.Pair<Int, Int> {
		if (station.isLabelSpecified) {
			return kotlin.Pair(station.labelX, station.labelY)
		}
		val points = 0 until station.pointsLength
		return kotlin.Pair(
			points.sumOf { station.getPoint31XTile(it).toLong() }.div(station.pointsLength).toInt(),
			points.sumOf { station.getPoint31YTile(it).toLong() }.div(station.pointsLength).toInt())
	}

	private fun searchStationObjects(bounds: QuadRect, cancelled: () -> Boolean): List<BinaryMapDataObject> {
		val left = MapUtils.get31TileNumberX(bounds.left)
		val right = MapUtils.get31TileNumberX(bounds.right)
		val top = MapUtils.get31TileNumberY(bounds.top)
		val bottom = MapUtils.get31TileNumberY(bounds.bottom)
		val stations = linkedMapOf<Long, BinaryMapDataObject>()
		for (resource in application.resourceManager.fileReaders) {
			val reader = resource.getReader(BinaryMapReaderResourceType.MAP_OBJECTS) ?: continue
			if (cancelled()) {
				break
			}
			if (reader.containsMapData(left, top, right, bottom, STATIONS_ZOOM)) {
				val request = BinaryMapIndexReader.buildSearchRequest(left, right, top, bottom, STATIONS_ZOOM, STATIONS_FILTER,
					object : ResultMatcher<BinaryMapDataObject> {
						override fun publish(station: BinaryMapDataObject): Boolean {
							if (!isSubway(station)) {
								stations[station.id] = station
							}
							return false
						}

						override fun isCancelled() = cancelled()
					})
				reader.searchMapIndex(request)
			}
		}
		return stations.values.toList()
	}

	private fun isSubway(station: BinaryMapDataObject): Boolean {
		val subway = station.mapIndex.getRule("station", "subway")
		return subway != null && station.containsAdditionalType(subway)
	}

	override fun onPrepareBufferImage(canvas: Canvas, tileBox: RotatedTileBox, settings: DrawSettings) {
		super.onPrepareBufferImage(canvas, tileBox, settings)
		val zoom = tileBox.zoom
		val mapRenderer = mapRenderer
		if (zoom < MIN_ZOOM) {
			if (mapRenderer != null) {
				clearMarkers()
			}
			return
		}
		data.queryNewData(tileBox)
		val stations = data.results ?: return
		val size = Size.of(zoom)
		val textScale = textScale
		if (mapRenderer == null) {
			for (station in stations) {
				val badge = getBadge(station.logos, size, textScale)
				val x = tileBox.getPixXFrom31(station.x31, station.y31)
				val y = tileBox.getPixYFrom31(station.x31, station.y31)
				canvas.drawBitmap(badge, x - badge.width / 2f, y - badge.height / 2f, null)
			}
		} else if (mapRendererChanged || mapActivityInvalidated || stations !== drawnStations
			|| size != drawnSize || textScale != drawnTextScale
		) {
			clearMarkers()
			val collection = MapMarkersCollection()
			val images = mutableMapOf<Bitmap, SingleSkImage>()
			for (station in stations) {
				val badge = getBadge(station.logos, size, textScale)
				MapMarkerBuilder()
					.setPosition(PointI(station.x31, station.y31))
					.setIsHidden(false)
					.setBaseOrder(pointsOrder)
					.setPinIcon(images.getOrPut(badge) { NativeUtilities.createSkImageFromBitmap(badge) })
					.setPinIconVerticalAlignment(MapMarker.PinIconVerticalAlignment.CenterVertical)
					.setPinIconHorisontalAlignment(MapMarker.PinIconHorisontalAlignment.CenterHorizontal)
					.buildAndAddToCollection(collection)
			}
			mapRenderer.addSymbolsProvider(collection)
			mapMarkersCollection = collection
			drawnStations = stations
			drawnSize = size
			drawnTextScale = textScale
			mapRendererChanged = false
			mapActivityInvalidated = false
		}
	}

	private fun clearMarkers() {
		clearMapMarkersCollections()
		drawnStations = null
	}

	/**
	 * The logos on a white badge: they are made for a white background, and the badge hides the icon of the map style.
	 * Each logo fits in a square, so that a wide one doesn't cover more of the map. That of NS is yellow, like its trains.
	 */
	private fun getBadge(logos: List<StationLogo>, size: Size, textScale: Float): Bitmap =
		badges.getOrPut(BadgeKey(logos, size, textScale)) {
			val density = view.density * textScale
			val padding = 1.5f * density
			val spacing = 2 * density
			val radius = 4 * density
			val height = size.heightDp * density
			val images = logos.map { requireNotNull(ContextCompat.getDrawable(context, logoId(it))).toBitmap() }
			val logoSize = height - 2 * padding
			val scales = images.map { logoSize / maxOf(it.width, it.height) }
			val widths = images.mapIndexed { i, image -> image.width * scales[i] }
			val width = widths.sum() + spacing * (images.size - 1) + 2 * padding

			val badge = createBitmap(width.roundToInt(), height.roundToInt())
			val canvas = Canvas(badge)
			val outline = RectF(0f, 0f, badge.width.toFloat(), badge.height.toFloat())
			val badgePath = Path().apply { addRoundRect(outline, radius, radius, Path.Direction.CW) }
			val paint = Paint(Paint.ANTI_ALIAS_FLAG)
			val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
			var left = padding
			var backgroundLeft = 0f
			images.forEachIndexed { i, image ->
				val right = left + widths[i]
				val backgroundRight = if (i == images.lastIndex) outline.right else (right + spacing / 2).roundToInt().toFloat()
				val background = Path().apply {
					addRect(backgroundLeft, 0f, backgroundRight, outline.bottom, Path.Direction.CW)
					op(badgePath, Path.Op.INTERSECT)
				}
				paint.color = backgroundColor(logos[i])
				canvas.drawPath(background, paint)
				val logoHeight = image.height * scales[i]
				val top = (height - logoHeight) / 2
				canvas.drawBitmap(image, Rect(0, 0, image.width, image.height), RectF(left, top, right, top + logoHeight), logoPaint)
				left = right + spacing
				backgroundLeft = backgroundRight
			}

			paint.style = Paint.Style.STROKE
			paint.strokeWidth = density * BORDER_WIDTH_DP
			paint.color = ContextCompat.getColor(context, R.color.station_logo_border)
			outline.inset(paint.strokeWidth / 2, paint.strokeWidth / 2)
			canvas.drawRoundRect(outline, radius, radius, paint)
			badge
		}

	@ColorInt
	private fun backgroundColor(logo: StationLogo): Int =
		if (logo.brand == RailBrand.NS) ContextCompat.getColor(context, R.color.station_logo_ns) else Color.WHITE

	@DrawableRes
	private fun logoId(logo: StationLogo): Int = when (logo.brand) {
		RailBrand.SNCB -> if (logo.suburban) R.drawable.station_logo_sncb_s_train else R.drawable.station_logo_sncb
		RailBrand.NS -> R.drawable.station_logo_ns
		RailBrand.SNCF -> if (logo.suburban) R.drawable.station_logo_sncf_rer else R.drawable.station_logo_sncf
		RailBrand.DB -> if (logo.suburban) R.drawable.station_logo_db_s_bahn else R.drawable.station_logo_db
	}

	override fun onDraw(canvas: Canvas, tileBox: RotatedTileBox, settings: DrawSettings) {
	}

	override fun drawInScreenPixels(): Boolean = true

	companion object {
		private val LOG = PlatformUtil.getLog(StationLogosLayer::class.java)

		private const val MIN_ZOOM = 13

		// All stations are in the map from this zoom, and this level has far fewer objects than zoom 15
		private const val STATIONS_ZOOM = 13

		// Big stations have platforms and stops this far from the station icon
		private const val STOPS_RADIUS_METERS = 300.0
		private const val METERS_PER_DEGREE = 111_000.0
		private const val BORDER_WIDTH_DP = 0.5f

		private val TRAIN_ROUTE_TYPES = setOf("train", "railway", "light_rail")

		private val STATIONS_FILTER = object : SearchFilter {
			override fun accept(types: TIntArrayList, index: MapIndex): Boolean {
				val station = index.getRule("railway", "station")
				val halt = index.getRule("railway", "halt")
				return (station != null && types.contains(station)) || (halt != null && types.contains(halt))
			}
		}
	}
}
