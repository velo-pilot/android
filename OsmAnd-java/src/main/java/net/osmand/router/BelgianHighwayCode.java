package net.osmand.router;

import net.osmand.data.LatLon;

import java.util.List;

/**
 * The new Belgian highway code (Code van de openbare weg / Code de la voie publique, royal decree of 3 June 2024),
 * which replaces the one of 1975. It opens every pedestrian zone to cyclists, e-scooters and speed pedelecs at
 * walking pace (art. 29); until then only the sign can do that and the route has the rider walk there.
 * <p>
 * The profiles have the new rules under {@link #PARAMETER}, which is not offered as an option: the app passes it
 * for routes in Belgium from {@link #IN_FORCE_SINCE} on.
 */
public class BelgianHighwayCode {

	public static final String PARAMETER = "belgian_code_2028";

	/**
	 * 1 January 2028, 0:00 in Belgium: the date announced in December 2026, after 1 September 2026 and 1 June 2027.
	 * Check it against the Belgian Official Gazette when it gets close.
	 */
	public static final long IN_FORCE_SINCE = 1830294000000L;

	private BelgianHighwayCode() {
	}

	public static boolean isInForce(long time) {
		return time >= IN_FORCE_SINCE;
	}

	/**
	 * Whether a route along these points should use the new rules. A route that crosses the border can when the rider
	 * is willing to walk: RouteResultPreparation.markWalkingWithBike has them walk in the zones abroad.
	 */
	public static boolean appliesTo(List<LatLon> points, boolean allowWalking) {
		int inBelgium = 0;
		for (LatLon point : points) {
			if (BelgiumRegion.contains(point.getLatitude(), point.getLongitude())) {
				inBelgium++;
			}
		}
		return inBelgium > 0 && (allowWalking || inBelgium == points.size());
	}
}
