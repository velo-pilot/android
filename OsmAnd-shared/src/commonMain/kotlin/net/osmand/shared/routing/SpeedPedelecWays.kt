package net.osmand.shared.routing

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import net.osmand.shared.data.CountryDataIndex
import net.osmand.shared.data.decodeCountryData

/** Ids of OpenStreetMap ways by what speed_pedelec=* and the traffic signs on them say. */
@Serializable
data class SpeedPedelecWays(
	val yes: List<Long> = emptyList(),
	val no: List<Long> = emptyList(),
	/** Cycle paths that speed pedelecs have to use */
	val must: List<Long> = emptyList(),
	/** Roads with a cycle path, not a way of its own, that is closed to speed pedelecs */
	@SerialName("track_no") val trackNo: List<Long> = emptyList()
)

/**
 * The ways of a country where OpenStreetMap says something about speed pedelecs: a file of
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
