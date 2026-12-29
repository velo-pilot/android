package net.osmand.shared.transport

/**
 * Railway operators that have a logo on the map.
 *
 * [operators] matches the `operator` tag of train routes, [suburbanNetwork] says that S lines of this operator
 * have their own logo. [localLines] matches the lines that don't add the logo of the operator to that of its S lines.
 * Entries are checked in this order.
 */
enum class RailBrand(
	private val operators: Regex,
	val suburbanNetwork: Boolean,
	private val localLines: Regex? = null
) {
	// L trains and P (peak hour) trains. Maps give a route without a line one of its name: L Kortrijk - Zottegem is LK-Z.
	SNCB(Regex("""\b(NMBS|SNCB)\b"""), true, Regex("^[LP]")),
	NS(Regex("""\bNS\b|Nederlandse Spoorwegen"""), false),
	SNCF(Regex("""\b(SNCF|TER|Transilien)\b"""), false),
	DB(Regex("""\bDB\b|Deutsche Bahn|^S-Bahn (Berlin|Hamburg)\b"""), true);

	internal fun runs(operator: String): Boolean = operators.containsMatchIn(operator)

	internal fun isLocal(line: String): Boolean = localLines?.containsMatchIn(line) == true

	companion object {
		fun ofOperator(operator: String): RailBrand? = entries.firstOrNull { it.runs(operator) }
	}
}

/** A train route that calls at a station. */
data class StationRoute(val ref: String?, val operator: String?)

/** The logos of one station of [brand]: that of the operator when [main], that of its S lines when [suburban], or both. */
data class StationLogos(val brand: RailBrand, val main: Boolean, val suburban: Boolean)

object StationBrands {

	/** S1, S 1, S-34, S20. Not ICE, SWEG or a bare S. */
	private val SUBURBAN_REF = Regex("""^S[ -]?\d+[A-Za-z]?$""")

	/**
	 * The logos of a station served by [routes], or null when no operator with a logo runs the station.
	 *
	 * A station belongs to the operator with the most routes: SNCB trains call at Roosendaal and Lille, and foreign
	 * trains at Brussels. Other operators count too, so that Luxembourg, where SNCB, SNCF and DB all call, gets no logo.
	 * A tie goes to the operator with a logo.
	 *
	 * A station with S lines gets the logo of the operator too when its main line trains call there. That isn't just IC:
	 * some IC trains are in the map under their train number. A route without a line says nothing, so it doesn't count.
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
		val brandRoutes = distinctRoutes.filter { route -> operatorsOf(route).any { brand.runs(it) } }
		val suburban = brand.suburbanNetwork && brandRoutes.any { isSuburban(it) }
		val main = !suburban || brandRoutes.any { isMainLine(it, brand) }
		return StationLogos(brand, main, suburban)
	}

	/** A ref can have more than one line: S63;K82 is an S line. */
	private fun isSuburban(route: StationRoute): Boolean = splitTag(route.ref).any(SUBURBAN_REF::matches)

	private fun isMainLine(route: StationRoute, brand: RailBrand): Boolean =
		!isSuburban(route) && splitTag(route.ref).any { !brand.isLocal(it) }

	private fun operatorsOf(route: StationRoute): List<String> = splitTag(route.operator)

	private fun splitTag(value: String?): List<String> =
		value?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
}
