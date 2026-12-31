package net.osmand.plus.views.layers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Pair
import androidx.core.content.ContextCompat
import net.osmand.ResultMatcher
import net.osmand.binary.BinaryMapIndexReader.SearchPoiTypeFilter
import net.osmand.core.jni.MapMarker
import net.osmand.core.jni.MapMarkerBuilder
import net.osmand.core.jni.MapMarkersCollection
import net.osmand.core.jni.SingleSkImage
import net.osmand.data.Amenity
import net.osmand.data.LatLon
import net.osmand.data.PointDescription
import net.osmand.data.QuadRect
import net.osmand.data.RotatedTileBox
import net.osmand.osm.PoiCategory
import net.osmand.plus.R
import net.osmand.plus.bikes.BikeHelper
import net.osmand.plus.resources.ResourceManager.ResourceListener
import net.osmand.plus.utils.NativeUtilities
import net.osmand.plus.views.MapViewWithLayers.SYMBOLS_UPDATE_INTERVAL
import net.osmand.plus.views.OsmandMapTileView
import net.osmand.plus.views.PointImageUtils
import net.osmand.plus.views.layers.ContextMenuLayer.IContextMenuProvider
import net.osmand.plus.views.layers.base.OsmandMapLayer
import net.osmand.shared.vehicle.battery.ChargingPoint
import net.osmand.shared.vehicle.battery.ChargingPoint.Kind
import net.osmand.shared.vehicle.battery.ChargingPoints
import java.util.concurrent.atomic.AtomicInteger

/**
 * Shows public charging points on profiles of bikes and e-scooters that can have a battery: those for bikes, and those
 * for cars if the rider wants them too (see [ChargingPoints]). Green = free, blue = paid or unknown. A tap opens the
 * same details as in the POI overlay.
 */
class ChargingPointsLayer(context: Context) : OsmandMapLayer(context), IContextMenuProvider, ResourceListener {

	private class Point(val amenity: Amenity, val info: ChargingPoint)

	/** The points of a search, with what it depended on: whether cars were included and which maps there were. */
	private class Points(val list: List<Point>, val withCars: Boolean, val mapsVersion: Int)

	private data class ImageKey(val info: ChargingPoint, val small: Boolean)

	private val poiMapLayer: POIMapLayer
		get() = application.osmandMap.mapLayers.poiMapLayer

	private lateinit var data: MapLayerData<Points>
	private val mapsVersion = AtomicInteger()

	private val images = mutableMapOf<ImageKey, Bitmap>()
	private var imagesTextScale = 0f

	// Empty while the layer shows nothing, so nothing can be tapped then
	private var visiblePoints: List<Point> = emptyList()

	// OpenGL
	private var drawnPoints: Points? = null
	private var drawnCars = false
	private var drawnZoom = 0
	private var drawnTextScale = 0f

	override fun initLayer(view: OsmandMapTileView) {
		super.initLayer(view)
		data = object : MapLayerData<Points>() {
			override fun layerOnPostExecute() {
				view.refreshMap()
			}

			override fun calculateResult(latLonBounds: QuadRect, zoom: Int): Pair<Points, Points> {
				val points = searchPoints(latLonBounds, showsCars(zoom)) { isInterrupted }
				return Pair(points, points)
			}
		}
		application.resourceManager.addResourceListener(this)
	}

	override fun destroyLayer() {
		super.destroyLayer()
		application.resourceManager.removeResourceListener(this)
	}

	// Also after the start of the app: a search before that finds nothing
	override fun onMapsIndexed() {
		mapsVersion.incrementAndGet()
		application.runInUIThread { application.osmandMap.refreshMap() }
	}

	private fun isEnabled(): Boolean {
		val settings = application.settings
		return settings.SHOW_CHARGING_POINTS.get() && BikeHelper.isBatteryMode(settings.applicationMode)
	}

	private fun showsCars(zoom: Int): Boolean =
		zoom >= minZoom(Kind.CAR) && application.settings.SHOW_CAR_CHARGING_POINTS.get()

	private fun searchPoints(bounds: QuadRect, withCars: Boolean, cancelled: () -> Boolean): Points {
		val version = mapsVersion.get()
		val points = mutableListOf<Point>()
		// A search with a zoom leaves out points that are close to each other
		val anyZoom = -1
		application.resourceManager.amenitySearcher.searchAmenities(CHARGING_STATIONS, null,
			bounds.top, bounds.left, bounds.bottom, bounds.right, anyZoom, false, null,
			object : ResultMatcher<Amenity> {
				override fun publish(amenity: Amenity): Boolean {
					val info = ChargingPoints.resolve { amenity.getAdditionalInfo(it) != null }
					return info != null && (withCars || info.kind == Kind.BIKE)
				}

				override fun isCancelled() = cancelled()
			}).mapNotNullTo(points) { amenity ->
				ChargingPoints.resolve { amenity.getAdditionalInfo(it) != null }?.let { Point(amenity, it) }
			}
		// Bike points last: on top of those for cars
		points.sortByDescending { it.info.kind }
		return Points(points, withCars, version)
	}

	override fun onPrepareBufferImage(canvas: Canvas, tileBox: RotatedTileBox, settings: DrawSettings) {
		super.onPrepareBufferImage(canvas, tileBox, settings)
		val zoom = tileBox.zoom
		if (zoom < minZoom(Kind.BIKE) || !isEnabled()) {
			visiblePoints = emptyList()
			clearMarkers()
			return
		}
		val withCars = showsCars(zoom)
		val found = data.results
		if (found != null && ((withCars && !found.withCars) || found.mapsVersion != mapsVersion.get())) {
			data.clearCache()
		}
		data.queryNewData(tileBox)
		val points = data.results ?: return
		visiblePoints = if (withCars) points.list else points.list.filter { it.info.kind == Kind.BIKE }

		val textScale = textScale
		if (imagesTextScale != textScale) {
			images.clear()
			imagesTextScale = textScale
		}
		if (mapRenderer == null) {
			for (point in visiblePoints) {
				val location = point.amenity.location
				val image = getImage(point.info, zoom) ?: continue
				val x = tileBox.getPixXFromLatLon(location.latitude, location.longitude)
				val y = tileBox.getPixYFromLatLon(location.latitude, location.longitude)
				canvas.drawBitmap(image, x - image.width / 2f, y - image.height / 2f, null)
			}
		} else if (mapRendererChanged || mapActivityInvalidated || points !== drawnPoints
			|| withCars != drawnCars || zoom != drawnZoom || textScale != drawnTextScale
		) {
			clearMarkers()
			drawMarkers(zoom)
			drawnPoints = points
			drawnCars = withCars
			drawnZoom = zoom
			drawnTextScale = textScale
			mapRendererChanged = false
			mapActivityInvalidated = false
		}
	}

	private fun drawMarkers(zoom: Int) {
		val collection = MapMarkersCollection()
		// Not pointsOrder: in Kotlin that is the protected field, which is 0, so below everything else
		val order = getPointsOrder()
		val skImages = mutableMapOf<Bitmap, SingleSkImage>()
		for (point in visiblePoints) {
			val location = point.amenity.location
			val image = getImage(point.info, zoom) ?: continue
			MapMarkerBuilder()
				.setPosition(NativeUtilities.getPoint31FromLatLon(location.latitude, location.longitude))
				.setIsHidden(false)
				.setBaseOrder(order)
				.setPinIcon(skImages.getOrPut(image) { NativeUtilities.createSkImageFromBitmap(image) })
				.setPinIconVerticalAlignment(MapMarker.PinIconVerticalAlignment.CenterVertical)
				.setPinIconHorisontalAlignment(MapMarker.PinIconHorisontalAlignment.CenterHorizontal)
				.buildAndAddToCollection(collection)
		}
		mapRenderer?.addSymbolsProvider(collection)
		mapMarkersCollection = collection
		refreshMapAfterSymbolsUpdate()
	}

	private fun clearMarkers() {
		if (mapRenderer != null && mapMarkersCollection != null) {
			clearMapMarkersCollections()
			refreshMapAfterSymbolsUpdate()
		}
		drawnPoints = null
	}

	/**
	 * The map engine updates symbols at most once per interval. A change in between waits for a later frame, which doesn't
	 * come by itself while the map stands still.
	 */
	private fun refreshMapAfterSymbolsUpdate() {
		application.runInUIThread({ view.refreshMap() }, SYMBOLS_UPDATE_INTERVAL + 100L)
	}

	override fun cleanupResources() {
		super.cleanupResources()
		drawnPoints = null
	}

	/** A dot when zoomed out, so that points don't cover each other, and a round icon from closer by. */
	private fun getImage(info: ChargingPoint, zoom: Int): Bitmap? {
		val key = ImageKey(info, zoom < iconZoom(info.kind))
		images[key]?.let { return it }
		val color = ContextCompat.getColor(context, if (info.free) R.color.charging_point_free else R.color.charging_point)
		val iconId = when (info.kind) {
			Kind.BIKE -> R.drawable.ic_action_electric_bike
			Kind.CAR -> R.drawable.mx_charging_station
		}
		val drawable = PointImageUtils.getOrCreate(context, color, true, iconId)
		val image = if (key.small) drawable.getSmallMergedBitmap(imagesTextScale)
			else drawable.getBigMergedBitmap(imagesTextScale, false)
		return image?.also { images[key] = it }
	}

	override fun onDraw(canvas: Canvas, tileBox: RotatedTileBox, settings: DrawSettings) {
	}

	override fun drawInScreenPixels(): Boolean = true

	override fun collectObjectsFromPoint(result: MapSelectionResult, rules: MapSelectionRules) {
		val points = visiblePoints
		if (points.isEmpty()) {
			return
		}
		val tileBox = result.tileBox
		val touch = result.point
		val radius = getScaledTouchRadius(application, poiMapLayer.getRadiusPoi(tileBox)) * TOUCH_RADIUS_MULTIPLIER
		val mapRenderer = mapRenderer
		val touchArea = if (mapRenderer != null) {
			NativeUtilities.getPolygon31FromPixelAndRadius(mapRenderer, touch, radius) ?: return
		} else {
			null
		}
		for (point in points) {
			val location = point.amenity.location
			val touched = if (touchArea != null) NativeUtilities.isPointInsidePolygon(location, touchArea)
				else tileBox.isLatLonNearPixel(location, touch.x, touch.y, radius)
			if (touched) {
				result.collect(point.amenity, poiMapLayer)
			}
		}
	}

	override fun getObjectLocation(o: Any?): LatLon? = poiMapLayer.getObjectLocation(o)

	override fun getObjectName(o: Any?): PointDescription? = poiMapLayer.getObjectName(o)

	companion object {
		private val CHARGING_STATIONS = object : SearchPoiTypeFilter {
			override fun accept(type: PoiCategory?, subcategory: String?) = subcategory == ChargingPoints.POI_SUBTYPE
			override fun isEmpty() = false
		}

		// There are far more points for cars, so those appear later
		private fun minZoom(kind: Kind) = if (kind == Kind.BIKE) 11 else 13

		private fun iconZoom(kind: Kind) = if (kind == Kind.BIKE) 14 else 15
	}
}
