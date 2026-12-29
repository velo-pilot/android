package net.osmand.shared.transport

/** S1, S 1, S-34, S20. Not ICE, SWEG or a bare S. */
private val S_LINES = Regex("""^S[ -]?\d+[A-Za-z]?$""")

/**
 * Railway operators that have a logo on the map.
 *
 * [operators] matches the `operator` tag of train routes. [suburbanLines] matches the line or the name of the routes in
 * the suburban network that has its own logo, and [suburbanOperators] matches others that run a part of that network.
 * [localLines] matches the lines that don't add the logo of the operator to that of its suburban network.
 * Entries are checked in this order.
 */
enum class RailBrand(
	private val operators: Regex,
	private val suburbanLines: Regex? = null,
	private val suburbanOperators: Regex? = null,
	private val localLines: Regex? = null
) {
	// L trains and P (peak hour) trains. Maps give a route without a line one of its name: L Kortrijk - Zottegem is LK-Z.
	SNCB(Regex("""\b(NMBS|SNCB)\b"""), S_LINES, localLines = Regex("^[LP]")),
	NS(Regex("""\bNS\b|Nederlandse Spoorwegen""")),
	// The line of the RER is just a letter, and Normandy has a line C too. RATP runs a part of the RER A and B.
	// OSLO is the SNCF subsidiary that runs the Ouigo Train Classique.
	SNCF(Regex("""\b(SNCF|TER|Transilien|OSLO)\b"""), Regex("""^RER\b"""), suburbanOperators = Regex("""\bRATP\b""")),
	DB(Regex("""\bDB\b|Deutsche Bahn|^S-Bahn (Berlin|Hamburg)\b"""), S_LINES);

	internal fun isSuburban(route: StationRoute): Boolean =
		suburbanLines != null && (route.lines + listOfNotNull(route.name)).any { suburbanLines.containsMatchIn(it) }

	internal fun isMainLine(route: StationRoute): Boolean =
		!isSuburban(route) && route.lines.any { localLines?.containsMatchIn(it) != true }

	companion object {
		fun ofOperator(operator: String): RailBrand? = entries.firstOrNull { it.operators.containsMatchIn(operator) }

		/** The brand that [operator] runs [route] for. */
		internal fun of(operator: String, route: StationRoute): RailBrand? = ofOperator(operator)
			?: entries.firstOrNull { it.suburbanOperators?.containsMatchIn(operator) == true && it.isSuburban(route) }
	}
}

/** A train route that calls at a station. */
data class StationRoute(val ref: String?, val operator: String?, val name: String? = null) {

	/** A ref can have more than one line: S63;K82. */
	internal val lines: List<String> get() = splitTag(ref)

	internal val operators: List<String> get() = splitTag(operator)

	private fun splitTag(value: String?): List<String> =
		value?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
}

/** A logo of [brand]: that of its suburban network when [suburban], or else that of the operator. */
data class StationLogo(val brand: RailBrand, val suburban: Boolean = false)

object StationBrands {

	/**
	 * The logos of a station served by [routes], none when no operator with a logo runs the station.
	 *
	 * A station belongs to the operator with the most lines: SNCB trains call at Roosendaal and Lille, and foreign
	 * trains at Brussels. Other operators count too, so that Luxembourg, where SNCB, SNCF and DB all call, gets no logo.
	 * A tie goes to the operators with a logo: Noorderkempen, with a line of SNCB and one of NS, has both.
	 *
	 * A station with suburban trains gets the logo of the operator too when its main line trains call there. In Belgium
	 * that isn't just IC: some IC trains are in the map under their train number. A route without a line doesn't count.
	 */
	fun resolve(routes: Collection<StationRoute>): List<StationLogo> {
		// A line has routes per direction and variant, and sometimes more than one name for the same operator
		val linesPerOperator = mutableMapOf<Any, MutableSet<String?>>()
		for (route in routes) {
			ownersOf(route).forEach { linesPerOperator.getOrPut(it) { mutableSetOf() }.add(route.ref) }
		}
		val most = linesPerOperator.values.maxOfOrNull { it.size } ?: return emptyList()
		val brands = linesPerOperator.filterValues { it.size == most }.keys.filterIsInstance<RailBrand>().sorted()
		val brand = brands.singleOrNull() ?: return brands.map { StationLogo(it) }

		val brandRoutes = routes.filter { brand in ownersOf(it) }
		val suburban = brandRoutes.any { brand.isSuburban(it) }
		val main = !suburban || brandRoutes.any { brand.isMainLine(it) }
		return listOfNotNull(StationLogo(brand).takeIf { main }, StationLogo(brand, suburban = true).takeIf { suburban })
	}

	/** The brands that run [route], and the names of the operators without a logo. */
	private fun ownersOf(route: StationRoute): Set<Any> = route.operators.map { RailBrand.of(it, route) ?: it }.toSet()
}
