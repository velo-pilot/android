package net.osmand.shared.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A country in a [CountryDataIndex]; [region] is its id in OsmAnd's regions, e.g. "europe_belgium". */
@Serializable
data class CountryDataFile(val file: String, val region: String, val sha256: String)

/**
 * index.json of a folder on cdn.velopilot.be with one file of data per country: the countries there are, and the
 * newest version of each.
 */
@Serializable
data class CountryDataIndex(val format: Int, val countries: Map<String, CountryDataFile> = emptyMap()) {

	/** Files of the countries in [regions]. Names that could end up in another folder are left out. */
	fun filesFor(regions: Set<String>): List<CountryDataFile> =
		countries.values.filter { it.region in regions && FILE_NAME.matches(it.file) }

	/** Whether there is a file for each of [regions]. */
	fun covers(regions: Set<String>): Boolean = filesFor(regions).map { it.region }.toSet().containsAll(regions)

	companion object {
		const val FORMAT = 1
		private val FILE_NAME = Regex("[a-z0-9_-]+\\.json")

		/** Null for a broken file or a format this version doesn't know. */
		fun decode(text: String): CountryDataIndex? =
			decodeCountryData<CountryDataIndex>(text)?.takeIf { it.format == FORMAT }
	}
}

internal val countryDataJson = Json { ignoreUnknownKeys = true; coerceInputValues = true }

internal inline fun <reified T> decodeCountryData(text: String): T? = try {
	countryDataJson.decodeFromString<T>(text)
} catch (e: IllegalArgumentException) {
	null
}
