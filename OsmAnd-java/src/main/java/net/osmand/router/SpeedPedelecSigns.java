package net.osmand.router;

import net.osmand.binary.BinaryMapRouteReaderAdapter.RouteTypeRule;
import net.osmand.binary.RouteDataObject;
import net.osmand.data.QuadPointDouble;
import net.osmand.util.MapUtils;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Which road signs tell the rider of a speed pedelec where to ride and how fast: whether they may, must or may not use
 * the cycle path, and the speed limit.
 * <p>
 * Each {@link Country} has the rules of its own highway code. Elsewhere there is no sign for the cycle path, and only
 * the speed limit of the road itself: a wrong sign is worse than none. For the same reason there is no sign where the
 * map doesn't tell which rule goes. OsmAnd's maps don't store speed_pedelec=* or traffic_sign=*, so that comes from
 * separate data, with the official signs of Flanders ({@link WayData}).
 */
public final class SpeedPedelecSigns {

	/** What OpenStreetMap or a panel below the sign says about speed pedelecs on a way. */
	public enum Access {
		YES,
		/** On a road in Belgium: ride on the cycle path instead */
		NO,
		/** A cycle path that speed pedelecs have to use, unlike others there */
		MUST,
		/** A road where the cycle path that is part of it (not a way of its own) is closed to speed pedelecs */
		TRACK_NO
	}

	public interface WayData {
		/** Null when nothing is said about speed pedelecs on this way, or when that isn't known. */
		Access getAccess(RouteDataObject way);

		/** The sign that a cycle path in Belgium has, null when that isn't known. */
		PathType getPathType(RouteDataObject path);

		/** Whether a road is a cycle street that the maps don't have as one. */
		boolean isCycleStreet(RouteDataObject road);

		/** Whether official data has a limit above 50 km/h for a road where the maps have 50 or less. */
		boolean isLimitUnsure(RouteDataObject road);
	}

	/**
	 * Countries whose rules for speed pedelecs are known here, each from the text of its law in December 2026. Don't
	 * add one without that. Luxembourg is left out on purpose: its law doesn't say what a speed pedelec is.
	 */
	public enum Country {
		/**
		 * Highway code art. 9.1.2 (D7 and D9: as you like up to 50 km/h, compulsory above), 11.1 (30 km/h on D9 and
		 * D10), 22bis (20 km/h in living streets) and 22novies (cycle streets). moped=* is about other vehicles.
		 */
		BELGIUM("belgium", 30, 20),
		/**
		 * RVV 1990 art. 1 (a speed pedelec is a "bromfiets"), 6 (these must use a path with G12a, and otherwise the
		 * road), 20 and 21 (30 or 40 km/h on that path) and 45 (15 km/h in an "erf"). It doesn't have cycle streets.
		 */
		NETHERLANDS("netherlands", 0, 15),
		/**
		 * StVG § 1 (a motor vehicle), StVO § 2 (cycle paths are for bicycles, and mofas and e-bikes up to 25 km/h) and
		 * sign 244.1 (cycle streets are closed to motor vehicles unless a panel allows them, 30 km/h).
		 */
		GERMANY("germany", 30, 0),
		/** StVO § 8 and 69 (mopeds only on the roadway) and 67 (cycle streets as in Germany). */
		AUSTRIA("austria", 30, 0),
		/**
		 * VRV art. 42 (the rules for cyclists), SVG art. 46 and SSV art. 33 (cycle paths and lanes are compulsory), 64a
		 * (panels that change that) and 22b (20 km/h in a "Begegnungszone").
		 */
		SWITZERLAND("switzerland", 0, 20),
		/**
		 * BEK 878/2018 § 3 (the rules for cyclists), færdselsloven § 14 (compulsory cycle paths) and BEK 425/2023: E47
		 * (cycle streets, below 30 km/h) and E51 (living streets, below 15 km/h).
		 */
		DENMARK("denmark", 30, 15),
		/**
		 * Code de la route R110-2 (cycle paths and lanes are only for cycles; 20 km/h in a "zone de rencontre"), R311-1
		 * (a "cyclomoteur") and R431-9 (local exceptions for these).
		 */
		FRANCE("france", 0, 20),
		/** Trafikkreglene § 4: nobody but cyclists on cycle paths and lanes, and bicycles go up to 25 km/h. */
		NORWAY("norway", 0, 0),
		/**
		 * Lag 2001:559 § 2 (a "moped klass I"), trafikförordningen 3:6 (cycle paths are for bicycles and mopeds "klass
		 * II") and 8:1a (30 km/h in cycle streets).
		 */
		SWEDEN("sweden", 30, 0);

		/** What the names of its maps start with */
		private final String mapPrefix;
		/** Speed limit in km/h in a cycle street, 0 if the law has no cycle streets */
		private final float cycleStreetKmh;
		/** Speed limit in km/h in a living street, 0 if the law only says "walking pace" */
		private final float livingStreetKmh;

		Country(String name, float cycleStreetKmh, float livingStreetKmh) {
			this.mapPrefix = name + "_";
			this.cycleStreetKmh = cycleStreetKmh;
			this.livingStreetKmh = livingStreetKmh;
		}

		/**
		 * The country of a road, null if it isn't one of these or if that isn't certain. Maps reach a bit over the
		 * border, about a kilometer at most places, so a road near it can be in the maps of two countries.
		 *
		 * @param mapNames names of all maps that have the road, e.g. "Belgium_flanders_europe"
		 */
		public static Country ofMaps(Collection<String> mapNames) {
			Country found = null;
			for (String mapName : mapNames) {
				Country country = ofMap(mapName);
				if (country == null || (found != null && found != country)) {
					return null;
				}
				found = country;
			}
			return found;
		}

		private static Country ofMap(String mapName) {
			for (Country country : values()) {
				if (mapName != null && mapName.toLowerCase(Locale.ROOT).startsWith(country.mapPrefix)) {
					return country;
				}
			}
			return null;
		}
	}

	/** What the rules say about the cycle path here. */
	public enum PathSign {
		/** No cycle path, or it isn't known what goes for it */
		NONE,
		CYCLE_STREET,
		/** Open to speed pedelecs, but it isn't known whether they may use a road instead */
		OPEN,
		/** The cycle path or the road along it, as you like */
		OPTIONAL,
		COMPULSORY,
		FORBIDDEN
	}

	/** Which sign the cycle path has. */
	public enum PathType {
		/** Only for bicycles */
		CYCLE,
		/** Next to a footway, with a line or something else between them */
		SEGREGATED,
		/** Shared with pedestrians */
		SHARED,
		/** For mopeds as well: G12a in the Netherlands */
		MOPED
	}

	public static final SpeedPedelecSigns NONE = new SpeedPedelecSigns(null, PathSign.NONE, PathType.CYCLE, 0);

	/** From here on, the bike's own maximum is the limit. */
	public static final float MAX_SPEED_KMH = 45;

	static final double MAX_DISTANCE_ALONGSIDE = 20;
	private static final double MAX_ANGLE_ALONGSIDE = Math.toRadians(30);
	private static final double MAX_ANGLE_CURRENT = Math.toRadians(45);

	private static final float COMPULSORY_ABOVE_KMH = 50;
	private static final float PATH_WITH_PEDESTRIANS_KMH = 30;
	private static final float DUTCH_PATH_BUILT_UP_KMH = 30;
	private static final float DUTCH_PATH_KMH = 40;

	private static final Set<String> ROADS = new HashSet<>(Arrays.asList("trunk", "trunk_link", "primary",
			"primary_link", "secondary", "secondary_link", "tertiary", "tertiary_link", "unclassified", "residential",
			"living_street", "road"));

	/** Null where the rules aren't known */
	public final Country country;
	public final PathSign pathSign;
	public final PathType pathType;
	/** Speed limit in m/s, 0 if it isn't known */
	public final float speedLimit;

	private SpeedPedelecSigns(Country country, PathSign pathSign, PathType pathType, float speedLimit) {
		this.country = country;
		this.pathSign = pathSign;
		this.pathType = pathType;
		this.speedLimit = speedLimit;
	}

	/** Whether the rider sees the same signs. */
	public boolean isSame(SpeedPedelecSigns other) {
		return country == other.country && pathSign == other.pathSign && pathType == other.pathType
				&& speedLimit == other.speedLimit;
	}

	/**
	 * @param country where the current way is, null if that isn't a country with known rules
	 * @param current the way the rider is on, as well as that can be known: it can also be the road when they ride on
	 *                the cycle path alongside, or the other way round
	 * @param nearby  ways around the rider, in any order; may contain the current one
	 * @param bearing direction of travel in degrees, NaN if unknown
	 * @param router  the speed_pedelec profile with its rules for Belgium, and without walking beside the bike: it
	 *                decides which paths are closed there
	 */
	public static SpeedPedelecSigns get(Country country, RouteDataObject current, List<RouteDataObject> nearby, double lat,
			double lon, float bearing, GeneralRouter router, WayData data) {
		if (current == null || current.getPointsLength() < 2) {
			return NONE;
		}
		int x = MapUtils.get31TileNumberX(lon);
		int y = MapUtils.get31TileNumberY(lat);
		Position position = new Position(current, x, y);
		boolean directionKnown = !Float.isNaN(bearing);
		boolean forward = !directionKnown || angle(position.direction, Math.toRadians(bearing)) < Math.PI / 2;
		double direction = forward ? position.direction : position.direction + Math.PI;

		boolean onPath = isCyclePath(current);
		RouteDataObject road = onPath ? findRoad(current, nearby, x, y, direction) : current;
		RouteDataObject path = onPath ? current : null;
		boolean roadHasPath = !onPath && hasCyclePath(road);
		if (!onPath && !roadHasPath && ROADS.contains(road.getHighway())) {
			path = findPath(current, nearby, x, y, direction, directionKnown);
		}
		// The road alongside a path can be drawn the other way round
		boolean roadForward = road == null || road == current ? forward
				: angle(new Position(road, x, y).direction, direction) < Math.PI / 2;
		float roadSpeed = road == null ? 0 : road.getMaximumSpeed(roadForward);

		PathSign sign = PathSign.NONE;
		PathType type = PathType.CYCLE;
		if (country != null && road != null && isCycleStreet(road, data)) {
			sign = isOpenCycleStreet(country, road) ? PathSign.CYCLE_STREET : PathSign.NONE;
		} else if (country != null && (path != null || roadHasPath)) {
			type = country == Country.BELGIUM ? getBelgianPathType(path == null ? road : path, data)
					: getPathType(country, path == null ? road : path);
			sign = country == Country.BELGIUM ? getBelgianSign(road, roadSpeed, path, type, router, data)
					: path == null ? getSignOfRoadsPath(country, road) : getSign(country, road, path, data);
		}
		boolean onThePath = onPath || (sign == PathSign.COMPULSORY && path != null);
		float limit = getSpeedLimit(country, road, roadSpeed, onThePath ? path : null, onPath, forward, sign, type, data);
		if (type == null || (country == Country.BELGIUM && type == PathType.SHARED && sign != PathSign.FORBIDDEN)) {
			type = PathType.CYCLE; // the sign of a shared path alone means that it's closed
		}
		return new SpeedPedelecSigns(country, sign, type, limit);
	}

	/**
	 * The way the rider is on without a route to tell: the nearest one that goes in their direction, so not a side
	 * street they pass. Null when there is none.
	 *
	 * @param bearing direction of travel in degrees, NaN if unknown
	 */
	public static RouteDataObject findCurrent(List<RouteDataObject> nearby, double lat, double lon, float bearing,
			GeneralRouter router) {
		int x = MapUtils.get31TileNumberX(lon);
		int y = MapUtils.get31TileNumberY(lat);
		RouteDataObject best = null;
		double bestDistance = MAX_DISTANCE_ALONGSIDE;
		for (RouteDataObject way : nearby) {
			if (way.getPointsLength() < 2) {
				continue;
			}
			Position position = new Position(way, x, y);
			if (position.distance <= bestDistance
					&& (Float.isNaN(bearing) || position.isParallel(Math.toRadians(bearing), MAX_ANGLE_CURRENT))
					&& (ROADS.contains(way.getHighway()) || isCyclePath(way) || router.acceptLine(way))) {
				best = way;
				bestDistance = position.distance;
			}
		}
		return best;
	}

	private static PathType getPathType(Country country, RouteDataObject way) {
		if (country == Country.NETHERLANDS) {
			return isOpenToMopeds(way) ? PathType.MOPED : PathType.CYCLE;
		}
		String segregated = way.getValue("segregated");
		if (segregated != null) {
			return segregated.equals("yes") ? PathType.SEGREGATED : PathType.SHARED;
		}
		return isCyclePath(way) && "designated".equals(way.getValue("foot")) ? PathType.SHARED : PathType.CYCLE;
	}

	/**
	 * Null when it isn't known. The tags don't tell D7, D9 and D10 apart: along paths with segregated=yes, or without
	 * foot=designated, at least 90% of the official signs of Flanders are D7. The others have D7 about as often as D10,
	 * which has the opposite rule. The data has the exceptions, so keep this the same as sign_by_tags() in
	 * scripts/speed-pedelec of velo-pilot/site.
	 */
	private static PathType getBelgianPathType(RouteDataObject way, WayData data) {
		PathType type = data.getPathType(way);
		if (type != null) {
			return type;
		}
		String segregated = way.getValue("segregated");
		boolean unknown = isCyclePath(way) ? "designated".equals(way.getValue("foot")) && !"yes".equals(segregated)
				: "no".equals(segregated);
		return unknown ? null : PathType.CYCLE;
	}

	/**
	 * @param path a cycle path that is a way of its own, null for the one that is part of the road
	 * @param type null if it isn't known
	 */
	private static PathSign getBelgianSign(RouteDataObject road, float roadSpeed, RouteDataObject path, PathType type,
			GeneralRouter router, WayData data) {
		Access roadAccess = road == null ? null : data.getAccess(road);
		Access pathAccess = path == null ? null : data.getAccess(path);
		if (pathAccess == Access.NO || (path == null && roadAccess == Access.TRACK_NO)) {
			return PathSign.FORBIDDEN;
		}
		boolean open = pathAccess == Access.YES || pathAccess == Access.MUST;
		if (!open && (type == PathType.SHARED || (path != null && isClosedByProfile(path, router)))) {
			return PathSign.FORBIDDEN;
		}
		if (!open && type == null) {
			return PathSign.NONE;
		}
		boolean compulsory = toKmh(roadSpeed) > COMPULSORY_ABOVE_KMH || roadAccess == Access.NO
				|| pathAccess == Access.MUST;
		if (compulsory) {
			return PathSign.COMPULSORY;
		}
		boolean optional = roadSpeed > 0 && isOpenRoad(Country.BELGIUM, road, data) && !data.isLimitUnsure(road);
		return optional ? PathSign.OPTIONAL : PathSign.OPEN;
	}

	private static boolean isClosedByProfile(RouteDataObject path, GeneralRouter router) {
		if ("no".equals(path.getValue("segregated"))) {
			// The profile closes all of these because they can have D10, so that says nothing about this one
			return "no".equals(path.getValue("bicycle")) || "private".equals(path.getValue("access"));
		}
		return !router.acceptLine(path);
	}

	/** @param road the one along the path, null if there is none */
	private static PathSign getSign(Country country, RouteDataObject road, RouteDataObject path, WayData data) {
		PathSign sign = getSignOutsideBelgium(country, path, data.getAccess(path));
		return sign == PathSign.OPTIONAL && !isOpenRoad(country, road, data) ? PathSign.OPEN : sign;
	}

	/** For a cycle path that is a way of its own. OPTIONAL if there is a road that speed pedelecs may use. */
	private static PathSign getSignOutsideBelgium(Country country, RouteDataObject path, Access access) {
		if (access == Access.NO) {
			return PathSign.FORBIDDEN;
		}
		String moped = path.getValue("moped");
		switch (country) {
			case SWITZERLAND:
				// It can be an old panel for other mopeds, or a new one that is for speed pedelecs as well
				return "no".equals(moped) ? PathSign.NONE : PathSign.COMPULSORY;
			case DENMARK:
				return PathSign.COMPULSORY;
			case NETHERLANDS:
				if (isOpenToMopeds(path)) {
					return PathSign.COMPULSORY;
				}
				break;
			case FRANCE:
				if (isOpenToMopeds(path)) {
					return PathSign.OPTIONAL;
				}
				break;
			default:
				break;
		}
		if (access == Access.MUST) {
			return PathSign.COMPULSORY;
		}
		if (access != null) {
			// In the Netherlands this can be a path with G12a, which is compulsory, unless it's closed to other mopeds
			return country == Country.NETHERLANDS && !"no".equals(moped) ? PathSign.OPEN : PathSign.OPTIONAL;
		}
		if (country == Country.SWEDEN) {
			return PathSign.FORBIDDEN; // moped=* is about "klass II", which may use most cycle paths
		}
		if (country == Country.NETHERLANDS) {
			return "no".equals(moped) ? PathSign.FORBIDDEN : PathSign.NONE; // G11 or G12a isn't known otherwise
		}
		// Panels that open a path to mopeds don't always do so for speed pedelecs
		return moped == null || moped.equals("no") ? PathSign.FORBIDDEN : PathSign.NONE;
	}

	/** For a track or lane that is part of the road, outside Belgium. */
	private static PathSign getSignOfRoadsPath(Country country, RouteDataObject road) {
		boolean track = hasTag(road, "cycleway", "track");
		switch (country) {
			case SWITZERLAND:
			case DENMARK:
				return PathSign.COMPULSORY;
			case FRANCE:
			case NORWAY:
				return PathSign.FORBIDDEN;
			case GERMANY:
			case AUSTRIA:
			case SWEDEN:
				// Some lanes are open to other vehicles, and the map doesn't tell which
				return track ? PathSign.FORBIDDEN : PathSign.NONE;
			default:
				return PathSign.NONE; // for a track in the Netherlands, G11 or G12a isn't known
		}
	}

	private static boolean isOpenCycleStreet(Country country, RouteDataObject road) {
		if (country == Country.GERMANY || country == Country.AUSTRIA) {
			for (String tag : new String[] {"moped", "motor_vehicle", "vehicle"}) {
				String value = road.getValue(tag);
				if (value != null) {
					return value.equals("yes") || value.equals("designated") || value.equals("permissive");
				}
			}
			return false;
		}
		// There is no drawing of the Swedish sign that we can use
		return country.cycleStreetKmh > 0 && country != Country.SWEDEN;
	}

	/**
	 * Whether speed pedelecs certainly may ride on this road. bicycle=no doesn't matter: maps also have that for
	 * bicycle=use_sidepath, and where paths can be optional a speed pedelec is a moped, so C11 and the like aren't
	 * about it.
	 */
	private static boolean isOpenRoad(Country country, RouteDataObject road, WayData data) {
		if (road == null || data.getAccess(road) == Access.NO || "yes".equals(road.getValue("motorroad"))) {
			return false;
		}
		// In Belgium moped=* is about other vehicles
		List<String> tags = country == Country.BELGIUM ? Arrays.asList("access", "vehicle", "motor_vehicle")
				: Arrays.asList("access", "vehicle", "motor_vehicle", "moped");
		for (String tag : tags) {
			String value = road.getValue(tag);
			if (value != null && !value.equals("yes") && !value.equals("designated") && !value.equals("permissive")) {
				return false;
			}
		}
		return true;
	}

	private static boolean isOpenToMopeds(RouteDataObject way) {
		String moped = way.getValue("moped");
		return "yes".equals(moped) || "designated".equals(moped);
	}

	/**
	 * @param path   the cycle path the rider is on or has to use, null if they can be on the road
	 * @param onPath whether they are on it, so that its direction is known
	 */
	private static float getSpeedLimit(Country country, RouteDataObject road, float roadSpeed, RouteDataObject path,
			boolean onPath, boolean forward, PathSign sign, PathType type, WayData data) {
		float limit = roadSpeed;
		if (path != null) {
			float pathSpeed = onPath ? path.getMaximumSpeed(forward) : 0;
			if (pathSpeed > 0) {
				limit = pathSpeed;
			}
			if (country == Country.NETHERLANDS) {
				limit = getDutchPathLimit(roadSpeed, pathSpeed);
			}
		}
		if (country == null) {
			return limit;
		}
		if (country == Country.BELGIUM) {
			boolean withPedestrians = type == PathType.SEGREGATED || type == PathType.SHARED;
			if (withPedestrians && (onPath || sign == PathSign.COMPULSORY)) {
				limit = atMost(limit, PATH_WITH_PEDESTRIANS_KMH);
			}
		}
		if (road != null && isCycleStreet(road, data) && country.cycleStreetKmh > 0) {
			limit = atMost(limit, country.cycleStreetKmh);
		}
		if (road != null && "living_street".equals(road.getHighway()) && country.livingStreetKmh > 0) {
			limit = atMost(limit, country.livingStreetKmh);
		}
		return limit;
	}

	/**
	 * 30 km/h in built-up areas and 40 km/h elsewhere. The map doesn't have built-up areas, but the limit of the road
	 * nearly always tells: at most 50 inside and 60, 80 or more outside. 70 can be both.
	 */
	private static float getDutchPathLimit(float roadSpeed, float pathSpeed) {
		if (pathSpeed > 0) {
			return atMost(pathSpeed, DUTCH_PATH_KMH);
		}
		float roadKmh = toKmh(roadSpeed);
		if (roadKmh == 0 || roadKmh == 70) {
			return 0;
		}
		return atMost(roadSpeed, roadKmh <= 50 ? DUTCH_PATH_BUILT_UP_KMH : DUTCH_PATH_KMH);
	}

	private static float atMost(float limit, float kmh) {
		return limit > 0 ? Math.min(limit, kmh / 3.6f) : kmh / 3.6f;
	}

	private static float toKmh(float metersPerSecond) {
		return Math.round(metersPerSecond * 3.6f);
	}

	private static boolean isCycleStreet(RouteDataObject road, WayData data) {
		return "yes".equals(road.getValue("cyclestreet")) || "yes".equals(road.getValue("bicycle_road"))
				|| data.isCycleStreet(road);
	}

	/**
	 * Whether the road has a cycle path that is part of it: a track or a marked lane, but not a "suggestion" lane or
	 * one that is only there for riding against one-way traffic.
	 */
	private static boolean hasCyclePath(RouteDataObject road) {
		return ROADS.contains(road.getHighway()) && (hasTag(road, "cycleway", "track") || hasTag(road, "cycleway", "lane"));
	}

	/** A cycle path that is a way of its own: not a road or towpath that is only closed to vehicles. */
	private static boolean isCyclePath(RouteDataObject way) {
		String highway = way.getHighway();
		boolean cycleway = "cycleway".equals(highway);
		// Maps have a path with foot=designated as a footway
		boolean designated = ("path".equals(highway) || "footway".equals(highway))
				&& "designated".equals(way.getValue("bicycle"));
		if (!cycleway && !designated) {
			return false;
		}
		if (hasTag(way, "cycleway", "crossing") || hasTag(way, "footway", "crossing")) {
			return false;
		}
		// On a cycle path motor_vehicle=no only repeats what the sign says
		return !isClosed(way, "access") && !isClosed(way, "vehicle") && (cycleway || !isClosed(way, "motor_vehicle"));
	}

	private static boolean isClosed(RouteDataObject way, String tag) {
		String value = way.getValue(tag);
		return value != null && (value.equals("no") || value.contains("agricultural") || value.contains("forestry"));
	}

	/** Unlike getValue() this also finds the second of two values, when the paths on both sides of a road differ. */
	private static boolean hasTag(RouteDataObject way, String tag, String value) {
		for (int type : way.getTypes()) {
			RouteTypeRule rule = way.region.quickGetEncodingRule(type);
			if (tag.equals(rule.getTag()) && value.equals(rule.getValue())) {
				return true;
			}
		}
		return false;
	}

	/** The nearest cycle path along the road, the one on the right first. */
	private static RouteDataObject findPath(RouteDataObject current, List<RouteDataObject> nearby, int x, int y,
			double direction, boolean directionKnown) {
		RouteDataObject best = null;
		boolean bestOnRight = false;
		double bestDistance = 0;
		Position road = new Position(current, x, y);
		for (RouteDataObject way : nearby) {
			if (way.getPointsLength() < 2 || !isCyclePath(way)) {
				continue;
			}
			// Measured from the road, so that GPS errors across the road don't put a path on the wrong side
			Position position = new Position(way, (int) road.x, (int) road.y);
			if (!position.isAlongside(direction) || (directionKnown && isAgainstOneway(way, position, direction))) {
				continue;
			}
			boolean onRight = directionKnown && position.isRightOf(road, direction);
			if (best == null || (onRight && !bestOnRight)
					|| (onRight == bestOnRight && position.distance < bestDistance)) {
				best = way;
				bestOnRight = onRight;
				bestDistance = position.distance;
			}
		}
		return best;
	}

	/** The nearest road along a cycle path. */
	private static RouteDataObject findRoad(RouteDataObject path, List<RouteDataObject> nearby, int x, int y,
			double direction) {
		RouteDataObject best = null;
		double bestDistance = 0;
		Position from = new Position(path, x, y);
		for (RouteDataObject way : nearby) {
			if (way.getPointsLength() < 2 || !ROADS.contains(way.getHighway())) {
				continue;
			}
			Position position = new Position(way, (int) from.x, (int) from.y);
			if (position.isAlongside(direction) && (best == null || position.distance < bestDistance)) {
				best = way;
				bestDistance = position.distance;
			}
		}
		return best;
	}

	private static boolean isAgainstOneway(RouteDataObject path, Position position, double direction) {
		String bicycle = path.getValue("oneway:bicycle");
		int oneway = path.getOneway();
		if ("no".equals(bicycle)) {
			oneway = 0;
		} else if ("yes".equals(bicycle)) {
			oneway = 1;
		} else if ("-1".equals(bicycle)) {
			oneway = -1;
		}
		if (oneway == 0) {
			return false;
		}
		boolean forward = angle(position.direction, direction) < Math.PI / 2;
		return forward != (oneway > 0);
	}

	private static double angle(double a, double b) {
		return Math.abs(MapUtils.alignAngleDifference(a - b));
	}

	/** Where a way passes a point. */
	private static class Position {
		/** Direction of the way's points there, in radians clockwise from the north */
		private double direction;
		/** In meters */
		private double distance = Double.MAX_VALUE;
		private double x;
		private double y;

		Position(RouteDataObject way, int px, int py) {
			for (int i = 1; i < way.getPointsLength(); i++) {
				int x1 = way.getPoint31XTile(i - 1);
				int y1 = way.getPoint31YTile(i - 1);
				int x2 = way.getPoint31XTile(i);
				int y2 = way.getPoint31YTile(i);
				if (x1 == x2 && y1 == y2) {
					continue;
				}
				QuadPointDouble projection = MapUtils.getProjectionPoint31(px, py, x1, y1, x2, y2);
				double d = MapUtils.squareRootDist31(px, py, (int) projection.x, (int) projection.y);
				if (d < distance) {
					distance = d;
					x = projection.x;
					y = projection.y;
					direction = Math.atan2((double) x2 - x1, (double) y1 - y2);
				}
			}
		}

		boolean isAlongside(double direction) {
			return distance <= MAX_DISTANCE_ALONGSIDE && isParallel(direction, MAX_ANGLE_ALONGSIDE);
		}

		/** In the same or the opposite direction. */
		boolean isParallel(double direction, double maxAngle) {
			double angle = angle(this.direction, direction);
			return Math.min(angle, Math.PI - angle) <= maxAngle;
		}

		boolean isRightOf(Position road, double direction) {
			// y grows to the south
			return (x - road.x) * Math.cos(direction) + (y - road.y) * Math.sin(direction) > 0;
		}
	}
}
