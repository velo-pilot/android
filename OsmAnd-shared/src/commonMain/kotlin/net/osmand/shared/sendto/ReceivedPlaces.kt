package net.osmand.shared.sendto

import kotlinx.serialization.Serializable

/**
 * The places other phones sent here that the user hasn't answered yet, oldest first.
 *
 * @param seen ids of the last places that came in, answered or not. A message can arrive twice: over Bluetooth, and
 * through the sync folder when the sender didn't get the confirmation.
 */
@Serializable
data class ReceivedPlaces(
	val waiting: List<SentPlace> = emptyList(),
	val seen: List<String> = emptyList()
) {
	/** With [place] added, or this same object if it came in before. */
	fun add(place: SentPlace): ReceivedPlaces =
		if (place.id in seen) this
		else ReceivedPlaces((waiting + place).takeLast(MAX_WAITING), (seen + place.id).takeLast(MAX_SEEN))

	/** Without the place [id], because the user answered. */
	fun answer(id: String): ReceivedPlaces = copy(waiting = waiting.filter { it.id != id })

	fun withoutExpired(now: Long): ReceivedPlaces =
		if (waiting.none { it.isExpired(now) }) this else copy(waiting = waiting.filter { !it.isExpired(now) })

	companion object {
		const val MAX_WAITING = 20
		const val MAX_SEEN = 100
	}
}
