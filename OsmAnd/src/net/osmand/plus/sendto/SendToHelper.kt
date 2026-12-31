package net.osmand.plus.sendto

import android.os.Build
import android.provider.Settings
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import androidx.core.util.AtomicFile
import net.osmand.PlatformUtil
import net.osmand.StateChangedListener
import net.osmand.data.LatLon
import net.osmand.plus.OsmAndConstants
import net.osmand.plus.OsmandApplication
import net.osmand.plus.activities.MapActivity
import net.osmand.plus.backup.webdav.WebDavClient
import net.osmand.plus.backup.webdav.WebDavException
import net.osmand.plus.dashboard.DashBaseFragment
import net.osmand.plus.mapcontextmenu.MapContextMenuFragment
import net.osmand.plus.utils.AndroidUtils
import net.osmand.shared.sendto.RegisteredPhone
import net.osmand.shared.sendto.SendTarget
import net.osmand.shared.sendto.SendToState
import net.osmand.shared.sendto.SentPlace
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * "Send to…": sends a place to the app on another phone, and shows the places that other phones send here.
 *
 * Bluetooth comes first, as it needs no internet and arrives at once. If the other phone doesn't answer, the place
 * waits in the sync folder, if both phones are logged in to the same one.
 *
 * Several versions of the app can be installed next to each other. They are one phone to the others, with one inbox:
 * only the version that has its map on the screen looks for places.
 */
class SendToHelper(private val app: OsmandApplication) {

	enum class Status { SENDING, ARRIVED, WAITS_IN_CLOUD, NOT_REACHED, CLOUD_FAILED }

	/** A place that is being sent. It is kept here, so that turning the phone doesn't lose the progress. */
	class Outgoing(var place: SentPlace) {
		var registered: List<RegisteredPhone> = emptyList()
		var loading = false
		private val statuses = HashMap<String, Status>()

		fun getStatus(target: SendTarget): Status? = statuses[key(target)]

		fun setStatus(target: SendTarget, status: Status) {
			statuses[key(target)] = status
		}

		private fun key(target: SendTarget): String = target.bluetoothAddress ?: target.phoneId ?: target.name
	}

	private val settings = app.settings
	val bluetooth = BluetoothPlaceChannel(app) { onBluetoothMessage(it) }
	private val webDav = app.backupHelper.webDavStorage?.let { WebDavPlaceChannel(it) }

	/** Not a setting: Android Backup and the settings export would copy it to another phone. */
	private val file = AtomicFile(File(app.noBackupFilesDir, "send_to.json"))
	private val stateLock = Any()

	@Volatile
	private var state = load()

	@Volatile
	private var mapShown = false

	private val executor = Executors.newSingleThreadScheduledExecutor { action ->
		Thread(action, "SendToInbox").apply { isDaemon = true }
	}
	private var nextCheck: ScheduledFuture<*>? = null

	// Only used on the inbox thread
	private var registeredLogin: Any? = null
	private var registeredTime = 0L
	private var refusedLogin: Any? = null
	private var failures = 0

	private var outgoing: Outgoing? = null

	/** Called on the main thread when the phones or the progress of [outgoing] changed. */
	var onOutgoingChanged: (() -> Unit)? = null

	private val receiveListener = StateChangedListener<Boolean> { onReceiveSettingChanged() }

	init {
		settings.RECEIVE_SENT_PLACES.addListener(receiveListener)
	}

	// The places from other phones

	@MainThread
	fun onMapShown() {
		mapShown = true
		startReceiving()
		showNextPlace(SHOW_AFTER_START_MS)
	}

	@MainThread
	fun onMapHidden() {
		mapShown = false
		bluetooth.stopListening()
		scheduleCheck(0)
	}

	private fun startReceiving() {
		if (isReceiving()) {
			bluetooth.startListening()
			scheduleCheck(0)
		}
	}

	/** After the user allowed Bluetooth. */
	fun onBluetoothPermissionChanged() {
		bluetooth.stopListening()
		startReceiving()
	}

	private fun onReceiveSettingChanged() {
		if (settings.RECEIVE_SENT_PLACES.get()) {
			startReceiving()
		} else {
			bluetooth.stopListening()
			scheduleCheck(0)
			executor.execute {
				try {
					unregister(null)
				} catch (e: WebDavException) {
					LOG.info("This phone stays in the sync folder: ${e.message}")
				}
			}
		}
	}

	@WorkerThread
	private fun onBluetoothMessage(message: ByteArray): RegisteredPhone? {
		val place = SentPlace.decode(message) ?: return null
		keep(place)
		return getOwnPhone()
	}

	@WorkerThread
	private fun keep(place: SentPlace) {
		updateState { it.copy(received = it.received.add(place)) }
		showNextPlace(0)
	}

	private fun isReceiving(): Boolean = mapShown && settings.RECEIVE_SENT_PLACES.get()

	/** Looks after [delay] ms in the sync folder, instead of when it was planned before. Not if nothing is received now. */
	private fun scheduleCheck(delay: Long) = synchronized(executor) {
		nextCheck?.cancel(false)
		nextCheck = if (webDav != null && isReceiving()) {
			executor.schedule({ checkInbox(webDav) }, delay, TimeUnit.MILLISECONDS)
		} else null
	}

	private fun checkInbox(webDav: WebDavPlaceChannel) {
		if (!isReceiving()) {
			return
		}
		// During a ride the connection is often the hotspot of another phone, which would never get to rest
		var delay = if (app.routingHelper.isFollowingMode) CHECK_RIDING_MS else CHECK_MS
		try {
			if (webDav.isConfigured() && settings.isInternetConnectionAvailable && webDav.getLogin() !== refusedLogin) {
				register(webDav)
				webDav.collect(getOwnPhone().phoneId) { keep(it) }
			}
			failures = 0
		} catch (e: WebDavException) {
			LOG.info("Can't look for places in the sync folder: ${e.message}")
			if (e.code == 401) {
				// Trying again and again with a password that was revoked makes Nextcloud block this address
				refusedLogin = webDav.getLogin()
			}
			failures++
			delay = minOf(delay shl minOf(failures, 3), CHECK_RIDING_MS)
		} catch (e: Exception) {
			LOG.error("Can't look for places in the sync folder", e)
			delay = CHECK_RIDING_MS
		}
		scheduleCheck(delay)
	}

	/** Once a day, so that the others can tell which phones are still in use. */
	private fun register(webDav: WebDavPlaceChannel) {
		val phone = getOwnPhone()
		val now = System.currentTimeMillis()
		val registeredAs = state.registeredAs
		if (webDav.getLogin() === registeredLogin && phone.fileName() == registeredAs
			&& now - registeredTime in 0..REGISTER_MS
		) {
			return
		}
		webDav.register(phone)
		if (registeredAs.isNotEmpty() && registeredAs != phone.fileName()) {
			// The phone has another name now
			webDav.unregister(registeredAs)
		}
		registeredLogin = webDav.getLogin()
		registeredTime = now
		updateState { it.copy(registeredAs = phone.fileName()) }
	}

	/** Takes this phone out of the lists on other phones. [client] if the login is already forgotten here. */
	@WorkerThread
	fun unregister(client: WebDavClient?) {
		val registeredAs = state.registeredAs
		if (webDav == null || registeredAs.isEmpty() || (client == null && !webDav.isConfigured())) {
			return
		}
		if (client != null) webDav.unregister(registeredAs, client) else webDav.unregister(registeredAs)
		updateState { it.copy(registeredAs = "") }
	}

	fun getWaitingPlace(id: String?): SentPlace? = state.received.waiting.firstOrNull { it.id == id }

	/** The user did something with the place [id], so it doesn't have to be shown again. */
	fun onAnswered(id: String) {
		updateState { it.copy(received = it.received.answer(id)) }
		showNextPlace(SHOW_NEXT_MS)
	}

	/** Shows the first place that waits for an answer, once no other screen covers the map. */
	private fun showNextPlace(delay: Long) {
		app.removeMessagesInUiThread(SHOW_MESSAGE)
		app.runMessageInUiThread(SHOW_MESSAGE, delay) {
			val place = state.received.withoutExpired(System.currentTimeMillis()).waiting.firstOrNull()
			if (place != null && mapShown && !showPlace(place)) {
				showNextPlace(SHOW_NEXT_MS)
			}
		}
	}

	private fun showPlace(place: SentPlace): Boolean {
		val mapView = app.osmandMap.mapView
		val mapActivity = mapView.mapActivity ?: return false
		if (mapView.isCarView || app.isApplicationInitializing || !AndroidUtils.isActivityNotDestroyed(mapActivity)
			|| !isMapFree(mapActivity)
		) {
			return false
		}
		return ReceivedPlaceFragment.showInstance(mapActivity.supportFragmentManager, place.id)
	}

	private fun isMapFree(mapActivity: MapActivity): Boolean =
		!mapActivity.dashboard.isVisible && mapActivity.supportFragmentManager.fragments.none {
			it.isVisible && it !is DashBaseFragment && it !is MapContextMenuFragment
		}

	// Sending a place

	/** Starts with a new place to send. */
	@MainThread
	fun createOutgoing(latLon: LatLon, name: String, address: String): Outgoing {
		val place = SentPlace.create(
			UUID.randomUUID().toString(), latLon.latitude, latLon.longitude, name, address,
			getOwnPhone().name, System.currentTimeMillis()
		)
		return Outgoing(place).also { outgoing = it }
	}

	fun getOutgoing(): Outgoing? = outgoing

	fun isCloudAvailable(): Boolean = webDav != null

	fun isCloudConfigured(): Boolean = webDav?.isConfigured() == true

	/** Asks the sync folder which phones there are. */
	@MainThread
	fun loadPhones(outgoing: Outgoing) {
		if (webDav == null || !webDav.isConfigured() || outgoing.loading) {
			return
		}
		outgoing.loading = true
		thread(name = "SendToPhones") {
			val phones = try {
				webDav.getPhones()
			} catch (e: Exception) {
				LOG.warn("Can't read the phones in the sync folder", e)
				null
			}
			app.runInUIThread {
				outgoing.loading = false
				phones?.let { outgoing.registered = it }
				onOutgoingChanged?.invoke()
			}
		}
	}

	fun getTargets(outgoing: Outgoing): List<SendTarget> =
		SendTarget.merge(bluetooth.getPairedPhones(), outgoing.registered, state.known, getOwnPhone().phoneId)

	@MainThread
	fun send(outgoing: Outgoing, target: SendTarget) {
		val status = outgoing.getStatus(target)
		if (status == Status.SENDING) {
			return
		}
		if (status == Status.ARRIVED || status == Status.WAITS_IN_CLOUD) {
			// Sent once more on purpose: with the same id the other phone would take it for a copy
			outgoing.place = outgoing.place.copy(id = UUID.randomUUID().toString(), time = System.currentTimeMillis())
		}
		val place = outgoing.place
		outgoing.setStatus(target, Status.SENDING)
		onOutgoingChanged?.invoke()
		thread(name = "SendTo") {
			val result = send(place, target)
			app.runInUIThread {
				outgoing.setStatus(target, result)
				onOutgoingChanged?.invoke()
			}
		}
	}

	@WorkerThread
	private fun send(place: SentPlace, target: SendTarget): Status {
		val message = place.encode().encodeToByteArray()
		target.bluetoothAddress?.let { address ->
			try {
				val phone = bluetooth.send(address, message)
				updateState {
					it.copy(known = it.known.copy(it.known.phoneIds + (address to phone.phoneId), phone.phoneId))
				}
				return Status.ARRIVED
			} catch (e: IOException) {
				LOG.info("No answer over Bluetooth: ${e.message}")
			}
		}
		val phoneId = target.phoneId
		if (webDav == null || phoneId == null) {
			return Status.NOT_REACHED
		}
		return try {
			webDav.send(phoneId, place)
			updateState { it.copy(known = it.known.copy(lastUsed = phoneId)) }
			Status.WAITS_IN_CLOUD
		} catch (e: Exception) {
			LOG.warn("Can't leave a place in the sync folder", e)
			Status.CLOUD_FAILED
		}
	}

	/** This phone, as the others see it. Has to be the same for every version of the app, see [RegisteredPhone]. */
	private fun getOwnPhone(): RegisteredPhone {
		val name = Settings.Global.getString(app.contentResolver, DEVICE_NAME)?.takeIf { it.isNotBlank() }
			?: Build.MODEL
		return RegisteredPhone(
			RegisteredPhone.createId(name, Build.MANUFACTURER, Build.MODEL), name, app.packageName
		)
	}

	private fun updateState(change: (SendToState) -> SendToState) = synchronized(stateLock) {
		val changed = change(state)
		if (changed != state) {
			state = changed
			save(changed)
		}
	}

	private fun load(): SendToState = try {
		SendToState.decode(if (file.baseFile.exists()) file.readFully().decodeToString() else null)
	} catch (e: IOException) {
		LOG.error("Can't read ${file.baseFile}", e)
		SendToState()
	}

	private fun save(state: SendToState) {
		try {
			val out = file.startWrite()
			try {
				out.write(state.encode().encodeToByteArray())
				file.finishWrite(out)
			} catch (e: IOException) {
				file.failWrite(out)
				throw e
			}
		} catch (e: IOException) {
			LOG.error("Can't write ${file.baseFile}", e)
		}
	}

	companion object {
		private val LOG = PlatformUtil.getLog(SendToHelper::class.java)

		// Settings.Global.DEVICE_NAME, which has no name before Android 7.1
		private const val DEVICE_NAME = "device_name"

		private const val SHOW_MESSAGE = OsmAndConstants.SEND_TO + 1
		private const val SHOW_AFTER_START_MS = 1000L
		private const val SHOW_NEXT_MS = 1500L

		private const val CHECK_MS = 10_000L
		private const val CHECK_RIDING_MS = 60_000L
		private val REGISTER_MS = TimeUnit.DAYS.toMillis(1)
	}
}
