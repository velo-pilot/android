package net.osmand.plus.backup.webdav

import net.osmand.IProgress
import net.osmand.PlatformUtil
import net.osmand.util.Algorithms
import net.osmand.webdav.WebDavMultistatusParser
import net.osmand.webdav.WebDavResource
import net.osmand.webdav.WebDavSyncLayout
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * A small WebDAV client: just what the sync needs. Paths are lists of decoded segments below [root].
 * Every call blocks, so run it off the main thread. Failures throw [WebDavException].
 */
class WebDavClient(val root: HttpUrl, user: String, password: String) {

	private val credentials = Credentials.basic(user, password, Charsets.UTF_8)
	private val rootSegments: List<String> = WebDavSyncLayout.decodedSegments(root.encodedPath)
	// folders known to exist; uploads run in parallel
	private val knownFolders: MutableSet<List<String>> = ConcurrentHashMap.newKeySet()

	/** Lists [path] (Depth 1). The folder itself is left out. Throws with code 404 if it doesn't exist. */
	fun list(path: List<String>): List<Entry> {
		val body = PROPFIND_BODY.toRequestBody(XML)
		val request = request(path, folder = true)
			.method("PROPFIND", body)
			.header("Depth", "1")
			.build()
		return execute(request) { response ->
			response.body!!.byteStream().use { parse(it) }
		}.filter { it.path != path }
	}

	/** Every file below [path], walking the folders one level at a time (Nextcloud refuses Depth: infinity). */
	fun listFilesRecursively(path: List<String>): List<Entry> {
		val files = mutableListOf<Entry>()
		val queue = ArrayDeque<List<String>>()
		queue.add(path)
		while (queue.isNotEmpty()) {
			val folder = queue.removeFirst()
			knownFolders.add(folder)
			for (entry in list(folder)) {
				if (entry.resource.isCollection) {
					queue.add(entry.path)
				} else {
					files.add(entry)
				}
			}
		}
		return files
	}

	/** The properties of one file or folder, or null if it doesn't exist. */
	fun stat(path: List<String>): Entry? {
		val request = request(path)
			.method("PROPFIND", PROPFIND_BODY.toRequestBody(XML))
			.header("Depth", "0")
			.build()
		return try {
			execute(request) { response -> response.body!!.byteStream().use { parse(it) } }.firstOrNull()
		} catch (e: WebDavException) {
			if (e.code == 404) null else throw e
		}
	}

	/**
	 * Creates [path] and any missing parent folder. One thread at a time: uploads run in parallel, and Nextcloud
	 * answers 423 Locked when two of them create the same folder.
	 */
	@Synchronized
	fun createFolders(path: List<String>) {
		for (i in 1..path.size) {
			val folder = path.subList(0, i)
			if (folder in knownFolders) {
				continue
			}
			val request = request(folder, folder = true).method("MKCOL", null).build()
			try {
				execute(request) { }
			} catch (e: WebDavException) {
				// 405: the folder exists already
				if (e.code != 405) {
					throw e
				}
			}
			knownFolders.add(folder.toList())
		}
	}

	/**
	 * Uploads [file], creating its folder first. It has to be a file and not a stream, so that the request can be sent
	 * again when the server had just closed the connection or has something locked.
	 */
	fun put(path: List<String>, file: File, progress: IProgress?) {
		createFolders(path.dropLast(1))
		val body = object : RequestBody() {
			override fun contentType() = OCTET_STREAM
			override fun contentLength() = file.length()
			override fun writeTo(sink: BufferedSink) {
				progress?.startWork((file.length() / 1024).toInt())
				FileInputStream(file).use { Algorithms.streamCopy(it, sink.outputStream(), progress, 1024) }
				progress?.finishTask()
			}
		}
		execute(request(path).put(body).build()) { }
	}

	fun putEmpty(path: List<String>) = put(path, ByteArray(0))

	fun put(path: List<String>, content: ByteArray) {
		createFolders(path.dropLast(1))
		execute(request(path).put(content.toRequestBody(OCTET_STREAM)).build()) { }
	}

	/** Downloads a file; [read] gets its content. */
	fun <T> get(path: List<String>, read: (InputStream, Long) -> T): T {
		return execute(request(path).get().build()) { response ->
			val body = response.body!!
			body.byteStream().use { read(it, body.contentLength()) }
		}
	}

	/** Deletes a file or folder; a missing one counts as deleted. [forGood]: Nextcloud keeps no copy in its trash bin. */
	fun delete(path: List<String>, forGood: Boolean = false) {
		val request = request(path).delete()
		if (forGood) {
			request.header("X-NC-Skip-Trashbin", "true")
		}
		try {
			execute(request.build()) { }
		} catch (e: WebDavException) {
			if (e.code != 404) {
				throw e
			}
		}
		knownFolders.removeAll { it.size >= path.size && it.subList(0, path.size) == path }
	}

	fun url(path: List<String>, folder: Boolean = false): HttpUrl {
		val builder = root.newBuilder()
		for (segment in path) {
			builder.addPathSegment(segment)
		}
		if (folder && path.isNotEmpty()) {
			builder.addPathSegment("")
		}
		return builder.build()
	}

	private fun request(path: List<String>, folder: Boolean = false): Request.Builder =
		Request.Builder().url(url(path, folder)).header("Authorization", credentials)

	private fun parse(input: InputStream): List<Entry> {
		return WebDavMultistatusParser.parse(input).mapNotNull { resource ->
			WebDavSyncLayout.relativize(rootSegments, resource.href)?.let { Entry(it, resource) }
		}
	}

	/** Runs [request], again after a moment if something else has the file or folder locked. */
	private fun <T> execute(request: Request, handle: (Response) -> T): T {
		var attempt = 1
		while (true) {
			try {
				return executeOnce(request, handle)
			} catch (e: WebDavException) {
				if (e.code != 423 || attempt > LOCKED_RETRIES) {
					throw e
				}
			}
			Thread.sleep(attempt * LOCKED_RETRY_DELAY_MS)
			attempt++
		}
	}

	private fun <T> executeOnce(request: Request, handle: (Response) -> T): T {
		val response = try {
			HTTP.newCall(request).execute()
		} catch (e: IOException) {
			LOG.warn("WebDAV ${request.method} ${request.url.encodedPath} failed", e)
			throw WebDavException(0, e.message ?: e.javaClass.simpleName, e)
		}
		response.use {
			if (!it.isSuccessful) {
				throw WebDavException(it.code, it.message.ifEmpty { httpReason(it.code) })
			}
			return try {
				handle(it)
			} catch (e: WebDavException) {
				throw e
			} catch (e: Exception) {
				throw WebDavException(0, e.message ?: e.javaClass.simpleName, e)
			}
		}
	}

	/** A file or folder with its path below the sync root. */
	class Entry(val path: List<String>, val resource: WebDavResource)

	companion object {
		private val LOG = PlatformUtil.getLog(WebDavClient::class.java)

		private const val LOCKED_RETRIES = 3
		private const val LOCKED_RETRY_DELAY_MS = 500L

		private val XML = "application/xml; charset=utf-8".toMediaType()
		private val OCTET_STREAM = "application/octet-stream".toMediaType()

		private const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/><d:getetag/></d:prop></d:propfind>"""

		private val HTTP: OkHttpClient = OkHttpClient.Builder()
			.connectTimeout(30, TimeUnit.SECONDS)
			.readTimeout(60, TimeUnit.SECONDS)
			.writeTimeout(60, TimeUnit.SECONDS)
			.build()

		/** The shared HTTP client, also used by the Nextcloud login. */
		fun httpClient(): OkHttpClient = HTTP

		/**
		 * The folder URL [folder] below the WebDAV address [davUrl], or null if [davUrl] is no http(s) URL.
		 */
		fun folderUrl(davUrl: String, folder: String): HttpUrl? {
			var url = davUrl.trim().toHttpUrlOrNull() ?: return null
			val builder = url.newBuilder()
			for (segment in folder.split('/')) {
				if (segment.isNotBlank()) {
					builder.addPathSegment(segment.trim())
				}
			}
			builder.addPathSegment("")
			url = builder.build()
			return url
		}

		private fun httpReason(code: Int): String = when (code) {
			401 -> "Unauthorized"
			403 -> "Forbidden"
			404 -> "Not Found"
			405 -> "Method Not Allowed"
			409 -> "Conflict"
			423 -> "Locked"
			507 -> "Insufficient Storage"
			else -> "HTTP error"
		}
	}
}

/** [code] is the HTTP status, 0 for a network or parse error. The message starts with the code, as BackupError expects. */
class WebDavException(val code: Int, val reason: String, cause: Throwable? = null) :
	IOException(if (code > 0) "$code $reason" else reason, cause)
