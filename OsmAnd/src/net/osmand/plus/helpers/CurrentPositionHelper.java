package net.osmand.plus.helpers;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.collection.LongSparseArray;

import net.osmand.CallbackWithObject;
import net.osmand.Location;
import net.osmand.PlatformUtil;
import net.osmand.ResultMatcher;
import net.osmand.binary.BinaryMapIndexReader;
import net.osmand.binary.BinaryMapRouteReaderAdapter.RouteRegion;
import net.osmand.binary.BinaryMapRouteReaderAdapter.RouteSubregion;
import net.osmand.binary.GeocodingUtilities;
import net.osmand.binary.GeocodingUtilities.GeocodingResult;
import net.osmand.binary.ObfConstants;
import net.osmand.binary.RouteDataObject;
import net.osmand.data.QuadRect;
import net.osmand.plus.OsmandApplication;
import net.osmand.plus.resources.BinaryMapReaderResource;
import net.osmand.plus.resources.ResourceManager.BinaryMapReaderResourceType;
import net.osmand.plus.settings.backend.ApplicationMode;
import net.osmand.router.RoutePlannerFrontEnd;
import net.osmand.router.RoutingConfiguration;
import net.osmand.router.RoutingConfiguration.RoutingMemoryLimits;
import net.osmand.router.RoutingContext;
import net.osmand.shared.routing.GeneralRouterProfile;
import net.osmand.util.MapUtils;

import org.apache.commons.logging.Log;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class CurrentPositionHelper {
	
	private RouteDataObject lastFound;
	private Location lastAskedLocation;
	private RoutingContext ctx;
	private RoutingContext defCtx;
	private final OsmandApplication app;
	private ApplicationMode am;
	private List<BinaryMapReaderResource> usedReaders = new ArrayList<>();
	private static final Log log = PlatformUtil.getLog(CurrentPositionHelper.class);

	private final ExecutorService singleThreadExecutor = Executors.newSingleThreadExecutor();
	private final LongSparseArray<AtomicInteger> requestNumbersMap = new LongSparseArray<>();

	public CurrentPositionHelper(OsmandApplication app) {
		this.app = app;
	}

	public boolean getRouteSegment(Location loc,
								   @Nullable ApplicationMode appMode,
								   boolean cancelPreviousSearch,
								   ResultMatcher<RouteDataObject> result) {
		return scheduleRouteSegmentFind(loc, false, true, cancelPreviousSearch, null, result, appMode);
	}

	public boolean getGeocodingResult(Location loc, ResultMatcher<GeocodingResult> result) {
		return scheduleRouteSegmentFind(loc, false, false, true, result, null, null);
	}
	
	public RouteDataObject getLastKnownRouteSegment(Location loc) {
		Location last = lastAskedLocation;
		RouteDataObject r = lastFound;
		if (loc == null || loc.getAccuracy() > 50) {
			return null;
		}
		if(last != null && last.distanceTo(loc) < 10) {
			return r;
		}
		if (r == null) {
			scheduleRouteSegmentFind(loc, true, false, true, null, null, null);
			return null;
		}
		double d = getOrthogonalDistance(r, loc);
		if (d > 15) {
			scheduleRouteSegmentFind(loc, true, false, true, null, null, null);
		}
		if (d < 70) {
			return r;
		}
		return null;
	}

	/**
	 * Finds all roads and paths around a location, in any order.
	 *
	 * @param callback runs in the background
	 */
	public void findNearbyRoads(@NonNull Location loc, @NonNull ApplicationMode appMode, int radiusMeters,
	                            @NonNull CallbackWithObject<List<RouteDataObject>> callback) {
		singleThreadExecutor.submit(() -> {
			List<RouteDataObject> roads = new ArrayList<>();
			try {
				collectNearbyRoads(loc.getLatitude(), loc.getLongitude(), appMode, radiusMeters, roads);
			} catch (Exception e) {
				log.error("Failed to find nearby roads", e);
			}
			callback.processResult(roads);
		});
	}

	/**
	 * Names of all maps that have a road, e.g. "Belgium_flanders_europe". The other methods return a road that is in
	 * several maps only once, from one of them. Reads the maps, so call it in the background.
	 */
	@NonNull
	public synchronized Set<String> getMapNames(@NonNull RouteDataObject road) {
		Set<String> names = new HashSet<>();
		names.add(road.region.getName());
		if (ctx != null) {
			long osmId = ObfConstants.getOsmObjectId(road);
			QuadRect box = getBox31(road);
			for (BinaryMapIndexReader reader : ctx.map.keySet()) {
				for (RouteRegion region : reader.getRoutingIndexes()) {
					if (!names.contains(region.getName()) && containsRoad(reader, region, osmId, box)) {
						names.add(region.getName());
					}
				}
			}
		}
		return names;
	}

	///////////////////////// PRIVATE IMPLEMENTATION //////////////////////////

	private static boolean containsRoad(@NonNull BinaryMapIndexReader reader, @NonNull RouteRegion region, long osmId,
	                                    @NonNull QuadRect box31) {
		boolean[] found = {false};
		try {
			List<RouteSubregion> parts = reader.searchRouteIndexTree(BinaryMapIndexReader.buildSearchRouteRequest(
					(int) box31.left, (int) box31.right, (int) box31.top, (int) box31.bottom, null), region.getSubregions());
			reader.loadRouteIndexData(parts, new ResultMatcher<RouteDataObject>() {
				@Override
				public boolean publish(RouteDataObject object) {
					found[0] |= ObfConstants.getOsmObjectId(object) == osmId;
					return false;
				}

				@Override
				public boolean isCancelled() {
					return found[0];
				}
			});
		} catch (IOException e) {
			log.error("Failed to look for a road in " + region.getName(), e);
		}
		return found[0];
	}

	private long getRequestNumberKey(boolean storeFound, boolean allowEmptyNames) {
		return (storeFound ? 0x2 : 0x0) | (allowEmptyNames ? 0x1 : 0x0);
	}

	private boolean scheduleRouteSegmentFind(Location loc,
	                                         boolean storeFound,
	                                         boolean allowEmptyNames,
	                                         boolean cancelPreviousSearch,
	                                         @Nullable ResultMatcher<GeocodingResult> geoCoding,
	                                         @Nullable ResultMatcher<RouteDataObject> result,
	                                         @Nullable ApplicationMode appMode) {
		boolean res = false;
		if (loc != null) {
			long requestKey = getRequestNumberKey(storeFound, allowEmptyNames);
			AtomicInteger requestNumber = requestNumbersMap.get(requestKey);
			if (requestNumber == null) {
				requestNumber = new AtomicInteger();
				requestNumbersMap.put(requestKey, requestNumber);
			}
			int request = requestNumber.incrementAndGet();
			AtomicInteger finalRequestNumber = requestNumber;
			singleThreadExecutor.submit(() -> processGeocoding(loc, geoCoding, storeFound,
					allowEmptyNames, result, appMode, request, finalRequestNumber, cancelPreviousSearch));
			res = true;
		}
		return res;
	}
	
	private void initCtx(OsmandApplication app, List<BinaryMapReaderResource> checkReaders,
						 @NonNull ApplicationMode appMode) {
		am = appMode;
		String p ;
		if (am.isDerivedRoutingFrom(ApplicationMode.BICYCLE) || am.getParent() == ApplicationMode.SPEED_PEDELEC) {
			p = GeneralRouterProfile.BICYCLE.name().toLowerCase();
		} else if (am.isDerivedRoutingFrom(ApplicationMode.PEDESTRIAN)) {
			p = GeneralRouterProfile.PEDESTRIAN.name().toLowerCase();
		} else if (am.isDerivedRoutingFrom(ApplicationMode.CAR)) {
			p = GeneralRouterProfile.CAR.name().toLowerCase();
		} else {
			p = "geocoding";
		}
		
		BinaryMapIndexReader[] rs = new BinaryMapIndexReader[checkReaders.size()];
		if (rs.length > 0) {
			int i = 0;
			for (BinaryMapReaderResource rep : checkReaders) {
				rs[i++] = rep.getReader(BinaryMapReaderResourceType.STREET_LOOKUP);
			}
			RoutingMemoryLimits memoryLimits = new RoutingMemoryLimits(10, 10);
			RoutingConfiguration cfg = app.getRoutingConfigForMode(am).build(p, memoryLimits,
					new HashMap<String, String>());
			cfg.routeCalculationTime = System.currentTimeMillis();
			ctx = new RoutePlannerFrontEnd().buildRoutingContext(cfg, null, rs);
			RoutingConfiguration defCfg = app.getDefaultRoutingConfig().build("geocoding", memoryLimits,
					new HashMap<String, String>());
			defCtx = new RoutePlannerFrontEnd().buildRoutingContext(defCfg, null, rs);
		} else {
			ctx = null;
			defCtx = null;
		}
		usedReaders = checkReaders;
	}

	// single synchronized method
	private synchronized void processGeocoding(@NonNull Location loc,
											   @Nullable ResultMatcher<GeocodingResult> geoCoding,
											   boolean storeFound,
											   boolean allowEmptyNames,
											   @Nullable ResultMatcher<RouteDataObject> result,
											   @Nullable ApplicationMode appMode,
											   int request,
											   @NonNull AtomicInteger requestNumber,
											   boolean cancelPreviousSearch) {

		if (cancelPreviousSearch && request != requestNumber.get()) {
			if (geoCoding != null) {
				app.runInUIThread(() -> geoCoding.publish(null));
			} else if (result != null) {
				app.runInUIThread(() -> result.publish(null));
			}
			return;
		}

		List<GeocodingResult> gr = runUpdateInThread(loc.getLatitude(), loc.getLongitude(),
				geoCoding != null, allowEmptyNames, appMode);
		if (storeFound) {
			lastAskedLocation = loc;
			lastFound = gr == null || gr.isEmpty() ? null : gr.get(0).point.getRoad();
		} else if (geoCoding != null) {
			try {
				justifyResult(gr, geoCoding);
			} catch (Exception e) {
				app.runInUIThread(() -> geoCoding.publish(null));
			}
		} else if (result != null) {
			app.runInUIThread(() -> result.publish(gr == null || gr.isEmpty() ? null : gr.get(0).point.getRoad()));
		}
	}

	@Nullable
	private List<GeocodingResult> runUpdateInThread(double lat, double lon,
													boolean geocoding,
													boolean allowEmptyNames,
													@Nullable ApplicationMode appMode) {

		if (!updateCtx(lat, lon, geocoding, appMode)) {
			return null;
		}
		try {
			return new GeocodingUtilities().reverseGeocodingSearch(geocoding ? defCtx : ctx, lat, lon, allowEmptyNames);
		} catch (Exception e) {
			log.error("Exception happened during runUpdateInThread", e);
			return null;
		}
	}

	/** Makes the contexts fit the place and the profile. Returns whether there is a map. */
	private boolean updateCtx(double lat, double lon, boolean geocoding, @Nullable ApplicationMode appMode) {
		List<BinaryMapReaderResource> checkReaders = checkReaders(lat, lon, usedReaders, geocoding);
		if (appMode == null) {
			appMode = app.getSettings().getApplicationMode();
		}
		if (ctx == null || am != appMode || checkReaders != usedReaders) {
			initCtx(app, checkReaders, appMode);
		}
		return ctx != null;
	}

	private synchronized void collectNearbyRoads(double lat, double lon, @NonNull ApplicationMode appMode,
	                                             int radiusMeters, @NonNull List<RouteDataObject> roads) {
		if (!updateCtx(lat, lon, false, appMode)) {
			return;
		}
		int x31 = MapUtils.get31TileNumberX(lon);
		int y31 = MapUtils.get31TileNumberY(lat);
		int radius31 = (int) (radiusMeters / MapUtils.getTileDistanceWidth(lat, 31));
		Set<Long> ids = new HashSet<>();
		// A bicycle profile leaves out roads that are closed to bikes because they have a cycle path (use_sidepath),
		// the default one leaves out the cycle paths
		for (RoutingContext context : new RoutingContext[] {ctx, defCtx}) {
			List<RouteDataObject> loaded = new ArrayList<>();
			context.loadTileData(x31, y31, 17, loaded, true);
			for (RouteDataObject road : loaded) {
				if (isInReach(road, x31, y31, radius31) && ids.add(road.getId())) {
					roads.add(road);
				}
			}
		}
	}

	/** Whether the rectangle around a road comes this near. */
	private static boolean isInReach(@NonNull RouteDataObject road, int x31, int y31, int radius31) {
		QuadRect box = getBox31(road);
		return box.left - radius31 <= x31 && box.right + radius31 >= x31
				&& box.top - radius31 <= y31 && box.bottom + radius31 >= y31;
	}

	/** The rectangle around a road, in tile numbers of zoom 31. */
	@NonNull
	private static QuadRect getBox31(@NonNull RouteDataObject road) {
		int x31 = road.getPoint31XTile(0);
		int y31 = road.getPoint31YTile(0);
		QuadRect box = new QuadRect(x31, y31, x31, y31);
		for (int i = 1; i < road.getPointsLength(); i++) {
			box.left = Math.min(box.left, road.getPoint31XTile(i));
			box.right = Math.max(box.right, road.getPoint31XTile(i));
			box.top = Math.min(box.top, road.getPoint31YTile(i));
			box.bottom = Math.max(box.bottom, road.getPoint31YTile(i));
		}
		return box;
	}

	private List<BinaryMapReaderResource> checkReaders(double lat, double lon,
			List<BinaryMapReaderResource> ur, boolean requireAddressData) {
		List<BinaryMapReaderResource> res = ur;
		for(BinaryMapReaderResource t : ur ) {
			if(t.isClosed()) {
				res = new ArrayList<>();
				break;
			}
		}
		int y31 = MapUtils.get31TileNumberY(lat);
		int x31 = MapUtils.get31TileNumberX(lon);
		for(BinaryMapReaderResource r : app.getResourceManager().getFileReaders()) {
			if (!r.isClosed()) {
				BinaryMapIndexReader shallowReader = r.getShallowReader();
				if (shallowReader != null && shallowReader.containsRouteData(x31, y31, x31, y31, 15)
						&& (!requireAddressData || shallowReader.containsAddressData())) {
					if (!res.contains(r)) {
						res = new ArrayList<>(res);
						res.add(r);
					}
				}
			}
		}
		return res;
	}

	private void justifyResult(List<GeocodingResult> res, ResultMatcher<GeocodingResult> result) {
		List<GeocodingResult> complete = new ArrayList<>();
		double minBuildingDistance = 0;
		if (res != null) {
			List<BinaryMapIndexReader> readers = new ArrayList<>();
			GeocodingUtilities utilities = new GeocodingUtilities();
			for (GeocodingResult r : res) {
				BinaryMapIndexReader foundRepo = null;
				List<BinaryMapReaderResource> rts  = usedReaders;
				for (BinaryMapReaderResource rt : rts) {
					if(rt.isClosed()) {
						continue;
					}
					BinaryMapIndexReader reader = rt.getReader(BinaryMapReaderResourceType.STREET_LOOKUP);
					if (reader != null) {
						for (RouteRegion rb : reader.getRoutingIndexes()) {
							if (r.regionFP == rb.getFilePointer() && r.regionLen == rb.getLength()) {
								foundRepo = reader;
								break;
							}
						}
					}
				}
				if (result.isCancelled()) {
					break;
				} else if (foundRepo != null) {
					readers.add(foundRepo);
					List<GeocodingResult> justified = null;
					try {
						justified = utilities.justifyReverseGeocodingSearch(r, foundRepo,
								minBuildingDistance, result);
					} catch (IOException e) {
						log.error("Exception happened during reverse geocoding", e);
					}
					if (justified != null && !justified.isEmpty()) {
						double md = justified.get(0).getDistance();
						if (minBuildingDistance == 0) {
							minBuildingDistance = md;
						} else {
							minBuildingDistance = Math.min(md, minBuildingDistance);
						}
						complete.addAll(justified);
					}
				} else {
					complete.add(r);
				}
			}
			utilities.filterDuplicateRegionResults(complete);
			try {
				utilities.sortGeocodingResults(readers, complete);
			} catch (IOException e) {
				log.error("Exception happened during sorting for reverse geocoding", e);
			}
		}

		if (result.isCancelled()) {
			app.runInUIThread(() -> result.publish(null));
			return;
		}
		GeocodingResult rts = complete.size() > 0 ? complete.get(0) : new GeocodingResult();
		app.runInUIThread(() -> result.publish(rts));
	}

	public static double getOrthogonalDistance(RouteDataObject r, Location loc){
		double d = 1000;
		if (r.getPointsLength() > 0) {
			double pLt = MapUtils.get31LatitudeY(r.getPoint31YTile(0));
			double pLn = MapUtils.get31LongitudeX(r.getPoint31XTile(0));
			for (int i = 1; i < r.getPointsLength(); i++) {
				double lt = MapUtils.get31LatitudeY(r.getPoint31YTile(i));
				double ln = MapUtils.get31LongitudeX(r.getPoint31XTile(i));
				double od = MapUtils.getOrthogonalDistance(loc.getLatitude(), loc.getLongitude(), pLt, pLn, lt, ln);
				if (od < d) {
					d = od;
				}
				pLt = lt;
				pLn = ln;
			}
		}
		return d;
	}
}
