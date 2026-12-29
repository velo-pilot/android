package net.osmand.router;

import net.osmand.binary.BinaryMapIndexReader;
import net.osmand.binary.BinaryMapRouteReaderAdapter.RouteRegion;
import net.osmand.binary.RouteDataObject;
import net.osmand.data.LatLon;
import net.osmand.router.GeneralRouter.RouteDataObjectAttribute;
import net.osmand.router.RoutingConfiguration.RoutingMemoryLimits;
import net.osmand.util.MapUtils;

import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The new Belgian highway code (routing parameter belgian_code_2028): from 1 January 2028 on bikes, e-scooters and speed
 * pedelecs ride through pedestrian zones in Belgium instead of walking. Nothing else changes, and nothing abroad.
 */
public class BelgianHighwayCodeTest {

	private static final String NEW_CODE = BelgianHighwayCode.PARAMETER;
	private static final String WALK = RouteResultPreparation.ALLOW_WALKING_WITH_BIKE;
	private static final String SPEED_PEDELEC = "speed_pedelec";
	private static final String[] PROFILES = {"bicycle", "e_bike", "cargo_bike", "road_bike", "mountain_bike", "velomobile",
			"trike", "e_scooter", "e_scooter_20", SPEED_PEDELEC};
	private static final RouteDataObjectAttribute[] ATTRIBUTES = {RouteDataObjectAttribute.ACCESS, RouteDataObjectAttribute.ONEWAY,
			RouteDataObjectAttribute.ROAD_SPEED, RouteDataObjectAttribute.ROAD_PRIORITIES, RouteDataObjectAttribute.PENALTY_TRANSITION};

	private static final LatLon BRUSSELS = new LatLon(50.8467, 4.3525);
	private static final LatLon ANTWERP = new LatLon(51.2194, 4.4025);
	private static final LatLon LIEGE = new LatLon(50.6326, 5.5797);
	private static final LatLon MOUSCRON = new LatLon(50.7480, 3.2150);
	private static final LatLon ZEEBRUGGE = new LatLon(51.3300, 3.2000);
	private static final LatLon ARLON = new LatLon(49.6833, 5.8167);
	private static final LatLon EINDHOVEN = new LatLon(51.4416, 5.4697);
	private static final LatLon MAASTRICHT = new LatLon(50.8514, 5.6910);
	private static final LatLon LILLE = new LatLon(50.6292, 3.0573);
	private static final LatLon AACHEN = new LatLon(50.7753, 6.0839);
	private static final LatLon LUXEMBOURG = new LatLon(49.6116, 6.1319);
	private static final LatLon BAARLE = new LatLon(51.4450, 4.9290);
	private static final LatLon LEIPZIG = new LatLon(51.3069, 12.4275);

	private static RoutingConfiguration.Builder builder;

	@BeforeClass
	public static void setUp() {
		builder = RoutingConfiguration.parseDefault();
	}

	@Test
	public void testDate() {
		ZonedDateTime start = ZonedDateTime.of(2028, 1, 1, 0, 0, 0, 0, ZoneId.of("Europe/Brussels"));
		Assert.assertEquals(start.toInstant().toEpochMilli(), BelgianHighwayCode.IN_FORCE_SINCE);
		Assert.assertFalse(BelgianHighwayCode.isInForce(start.minusSeconds(1).toInstant().toEpochMilli()));
		Assert.assertTrue(BelgianHighwayCode.isInForce(start.toInstant().toEpochMilli()));
	}

	@Test
	public void testBelgium() {
		for (LatLon place : new LatLon[] {BRUSSELS, ANTWERP, LIEGE, MOUSCRON, ZEEBRUGGE, ARLON}) {
			Assert.assertTrue(place.toString(), BelgiumRegion.contains(place.getLatitude(), place.getLongitude()));
		}
		// Baarle: too many small enclaves for the outline, so none of it counts as Belgium
		for (LatLon place : new LatLon[] {EINDHOVEN, MAASTRICHT, LILLE, AACHEN, LUXEMBOURG, BAARLE, LEIPZIG}) {
			Assert.assertFalse(place.toString(), BelgiumRegion.contains(place.getLatitude(), place.getLongitude()));
		}
	}

	@Test
	public void testBorderTowns() {
		// Komen, Menen, De Panne, Knokke, Essen, Hamont, Maaseik, Lanaken, Voeren, Kelmis, Eupen, Martelange, Bouillon, Doornik
		double[][] belgian = {{50.7650, 3.0010}, {50.7970, 3.1220}, {51.0980, 2.5930}, {51.3460, 3.2870}, {51.4680, 4.4690},
				{51.2510, 5.5470}, {51.0980, 5.7850}, {50.8930, 5.6480}, {50.7470, 5.7780}, {50.7170, 6.0110}, {50.6290, 6.0360},
				{49.8330, 5.7370}, {49.7950, 5.0670}, {50.6060, 3.3880}};
		for (double[] place : belgian) {
			Assert.assertTrue(Arrays.toString(place), BelgiumRegion.contains(place[0], place[1]));
		}
		// Halluin, Roubaix, Givet, Sluis, Sas van Gent, Putte, Budel, Weert, Eijsden, Vaals, Steinfort, and Muetzenich:
		// a German village with Belgium all around it
		double[][] foreign = {{50.7830, 3.1260}, {50.6910, 3.1740}, {50.1380, 4.8250}, {51.3080, 3.3870}, {51.2270, 3.7990},
				{51.3590, 4.3960}, {51.2720, 5.5750}, {51.2520, 5.7070}, {50.7770, 5.7100}, {50.7700, 6.0180}, {49.6600, 5.9160},
				{50.5640, 6.2090}};
		for (double[] place : foreign) {
			Assert.assertFalse(Arrays.toString(place), BelgiumRegion.contains(place[0], place[1]));
		}
	}

	@Test
	public void testRoutes() {
		Assert.assertTrue(BelgianHighwayCode.appliesTo(Arrays.asList(ANTWERP, BRUSSELS), false));
		Assert.assertTrue(BelgianHighwayCode.appliesTo(Arrays.asList(ANTWERP, LIEGE, BRUSSELS), true));
		// Across the border only for riders who can be told to walk in the zones abroad
		Assert.assertTrue(BelgianHighwayCode.appliesTo(Arrays.asList(ANTWERP, EINDHOVEN), true));
		Assert.assertFalse(BelgianHighwayCode.appliesTo(Arrays.asList(ANTWERP, EINDHOVEN), false));
		Assert.assertFalse(BelgianHighwayCode.appliesTo(Arrays.asList(ANTWERP, EINDHOVEN, BRUSSELS), false));
		Assert.assertFalse(BelgianHighwayCode.appliesTo(Arrays.asList(MAASTRICHT, EINDHOVEN), true));
	}

	@Test
	public void testNotAnOption() {
		for (String profile : PROFILES) {
			// The app only offers and passes parameters without profiles, or of the "derived profile" of a mode
			Assert.assertArrayEquals(profile, new String[] {"hidden"},
					builder.getRouter(profile).getParameters().get(NEW_CODE).getProfiles());
		}
		Assert.assertFalse(builder.getRouter("car").getParameters().containsKey(NEW_CODE));
		Assert.assertFalse(builder.getRouter("pedestrian").getParameters().containsKey(NEW_CODE));
	}

	@Test
	public void testPedestrianZonesOpen() {
		String[][] styles = {{}, {"driving_style_balance"}, {"driving_style_safety"}, {"driving_style_leisure"}, {"driving_style_speed"},
				{"avoid_unpaved"}};
		for (String profile : PROFILES) {
			for (String[] style : styles) {
				String msg = profile + " " + String.join(",", style);
				for (String[] extra : new String[][] {{}, {"motor_vehicle", "no"}, {"motor_vehicle", "delivery"}, {"foot", "designated"},
						{"area", "yes"}, {"maxspeed", "20"}}) {
					RouteDataObject zone = way(tags("highway", "pedestrian", extra));
					GeneralRouter before = router(profile, with(style, WALK));
					GeneralRouter after = router(profile, with(style, WALK, NEW_CODE));
					Assert.assertTrue(msg, walks(before, zone));
					Assert.assertFalse(msg, walks(after, zone));
					Assert.assertTrue(msg, after.acceptLine(zone));
					Assert.assertEquals(msg, 0, after.isOneWay(zone));
					Assert.assertEquals(msg, 6, after.defineRoutingSpeed(zone, true) * 3.6, 0.01);
					// At its real time: a little quicker than walking, and nothing for stepping off and on
					Assert.assertEquals(msg, 6, cost(after, zone), 0.01);
					Assert.assertTrue(msg, cost(before, zone) < 6);
					Assert.assertEquals(msg, 10, value(before, RouteDataObjectAttribute.PENALTY_TRANSITION, zone), 0.01);
					Assert.assertEquals(msg, 0, value(after, RouteDataObjectAttribute.PENALTY_TRANSITION, zone), 0.01);
				}
			}
		}
		RouteDataObject zone = way(tags("highway", "pedestrian"));
		Assert.assertFalse(router(SPEED_PEDELEC).acceptLine(zone));
		Assert.assertTrue(router(SPEED_PEDELEC, NEW_CODE).acceptLine(zone));
		// Where the sign lets cyclists in, speed pedelecs may now follow
		RouteDataObject cyclists = way(tags("highway", "pedestrian", "bicycle", "yes"));
		Assert.assertTrue(walks(router(SPEED_PEDELEC, WALK), cyclists));
		Assert.assertFalse(walks(router(SPEED_PEDELEC, WALK, NEW_CODE), cyclists));
		// Also where "no vehicles, except bicycles" is mapped in full, as in the centre of Ghent and Antwerp
		for (String[] closed : new String[][] {{"vehicle", "no"}, {"vehicle", "private"}, {"access", "no"}, {"motor_vehicle", "private"}}) {
			for (String bicycle : new String[] {"yes", "designated", "permissive"}) {
				RouteDataObject way = way(tags("highway", "pedestrian", closed[0], closed[1], "bicycle", bicycle));
				GeneralRouter after = router(SPEED_PEDELEC, WALK, NEW_CODE);
				Assert.assertTrue(closed[1] + " " + bicycle, after.acceptLine(way));
				Assert.assertFalse(closed[1] + " " + bicycle, walks(after, way));
				Assert.assertEquals(closed[1] + " " + bicycle, 6, cost(after, way), 0.01);
			}
		}
		Assert.assertFalse(router(SPEED_PEDELEC, NEW_CODE).acceptLine(way(tags("highway", "pedestrian", "motor_vehicle", "private", "bicycle", "private"))));
		// The rules for abroad don't change
		Assert.assertTrue(walks(router(SPEED_PEDELEC, WALK, NEW_CODE, "moped_rules"), zone));
	}

	@Test
	public void testStreetsBetweenZones() {
		// Korenmarkt in Ghent: pedestrian zones joined by living streets that only bicycles may ride in. On foot through
		// the latter and through one-way zones, or a speed pedelec can't get out of the zones it may now ride in
		GeneralRouter r = router(SPEED_PEDELEC, WALK, NEW_CODE);
		for (RouteDataObject way : new RouteDataObject[] {way(tags("highway", "living_street", "vehicle", "private", "bicycle", "yes")),
				way(tags("highway", "living_street", "vehicle", "private", "bicycle", "yes", "oneway", "yes")),
				way(tags("highway", "pedestrian", "vehicle", "private", "bicycle", "yes", "oneway", "yes"))}) {
			Assert.assertTrue(r.acceptLine(way));
			Assert.assertTrue(walks(r, way));
			Assert.assertEquals(0, r.isOneWay(way));
			Assert.assertEquals(5, cost(r, way), 0.01);
			Assert.assertEquals(10, value(r, RouteDataObjectAttribute.PENALTY_TRANSITION, way), 0.01);
			Assert.assertFalse(router(SPEED_PEDELEC, NEW_CODE).acceptLine(way));
			Assert.assertFalse(router(SPEED_PEDELEC, WALK).acceptLine(way));
		}
		Assert.assertFalse(r.acceptLine(way(tags("highway", "living_street", "vehicle", "private"))));
		Assert.assertFalse(r.acceptLine(way(tags("highway", "living_street", "vehicle", "private", "bicycle", "yes", "foot", "no"))));
	}

	@Test
	public void testNothingElseChanges() {
		String[] highways = {"primary", "residential", "living_street", "service", "cycleway", "path", "track", "footway", "steps", "pedestrian"};
		String[][] options = {{}, {"bicycle", "no"}, {"bicycle", "yes"}, {"bicycle", "designated"}, {"bicycle", "dismount"},
				{"vehicle", "no"}, {"access", "no"}, {"access", "private"}, {"vehicle", "private"}, {"oneway", "yes"}, {"oneway", "-1"},
				{"moped", "no"}, {"moped", "yes"}, {"foot", "no"}, {"segregated", "no"}, {"footway", "sidewalk"}};
		for (String profile : PROFILES) {
			boolean pedelec = SPEED_PEDELEC.equals(profile);
			for (String[] params : new String[][] {{WALK}, {}, {WALK, "node_network_prefer"}, {WALK, "node_network_strict"}}) {
				GeneralRouter before = router(profile, params);
				GeneralRouter after = router(profile, with(params, NEW_CODE));
				for (String highway : highways) {
					for (String[] option : options) {
						String tag = option.length == 0 ? "" : option[0] + "=" + option[1];
						boolean closed = tag.equals("bicycle=no") || tag.equals("bicycle=dismount") || tag.startsWith("access")
								|| tag.startsWith("vehicle") || tag.startsWith("oneway")
								|| (pedelec ? tag.startsWith("moped") : tag.startsWith("bicycle"));
						if (highway.equals("pedestrian") && !closed) {
							continue; // testPedestrianZonesOpen
						}
						RouteDataObject way = way(tags("highway", highway, option));
						for (RouteDataObjectAttribute attribute : ATTRIBUTES) {
							Assert.assertEquals(profile + " " + String.join(",", params) + " " + highway + " " + tag + " " + attribute,
									value(before, attribute, way), value(after, attribute, way), 0.001);
						}
					}
				}
			}
		}
	}

	@Test
	public void testWalkingInstructions() {
		int[] none = {TurnType.WALK_NONE, TurnType.WALK_NONE, TurnType.WALK_NONE};
		int[] walk = {TurnType.WALK_NONE, TurnType.WALK_START, TurnType.WALK_END};
		for (String profile : PROFILES) {
			Assert.assertArrayEquals(profile, walk, instructions(profile, BRUSSELS, "pedestrian", WALK));
			Assert.assertArrayEquals(profile, none, instructions(profile, BRUSSELS, "pedestrian", WALK, NEW_CODE));
			Assert.assertArrayEquals(profile, none, instructions(profile, ANTWERP, "pedestrian", WALK, NEW_CODE));
			// Zones across the border, and footways anywhere, are still for walking
			for (LatLon abroad : new LatLon[] {EINDHOVEN, MAASTRICHT, LILLE, BAARLE}) {
				Assert.assertArrayEquals(profile, walk, instructions(profile, abroad, "pedestrian", WALK, NEW_CODE));
			}
			Assert.assertArrayEquals(profile, walk, instructions(profile, BRUSSELS, "footway", WALK, NEW_CODE));
		}
	}

	// The walks announced on a street, 100 m of the given way and another street
	private static int[] instructions(String profile, LatLon place, String highway, String... params) {
		RoutingContext ctx = new RoutePlannerFrontEnd().buildRoutingContext(config(profile, params), null, new BinaryMapIndexReader[0]);
		List<RouteSegmentResult> route = new ArrayList<>();
		for (String h : new String[] {"residential", highway, "residential"}) {
			RouteDataObject way = way(tags("highway", h));
			int x = MapUtils.get31TileNumberX(place.getLongitude());
			int y = MapUtils.get31TileNumberY(place.getLatitude());
			way.pointsX = new int[] {x, x + 4000, x + 8000};
			way.pointsY = new int[] {y, y, y};
			RouteSegmentResult segment = new RouteSegmentResult(way, 0, 2);
			segment.setDistance(100);
			route.add(segment);
		}
		RouteResultPreparation.markWalkingWithBike(ctx, route);
		int[] walks = new int[route.size()];
		for (int i = 0; i < walks.length; i++) {
			TurnType turn = route.get(i).getTurnType();
			walks[i] = turn == null ? TurnType.WALK_NONE : turn.isWalkStart() ? TurnType.WALK_START
					: turn.isWalkEnd() ? TurnType.WALK_END : TurnType.WALK_NONE;
		}
		return walks;
	}

	private static boolean walks(GeneralRouter router, RouteDataObject way) {
		return RouteResultPreparation.isWalkingWithBike(router, router.getFloatAttribute(RouteResultPreparation.WALKING_SPEED, -1),
				new RouteSegmentResult(way, 0, 2));
	}

	// km/h the router plans with, as in BinaryRoutePlanner
	private static double cost(GeneralRouter router, RouteDataObject way) {
		return 3.6 * Math.min(router.getMaxSpeed(), router.defineRoutingSpeed(way, true) * router.defineSpeedPriority(way, true));
	}

	private static float value(GeneralRouter router, RouteDataObjectAttribute attribute, RouteDataObject way) {
		return router.getObjContext(attribute).evaluateFloat(way, -100);
	}

	private static String[] with(String[] params, String... more) {
		List<String> all = new ArrayList<>(Arrays.asList(params));
		Collections.addAll(all, more);
		return all.toArray(new String[0]);
	}

	private static RoutingConfiguration config(String profile, String... params) {
		Map<String, String> values = new LinkedHashMap<>();
		for (String param : params) {
			values.put(param, "true");
		}
		return builder.build(profile, new RoutingMemoryLimits(30, 256), values);
	}

	private static GeneralRouter router(String profile, String... params) {
		return config(profile, params).router;
	}

	private static Map<String, String> tags(String tag, String value, String... more) {
		Map<String, String> tags = new LinkedHashMap<>();
		tags.put(tag, value);
		for (int i = 0; i < more.length; i += 2) {
			tags.put(more[i], more[i + 1]);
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
