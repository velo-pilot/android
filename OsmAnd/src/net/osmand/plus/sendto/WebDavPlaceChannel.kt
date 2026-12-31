package net.osmand.plus.sendto

import net.osmand.plus.backup.webdav.WebDavClient
import net.osmand.plus.backup.webdav.WebDavException
import net.osmand.plus.backup.webdav.WebDavStorage
import net.osmand.shared.sendto.RegisteredPhone
import net.osmand.shared.sendto.SentPlace
import net.osmand.webdav.WebDavSyncLayout
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Leaves messages for other phones in the sync folder, where they wait until that phone looks. See [WebDavSyncLayout]
 * for the files. Every call blocks and throws [WebDavException].
 */
class WebDavPlaceChannel(private val storage: WebDavStorage) {

	fun isConfigured(): Boolean = storage.isConfigured()

	/** Changes when the user logs in elsewhere. */
	fun getLogin(): Any = storage.getClient()

	/** The phones that are logged in to this folder, this one included. */
	fun getPhones(): List<RegisteredPhone> {
		val client = storage.getClient()
		val oldest = System.currentTimeMillis() - MAX_SILENCE_MS
		return listFiles(client, listOf(WebDavSyncLayout.DEVICES_DIR))
			.filter { it.resource.lastModified <= 0 || it.resource.lastModified > oldest }
			// every version of the app on a phone has its own file
			.groupBy { it.path.last().substringBefore('.') }
			.mapNotNull { (phoneId, files) ->
				val newest = files.maxBy { it.resource.lastModified }
				client.get(newest.path) { input, _ -> read(input) }
					?.let { RegisteredPhone.decode(it) }?.takeIf { it.phoneId == phoneId }
			}
	}

	/** Makes [phone] show up on the other phones. */
	fun register(phone: RegisteredPhone) {
		storage.connect().put(WebDavSyncLayout.devicePath(phone.fileName()), phone.encode().encodeToByteArray())
	}

	/** Undoes [register]. When no other app on the phone is registered, what still waits for it goes away as well. */
	fun unregister(fileName: String, client: WebDavClient = storage.getClient()) {
		client.delete(WebDavSyncLayout.devicePath(fileName), true)
		val phoneId = fileName.substringBefore('.')
		if (listFiles(client, listOf(WebDavSyncLayout.DEVICES_DIR)).none { it.path.last().startsWith("$phoneId.") }) {
			client.delete(WebDavSyncLayout.inboxPath(phoneId), true)
		}
	}

	fun send(phoneId: String, place: SentPlace) {
		storage.connect().put(WebDavSyncLayout.messagePath(phoneId, place.id), place.encode().encodeToByteArray())
	}

	/** Empties the inbox of [phoneId]. A message is deleted on the server after [keep] is done with it. */
	fun collect(phoneId: String, keep: (SentPlace) -> Unit) {
		val client = storage.getClient()
		for (file in listFiles(client, WebDavSyncLayout.inboxPath(phoneId)).sortedBy { it.resource.lastModified }) {
			client.get(file.path) { input, _ -> read(input) }?.let { SentPlace.decode(it) }?.let(keep)
			client.delete(file.path, true)
		}
	}

	private fun listFiles(client: WebDavClient, folder: List<String>): List<WebDavClient.Entry> {
		val entries = try {
			client.list(folder)
		} catch (e: WebDavException) {
			// nobody ever sent something, or the sync folder itself is not there yet
			if (e.code == 404) emptyList() else throw e
		}
		return entries.filter { !it.resource.isCollection && it.path.last().endsWith(RegisteredPhone.FILE_EXT) }
	}

	/** The content, or null if it is larger than any message. */
	private fun read(input: InputStream): ByteArray? {
		val out = ByteArrayOutputStream()
		val buffer = ByteArray(4096)
		while (true) {
			val count = input.read(buffer)
			if (count < 0) {
				return out.toByteArray()
			}
			out.write(buffer, 0, count)
			if (out.size() > SentPlace.MAX_SIZE_BYTES) {
				return null
			}
		}
	}

	companion object {
		/** A phone that didn't open the app for this long is probably gone. */
		private val MAX_SILENCE_MS = TimeUnit.DAYS.toMillis(90)
	}
}
