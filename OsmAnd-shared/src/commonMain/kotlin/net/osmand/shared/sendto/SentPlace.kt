package net.osmand.shared.sendto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val sendToJson = Json {
	ignoreUnknownKeys = true
	encodeDefaults = true
}

/**
 * A place that one phone sends to another, as JSON over Bluetooth or through the sync folder.
 *
 * @param id random, the same for every copy of one message. It is a file name in the sync folder.
 * @param from the name of the phone that sent it
 * @param time when it was sent, in milliseconds since 1970
 */
@Serializable
data class SentPlace(
	val type: String = TYPE_PLACE,
	val id: String,
	val latitude: Double,
	val longitude: Double,
	val name: String = "",
	val address: String = "",
	val from: String = "",
	val time: Long = 0
) {
	fun encode(): String = sendToJson.encodeToString(serializer(), this)

	fun isExpired(now: Long): Boolean = now - time > MAX_AGE_MS

	private fun isValid(): Boolean = type == TYPE_PLACE && ID.matches(id)
			&& latitude in -90.0..90.0 && longitude in -180.0..180.0

	/** Texts end up on a card that is read while riding: one line, and not endless. */
	private fun tidy(): SentPlace = copy(name = tidy(name), address = tidy(address), from = tidy(from))

	companion object {
		const val TYPE_PLACE = "place"

		/** The largest message that is read; a real one has a few hundred bytes. */
		const val MAX_SIZE_BYTES = 16 * 1024

		/** Where someone wanted to go a week ago is no longer worth a question. */
		const val MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L

		private const val MAX_TEXT_LENGTH = 200
		private val ID = Regex("[A-Za-z0-9-]{8,64}")
		private val SPACE = Regex("\\s+")

		fun create(
			id: String, latitude: Double, longitude: Double, name: String, address: String, from: String, time: Long
		): SentPlace {
			// "Main street 5" as the name and once more as the address says nothing new
			val otherAddress = if (address.trim() == name.trim()) "" else address
			return SentPlace(TYPE_PLACE, id, latitude, longitude, name, otherAddress, from, time).tidy()
		}

		/** The place in a message from another phone, or null for anything else, also for what newer versions may send. */
		fun decode(message: ByteArray): SentPlace? {
			if (message.size > MAX_SIZE_BYTES) {
				return null
			}
			return try {
				sendToJson.decodeFromString(serializer(), message.decodeToString()).takeIf { it.isValid() }?.tidy()
			} catch (e: Exception) {
				null
			}
		}

		private fun tidy(text: String): String {
			val line = text.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().replace(SPACE, " ")
			return if (line.length <= MAX_TEXT_LENGTH) line else line.take(MAX_TEXT_LENGTH - 1) + "…"
		}
	}
}
