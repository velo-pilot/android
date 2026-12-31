package net.osmand.shared.sendto

import kotlinx.serialization.Serializable

/**
 * What a phone says about itself: in the sync folder, and as the answer to a message over Bluetooth.
 *
 * @param app the application id. Several versions of the app can be on one phone, they are one target together.
 */
@Serializable
data class RegisteredPhone(
	val phoneId: String,
	val name: String,
	val app: String = ""
) {
	fun encode(): String = sendToJson.encodeToString(serializer(), this)

	/** The name of its file in the sync folder; one per app, so that one can log out without the others. */
	fun fileName(): String = "$phoneId.$app$FILE_EXT"

	companion object {
		const val FILE_EXT = ".json"

		private const val MAX_SLUG_LENGTH = 40
		private val ID = Regex("[a-z0-9-]{1,64}")

		fun decode(message: ByteArray): RegisteredPhone? {
			if (message.size > SentPlace.MAX_SIZE_BYTES) {
				return null
			}
			return try {
				sendToJson.decodeFromString(serializer(), message.decodeToString())
					.takeIf { ID.matches(it.phoneId) && it.name.isNotBlank() }
			} catch (e: Exception) {
				null
			}
		}

		/**
		 * An id that every app on the phone comes up with by itself. Android has no id that apps with different signing
		 * keys share, so it is made of the name that the user gave the phone, and its model. Two phones that agree on
		 * all of that are one target: they look the same in the list anyway, until one of them gets another name.
		 */
		fun createId(name: String, manufacturer: String, model: String): String {
			val slug = name.lowercase().map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }.joinToString("")
				.replace(Regex("-+"), "-").trim('-').take(MAX_SLUG_LENGTH).trim('-')
			// FNV-1a: has to give the same on every version of the app
			var hash = 0xcbf29ce484222325UL
			for (byte in "$name\n$manufacturer\n$model".encodeToByteArray()) {
				hash = (hash xor (byte.toInt() and 0xff).toULong()) * 0x100000001b3UL
			}
			val suffix = hash.toString(16).padStart(16, '0')
			return if (slug.isEmpty()) suffix else "$slug-$suffix"
		}
	}
}

/** A phone that is paired with this one in the Bluetooth settings. */
data class PairedPhone(val address: String, val name: String)

/**
 * What this phone remembers about the others.
 *
 * @param phoneIds the phone id by Bluetooth address, learned from the first message that arrived there
 * @param lastUsed the phone id or Bluetooth address that the last message went to
 */
@Serializable
data class KnownPhones(
	val phoneIds: Map<String, String> = emptyMap(),
	val lastUsed: String = ""
)

/**
 * A phone in the list of "Send to…".
 *
 * @param bluetoothAddress if it is paired
 * @param phoneId if it is logged in to the same sync folder
 */
data class SendTarget(
	val name: String,
	val bluetoothAddress: String?,
	val phoneId: String?
) {
	companion object {
		/**
		 * One entry for every other phone, the last used one first. A phone that is both paired and in the sync folder
		 * is recognized by its id if a message ever went there over Bluetooth, else by its name.
		 */
		fun merge(
			paired: List<PairedPhone>, registered: List<RegisteredPhone>, known: KnownPhones, ownPhoneId: String
		): List<SendTarget> {
			val others = registered.filter { it.phoneId != ownPhoneId }.distinctBy { it.phoneId }.toMutableList()
			val idByAddress = HashMap<String, String>()
			for (phone in paired) {
				val id = known.phoneIds[phone.address]
				if (id != null && others.removeAll { it.phoneId == id }) {
					idByAddress[phone.address] = id
				}
			}
			for (phone in paired) {
				if (phone.address !in idByAddress && phone.address !in known.phoneIds) {
					val match = others.firstOrNull { it.name.trim().equals(phone.name.trim(), ignoreCase = true) }
					if (match != null) {
						others.remove(match)
						idByAddress[phone.address] = match.phoneId
					}
				}
			}
			val targets = paired.map { SendTarget(it.name, it.address, idByAddress[it.address]) } +
					others.map { SendTarget(it.name, null, it.phoneId) }
			return targets.sortedWith(
				compareByDescending<SendTarget> { it.isLastUsed(known) }.thenBy { it.name.lowercase() })
		}
	}

	private fun isLastUsed(known: KnownPhones): Boolean =
		known.lastUsed.isNotEmpty() && (known.lastUsed == phoneId || known.lastUsed == bluetoothAddress)
}

/**
 * Everything "Send to…" keeps on the phone.
 *
 * @param registeredAs the file name that this app registered the phone with in the sync folder, empty if it didn't
 */
@Serializable
data class SendToState(
	val received: ReceivedPlaces = ReceivedPlaces(),
	val known: KnownPhones = KnownPhones(),
	val registeredAs: String = ""
) {
	fun encode(): String = sendToJson.encodeToString(serializer(), this)

	companion object {
		fun decode(value: String?): SendToState = try {
			if (value.isNullOrBlank()) SendToState() else sendToJson.decodeFromString(serializer(), value)
		} catch (e: Exception) {
			SendToState()
		}
	}
}
