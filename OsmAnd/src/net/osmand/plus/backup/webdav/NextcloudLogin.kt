package net.osmand.plus.backup.webdav

import net.osmand.PlatformUtil
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException

/**
 * Nextcloud Login Flow v2 (https://docs.nextcloud.com/server/latest/developer_manual/client_apis/LoginFlow/):
 * the user logs in in the browser and the app receives an app password of its own, so the account password never
 * passes through the app and the app password can be revoked in Nextcloud's security settings.
 * All calls block.
 */
class NextcloudLogin(private val appName: String) {

	class Flow(val loginUrl: String, val pollEndpoint: String, val token: String)

	/** [userId] names the user's files folder; it differs from [loginName] when people log in with their e-mail. */
	class Result(val server: String, val loginName: String, val appPassword: String, val userId: String) {
		/** The WebDAV address of the user's files. */
		fun davUrl(): String = davUrl(server, userId)
	}

	/** Starts the flow on the server at [serverAddress] ("cloud.example.com" or a full URL). */
	fun start(serverAddress: String): Flow {
		val server = serverUrl(serverAddress) ?: throw WebDavException(0, "Invalid server address")
		val url = server.newBuilder().addPathSegments("index.php/login/v2").build()
		val request = Request.Builder().url(url)
			.header("User-Agent", appName)
			.post(FormBody.Builder().build())
			.build()
		val json = executeJson(request) ?: throw WebDavException(404, "Not Found")
		val poll = json.getJSONObject("poll")
		return Flow(json.getString("login"), poll.getString("endpoint"), poll.getString("token"))
	}

	/** Checks once whether the user finished logging in; null while still waiting. */
	fun poll(flow: Flow): Result? {
		val url = flow.pollEndpoint.toHttpUrlOrNull() ?: throw WebDavException(0, "Invalid poll address")
		val request = Request.Builder().url(url)
			.header("User-Agent", appName)
			.post(FormBody.Builder().add("token", flow.token).build())
			.build()
		val json = executeJson(request) ?: return null
		val server = json.getString("server")
		val loginName = json.getString("loginName")
		val appPassword = json.getString("appPassword")
		return Result(server, loginName, appPassword, userId(server, loginName, appPassword) ?: loginName)
	}

	/** The user id behind a login, from Nextcloud's user API; null if the server doesn't say. */
	private fun userId(server: String, loginName: String, appPassword: String): String? {
		val base = serverUrl(server) ?: return null
		val url = base.newBuilder().addPathSegments("ocs/v2.php/cloud/user").addQueryParameter("format", "json").build()
		val request = Request.Builder().url(url)
			.header("User-Agent", appName)
			.header("Authorization", Credentials.basic(loginName, appPassword, Charsets.UTF_8))
			.header("OCS-APIRequest", "true")
			.get()
			.build()
		return try {
			executeJson(request)?.getJSONObject("ocs")?.getJSONObject("data")?.optString("id")?.ifEmpty { null }
		} catch (e: Exception) {
			LOG.warn("Could not read the Nextcloud user id", e)
			null
		}
	}

	/** Parses the JSON answer; null for 404 (the login flow uses it for "not yet"). */
	private fun executeJson(request: Request): JSONObject? {
		try {
			WebDavClient.httpClient().newCall(request).execute().use { response ->
				if (response.code == 404) {
					return null
				}
				if (!response.isSuccessful) {
					throw WebDavException(response.code, response.message.ifEmpty { "HTTP error" })
				}
				return JSONObject(response.body!!.string())
			}
		} catch (e: WebDavException) {
			throw e
		} catch (e: Exception) {
			throw WebDavException(0, e.message ?: e.javaClass.simpleName, e)
		}
	}

	companion object {
		private val LOG = PlatformUtil.getLog(NextcloudLogin::class.java)

		/** "cloud.example.com", "https://cloud.example.com/" or "https://example.com/nextcloud" → base URL. */
		fun serverUrl(address: String): HttpUrl? {
			var text = address.trim().trimEnd('/')
			if (text.isEmpty()) {
				return null
			}
			if (!text.startsWith("http://") && !text.startsWith("https://")) {
				text = "https://$text"
			}
			// people often paste the address of a page or the WebDAV address
			for (marker in listOf("/index.php", "/remote.php", "/apps/")) {
				val index = text.indexOf(marker)
				if (index > 0) {
					text = text.substring(0, index)
				}
			}
			return text.toHttpUrlOrNull()
		}

		fun davUrl(server: String, loginName: String): String {
			val base = serverUrl(server) ?: throw IllegalArgumentException("Invalid server $server")
			return base.newBuilder()
				.addPathSegments("remote.php/dav/files")
				.addPathSegment(loginName)
				.addPathSegment("")
				.build()
				.toString()
		}

		/** The Nextcloud base URL of a WebDAV address made by [davUrl], or null if it is no Nextcloud address. */
		fun serverOfDavUrl(davUrl: String): HttpUrl? {
			val index = davUrl.indexOf("/remote.php/")
			return if (index > 0) davUrl.substring(0, index).toHttpUrlOrNull() else null
		}

		/** Deletes the app password on the server, so a disconnected device keeps no access. Best effort. */
		fun revokeAppPassword(davUrl: String, loginName: String, appPassword: String) {
			val server = serverOfDavUrl(davUrl) ?: return
			val url = server.newBuilder().addPathSegments("ocs/v2.php/core/apppassword").build()
			val request = Request.Builder().url(url)
				.header("Authorization", Credentials.basic(loginName, appPassword, Charsets.UTF_8))
				.header("OCS-APIRequest", "true")
				.delete()
				.build()
			try {
				WebDavClient.httpClient().newCall(request).execute().close()
			} catch (e: IOException) {
				LOG.warn("Could not revoke the Nextcloud app password", e)
			}
		}
	}
}
