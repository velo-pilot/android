package net.osmand.router;

import net.osmand.binary.BinaryMapIndexReader;
import net.osmand.binary.BinaryMapRouteReaderAdapter.RouteRegion;
import net.osmand.binary.RouteDataObject;
import net.osmand.router.GeneralRouter.RouteDataObjectAttribute;
import net.osmand.router.RoutingConfiguration.RoutingMemoryLimits;
import net.osmand.shared.routing.GeneralRouterProfile;
import net.osmand.util.MapUtils;

import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The e-scooter profiles limited to 25 km/h (router_profiles/e_scooter.xml) and 20 km/h (e_scooter_20.xml): bicycle
 * access rules, a speed cap, and priorities that still tell cycle paths from streets below that cap.
 */
public class EScooterProfilesTest {

	private static final String[] PROFILES = {"e_scooter", "e_scooter_20"};
	private static final String[] STYLES = {"driving_style_balance", "driving_style_safety", "driving_style_leisure",
			"driving_style_speed", "driving_style_prefer_unpaved"};
	private static final String PREFER = "node_network_prefer";
	private static final String STRICT = "node_network_strict";
	private static final String[] HIGHWAYS = {"primary", "secondary", "tertiary", "unclassified", "residential",
			"living_street", "service", "cycleway", "path", "track", "footway", "pedestrian", "steps", "road"};

	private static RoutingConfiguration.Builder builder;

	@BeforeClass
	public static void setUp() {
		builder = RoutingConfiguration.parseDefault();
	}

	@Test
	public void testProfiles() {
		for (String profile : PROFILES) {
			GeneralRouter router = builder.getRouter(profile);
			Assert.assertNotNull(profile, router);
			Assert.assertEquals(profile, GeneralRouterProfile.BICYCLE, router.getProfile());
			Assert.assertEquals(profile, router.getProfileName());
			Assert.assertEquals(profile, builder.getRouter("e_bike").getParameters().keySet(), router.getParameters().keySet());
			Assert.assertFalse(profile, router(profile).isHHRoutingAllowed());
			Assert.assertEquals(profile, topSpeed(profile), router.getMaxSpeed() * 3.6, 0.01);
		}
		Assert.assertEquals("car", builder.getDefaultRouter());
	}

	@Test
	public void testNeverFasterThanTheLimit() {
		String[][] options = {{}, {"bicycle", "designated"}, {"route_bicycle", ""}, {"cycleway", "track"},
				{"maxspeed", "50"}, {"maxspeed", "30"}, {"maxspeed:bicycle", "45"}, {"surface", "asphalt"}};
		for (String profile : PROFILES) {
			for (String style : STYLES) {
				GeneralRouter router = router(profile, style);
				for (Map<String, String> tags : ways(options)) {
					String msg = profile + " " + style + " " + tags;
					Assert.assertTrue(msg, router.defineRoutingSpeed(way(tags), true) * 3.6 <= topSpeed(profile) + 0.01);
					Assert.assertTrue(msg, router.defineVehicleSpeed(way(tags), true) * 3.6 <= topSpeed(profile) + 0.01);
					// above 1 the cap would hide differences between ways again
					Assert.assertTrue(msg, router.defineSpeedPriority(way(tags), true) <= 1);
				}
			}
		}
	}

	@Test
	public void testRidingSpeed() {
		for (String profile : PROFILES) {
			// the arrival time counts the real speed, not a preference
			for (String highway : new String[] {"cycleway", "residential", "tertiary", "secondary"}) {
				Assert.assertEquals(profile + " " + highway, topSpeed(profile), speed(profile, tags("highway", highway)), 0.05);
			}
			Assert.assertEquals(profile, topSpeed(profile), speed(profile, tags("highway", "residential", "maxspeed", "30")), 0.05);
			Assert.assertEquals(profile, 15, speed(profile, tags("highway", "residential", "maxspeed", "15")), 0.05);
			Assert.assertEquals(profile, 10, speed(profile, tags("highway", "pedestrian", "bicycle", "yes")), 0.05);
		}
	}

	@Test
	public void testCyclePathsBeforeStreetsBeforeMainRoads() {
		for (String profile : PROFILES) {
			for (String style : new String[] {"driving_style_balance", "driving_style_safety", "driving_style_leisure", "driving_style_speed"}) {
				String msg = profile + " " + style;
				double cycleway = cost(profile, tags("highway", "cycleway"), style);
				double residential = cost(profile, tags("highway", "residential"), style);
				double livingStreet = cost(profile, tags("highway", "living_street"), style);
				double secondary = cost(profile, tags("highway", "secondary"), style);
				Assert.assertTrue(msg, cycleway > residential * 1.1);
				Assert.assertTrue(msg, cycleway > livingStreet);
				Assert.assertTrue(msg, residential > secondary * 1.1);
				Assert.assertEquals(msg, cycleway, cost(profile, tags("highway", "path", "bicycle", "designated"), style), 1);
				// a road beside a compulsory cycle path is never better than the same road without one
				for (String highway : new String[] {"primary", "primary_link", "secondary", "secondary_link", "tertiary", "residential", "unclassified"}) {
					for (String network : new String[] {"node_network_off", PREFER, STRICT}) {
						Assert.assertTrue(msg + " " + highway + " " + network,
								cost(profile, tags("highway", highway, "bicycle", "use_sidepath"), style, network)
										< cost(profile, tags("highway", highway), style, network) + 0.001);
					}
				}
			}
			// Cycle paths along a road are often mapped as a sidewalk designated for bicycles
			double cycleway = cost(profile, tags("highway", "cycleway"));
			Assert.assertEquals(profile, cycleway, cost(profile, tags("highway", "footway", "footway", "sidewalk", "bicycle", "designated")), 0.01);
			Assert.assertEquals(profile, cycleway, cost(profile, tags("highway", "footway", "bicycle", "designated")), 0.01);
			Assert.assertTrue(profile, cycleway > 5 * cost(profile, tags("highway", "footway", "footway", "sidewalk", "bicycle", "yes")));
			// contraflow alone is not a cycle lane
			Assert.assertEquals(profile, cost(profile, tags("highway", "residential")),
					cost(profile, tags("highway", "residential", "cycleway", "opposite")), 0.01);
			Assert.assertEquals(profile, cycleway, cost(profile, tags("highway", "residential", "cycleway", "opposite_lane")), 0.01);
			double primary = cost(profile, tags("highway", "primary"));
			Assert.assertTrue(profile, cost(profile, tags("highway", "primary"), "driving_style_leisure") < primary);
			Assert.assertTrue(profile, cost(profile, tags("highway", "primary"), "driving_style_speed") > primary);
			Assert.assertTrue(profile, cost(profile, tags("highway", "primary", "cycleway", "track")) > 2 * primary);
			// a cycle route along a main road is still a main road
			Assert.assertEquals(profile, cost(profile, tags("highway", "primary"), "driving_style_leisure"),
					cost(profile, tags("highway", "primary", "route_bicycle", ""), "driving_style_leisure"), 0.01);
			Assert.assertTrue(profile, cost(profile, tags("highway", "residential", "route_bicycle", ""), "driving_style_leisure")
					> cost(profile, tags("highway", "residential"), "driving_style_leisure"));
		}
	}

	@Test
	public void testNodeNetwork() {
		for (String profile : PROFILES) {
			for (String highway : new String[] {"cycleway", "residential", "unclassified", "tertiary"}) {
				String msg = profile + " " + highway;
				Map<String, String> off = tags("highway", highway);
				Map<String, String> on = tags("highway", highway, "route_bicycle", "");
				Assert.assertEquals(msg, cost(profile, on), cost(profile, on, PREFER), 0.01);
				Assert.assertEquals(msg, cost(profile, on), cost(profile, on, STRICT), 0.01);
				Assert.assertTrue(msg, cost(profile, on, PREFER) > cost(profile, off, PREFER) * 1.2);
				Assert.assertTrue(msg, cost(profile, on, STRICT) > cost(profile, off, STRICT) * 3);
			}
			// a quiet street on the network beats a cycle path off it, off the network the order stays
			Assert.assertTrue(profile, cost(profile, tags("highway", "residential", "route_bicycle", ""), PREFER)
					> cost(profile, tags("highway", "cycleway"), PREFER) * 1.15);
			for (String param : new String[] {PREFER, STRICT}) {
				Assert.assertTrue(profile, cost(profile, tags("highway", "cycleway"), param) > cost(profile, tags("highway", "residential"), param));
				Assert.assertTrue(profile, cost(profile, tags("highway", "residential"), param) > cost(profile, tags("highway", "secondary"), param));
			}
		}
	}

	@Test
	public void testAccessLikeABicycle() {
		String[][] options = {{}, {"bicycle", "no"}, {"bicycle", "yes"}, {"bicycle", "designated"}, {"bicycle", "dismount"},
				{"access", "no"}, {"access", "private"}, {"vehicle", "no"}, {"motor_vehicle", "no"}, {"foot", "no"},
				{"oneway", "yes"}, {"oneway", "yes", "oneway:bicycle", "no"}, {"motorroad", "yes"}};
		for (String profile : PROFILES) {
			for (String[] params : new String[][] {{}, {RouteResultPreparation.ALLOW_WALKING_WITH_BIKE}}) {
				GeneralRouter bicycle = router("bicycle", params);
				GeneralRouter scooter = router(profile, params);
				for (Map<String, String> tags : ways(options)) {
					String msg = profile + " " + tags + " " + String.join(",", params);
					Assert.assertEquals(msg, access(bicycle, way(tags)), access(scooter, way(tags)));
					Assert.assertEquals(msg, bicycle.isOneWay(way(tags)), scooter.isOneWay(way(tags)));
				}
			}
		}
	}

	@Test
	public void testSmallWheels() {
		for (String profile : PROFILES) {
			double street = cost(profile, tags("highway", "residential", "surface", "asphalt"));
			Assert.assertTrue(profile, cost(profile, tags("highway", "track", "surface", "gravel")) < street / 10);
			Assert.assertTrue(profile, cost(profile, tags("highway", "cycleway", "surface", "ground")) < street / 10);
			Assert.assertTrue(profile, cost(profile, tags("highway", "residential", "surface", "cobblestone")) < street / 5);
			Assert.assertTrue(profile, cost(profile, tags("highway", "residential", "surface", "sett")) < street / 2);
			Assert.assertTrue(profile, cost(profile, tags("highway", "steps")) < 0.5);
			Assert.assertTrue(profile, cost(profile, tags("highway", "path", "surface", "asphalt")) > cost(profile, tags("highway", "path")));
			Assert.assertTrue(profile, cost(profile, tags("highway", "path"), "avoid_unpaved") < cost(profile, tags("highway", "path")));
			Assert.assertTrue(profile, cost(profile, tags("highway", "residential", "surface", "sett"), "avoid_sett")
					< cost(profile, tags("highway", "residential", "surface", "sett")));
			Assert.assertEquals(profile, 30, kerb(profile), 0.001);
		}
	}

	@Test
	public void testBrusselsSpeedLimit() throws Exception {
		double[][] brussels = {{50.8467, 4.3525}, {50.8950, 4.3415}, {50.7990, 4.3580}, {50.8330, 4.3000}}; // Grand Place, Heysel, Uccle, Anderlecht
		double[][] elsewhere = {{50.8798, 4.7005}, {50.9281, 4.4250}, {50.8830, 4.4700}, {50.7340, 4.2350}, {50.6680, 4.6150}, {51.2194, 4.4025},
				{52.3731, 4.8926}}; // Leuven, Vilvoorde, Zaventem, Halle, Louvain-la-Neuve, Antwerp, Amsterdam
		for (String style : STYLES) {
			for (double[] place : brussels) {
				Assert.assertEquals(20, timedSpeed("e_scooter", style, place), 0.05);
				Assert.assertEquals(20, timedSpeed("e_scooter_20", style, place), 0.05);
			}
			for (double[] place : elsewhere) {
				Assert.assertEquals(25, timedSpeed("e_scooter", style, place), 0.05);
				Assert.assertEquals(20, timedSpeed("e_scooter_20", style, place), 0.05);
			}
		}
		for (String profile : new String[] {"bicycle", "e_bike", "speed_pedelec"}) {
			Assert.assertEquals(profile, timedSpeed(profile, "driving_style_balance", elsewhere[0]),
					timedSpeed(profile, "driving_style_balance", brussels[0]), 0.01);
		}
	}

	// km/h the arrival time counts on, for a cycle path of about 100 m at the place
	private static double timedSpeed(String profile, String style, double[] place) throws Exception {
		Map<String, String> values = new LinkedHashMap<>();
		values.put(style, "true");
		RoutingConfiguration config = builder.build(profile, new RoutingMemoryLimits(30, 256), values);
		RoutingContext ctx = new RoutePlannerFrontEnd().buildRoutingContext(config, null, new BinaryMapIndexReader[0],
				RoutePlannerFrontEnd.RouteCalculationMode.NORMAL);
		RouteDataObject way = way(tags("highway", "cycleway"));
		int x = MapUtils.get31TileNumberX(place[1]);
		int y = MapUtils.get31TileNumberY(place[0]);
		way.pointsX = new int[] {x, x + 4000, x + 8000};
		way.pointsY = new int[] {y, y, y};
		RouteSegmentResult segment = new RouteSegmentResult(way, 0, 2);
		RouteResultPreparation.calculateTimeSpeed(ctx, segment);
		return segment.getDistance() / segment.getSegmentTime() * 3.6;
	}

	private static double topSpeed(String profile) {
		return "e_scooter_20".equals(profile) ? 20 : 25;
	}

	// km/h the router plans with, as in BinaryRoutePlanner: speed times priority, capped at the maximum speed
	private static double cost(String profile, Map<String, String> tags, String... params) {
		GeneralRouter router = router(profile, params);
		RouteDataObject way = way(tags);
		return 3.6 * Math.min(router.getMaxSpeed(), router.defineRoutingSpeed(way, true) * router.defineSpeedPriority(way, true));
	}

	private static double speed(String profile, Map<String, String> tags) {
		return router(profile).defineVehicleSpeed(way(tags), true) * 3.6;
	}

	private static int access(GeneralRouter router, RouteDataObject way) {
		return router.getObjContext(RouteDataObjectAttribute.ACCESS).evaluateInt(way, 0);
	}

	// The routing obstacle of a kerb in the middle of a residential street
	private static float kerb(String profile) {
		RouteDataObject way = way(tags("highway", "residential", "barrier", "kerb"));
		way.pointTypes = new int[][] {null, new int[] {way.types[1]}};
		way.types = new int[] {way.types[0]};
		return router(profile).defineRoutingObstacle(way, 1, false);
	}

	private static List<Map<String, String>> ways(String[][] options) {
		List<Map<String, String>> ways = new ArrayList<>();
		for (String highway : HIGHWAYS) {
			for (String[] option : options) {
				Map<String, String> tags = tags("highway", highway);
				tags.putAll(tags(option));
				ways.add(tags);
			}
		}
		return ways;
	}

	private static GeneralRouter router(String profile, String... params) {
		Map<String, String> values = new LinkedHashMap<>();
		for (String param : params) {
			values.put(param, "true");
		}
		return builder.build(profile, new RoutingMemoryLimits(30, 256), values).router;
	}

	private static Map<String, String> tags(String... tagValues) {
		Map<String, String> tags = new LinkedHashMap<>();
		for (int i = 0; i < tagValues.length; i += 2) {
			tags.put(tagValues[i], tagValues[i + 1]);
		}
		return tags;
	}

	private static RouteDataObject way(Map<String, String> tags) {
		RouteRegion region = new RouteRegion();
		int[] types = new int[tags.size()];
		int id = 0;
		for (Map.Entry<String, String> e : tags.entrySet()) {
			region.initRouteEncodingRule(id, e.getKey(), e.getValue());
			types[id] = id;
			id++;
		}
		RouteDataObject way = new RouteDataObject(region);
		way.types = types;
		way.pointsX = new int[] {0, 100, 200};
		way.pointsY = new int[] {0, 100, 200};
		return way;
	}
}
