package net.osmand.plus.backup.webdav

import net.osmand.IProgress
import net.osmand.PlatformUtil
import net.osmand.StreamWriter
import net.osmand.plus.OsmandApplication
import net.osmand.plus.R
import net.osmand.plus.backup.RemoteFile
import net.osmand.plus.settings.backend.backup.exporttype.ExportType
import net.osmand.plus.utils.FileUtils
import net.osmand.util.Algorithms
import net.osmand.webdav.WebDavSyncLayout
import java.io.File
import java.io.FileOutputStream

/**
 * Keeps the sync files in a folder on a WebDAV server (Nextcloud, ownCloud, any other) instead of OsmAnd Cloud.
 * Layout: see [WebDavSyncLayout]. Files are stored as they are, so tracks and favourites stay readable on the server.
 *
 * Times: a file's update time is the server's last-modified time, so every device compares server times only.
 * WebDAV has no versions: deleting a file leaves an empty marker in .deleted/ so other devices delete it too.
 */
class WebDavStorage(private val app: OsmandApplication) {

	private var client: WebDavClient? = null
	private var clientKey: String? = null
	@Volatile
	private var checkedClient: WebDavClient? = null
	private val folderLock = Any()
	// deletion markers seen by the last listing (type/name), so uploads only delete markers that exist
	@Volatile
	private var deletedMarkers: Set<String> = emptySet()

	fun isConfigured(): Boolean {
		val settings = app.settings
		return settings.WEBDAV_URL.get().isNotEmpty() && settings.WEBDAV_USER.get().isNotEmpty()
	}

	@Synchronized
	fun getClient(): WebDavClient {
		val settings = app.settings
		val key = listOf(settings.WEBDAV_URL.get(), settings.WEBDAV_USER.get(), settings.WEBDAV_PASSWORD.get(),
			settings.WEBDAV_FOLDER.get()).joinToString("\n")
		client?.let { if (key == clientKey) return it }
		val root = WebDavClient.folderUrl(settings.WEBDAV_URL.get(), getFolder())
			?: throw WebDavException(0, "Invalid WebDAV address")
		return WebDavClient(root, settings.WEBDAV_USER.get(), settings.WEBDAV_PASSWORD.get()).also {
			client = it
			clientKey = key
		}
	}

	/** The client, after creating the sync folder if it doesn't exist yet. */
	fun connect(): WebDavClient = getClient().also { ensureFolder(it) }

	fun getFolder(): String = app.settings.WEBDAV_FOLDER.get().ifEmpty { DEFAULT_FOLDER }

	fun saveLogin(davUrl: String, user: String, password: String, folder: String, nextcloud: Boolean) {
		val settings = app.settings
		settings.WEBDAV_URL.set(davUrl.trim())
		settings.WEBDAV_USER.set(user.trim())
		settings.WEBDAV_PASSWORD.set(password)
		settings.WEBDAV_FOLDER.set(folder.trim().trim('/'))
		settings.WEBDAV_NEXTCLOUD.set(nextcloud)
	}

	fun clearLogin() {
		val settings = app.settings
		settings.WEBDAV_URL.resetToDefault()
		settings.WEBDAV_USER.resetToDefault()
		settings.WEBDAV_PASSWORD.resetToDefault()
		settings.WEBDAV_FOLDER.resetToDefault()
		settings.WEBDAV_NEXTCLOUD.resetToDefault()
		synchronized(this) {
			client = null
			clientKey = null
			checkedClient = null
		}
	}

	/** Forgets the login. A Nextcloud app password is deleted on the server too, so this device keeps no access. */
	fun disconnect() {
		val settings = app.settings
		val davUrl = settings.WEBDAV_URL.get()
		val user = settings.WEBDAV_USER.get()
		val password = settings.WEBDAV_PASSWORD.get()
		val nextcloud = settings.WEBDAV_NEXTCLOUD.get()
		val client = WebDavClient.folderUrl(davUrl, getFolder())?.let { WebDavClient(it, user, password) }
		Thread({
			try {
				client?.let { app.sendToHelper.unregister(it) }
			} catch (e: WebDavException) {
				LOG.info("This phone stays in the sync folder: ${e.message}")
			}
			if (nextcloud) {
				NextcloudLogin.revokeAppPassword(davUrl, user, password)
			}
		}, "WebDavDisconnect").start()
		clearLogin()
	}

	/** The server's host name, e.g. "cloud.example.com". */
	fun getServerName(): String {
		val davUrl = app.settings.WEBDAV_URL.get()
		return WebDavClient.folderUrl(davUrl, "")?.host ?: davUrl
	}

	/** "name on cloud.example.com" */
	fun getAccountDescription(): String =
		app.getString(R.string.webdav_connected_as, app.settings.WEBDAV_USER.get(), getServerName())

	/**
	 * Every sync file of [types] (all if null or empty), newest first, deleted files as [RemoteFile.isDeleted].
	 * A sync folder that doesn't exist yet is empty.
	 */
	fun listFiles(types: List<ExportType>?): List<RemoteFile> {
		val entries = try {
			getClient().listFilesRecursively(emptyList())
		} catch (e: WebDavException) {
			if (e.code == 404) emptyList() else throw e
		}
		val files = HashMap<String, RemoteFile>()
		val markers = HashSet<String>()
		for (entry in entries) {
			val syncFile = WebDavSyncLayout.parse(entry.path) ?: continue
			val time = entry.resource.lastModified
			val size = if (syncFile.deleted) -1 else entry.resource.size.toInt()
			val remoteFile = RemoteFile(syncFile.type, syncFile.name, size, time, time)
			if (syncFile.deleted) {
				markers.add(remoteFile.typeNamePath)
			}
			if (!types.isNullOrEmpty()) {
				val exportType = ExportType.findBy(remoteFile)
				if (exportType == null || exportType !in types) {
					continue
				}
			}
			// a file uploaded again after a deletion: the newer of the two counts
			val key = remoteFile.typeNamePath
			val other = files[key]
			if (other == null || other.updatetimems < time || (other.updatetimems == time && other.isDeleted)) {
				files[key] = remoteFile
			}
		}
		deletedMarkers = markers
		return files.values.sortedByDescending { it.updatetimems }
	}

	/**
	 * Uploads one file and returns its update time to remember as the upload time.
	 * [clientTime] is when the item last changed on this device.
	 */
	fun uploadFile(type: String, name: String, clientTime: Long, writer: StreamWriter, progress: IProgress?): Long {
		val client = getClient()
		ensureFolder(client)
		val path = WebDavSyncLayout.itemPath(type, name)
		// the writer can write only once, but the upload may need a second try
		val file = File.createTempFile("webdav_", null, FileUtils.getTempDir(app))
		try {
			FileOutputStream(file).use { writer.write(it, null) }
			client.put(path, file, progress)
		} finally {
			file.delete()
		}
		// the newer of file and marker counts, so a marker the last listing missed does no harm
		if (RemoteFile(type, name, 0, 0, 0).typeNamePath in deletedMarkers) {
			client.delete(WebDavSyncLayout.deletedMarkerPath(type, name))
		}
		val serverTime = client.stat(path)?.resource?.lastModified ?: 0L
		if (serverTime <= 0) {
			return System.currentTimeMillis()
		}
		// WebDAV times have whole seconds: without this, a change made in the second of the upload
		// would look newer than the upload and be uploaded once more
		return maxOf(serverTime, minOf(clientTime, serverTime + 999))
	}

	fun downloadFile(remoteFile: RemoteFile, file: File, progress: IProgress?) {
		val path = WebDavSyncLayout.itemPath(remoteFile.type, remoteFile.name)
		file.parentFile?.mkdirs()
		getClient().get(path) { input, _ ->
			FileOutputStream(file).use { out ->
				Algorithms.streamCopy(input, out, progress, 1024)
				out.flush()
			}
		}
		progress?.finishTask()
	}

	/**
	 * Deletes a file and leaves a marker so other devices delete it too.
	 * [byVersion] (removing a version or emptying the trash) removes the file and its marker without a new marker.
	 */
	fun deleteFile(remoteFile: RemoteFile, byVersion: Boolean) {
		val client = getClient()
		val path = WebDavSyncLayout.itemPath(remoteFile.type, remoteFile.name)
		val marker = WebDavSyncLayout.deletedMarkerPath(remoteFile.type, remoteFile.name)
		if (byVersion) {
			client.delete(if (remoteFile.isDeleted) marker else path)
		} else {
			ensureFolder(client)
			client.delete(path)
			client.putEmpty(marker)
		}
	}

	/** Checks the login: lists the sync folder, creating it if needed. */
	fun testConnection() {
		ensureFolder(getClient())
		getClient().list(emptyList())
	}

	/** Creates the sync folder if it doesn't exist yet; it may be several levels deep ("Apps/VeloPilot"). */
	private fun ensureFolder(client: WebDavClient) = synchronized(folderLock) {
		if (client === checkedClient) {
			return@synchronized
		}
		if (client.stat(emptyList()) == null) {
			val davRoot = WebDavClient.folderUrl(app.settings.WEBDAV_URL.get(), "")
				?: throw WebDavException(0, "Invalid WebDAV address")
			val segments = getFolder().split('/').map { it.trim() }.filter { it.isNotEmpty() }
			WebDavClient(davRoot, app.settings.WEBDAV_USER.get(), app.settings.WEBDAV_PASSWORD.get())
				.createFolders(segments)
		}
		checkedClient = client
	}

	companion object {
		val LOG = PlatformUtil.getLog(WebDavStorage::class.java)

		const val DEFAULT_FOLDER = "VeloPilot"
	}
}
