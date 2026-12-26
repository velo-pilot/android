package net.osmand.shared.transport

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.osmand.shared.data.KLatLon
import net.osmand.shared.util.KMapUtils

/** On how many platforms of a station you can roll a bike onto the train without carrying it. */
@Serializable
enum class BikeBoarding {
	@SerialName("all") ALL,
	@SerialName("some") SOME,
	@SerialName("none") NONE,
	/** The railway doesn't allow taking a bike on or off the train here */
	@SerialName("banned") BANNED,
	@SerialName("unknown") UNKNOWN
}

/** The easiest way to get a bike from the street to a platform. */
@Serializable
enum class PlatformAccess {
	/** At street level or with a ramp */
	@SerialName("level") LEVEL,
	@SerialName("lift") LIFT,
	/** Stairs with a gutter to push a bike up */
	@SerialName("gutter") GUTTER,
	@SerialName("stairs") STAIRS,
	@SerialName("unknown") UNKNOWN
}

/** The step from a platform into a low-floor train. */
@Serializable
enum class BoardingStep {
	@SerialName("level") LEVEL,
	@SerialName("small") SMALL,
	@SerialName("high") HIGH
}

/** Platforms of a station that have the same [access] and [height] (cm above the rail). */
@Serializable
data class StationPlatforms(
	val tracks: List<String>,
	val access: PlatformAccess = PlatformAccess.UNKNOWN,
	val height: Int? = null,
	val step: BoardingStep? = null
) {
	/**
	 * Whether a bike rolls onto the train here: [BikeBoarding.ALL], [BikeBoarding.NONE] or [BikeBoarding.UNKNOWN].
	 * The same rule as summarize() in scripts/stations/build_stations.py of velo-pilot/site, which gives the station's.
	 */
	val easy: BikeBoarding
		get() = when {
			access == PlatformAccess.GUTTER || access == PlatformAccess.STAIRS -> BikeBoarding.NONE
			step != null && step != BoardingStep.LEVEL -> BikeBoarding.NONE
			access == PlatformAccess.UNKNOWN || height == null -> BikeBoarding.UNKNOWN
			else -> BikeBoarding.ALL
		}
}

@Serializable
data class StationAccess(
	val name: String,
	val lat: Double,
	val lon: Double,
	val easy: BikeBoarding = BikeBoarding.UNKNOWN,
	val platforms: List<StationPlatforms> = emptyList()
)

@Serializable
data class StationDataSource(val name: String)

/** The stations of a country: a file of cdn.velopilot.be/stations, made by scripts/stations in velo-pilot/site. */
@Serializable
data class StationAccessData(
	val format: Int,
	val credits: List<StationDataSource> = emptyList(),
	val stations: List<StationAccess> = emptyList()
) {

	/** The station nearest to a place, or null when there is none within [MAX_DISTANCE_METERS]. */
	fun findStation(lat: Double, lon: Double): StationAccess? {
		val place = KLatLon(lat, lon)
		return stations
			.filter { kotlin.math.abs(it.lat - lat) < MAX_LATITUDE_DIFFERENCE }
			.map { it to KMapUtils.getDistance(place, KLatLon(it.lat, it.lon)) }
			.filter { it.second <= MAX_DISTANCE_METERS }
			.minByOrNull { it.second }?.first
	}

	companion object {
		const val FORMAT = 1
		const val MAX_DISTANCE_METERS = 300.0
		private const val MAX_LATITUDE_DIFFERENCE = 0.01

		/** Null for a broken file or a format this version doesn't know. */
		fun decode(text: String): StationAccessData? =
			decodeOrNull<StationAccessData>(text)?.takeIf { it.format == FORMAT }
	}
}

/** A country in the [StationAccessIndex]; [region] is its id in OsmAnd's regions, e.g. "europe_belgium". */
@Serializable
data class StationAccessFile(val file: String, val region: String, val sha256: String)

/** index.json: the countries there are, and the newest version of each. */
@Serializable
data class StationAccessIndex(val format: Int, val countries: Map<String, StationAccessFile> = emptyMap()) {

	/** Files of the countries in [regions]. Names that could end up in another folder are left out. */
	fun filesFor(regions: Set<String>): List<StationAccessFile> =
		countries.values.filter { it.region in regions && FILE_NAME.matches(it.file) }

	/** Whether there is a file for each of [regions]. */
	fun covers(regions: Set<String>): Boolean = filesFor(regions).map { it.region }.toSet().containsAll(regions)

	companion object {
		private val FILE_NAME = Regex("[a-z0-9_-]+\\.json")

		fun decode(text: String): StationAccessIndex? =
			decodeOrNull<StationAccessIndex>(text)?.takeIf { it.format == StationAccessData.FORMAT }
	}
}

private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

private inline fun <reified T> decodeOrNull(text: String): T? = try {
	json.decodeFromString<T>(text)
} catch (e: IllegalArgumentException) {
	null
}
