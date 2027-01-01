package net.osmand.router;

import static net.osmand.router.SpeedPedelecProfileTest.tags;

import net.osmand.binary.RouteDataObject;
import net.osmand.router.RoutingConfiguration.RoutingMemoryLimits;
import net.osmand.router.SpeedPedelecSigns.Access;
import net.osmand.router.SpeedPedelecSigns.Country;
import net.osmand.router.SpeedPedelecSigns.PathSign;
import net.osmand.router.SpeedPedelecSigns.PathType;
import net.osmand.router.SpeedPedelecSigns.WayData;
import net.osmand.util.MapUtils;

import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A rider going north on a straight road, with ways alongside at some meters to the right (or left, if negative). */
public class SpeedPedelecSignsTest {

	private static final double LAT = 50.88;
	private static final double LON = 4.70;
	private static final float NORTH = 0;
	private static final float SOUTH = 180;

	private static RoutingConfiguration.Builder builder;

	private final Map<RouteDataObject, Access> data = new HashMap<>();
	private final Map<RouteDataObject, PathType> pathTypes = new HashMap<>();
	private final Set<RouteDataObject> cycleStreets = new HashSet<>();
	private final Set<RouteDataObject> unsureLimits = new HashSet<>();
	private final Set<RouteDataObject> twoWayPaths = new HashSet<>();
	private final Map<RouteDataObject, String> cycleHighways = new HashMap<>();
	private Country country = Country.BELGIUM;

	@BeforeClass
	public static void parseProfiles() {
		builder = RoutingConfiguration.parseDefault();
	}

	@Before
	public void clearData() {
		data.clear();
		pathTypes.clear();
		cycleStreets.clear();
		unsureLimits.clear();
		twoWayPaths.clear();
		cycleHighways.clear();
	}

	// ---------------------------------------------------------------- cycle path sign

	@Test
	public void testCycleStreet() {
		assertSign(PathSign.CYCLE_STREET, road("cyclestreet", "yes", "maxspeed", "30"));
		assertSign(PathSign.CYCLE_STREET, road("bicycle_road", "yes"));
		assertSign(PathSign.CYCLE_STREET, road("cyclestreet", "yes", "cycleway", "lane"));
	}

	@Test
	public void testCycleStreetThatOnlyTheDataHas() {
		RouteDataObject street = road("maxspeed", "50", "cycleway", "lane");
		cycleStreets.add(street);
		assertSign(PathSign.CYCLE_STREET, street);
		assertSign(PathSign.CYCLE_STREET, path(6), street);
		assertSpeed(30, street);
		assertSpeed(30, path(6), street);
	}

	@Test
	public void testNoCyclePath() {
		assertSign(PathSign.NONE, road("maxspeed", "50"));
		assertSign(PathSign.NONE, road("maxspeed", "70", "cycleway", "no"));
		// A "suggestion" lane isn't a cycle path, and an opposite lane isn't for this direction
		assertSign(PathSign.NONE, road("maxspeed", "50", "cycleway", "shared_lane"));
		assertSign(PathSign.NONE, road("maxspeed", "50", "oneway", "yes", "cycleway", "opposite_lane"));
	}

	@Test
	public void testPathOfTheRoad() {
		for (String cycleway : new String[] {"track", "lane"}) {
			assertSign(PathSign.OPTIONAL, road("maxspeed", "30", "cycleway", cycleway));
			assertSign(PathSign.OPTIONAL, road("maxspeed", "50", "cycleway", cycleway));
			assertSign(PathSign.COMPULSORY, road("maxspeed", "70", "cycleway", cycleway));
			assertSign(PathSign.OPEN, road("cycleway", cycleway));
		}
		assertSign(PathSign.OPTIONAL, PathType.CYCLE, road("maxspeed", "50", "cycleway", "track", "segregated", "yes"));
		assertSign(PathSign.COMPULSORY, PathType.CYCLE, road("maxspeed", "70", "cycleway", "track", "segregated", "yes"));
		assertSign(PathSign.NONE, road("maxspeed", "70", "cycleway", "track", "segregated", "no"));
	}

	@Test
	public void testPathOfTheRoadWithData() {
		RouteDataObject road = road("maxspeed", "50", "cycleway", "track");
		data.put(road, Access.TRACK_NO);
		assertSign(PathSign.FORBIDDEN, road);
		data.put(road, Access.NO);
		assertSign(PathSign.COMPULSORY, road);
		data.put(road, Access.YES);
		assertSign(PathSign.OPTIONAL, road);
	}

	@Test
	public void testSeparatePath() {
		assertSign(PathSign.OPTIONAL, road("maxspeed", "50"), path(6));
		assertSign(PathSign.COMPULSORY, road("maxspeed", "70"), path(6));
	}

	@Test
	public void testPathsThatMostlyHaveD7() {
		String[][] paths = {{"foot", "yes", "segregated", "no"}, {"segregated", "no"}, {"foot", "yes"}, {"segregated", "yes"},
				{"foot", "designated", "segregated", "yes"}};
		for (String[] tags : paths) {
			assertSign(PathSign.OPTIONAL, PathType.CYCLE, road("maxspeed", "50"), path(6, tags));
			assertSign(PathSign.COMPULSORY, PathType.CYCLE, road("maxspeed", "70"), path(6, tags));
			assertSign(PathSign.COMPULSORY, PathType.CYCLE, path(6, tags), road("maxspeed", "70"));
		}
		// highway=path + foot=designated, which the maps have as a footway
		assertSign(PathSign.OPTIONAL, PathType.CYCLE, road("maxspeed", "50"),
				line(6, tags("highway", "footway", "bicycle", "designated", "foot", "designated", "segregated", "yes")));
	}

	@Test
	public void testPathsThatCanHaveD7OrD10() {
		for (String[] tags : new String[][] {{"foot", "designated"}, {"foot", "designated", "segregated", "no"}}) {
			assertSign(PathSign.NONE, road("maxspeed", "50"), path(6, tags));
			assertSign(PathSign.NONE, path(6, tags), road("maxspeed", "70"));
			assertSpeed(50, path(6, tags), road("maxspeed", "50"));

			RouteDataObject cyclePath = path(6, tags);
			pathTypes.put(cyclePath, PathType.CYCLE);
			assertSign(PathSign.OPTIONAL, PathType.CYCLE, road("maxspeed", "50"), cyclePath);
			assertSign(PathSign.COMPULSORY, PathType.CYCLE, road("maxspeed", "70"), cyclePath);
			RouteDataObject open = path(6, tags);
			data.put(open, Access.YES);
			assertSign(PathSign.OPTIONAL, PathType.CYCLE, road("maxspeed", "50"), open);
			RouteDataObject closed = path(6, tags);
			data.put(closed, Access.NO);
			assertSign(PathSign.FORBIDDEN, PathType.CYCLE, road("maxspeed", "50"), closed);
		}
	}

	@Test
	public void testPathWithASignInTheData() {
		RouteDataObject path = path(6);
		pathTypes.put(path, PathType.SHARED);
		assertSign(PathSign.FORBIDDEN, PathType.SHARED, road("maxspeed", "50"), path);
		assertSign(PathSign.FORBIDDEN, PathType.SHARED, path, road("maxspeed", "70"));
		data.put(path, Access.MUST); // D10 with M14
		assertSign(PathSign.COMPULSORY, PathType.CYCLE, road("maxspeed", "50"), path);
		assertSpeed(30, road("maxspeed", "50"), path);
		data.clear();
		pathTypes.put(path, PathType.SEGREGATED);
		assertSign(PathSign.OPTIONAL, PathType.SEGREGATED, road("maxspeed", "50"), path);
		assertSign(PathSign.COMPULSORY, PathType.SEGREGATED, road("maxspeed", "90"), path);
	}

	@Test
	public void testNotOptionalWhereTheLimitCanBeHigher() {
		RouteDataObject road = road("maxspeed", "50");
		unsureLimits.add(road);
		assertSign(PathSign.OPEN, road, path(6));
		assertSign(PathSign.OPEN, path(6), road);
		assertSpeed(50, road, path(6));
		RouteDataObject path = path(6);
		data.put(path, Access.MUST);
		assertSign(PathSign.COMPULSORY, road, path);
		RouteDataObject withLane = road("maxspeed", "50", "cycleway", "lane");
		unsureLimits.add(withLane);
		assertSign(PathSign.OPEN, withLane);
	}

	@Test
	public void testSeparatePathWithData() {
		RouteDataObject path = path(6);
		data.put(path, Access.NO); // M15
		assertSign(PathSign.FORBIDDEN, road("maxspeed", "50"), path);
		assertSign(PathSign.FORBIDDEN, road("maxspeed", "70"), path);
		data.put(path, Access.MUST); // M13
		assertSign(PathSign.COMPULSORY, road("maxspeed", "50"), path);
		data.put(path, Access.YES);
		assertSign(PathSign.OPTIONAL, road("maxspeed", "50"), path);

		RouteDataObject road = road("maxspeed", "50");
		data.put(road, Access.NO); // speed_pedelec=use_sidepath
		assertSign(PathSign.COMPULSORY, road, path);
	}

	@Test
	public void testPathThatTheProfileForbids() {
		assertSign(PathSign.FORBIDDEN, road("maxspeed", "50"), path(6, "bicycle", "no"));
		RouteDataObject open = path(6, "bicycle", "no");
		data.put(open, Access.YES);
		assertSign(PathSign.OPTIONAL, road("maxspeed", "50"), open);
		// The profile closes everything with segregated=no, so there other tags have to tell
		assertSign(PathSign.FORBIDDEN, road("maxspeed", "50"), path(6, "bicycle", "no", "segregated", "no"));
		assertSign(PathSign.FORBIDDEN, road("maxspeed", "50"), path(6, "access", "private", "segregated", "no"));
	}

	@Test
	public void testMopedsDontMatter() {
		for (String moped : new String[] {"yes", "no", "designated"}) {
			assertSign(PathSign.OPTIONAL, road("maxspeed", "50"), path(6, "moped", moped));
			assertSign(PathSign.OPTIONAL, road("maxspeed", "50", "moped", moped), path(6));
			assertSign(PathSign.COMPULSORY, road("maxspeed", "70"), path(6, "moped", moped));
			assertSign(PathSign.NONE, road("maxspeed", "50"),
					path(6, "moped", moped, "foot", "designated", "segregated", "no"));
		}
	}

	@Test
	public void testWaysThatAreNoCyclePath() {
		assertSign(PathSign.NONE, road("maxspeed", "70"), line(6, tags("highway", "footway")));
		assertSign(PathSign.NONE, road("maxspeed", "70"), line(6, tags("highway", "path", "bicycle", "yes")));
		assertSign(PathSign.NONE, road("maxspeed", "70"), path(6, "cycleway", "crossing"));
		// Roads and towpaths closed to vehicles (F99a, C3)
		assertSign(PathSign.NONE, road("maxspeed", "70"), path(6, "vehicle", "no"));
		assertSign(PathSign.NONE, road("maxspeed", "70"),
				line(6, tags("highway", "path", "bicycle", "designated", "motor_vehicle", "no")));
		// On a cycle path that only repeats what the sign says
		assertSign(PathSign.COMPULSORY, road("maxspeed", "70"), path(6, "motor_vehicle", "no"));
	}

	@Test
	public void testWhichPathIsAlongside() {
		assertSign(PathSign.NONE, road("maxspeed", "70"), path(35));
		assertSign(PathSign.NONE, road("maxspeed", "70"), across(tags("highway", "cycleway")));

		RouteDataObject closed = path(-4);
		data.put(closed, Access.NO);
		// The one on the right, even when the one on the left is nearer
		assertSign(PathSign.COMPULSORY, road("maxspeed", "70"), closed, path(8));
		assertSign(PathSign.COMPULSORY, road("maxspeed", "70"), path(8), closed);
		Assert.assertEquals(PathSign.FORBIDDEN, signs(SOUTH, road("maxspeed", "70"), closed, path(8)).pathSign);
		// The left one if there's no other
		assertSign(PathSign.COMPULSORY, road("maxspeed", "70"), path(-6));
		assertSign(PathSign.COMPULSORY, road("maxspeed", "70"), path(-6, "oneway", "yes"));
		assertSign(PathSign.NONE, road("maxspeed", "70"), path(-6, "oneway", "-1"));
		assertSign(PathSign.COMPULSORY, road("maxspeed", "70"), path(-6, "oneway", "-1", "oneway:bicycle", "no"));
		Assert.assertEquals(PathSign.NONE, signs(SOUTH, road("maxspeed", "70"), path(6, "oneway", "yes")).pathSign);
	}

	@Test
	public void testSideStreetAtAJunction() {
		// The path bends there, so that the side street is the nearest road with about the same direction
		RouteDataObject path = way(tags("highway", "cycleway"), 3, -150, 3, -6, -9, 20);
		RouteDataObject side = way(tags("highway", "residential", "cyclestreet", "yes", "maxspeed", "30"), 8, 20, 54, -80);
		RouteDataObject road = way(tags("highway", "secondary", "maxspeed", "50"), -12, -150, -12, -10);
		RouteDataObject nextPart = way(tags("highway", "secondary", "maxspeed", "50"), -12, 150, -12, -10);
		SpeedPedelecSigns signs = signs(-25, path, side, road, nextPart);
		Assert.assertEquals(PathSign.OPTIONAL, signs.pathSign);
		Assert.assertEquals(50, signs.speedLimit * 3.6, 0.01);
		// Without another road, there is none along the path
		signs = signs(-25, path, side);
		Assert.assertEquals(PathSign.OPEN, signs.pathSign);
		Assert.assertEquals(0, signs.speedLimit, 0);
	}

	@Test
	public void testStreetThatCrossesTheRoadAtASharpAngle() {
		// It stays near the path on both sides of the junction
		RouteDataObject street = way(tags("highway", "residential", "cyclestreet", "yes", "maxspeed", "30"), -17, -50, 7, 50);
		RouteDataObject road = way(tags("highway", "secondary", "maxspeed", "50", "bicycle", "use_sidepath"), -8, -150, -8, 150);
		assertSign(PathSign.OPTIONAL, path(0), street, road);
		assertSpeed(50, path(0), street, road);
		// A road that is much farther away isn't the one, even if it has a path too
		assertSign(PathSign.CYCLE_STREET, path(0), line(4, tags("highway", "residential", "cyclestreet", "yes")),
				line(-16, tags("highway", "secondary", "maxspeed", "50", "bicycle", "use_sidepath")));
		// Nothing tells which one it is
		assertSign(PathSign.CYCLE_STREET, path(0), street, line(-8, tags("highway", "secondary", "maxspeed", "50")));
	}

	@Test
	public void testRoadAlongPathsInPieces() {
		RouteDataObject road = way(tags("highway", "secondary", "maxspeed", "50"), -6, -150, -6, 150);
		RouteDataObject crossing = way(tags("highway", "cycleway", "cycleway", "crossing"), 0, 5, 0, 15);
		RouteDataObject nextPath = way(tags("highway", "cycleway"), 0, 60, 0, 15);
		assertSign(PathSign.OPTIONAL, way(tags("highway", "cycleway"), 0, -5, 0, 5), road, crossing, nextPath);
		// Nothing tells that the road doesn't go along such a short path
		assertSign(PathSign.OPTIONAL, way(tags("highway", "cycleway"), 0, -5, 0, 5), road);
		// The road is there only before or only after the rider
		assertSign(PathSign.OPTIONAL, path(0), way(tags("highway", "secondary", "maxspeed", "50"), -6, -150, -6, 3));
		assertSign(PathSign.OPTIONAL, path(0), way(tags("highway", "secondary", "maxspeed", "50"), -6, -3, -6, 150));
		assertSign(PathSign.OPEN, path(0), way(tags("highway", "secondary", "maxspeed", "50"), -6, -3, -6, 3));
	}

	@Test
	public void testPathOfTheOppositeCarriageway() {
		RouteDataObject road = road("maxspeed", "50", "oneway", "yes");
		RouteDataObject opposite = reversed(line(-12, tags("highway", "secondary", "maxspeed", "50", "oneway", "yes")));
		assertSign(PathSign.NONE, road, opposite, path(-18));
		assertSign(PathSign.OPTIONAL, road, opposite, path(-6));
		assertSign(PathSign.OPTIONAL, road, opposite, path(-18), path(6));
		// The maps say that cyclists on this road have to take a path
		assertSign(PathSign.OPTIONAL, road("maxspeed", "50", "oneway", "yes", "bicycle", "use_sidepath"), opposite, path(-18));
		assertSign(PathSign.COMPULSORY, road("maxspeed", "70", "oneway", "yes", "bicycle", "no"), opposite, path(-18));
		// Without the opposite carriageway it's the path of this road
		assertSign(PathSign.OPTIONAL, road, path(-18));
		// On that path, the road is the nearest one
		assertSign(PathSign.OPTIONAL, path(0), line(6, tags("highway", "secondary", "maxspeed", "50")),
				line(18, tags("highway", "secondary", "maxspeed", "50")));
		// A slip road doesn't have the path for itself, and the next part of the same road isn't another one
		assertSign(PathSign.OPTIONAL, road, line(5, tags("highway", "secondary_link")), path(10));
		assertSign(PathSign.OPTIONAL, road, line(1, tags("highway", "secondary")), path(10));
	}

	@Test
	public void testCycleHighway() {
		RouteDataObject road = road("maxspeed", "50");
		RouteDataObject path = path(6);
		cycleHighways.put(path, "F3");
		for (SpeedPedelecSigns signs : new SpeedPedelecSigns[] {signs(NORTH, path, road), signs(NORTH, road, path)}) {
			Assert.assertEquals(PathSign.CYCLE_HIGHWAY, signs.pathSign);
			Assert.assertEquals("F3", signs.cycleHighway);
			Assert.assertEquals(50, signs.speedLimit * 3.6, 0.01);
		}
		// A way without a cycle path
		RouteDataObject quietRoad = road();
		cycleHighways.put(quietRoad, "F203");
		Assert.assertEquals("F203", signs(NORTH, quietRoad).cycleHighway);
		Assert.assertFalse(signs(NORTH, quietRoad).isSame(signs(NORTH, path, road)));
		Assert.assertNull(signs(NORTH, road).cycleHighway);
		twoWayPaths.add(path);
		assertSign(PathSign.CYCLE_HIGHWAY, path, road);
	}

	@Test
	public void testSignsThatMatterMoreThanTheCycleHighway() {
		RouteDataObject path = path(6);
		cycleHighways.put(path, "F3");
		assertSign(PathSign.COMPULSORY, path, road("maxspeed", "70"));
		RouteDataObject street = road("cyclestreet", "yes");
		cycleHighways.put(street, "F3");
		assertSign(PathSign.CYCLE_STREET, street);
		Assert.assertNull(signs(NORTH, street).cycleHighway);
		data.put(path, Access.NO);
		assertSign(PathSign.FORBIDDEN, path, road("maxspeed", "50"));
	}

	@Test
	public void testPathForBothDirections() {
		RouteDataObject road = road("maxspeed", "50");
		RouteDataObject path = path(6);
		twoWayPaths.add(path);
		assertSign(PathSign.NONE, path, road);
		assertSign(PathSign.NONE, road, path);
		assertSign(PathSign.NONE, path);
		assertSpeed(50, path, road);
		assertSign(PathSign.COMPULSORY, path, road("maxspeed", "70"));
		// Not a way of its own
		RouteDataObject roadWithPath = road("maxspeed", "50", "cycleway", "track");
		assertSign(PathSign.OPTIONAL, roadWithPath);
		twoWayPaths.add(roadWithPath);
		assertSign(PathSign.NONE, roadWithPath);
		data.put(path, Access.NO);
		assertSign(PathSign.FORBIDDEN, path, road);
	}

	@Test
	public void testShortPiecesOfAPath() {
		RouteDataObject road = road("maxspeed", "50");
		RouteDataObject before = way(tags("highway", "cycleway"), 6, -60, 6, -5);
		RouteDataObject here = way(tags("highway", "cycleway"), 6, -5, 6, 5);
		RouteDataObject after = way(tags("highway", "cycleway"), 6, 5, 6, 60);
		// An island for both directions in a path for one
		twoWayPaths.add(here);
		assertSign(PathSign.OPTIONAL, here, before, after, road);
		assertSign(PathSign.OPTIONAL, road, before, here, after);
		// The path changes here
		twoWayPaths.add(after);
		assertSign(PathSign.NONE, here, before, after, road);
		// A piece that isn't mapped as well as the rest
		twoWayPaths.add(before);
		twoWayPaths.remove(here);
		assertSign(PathSign.NONE, here, before, after, road);
		assertSign(PathSign.NONE, road, before, here, after);
	}

	@Test
	public void testSameSignsOnThePath() {
		RouteDataObject path = path(6);
		assertSign(PathSign.OPTIONAL, path, road("maxspeed", "50"));
		assertSign(PathSign.COMPULSORY, path, road("maxspeed", "70"));
		assertSign(PathSign.OPEN, path);
		assertSign(PathSign.CYCLE_STREET, path, road("cyclestreet", "yes"));
		data.put(path, Access.NO);
		assertSign(PathSign.FORBIDDEN, path, road("maxspeed", "70"));
	}

	@Test
	public void testOptionalOnlyWhenTheRoadIsOpenToo() {
		// Above 50 km/h the path would be compulsory, so an unknown limit isn't enough
		assertSign(PathSign.OPEN, road(), path(6));
		assertSign(PathSign.OPEN, path(6), road());
		RouteDataObject open = path(6);
		data.put(open, Access.YES);
		assertSign(PathSign.OPEN, road(), open);
		assertSign(PathSign.OPEN, open);

		assertSign(PathSign.OPEN, road("maxspeed", "50", "motorroad", "yes"), path(6));
		for (String tag : new String[] {"access", "vehicle", "motor_vehicle"}) {
			for (String value : new String[] {"no", "destination", "private"}) {
				assertSign(PathSign.OPEN, path(6), road("maxspeed", "50", tag, value));
			}
			assertSign(PathSign.OPTIONAL, path(6), road("maxspeed", "50", tag, "yes"));
		}
		// C11 is about bicycles, and it's what the maps have for bicycle=use_sidepath
		assertSign(PathSign.OPTIONAL, road("maxspeed", "50", "bicycle", "no"), path(6));
		assertSign(PathSign.OPTIONAL, path(6), road("maxspeed", "50", "bicycle", "no"));
		assertSign(PathSign.COMPULSORY, road("maxspeed", "70", "motorroad", "yes"), path(6));
	}

	@Test
	public void testOptionalAbroadOnlyWhenTheRoadIsOpenToo() {
		for (Country c : new Country[] {Country.GERMANY, Country.AUSTRIA, Country.FRANCE, Country.NORWAY, Country.SWEDEN}) {
			country = c;
			RouteDataObject open = path(6);
			data.put(open, Access.YES);
			assertSign(PathSign.OPTIONAL, road(), open); // the limit doesn't matter there
			assertSign(PathSign.OPEN, open);
			assertSign(PathSign.OPEN, open, road("motorroad", "yes"));
			assertSign(PathSign.OPEN, open, road("moped", "no"));
			RouteDataObject closedRoad = road();
			data.put(closedRoad, Access.NO);
			assertSign(PathSign.OPEN, open, closedRoad);
		}
		country = Country.FRANCE;
		assertSign(PathSign.OPEN, path(6, "moped", "yes"));
		country = Country.NETHERLANDS;
		RouteDataObject unknownSign = path(6);
		data.put(unknownSign, Access.YES); // G12a, which is compulsory, or G11 with a panel
		assertSign(PathSign.OPEN, road("maxspeed", "50"), unknownSign);
		RouteDataObject exempted = path(6, "moped", "no");
		data.put(exempted, Access.YES);
		assertSign(PathSign.OPTIONAL, road("maxspeed", "50"), exempted);
		assertSign(PathSign.OPEN, exempted);
	}

	@Test
	public void testUnknownPlace() {
		Assert.assertSame(SpeedPedelecSigns.NONE, SpeedPedelecSigns.get(country, null, Collections.emptyList(), LAT, LON,
				NORTH, router(), wayData()));
		Assert.assertEquals(PathSign.COMPULSORY, signs(Float.NaN, road("maxspeed", "70"), path(-6, "oneway", "-1")).pathSign);
	}

	// ---------------------------------------------------------------- speed limit

	@Test
	public void testSpeedLimitOfTheRoad() {
		assertSpeed(30, road("maxspeed", "30"));
		assertSpeed(50, road("maxspeed", "50"));
		assertSpeed(0, road());
		assertSpeed(0, road("cycleway", "track"));
		RouteDataObject bothWays = road("maxspeed:forward", "70", "maxspeed:backward", "50");
		assertSpeed(70, bothWays);
		Assert.assertEquals(50, signs(SOUTH, bothWays).speedLimit * 3.6, 0.01);
	}

	@Test
	public void testSpeedLimitOfTheKindOfRoad() {
		assertSpeed(30, road("cyclestreet", "yes"));
		assertSpeed(30, road("cyclestreet", "yes", "maxspeed", "50"));
		assertSpeed(20, road("cyclestreet", "yes", "maxspeed", "20"));
		assertSpeed(20, line(0, tags("highway", "living_street")));
	}

	@Test
	public void testSpeedLimitOnThePath() {
		// The limit of the road counts for the cycle path along it as well
		assertSpeed(50, path(6), road("maxspeed", "50"));
		assertSpeed(30, path(6), road("maxspeed", "30"));
		assertSpeed(0, path(6), road());
		assertSpeed(0, path(6));
		assertSpeed(25, path(6, "maxspeed", "25"), road("maxspeed", "50"));
		for (PathType type : new PathType[] {PathType.SEGREGATED, PathType.SHARED}) { // D9 and D10
			RouteDataObject path = path(6);
			pathTypes.put(path, type);
			assertSpeed(30, path, road("maxspeed", "70"));
			assertSpeed(30, path);
			assertSpeed(20, path, road("maxspeed", "20"));
			assertSpeed(50, road("maxspeed", "50"), path); // on the road, as you like or because the path is closed
		}
		RouteDataObject segregated = path(6);
		pathTypes.put(segregated, PathType.SEGREGATED);
		assertSpeed(30, road("maxspeed", "70"), segregated); // on the path, because you have to
		// Without the sign it's probably D7
		assertSpeed(70, path(6, "foot", "designated", "segregated", "yes"), road("maxspeed", "70"));
	}

	@Test
	public void testSpeedLimitOfARoadDrawnTheOtherWay() {
		RouteDataObject road = reversed(road("maxspeed:forward", "70", "maxspeed:backward", "50"));
		assertSpeed(50, road);
		assertSpeed(50, path(6), road);
	}

	// ---------------------------------------------------------------- other countries

	@Test
	public void testNetherlands() {
		country = Country.NETHERLANDS;
		// G12a
		for (String moped : new String[] {"yes", "designated"}) {
			assertSign(PathSign.COMPULSORY, PathType.MOPED, road("maxspeed", "50"), path(6, "moped", moped));
			assertSign(PathSign.COMPULSORY, PathType.MOPED, path(6, "moped", moped));
		}
		// G11, or G12a that isn't known as such
		assertSign(PathSign.FORBIDDEN, PathType.CYCLE, road("maxspeed", "80"), path(6, "moped", "no"));
		assertSign(PathSign.NONE, road("maxspeed", "80"), path(6));
		assertSign(PathSign.NONE, road("maxspeed", "50", "cycleway", "track"));
		assertSign(PathSign.NONE, road("maxspeed", "50", "cycleway", "lane"));
		// Panels for speed pedelecs
		RouteDataObject open = path(6, "moped", "no");
		data.put(open, Access.YES);
		assertSign(PathSign.OPTIONAL, PathType.CYCLE, road("maxspeed", "50"), open);
		RouteDataObject closed = path(6, "moped", "designated");
		data.put(closed, Access.NO);
		assertSign(PathSign.FORBIDDEN, PathType.MOPED, road("maxspeed", "50"), closed);
		// The law has no cycle streets
		assertSign(PathSign.NONE, road("cyclestreet", "yes"));
		assertSpeed(0, road("cyclestreet", "yes"));
		assertSpeed(30, road("cyclestreet", "yes", "maxspeed", "30"));
	}

	@Test
	public void testSpeedLimitInTheNetherlands() {
		country = Country.NETHERLANDS;
		RouteDataObject path = path(6, "moped", "designated");
		String[][] limits = {{"30", "30"}, {"50", "30"}, {"60", "40"}, {"80", "40"}, {"100", "40"}, {"70", "0"}, {"15", "15"}};
		for (String[] limit : limits) {
			assertSpeed(Integer.parseInt(limit[1]), path, road("maxspeed", limit[0]));
			assertSpeed(Integer.parseInt(limit[1]), road("maxspeed", limit[0]), path);
		}
		assertSpeed(0, path);
		assertSpeed(30, path(6, "moped", "designated", "maxspeed", "30"), road("maxspeed", "80"));
		assertSpeed(40, path(6, "moped", "designated", "maxspeed", "50"));
		assertSpeed(50, road("maxspeed", "50"), path(6, "moped", "no"));
		assertSpeed(15, line(0, tags("highway", "living_street")));
	}

	@Test
	public void testCountriesWhereCyclePathsAreClosed() {
		for (Country c : new Country[] {Country.GERMANY, Country.AUSTRIA, Country.FRANCE, Country.NORWAY, Country.SWEDEN}) {
			country = c;
			assertSign(PathSign.FORBIDDEN, PathType.CYCLE, road("maxspeed", "70"), path(6));
			assertSign(PathSign.FORBIDDEN, PathType.CYCLE, road("maxspeed", "50"), path(6, "moped", "no"));
			assertSign(PathSign.FORBIDDEN, PathType.SHARED, path(6, "foot", "designated"));
			assertSign(PathSign.FORBIDDEN, PathType.SHARED, path(6, "foot", "designated", "segregated", "no"));
			assertSign(PathSign.FORBIDDEN, PathType.SEGREGATED, path(6, "foot", "designated", "segregated", "yes"));
			assertSign(PathSign.FORBIDDEN, road("maxspeed", "50", "cycleway", "track"));
			boolean laneIsClosed = c == Country.FRANCE || c == Country.NORWAY;
			assertSign(laneIsClosed ? PathSign.FORBIDDEN : PathSign.NONE, road("maxspeed", "50", "cycleway", "lane"));
			assertSign(PathSign.NONE, road("maxspeed", "50"));

			RouteDataObject open = path(6);
			data.put(open, Access.YES);
			assertSign(PathSign.OPTIONAL, road("maxspeed", "70"), open);
		}
	}

	@Test
	public void testPathsOpenToMopeds() {
		RouteDataObject path = path(6, "moped", "yes");
		Map<Country, PathSign> expected = new HashMap<>();
		expected.put(Country.GERMANY, PathSign.NONE);
		expected.put(Country.AUSTRIA, PathSign.NONE);
		expected.put(Country.NORWAY, PathSign.NONE);
		expected.put(Country.FRANCE, PathSign.OPTIONAL);
		expected.put(Country.SWEDEN, PathSign.FORBIDDEN);
		expected.put(Country.SWITZERLAND, PathSign.COMPULSORY);
		expected.put(Country.DENMARK, PathSign.COMPULSORY);
		for (Country c : expected.keySet()) {
			country = c;
			Assert.assertEquals(c.name(), expected.get(c), signs(NORTH, road("maxspeed", "50"), path).pathSign);
		}
	}

	@Test
	public void testCountriesWhereCyclePathsAreCompulsory() {
		for (Country c : new Country[] {Country.SWITZERLAND, Country.DENMARK}) {
			country = c;
			assertSign(PathSign.COMPULSORY, PathType.CYCLE, road("maxspeed", "30"), path(6));
			assertSign(PathSign.COMPULSORY, PathType.SHARED, path(6, "foot", "designated", "segregated", "no"));
			assertSign(PathSign.COMPULSORY, PathType.SEGREGATED, path(6, "foot", "designated", "segregated", "yes"));
			assertSign(PathSign.COMPULSORY, road("maxspeed", "50", "cycleway", "track"));
			assertSign(PathSign.COMPULSORY, road("maxspeed", "50", "cycleway", "lane"));
			assertSpeed(50, road("maxspeed", "50"), path(6, "foot", "designated", "segregated", "yes"));
			RouteDataObject closed = path(6);
			data.put(closed, Access.NO);
			assertSign(PathSign.FORBIDDEN, road("maxspeed", "50"), closed);
		}
		country = Country.SWITZERLAND;
		assertSign(PathSign.NONE, road("maxspeed", "50"), path(6, "moped", "no"));
		country = Country.DENMARK;
		assertSign(PathSign.COMPULSORY, road("maxspeed", "50"), path(6, "moped", "no"));
	}

	@Test
	public void testCycleStreetsAbroad() {
		for (Country c : new Country[] {Country.GERMANY, Country.AUSTRIA}) {
			country = c;
			assertSign(PathSign.CYCLE_STREET, road("bicycle_road", "yes", "motor_vehicle", "yes"));
			assertSign(PathSign.CYCLE_STREET, road("bicycle_road", "yes", "vehicle", "no", "motor_vehicle", "yes"));
			// Closed to a rider who isn't going there, or it isn't known
			assertSign(PathSign.NONE, road("bicycle_road", "yes", "motor_vehicle", "destination"));
			assertSign(PathSign.NONE, road("bicycle_road", "yes", "vehicle", "no"));
			assertSign(PathSign.NONE, road("bicycle_road", "yes"));
			assertSpeed(30, road("bicycle_road", "yes", "maxspeed", "50"));
		}
		country = Country.DENMARK;
		assertSign(PathSign.CYCLE_STREET, road("cyclestreet", "yes"));
		assertSpeed(30, road("cyclestreet", "yes"));
		country = Country.SWEDEN;
		assertSign(PathSign.NONE, road("cyclestreet", "yes"));
		assertSpeed(30, road("cyclestreet", "yes"));
		for (Country c : new Country[] {Country.FRANCE, Country.NORWAY, Country.SWITZERLAND}) {
			country = c;
			assertSign(PathSign.NONE, road("cyclestreet", "yes"));
			assertSpeed(50, road("cyclestreet", "yes", "maxspeed", "50"));
		}
	}

	@Test
	public void testLivingStreetsAbroad() {
		Map<Country, Integer> expected = new HashMap<>();
		expected.put(Country.SWITZERLAND, 20);
		expected.put(Country.FRANCE, 20);
		expected.put(Country.DENMARK, 15);
		// "Walking pace"
		expected.put(Country.GERMANY, 0);
		expected.put(Country.AUSTRIA, 0);
		expected.put(Country.NORWAY, 0);
		expected.put(Country.SWEDEN, 0);
		for (Country c : expected.keySet()) {
			country = c;
			assertSpeed(expected.get(c), line(0, tags("highway", "living_street")));
		}
	}

	@Test
	public void testCountryWithoutKnownRules() {
		country = null;
		assertSign(PathSign.NONE, road("maxspeed", "70", "cycleway", "track"));
		assertSign(PathSign.NONE, road("maxspeed", "70"), path(6));
		assertSign(PathSign.NONE, path(6, "foot", "designated", "segregated", "no"));
		assertSign(PathSign.NONE, road("cyclestreet", "yes"));
		assertSpeed(70, road("maxspeed", "70", "cycleway", "track"));
		assertSpeed(50, road("cyclestreet", "yes", "maxspeed", "50"));
		assertSpeed(0, line(0, tags("highway", "living_street")));
	}

	@Test
	public void testCountryOfARoad() {
		Assert.assertEquals(Country.BELGIUM, countryOf("Belgium_flanders_europe"));
		Assert.assertEquals(Country.BELGIUM, countryOf("Belgium_flanders_europe", "Belgium_wallonia_europe"));
		Assert.assertEquals(Country.GERMANY, countryOf("Germany_nordrhein-westfalen_koeln_europe"));
		Assert.assertEquals(Country.DENMARK, countryOf("Denmark_europe"));
		Assert.assertNull(countryOf("Luxembourg_europe"));
		Assert.assertNull(countryOf("Netherlands-antilles_centralamerica"));
		Assert.assertNull(countryOf("My own map"));
		Assert.assertNull(countryOf((String) null));
		Assert.assertNull(countryOf());
		// Near a border
		Assert.assertNull(countryOf("Belgium_flanders_europe", "Netherlands_limburg_europe"));
		Assert.assertNull(countryOf("Belgium_wallonia_europe", "Luxembourg_europe"));
		Assert.assertNull(countryOf("Liechtenstein_europe", "Switzerland_eastern_europe"));
	}

	// ---------------------------------------------------------------- where the rider is

	@Test
	public void testCurrentWay() {
		RouteDataObject road = line(4, tags("highway", "secondary"));
		RouteDataObject path = path(9);
		RouteDataObject sideStreet = across(tags("highway", "residential"));
		RouteDataObject sidewalk = line(2, tags("highway", "footway"));
		Assert.assertSame(road, current(NORTH, path, road));
		Assert.assertSame(road, current(SOUTH, path, road));
		Assert.assertSame(path, current(NORTH, path));
		RouteDataObject atTheCrossing = across(tags("highway", "residential"));
		atTheCrossing.pointsY = new int[] {y(0), y(0)};
		Assert.assertSame("passes a side street", road, current(NORTH, atTheCrossing, road, sideStreet));
		Assert.assertSame("turned into the side street", atTheCrossing, current(90, atTheCrossing, road));
		Assert.assertSame("standing still", atTheCrossing, current(Float.NaN, atTheCrossing, road));
		Assert.assertSame(road, current(NORTH, sidewalk, road));
		Assert.assertNull(current(NORTH, sidewalk));
		Assert.assertNull(current(NORTH, line(25, tags("highway", "secondary"))));
		Assert.assertNull(current(NORTH));
	}

	@Test
	public void testCurrentWayThatIsClosedToBikes() {
		// The maps have bicycle=no for a road with bicycle=use_sidepath
		RouteDataObject road = line(0, tags("highway", "secondary", "maxspeed", "70", "bicycle", "no"));
		RouteDataObject path = path(6);
		Assert.assertSame(road, current(NORTH, road, path));
		assertSign(PathSign.COMPULSORY, road, path);
		assertSign(PathSign.COMPULSORY, path, road);
	}

	private static RouteDataObject current(float bearing, RouteDataObject... nearby) {
		return SpeedPedelecSigns.findCurrent(Arrays.asList(nearby), LAT, LON, bearing, router());
	}

	private void assertSign(PathSign expected, RouteDataObject current, RouteDataObject... nearby) {
		Assert.assertEquals(expected, signs(NORTH, current, nearby).pathSign);
	}

	private void assertSign(PathSign expected, PathType type, RouteDataObject current, RouteDataObject... nearby) {
		assertSign(expected, current, nearby);
		Assert.assertEquals(type, signs(NORTH, current, nearby).pathType);
	}

	private void assertSpeed(int expectedKmh, RouteDataObject current, RouteDataObject... nearby) {
		Assert.assertEquals(expectedKmh, signs(NORTH, current, nearby).speedLimit * 3.6, 0.01);
	}

	private SpeedPedelecSigns signs(float bearing, RouteDataObject current, RouteDataObject... nearby) {
		List<RouteDataObject> ways = new ArrayList<>(Arrays.asList(nearby));
		ways.add(current);
		return SpeedPedelecSigns.get(country, current, ways, LAT, LON, bearing, router(), wayData());
	}

	private WayData wayData() {
		return new WayData() {
			@Override
			public Access getAccess(RouteDataObject way) {
				return data.get(way);
			}

			@Override
			public PathType getPathType(RouteDataObject path) {
				return pathTypes.get(path);
			}

			@Override
			public boolean isCycleStreet(RouteDataObject road) {
				return cycleStreets.contains(road);
			}

			@Override
			public boolean isLimitUnsure(RouteDataObject road) {
				return unsureLimits.contains(road);
			}

			@Override
			public String getCycleHighway(RouteDataObject way) {
				return cycleHighways.get(way);
			}

			@Override
			public boolean isTwoWayPath(RouteDataObject way) {
				return twoWayPaths.contains(way);
			}
		};
	}

	private static Country countryOf(String... mapNames) {
		return Country.ofMaps(Arrays.asList(mapNames));
	}

	private static GeneralRouter router() {
		return builder.build("speed_pedelec", new RoutingMemoryLimits(30, 256), new LinkedHashMap<>()).router;
	}

	private static RouteDataObject road(String... tagValues) {
		Map<String, String> tags = tags("highway", "secondary");
		tags.putAll(tags(tagValues));
		return line(0, tags);
	}

	private static RouteDataObject path(double metersToTheRight, String... tagValues) {
		Map<String, String> tags = tags("highway", "cycleway");
		tags.putAll(tags(tagValues));
		return line(metersToTheRight, tags);
	}

	/** From 100 m south to 100 m north of the rider. */
	private static RouteDataObject line(double metersToTheRight, Map<String, String> tags) {
		RouteDataObject way = SpeedPedelecProfileTest.way(tags);
		int x = MapUtils.get31TileNumberX(LON + metersToTheRight / (111320 * Math.cos(Math.toRadians(LAT))));
		way.pointsX = new int[] {x, x, x};
		way.pointsY = new int[] {y(-100), y(-30), y(100)};
		return way;
	}

	/** @param meters to the right and to the north of the rider, for each point */
	private static RouteDataObject way(Map<String, String> tags, double... meters) {
		RouteDataObject way = SpeedPedelecProfileTest.way(tags);
		way.pointsX = new int[meters.length / 2];
		way.pointsY = new int[meters.length / 2];
		for (int i = 0; i < way.pointsX.length; i++) {
			way.pointsX[i] = MapUtils.get31TileNumberX(LON + meters[2 * i] / (111320 * Math.cos(Math.toRadians(LAT))));
			way.pointsY[i] = y(meters[2 * i + 1]);
		}
		return way;
	}

	private static RouteDataObject across(Map<String, String> tags) {
		RouteDataObject way = SpeedPedelecProfileTest.way(tags);
		way.pointsX = new int[] {MapUtils.get31TileNumberX(LON - 0.001), MapUtils.get31TileNumberX(LON + 0.001)};
		way.pointsY = new int[] {y(5), y(5)};
		return way;
	}

	private static RouteDataObject reversed(RouteDataObject way) {
		way.pointsY = new int[] {way.pointsY[2], way.pointsY[1], way.pointsY[0]};
		return way;
	}

	private static int y(double metersNorth) {
		return MapUtils.get31TileNumberY(LAT + metersNorth / 111320);
	}
}
