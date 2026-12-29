package net.osmand.router;

import net.osmand.binary.RouteDataObject;
import net.osmand.data.LatLon;
import net.osmand.util.MapUtils;

/**
 * Outline of the Brussels-Capital Region. Belgian traffic rules differ per region, while the map of Flanders also
 * holds Brussels, so a road doesn't tell which rules it falls under.
 */
class BrusselsRegion {

	/** Routing profile attribute: the vehicle's speed limit in Brussels, in km/h. */
	static final String MAX_SPEED_ATTRIBUTE = "brusselsMaxSpeed";

	// Latitude, longitude. OpenStreetMap relation 54094, simplified to about 50 m
	private static final double[] OUTLINE = {
			50.8196, 4.2438, 50.8177, 4.2449, 50.8175, 4.2468, 50.8191, 4.2465, 50.8195, 4.2498,
			50.8172, 4.2513, 50.8174, 4.2563, 50.8152, 4.2583, 50.8111, 4.2601, 50.8122, 4.2730,
			50.8107, 4.2759, 50.8082, 4.2770, 50.8071, 4.2828, 50.8088, 4.2899, 50.8083, 4.2944,
			50.8101, 4.2977, 50.8130, 4.3000, 50.8124, 4.3065, 50.8092, 4.3055, 50.8091, 4.3043,
			50.8042, 4.3020, 50.7993, 4.3045, 50.7962, 4.3166, 50.7921, 4.3188, 50.7908, 4.3182,
			50.7888, 4.3197, 50.7872, 4.3192, 50.7854, 4.3212, 50.7832, 4.3219, 50.7769, 4.3305,
			50.7755, 4.3312, 50.7736, 4.3408, 50.7754, 4.3440, 50.7755, 4.3471, 50.7735, 4.3530,
			50.7723, 4.3629, 50.7714, 4.3637, 50.7729, 4.3642, 50.7733, 4.3631, 50.7693, 4.3810,
			50.7686, 4.3811, 50.7687, 4.3827, 50.7637, 4.3829, 50.7781, 4.4332, 50.7765, 4.4346,
			50.7879, 4.4634, 50.7930, 4.4823, 50.8083, 4.4472, 50.8085, 4.4528, 50.8101, 4.4548,
			50.8104, 4.4579, 50.8105, 4.4549, 50.8089, 4.4519, 50.8113, 4.4478, 50.8163, 4.4576,
			50.8184, 4.4547, 50.8204, 4.4767, 50.8355, 4.4657, 50.8374, 4.4682, 50.8402, 4.4668,
			50.8446, 4.4671, 50.8443, 4.4652, 50.8486, 4.4628, 50.8488, 4.4618, 50.8519, 4.4612,
			50.8543, 4.4478, 50.8555, 4.4460, 50.8569, 4.4460, 50.8575, 4.4443, 50.8581, 4.4450,
			50.8604, 4.4391, 50.8585, 4.4374, 50.8612, 4.4298, 50.8625, 4.4310, 50.8629, 4.4266,
			50.8677, 4.4209, 50.8721, 4.4259, 50.8763, 4.4288, 50.8775, 4.4273, 50.8788, 4.4371,
			50.8899, 4.4272, 50.8916, 4.4278, 50.8947, 4.4328, 50.8985, 4.4259, 50.9000, 4.4278,
			50.9030, 4.4230, 50.9039, 4.4181, 50.9054, 4.4179, 50.9070, 4.4125, 50.9086, 4.4124,
			50.9095, 4.4137, 50.9115, 4.4142, 50.9139, 4.4035, 50.9130, 4.4030, 50.9132, 4.3991,
			50.9121, 4.3989, 50.9102, 4.3949, 50.9099, 4.3878, 50.9058, 4.3862, 50.9018, 4.3830,
			50.9008, 4.3792, 50.8970, 4.3775, 50.9012, 4.3640, 50.9023, 4.3407, 50.9007, 4.3302,
			50.8981, 4.3234, 50.8948, 4.3191, 50.8910, 4.3074, 50.8890, 4.2938, 50.8866, 4.2942,
			50.8850, 4.2971, 50.8835, 4.2979, 50.8798, 4.2988, 50.8753, 4.2914, 50.8744, 4.2916,
			50.8732, 4.2880, 50.8689, 4.2840, 50.8657, 4.2793, 50.8615, 4.2808, 50.8599, 4.2803,
			50.8593, 4.2839, 50.8583, 4.2840, 50.8569, 4.2875, 50.8576, 4.2884, 50.8559, 4.2898,
			50.8536, 4.2831, 50.8514, 4.2864, 50.8483, 4.2882, 50.8484, 4.2849, 50.8470, 4.2833,
			50.8465, 4.2846, 50.8450, 4.2847, 50.8439, 4.2845, 50.8438, 4.2836, 50.8407, 4.2837,
			50.8401, 4.2816, 50.8396, 4.2827, 50.8379, 4.2829, 50.8379, 4.2776, 50.8389, 4.2752,
			50.8387, 4.2732, 50.8362, 4.2719, 50.8353, 4.2572, 50.8335, 4.2547, 50.8293, 4.2556,
			50.8263, 4.2543
	};

	private BrusselsRegion() {
	}

	/** Whether the middle of the segment is in Brussels. */
	static boolean contains(RouteSegmentResult segment) {
		LatLon middle = getMiddle(segment);
		return contains(middle.getLatitude(), middle.getLongitude());
	}

	static boolean contains(double lat, double lon) {
		return contains(OUTLINE, lat, lon);
	}

	static LatLon getMiddle(RouteSegmentResult segment) {
		RouteDataObject road = segment.getObject();
		int middle = (segment.getStartPointIndex() + segment.getEndPointIndex()) / 2;
		return new LatLon(MapUtils.get31LatitudeY(road.getPoint31YTile(middle)),
				MapUtils.get31LongitudeX(road.getPoint31XTile(middle)));
	}

	/** Whether the point is in the outline, given as latitude, longitude, latitude... */
	static boolean contains(double[] outline, double lat, double lon) {
		boolean inside = false;
		for (int i = 0, j = outline.length - 2; i < outline.length; j = i, i += 2) {
			double lat1 = outline[i], lon1 = outline[i + 1], lat2 = outline[j], lon2 = outline[j + 1];
			if (lat1 > lat != lat2 > lat && lon < (lon2 - lon1) * (lat - lat1) / (lat2 - lat1) + lon1) {
				inside = !inside;
			}
		}
		return inside;
	}
}
