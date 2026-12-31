package net.osmand.shared.vehicle.battery

/** What a rider needs to know about a public charging point. [free] = marked as free; unknown counts as not free. */
data class ChargingPoint(val kind: Kind, val free: Boolean) {

	enum class Kind {
		/** For bikes, or with a household socket that the charger of a bike or e-scooter fits */
		BIKE,

		/** All others: nearly always for cars */
		CAR
	}
}

/** Tells from the tags of a charging station in the maps (POI additionals) who can charge there. */
object ChargingPoints {

	/** The POI subtype of charging stations in the maps */
	const val POI_SUBTYPE = "charging_station"

	private val CLOSED_TO_PUBLIC = listOf("access_private", "access_no")
	private val FOR_BIKES = listOf("bicycle_yes", "bicycle_designated")

	// The maps leave these out when the tag says there are none
	private val HOUSEHOLD_SOCKETS = listOf(
		"osmand_socket_schuko_yes",
		"osmand_socket_typee_yes",
		"osmand_socket_bs1363_yes",
		"osmand_socket_as3112_yes",
		"osmand_socket_nema_5_15_yes"
	)

	/** [hasTag] tells whether the station has a POI additional, e.g. "fee_no". Null = not open to the public. */
	fun resolve(hasTag: (String) -> Boolean): ChargingPoint? {
		if (CLOSED_TO_PUBLIC.any(hasTag)) {
			return null
		}
		val forBikes = FOR_BIKES.any(hasTag) || (!hasTag("bicycle_no") && HOUSEHOLD_SOCKETS.any(hasTag))
		val kind = if (forBikes) ChargingPoint.Kind.BIKE else ChargingPoint.Kind.CAR
		return ChargingPoint(kind, hasTag("fee_no"))
	}
}
