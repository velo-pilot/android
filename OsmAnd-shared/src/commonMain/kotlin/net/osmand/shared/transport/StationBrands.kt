package net.osmand.shared.transport

/**
 * Railway operators that have a logo on the map.
 *
 * [operators] matches the `operator` tag of train routes, [suburbanNetwork] says that S lines of this operator
 * have their own logo. Entries are checked in this order.
 */
enum class RailBrand(private val operators: Regex, val suburbanNetwork: Boolean) {
	SNCB(Regex("""\b(NMBS|SNCB)\b"""), true),
	NS(Regex("""\bNS\b|Nederlandse Spoorwegen"""), false),
	SNCF(Regex("""\b(SNCF|TER|Transilien)\b"""), false),
	DB(Regex("""\bDB\b|Deutsche Bahn|^S-Bahn (Berlin|Hamburg)\b"""), true);

	internal fun runs(operator: String): Boolean = operators.containsMatchIn(operator)

	companion object {
		fun ofOperator(operator: String): RailBrand? = entries.firstOrNull { it.runs(operator) }
	}
}

/** A train route that calls at a station. */
data class StationRoute(val ref: String?, val operator: String?)

/** The logos of one station: its [brand], and the S line logo next to it when [suburban]. */
data class StationLogos(val brand: RailBrand, val suburban: Boolean)

object StationBrands {

	/** S1, S 1, S-34, S20. Not ICE, SWEG or a bare S. */
	private val SUBURBAN_REF = Regex("""^S[ -]?\d+[A-Za-z]?$""")

	/**
	 * The logos of a station served by [routes], or null when no operator with a logo runs the station.
	 *
	 * A station belongs to the operator with the most routes: SNCB trains call at Roosendaal and Lille, and foreign
	 * trains at Brussels. Other operators count too, so that Luxembourg, where SNCB, SNCF and DB all call, gets no logo.
	 * A tie goes to the operator with a logo.
	 */
	fun resolve(routes: Collection<StationRoute>): StationLogos? {
		val distinctRoutes = routes.toSet()
		val routesPerOperator = mutableMapOf<Any, Int>()
		for (route in distinctRoutes) {
			val owners = operatorsOf(route).map { RailBrand.ofOperator(it) ?: it }.toSet()
			owners.forEach { routesPerOperator[it] = (routesPerOperator[it] ?: 0) + 1 }
		}
		val most = routesPerOperator.values.maxOrNull() ?: return null
		val brand = routesPerOperator.filterValues { it == most }.keys.filterIsInstance<RailBrand>().minOrNull()
			?: return null
		val suburban = brand.suburbanNetwork && distinctRoutes.any { route ->
			isSuburban(route) && operatorsOf(route).any { brand.runs(it) }
		}
		return StationLogos(brand, suburban)
	}

	private fun isSuburban(route: StationRoute): Boolean = route.ref?.trim()?.let(SUBURBAN_REF::matches) == true

	private fun operatorsOf(route: StationRoute): List<String> =
		route.operator?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
}
