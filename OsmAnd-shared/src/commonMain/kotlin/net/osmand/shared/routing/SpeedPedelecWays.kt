package net.osmand.shared.routing

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import net.osmand.shared.data.CountryDataIndex
import net.osmand.shared.data.decodeCountryData

/**
 * Ids of OpenStreetMap ways by what speed_pedelec=* and the traffic signs on them say. The signs come from
 * OpenStreetMap too, and in Flanders from the open data of the roads agency.
 */
@Serializable
data class SpeedPedelecWays(
	val yes: List<Long> = emptyList(),
	val no: List<Long> = emptyList(),
	/** Cycle paths that speed pedelecs have to use */
	val must: List<Long> = emptyList(),
	/** Roads with a cycle path, not a way of its own, that is closed to speed pedelecs */
	@SerialName("track_no") val trackNo: List<Long> = emptyList(),
	/** Roads with the sign of a cycle street, where OpenStreetMap doesn't have cyclestreet=yes */
	@SerialName("cycle_street") val cycleStreet: List<Long> = emptyList(),
	/** Cycle paths with sign D7 (cycle path), where the tags don't tell */
	val d7: List<Long> = emptyList(),
	/** Cycle paths with sign D9 (next to a footway) */
	val d9: List<Long> = emptyList(),
	/** Cycle paths with sign D10 (shared with pedestrians) */
	val d10: List<Long> = emptyList(),
	/** Roads along a cycle path with at most 50 km/h in OpenStreetMap and more in the official data */
	@SerialName("limit_unsure") val limitUnsure: List<Long> = emptyList(),
	/** Cycle paths for both directions, and roads with one that isn't a way of its own */
	@SerialName("two_way") val twoWay: List<Long> = emptyList(),
	/** Ways on a cycle highway by its number, like "F3" */
	@SerialName("cycle_highway") val cycleHighway: Map<String, List<Long>> = emptyMap()
)

/**
 * The ways of a country where something is known that matters to speed pedelecs: a file of
 * cdn.velopilot.be/speed-pedelec, made by scripts/speed-pedelec in velo-pilot/site. The offline maps don't have this.
 */
@Serializable
data class SpeedPedelecData(val format: Int, val ways: SpeedPedelecWays = SpeedPedelecWays()) {

	companion object {
		/** Null for a broken file or a format this version doesn't know. */
		fun decode(text: String): SpeedPedelecData? =
			decodeCountryData<SpeedPedelecData>(text)?.takeIf { it.format == CountryDataIndex.FORMAT }
	}
}
