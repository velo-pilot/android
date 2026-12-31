package net.osmand.plus.backup.webdav

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.FragmentManager
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import net.osmand.plus.OsmandApplication
import net.osmand.plus.R
import net.osmand.plus.backup.ui.BackupCloudFragment
import net.osmand.plus.base.BaseFullScreenFragment
import net.osmand.plus.helpers.AndroidUiHelper
import net.osmand.plus.settings.backend.ExportCategory
import net.osmand.plus.settings.backend.backup.exporttype.ExportType
import net.osmand.plus.utils.AndroidUtils
import net.osmand.plus.utils.ColorUtilities
import net.osmand.plus.widgets.dialogbutton.DialogButton
import net.osmand.webdav.WebDavAddress
import java.net.ConnectException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

/**
 * Connects the sync to a WebDAV folder: Nextcloud through its browser login, or any WebDAV server by address,
 * username and password. Shown instead of the OsmAnd Cloud sign-in in builds without OsmAnd Cloud.
 */
class WebDavLoginFragment : BaseFullScreenFragment() {

	private lateinit var serverType: MaterialButtonToggleGroup
	private lateinit var nextcloudContainer: View
	private lateinit var webDavContainer: View
	private lateinit var nextcloudAddressLayout: TextInputLayout
	private lateinit var nextcloudAddress: TextInputEditText
	private lateinit var webDavUrlLayout: TextInputLayout
	private lateinit var webDavUrl: TextInputEditText
	private lateinit var webDavUser: TextInputEditText
	private lateinit var webDavPassword: TextInputEditText
	private lateinit var folder: TextInputEditText
	private lateinit var progressContainer: View
	private lateinit var progressText: TextView
	private lateinit var errorText: TextView
	private lateinit var connectButton: DialogButton

	override fun getStatusBarColorId(): Int {
		AndroidUiHelper.setStatusBarContentColor(view, nightMode)
		return ColorUtilities.getActivityBgColorId(nightMode)
	}

	override fun getContentStatusBarNightMode(): Boolean = nightMode

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
		updateNightMode()
		val view = inflate(R.layout.fragment_webdav_login, container, false)
		AndroidUtils.addStatusBarPadding21v(requireMyActivity(), view)
		setupToolbar(view)

		serverType = view.findViewById(R.id.server_type)
		nextcloudContainer = view.findViewById(R.id.nextcloud_container)
		webDavContainer = view.findViewById(R.id.webdav_container)
		nextcloudAddressLayout = view.findViewById(R.id.nextcloud_address_layout)
		nextcloudAddress = view.findViewById(R.id.nextcloud_address)
		webDavUrlLayout = view.findViewById(R.id.webdav_url_layout)
		webDavUrl = view.findViewById(R.id.webdav_url)
		webDavUser = view.findViewById(R.id.webdav_user)
		webDavPassword = view.findViewById(R.id.webdav_password)
		folder = view.findViewById(R.id.folder)
		progressContainer = view.findViewById(R.id.progress_container)
		progressText = view.findViewById(R.id.progress_text)
		errorText = view.findViewById(R.id.error_text)
		connectButton = view.findViewById(R.id.connect_button)

		if (savedInstanceState == null) {
			// a previous login, e.g. after the server stopped accepting it: start from it
			val settings = app.settings
			val storage = storage()
			folder.setText(storage.getFolder())
			val davUrl = settings.WEBDAV_URL.get()
			if (davUrl.isNotEmpty()) {
				if (settings.WEBDAV_NEXTCLOUD.get()) {
					nextcloudAddress.setText(NextcloudLogin.serverOfDavUrl(davUrl)?.toString() ?: "")
				} else {
					serverType.check(R.id.type_webdav)
					webDavUrl.setText(davUrl)
					webDavUser.setText(settings.WEBDAV_USER.get())
				}
			}
		}
		serverType.addOnButtonCheckedListener { _, _, _ -> updateServerType() }
		connectButton.setOnClickListener { connect() }
		updateServerType()
		return view
	}

	override fun onResume() {
		super.onResume()
		if (connectedInBackground) {
			openSync()
			return
		}
		// the user comes back from the browser, or the screen was recreated while waiting for the login
		pendingFlow?.let { waitForNextcloudLogin(it) }
	}

	override fun onDestroyView() {
		super.onDestroyView()
		polling = null
	}

	private fun setupToolbar(view: View) {
		view.findViewById<TextView>(R.id.toolbar_title).setText(R.string.webdav_sync)
		AndroidUiHelper.updateVisibility(view.findViewById(R.id.toolbar_subtitle), false)
		AndroidUiHelper.updateVisibility(view.findViewById(R.id.profile_button), false)
		val closeButton = view.findViewById<ImageView>(R.id.close_button)
		closeButton.setImageDrawable(getContentIcon(AndroidUtils.getNavigationIconResId(view.context)))
		closeButton.setOnClickListener { activity?.onBackPressed() }
	}

	private fun isNextcloud() = serverType.checkedButtonId != R.id.type_webdav

	private fun updateServerType() {
		val nextcloud = isNextcloud()
		AndroidUiHelper.updateVisibility(nextcloudContainer, nextcloud)
		AndroidUiHelper.updateVisibility(webDavContainer, !nextcloud)
		connectButton.setTitleId(if (nextcloud) R.string.webdav_nextcloud_login else R.string.webdav_connect)
		showError(null)
	}

	private fun connect() {
		activity?.let { AndroidUtils.hideSoftKeyboard(it, view?.findFocus()) }
		// a login still waiting for the browser: start over
		pendingFlow = null
		polling = null
		showProgress(null)
		showError(null)
		nextcloudAddressLayout.error = null
		webDavUrlLayout.error = null
		if (isNextcloud()) {
			val address = nextcloudAddress.text.toString()
			if (NextcloudLogin.serverUrl(address) == null) {
				nextcloudAddressLayout.error = getString(R.string.webdav_invalid_address)
				return
			}
			startNextcloudLogin(address)
		} else {
			val url = WebDavAddress.withScheme(webDavUrl.text.toString())
			if (url == null || WebDavClient.folderUrl(url, "") == null) {
				webDavUrlLayout.error = getString(R.string.webdav_invalid_address)
				return
			}
			testAndSave(url, webDavUser.text.toString(), webDavPassword.text.toString(), nextcloud = false)
		}
	}

	private fun startNextcloudLogin(address: String) {
		val app = app
		showProgress(app.getString(R.string.webdav_connecting))
		runInBackground {
			val result = runCatching { NextcloudLogin(appName(app)).start(address) }
			app.runInUIThread {
				val flow = result.getOrNull()
				val context = context
				if (flow != null && context != null) {
					pendingFlow = flow
					pendingFolder = folderText()
					AndroidUtils.openUrl(context, flow.loginUrl, nightMode)
					waitForNextcloudLogin(flow)
				} else if (flow == null) {
					showProgress(null)
					if (view != null) {
						nextcloudAddressLayout.error = describeStartError(app, address, result.exceptionOrNull())
					}
				}
			}
		}
	}

	private fun waitForNextcloudLogin(flow: NextcloudLogin.Flow) {
		if (polling === flow) {
			return
		}
		polling = flow
		// the button stays enabled: whoever closed the browser too early can start over
		showProgress(app.getString(R.string.webdav_waiting_for_login), canConnect = true)
		val app = app
		val deadline = System.currentTimeMillis() + LOGIN_TIMEOUT_MS
		runInBackground {
			val login = NextcloudLogin(appName(app))
			var result: Result<NextcloudLogin.Result?>
			while (true) {
				result = runCatching { login.poll(flow) }
				val failed = result.isFailure && !isTemporaryError(result.exceptionOrNull())
				if (failed || result.getOrNull() != null || polling !== flow || System.currentTimeMillis() > deadline) {
					break
				}
				Thread.sleep(POLL_INTERVAL_MS)
			}
			app.runInUIThread {
				val loginResult = result.getOrNull()
				if (loginResult != null && pendingFlow === flow) {
					// the server hands out the app password only once: save it even if this screen is gone
					pendingFlow = null
					if (polling === flow) {
						polling = null
					}
					testAndSave(loginResult.davUrl(), loginResult.loginName, loginResult.appPassword, nextcloud = true,
						folderName = pendingFolder ?: folderText())
					return@runInUIThread
				}
				if (polling !== flow) {
					return@runInUIThread
				}
				polling = null
				pendingFlow = null
				showError(result.exceptionOrNull()?.let { describeError(app, it) })
				showProgress(null)
			}
		}
	}

	private fun testAndSave(davUrl: String, user: String, password: String, nextcloud: Boolean,
	                        folderName: String = folderText()) {
		val app = app
		val storage = storage()
		showProgress(app.getString(R.string.webdav_connecting))
		runInBackground {
			val previous = Login(app)
			storage.saveLogin(davUrl, user, password, folderName, nextcloud)
			val error = runCatching { storage.testConnection() }.exceptionOrNull()
			if (error != null) {
				previous.restore(storage)
			}
			app.runInUIThread {
				if (error == null) {
					onConnected(app)
				} else {
					showProgress(null)
					showError(describeError(app, error))
				}
			}
		}
	}

	private fun onConnected(app: OsmandApplication) {
		enableAutoSync(app)
		openSync()
	}

	/**
	 * Goes on to the sync screen. While the browser is in front this screen can't be replaced, and that is the usual
	 * case: the login finishes there. [onResume] does it then.
	 */
	private fun openSync() {
		val manager = activity?.supportFragmentManager
		connectedInBackground = manager == null || manager.isStateSaved
		if (manager != null && !manager.isStateSaved) {
			manager.popBackStack(TAG, FragmentManager.POP_BACK_STACK_INCLUSIVE)
			BackupCloudFragment.showInstance(manager)
		}
	}

	private fun folderText() = if (view == null) WebDavStorage.DEFAULT_FOLDER else folder.text.toString().trim().trim('/').ifEmpty { WebDavStorage.DEFAULT_FOLDER }

	private fun storage(): WebDavStorage = app.backupHelper.webDavStorage!!

	private fun showProgress(text: String?, canConnect: Boolean = text == null) {
		if (view == null) {
			return
		}
		AndroidUiHelper.updateVisibility(progressContainer, text != null)
		progressText.text = text
		connectButton.isEnabled = canConnect
	}

	private fun showError(text: String?) {
		if (view == null) {
			return
		}
		AndroidUiHelper.updateVisibility(errorText, text != null)
		errorText.text = text
	}

	/** The login before a connection attempt, to put back if the new one fails. */
	private class Login(app: OsmandApplication) {
		private val settings = app.settings
		private val url = settings.WEBDAV_URL.get()
		private val user = settings.WEBDAV_USER.get()
		private val password = settings.WEBDAV_PASSWORD.get()
		private val folder = settings.WEBDAV_FOLDER.get()
		private val nextcloud = settings.WEBDAV_NEXTCLOUD.get()

		fun restore(storage: WebDavStorage) {
			if (url.isEmpty()) {
				storage.clearLogin()
			} else {
				storage.saveLogin(url, user, password, folder, nextcloud)
			}
		}
	}

	companion object {
		val TAG: String = WebDavLoginFragment::class.java.simpleName

		private const val POLL_INTERVAL_MS = 2000L
		private const val LOGIN_TIMEOUT_MS = 20 * 60 * 1000L

		// the login in the browser outlives this screen when it is recreated
		private var pendingFlow: NextcloudLogin.Flow? = null
		private var pendingFolder: String? = null
		// connected while the browser was in front of the app
		private var connectedInBackground = false
		@Volatile
		private var polling: NextcloudLogin.Flow? = null

		@JvmStatic
		fun showInstance(manager: FragmentManager) {
			if (AndroidUtils.isFragmentCanBeAdded(manager, TAG)) {
				// from an earlier login that finished after its screen was closed
				connectedInBackground = false
				manager.beginTransaction()
					.replace(R.id.fragmentContainer, WebDavLoginFragment(), TAG)
					.addToBackStack(TAG)
					.commitAllowingStateLoss()
			}
		}

		/** Syncs the user's data and settings automatically, but not maps and voices: they are big. */
		@JvmStatic
		fun enableAutoSync(app: OsmandApplication) {
			val backupHelper = app.backupHelper
			for (type in ExportType.availableValues()) {
				val category = type.relatedExportCategory
				if (category != ExportCategory.RESOURCES) {
					backupHelper.getBackupTypePref(type, true).set(true)
				}
			}
			app.autoBackupHelper.requestAutoBackup()
		}

		/** The message for a failed WebDAV request. */
		@JvmStatic
		fun describeError(app: OsmandApplication, e: Throwable?): String =
			describeError(app, (e as? WebDavException)?.code ?: 0, e?.message ?: "")

		/** The message for a failed WebDAV request with HTTP status [code] (0: no answer). */
		@JvmStatic
		fun describeError(app: OsmandApplication, code: Int, message: String): String = when (code) {
			401, 403 -> app.getString(R.string.webdav_error_login)
			404, 405, 409 -> app.getString(R.string.webdav_error_not_found)
			507 -> app.getString(R.string.webdav_error_storage_full)
			0 -> app.getString(R.string.webdav_error_connection, message)
			else -> message
		}

		/** The message when the Nextcloud login at [address] doesn't start. */
		private fun describeStartError(app: OsmandApplication, address: String, e: Throwable?): String {
			val noHttps = !WebDavAddress.hasScheme(address) && generateSequence(e) { it.cause }.any {
				it is ConnectException || it is SSLException && it !is SSLHandshakeException
			}
			return when {
				(e as? WebDavException)?.code == 404 -> app.getString(R.string.webdav_error_no_nextcloud)
				noHttps -> app.getString(R.string.webdav_error_no_https)
				else -> describeError(app, e)
			}
		}

		/** True if trying again can help: no connection for a moment, or a busy server. */
		private fun isTemporaryError(e: Throwable?): Boolean {
			val code = (e as? WebDavException)?.code ?: return false
			return code == 0 || code == 429 || code >= 500
		}

		/** True if the server refused the login, so the user has to log in again. */
		@JvmStatic
		fun isLoginError(code: Int): Boolean = code == 401 || code == 403

		private fun appName(app: OsmandApplication): String = app.getString(R.string.app_name)

		private fun runInBackground(task: () -> Unit) {
			Thread(task, "WebDavLogin").start()
		}
	}
}
