package net.osmand.plus.sendto

import android.Manifest.permission.BLUETOOTH_CONNECT
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.annotation.WorkerThread
import androidx.core.content.ContextCompat
import net.osmand.PlatformUtil
import net.osmand.plus.OsmandApplication
import net.osmand.plus.utils.AndroidUtils
import net.osmand.plus.utils.BLEUtils.getAliasNameOrNull
import net.osmand.shared.sendto.PairedPhone
import net.osmand.shared.sendto.RegisteredPhone
import net.osmand.shared.sendto.SentPlace
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.Timer
import java.util.UUID
import kotlin.concurrent.schedule

/**
 * Sends messages to a phone that is paired in the Bluetooth settings, without internet. The other phone has to have the
 * app open: it listens while its map is on the screen.
 *
 * Both sides write one block: its length in four bytes, then JSON. The sender writes the message, the receiver answers
 * with who it is once it has kept the message.
 *
 * @param onMessage keeps a message and returns the answer, or null to refuse it. Called on a background thread.
 */
@SuppressLint("MissingPermission") // hasPermission() and SecurityException
class BluetoothPlaceChannel(
	private val app: OsmandApplication,
	private val onMessage: (ByteArray) -> RegisteredPhone?
) {
	private val adapter: BluetoothAdapter? =
		ContextCompat.getSystemService(app, BluetoothManager::class.java)?.adapter

	private var listening = false
	private var listener: Listener? = null

	private val stateReceiver = object : BroadcastReceiver() {
		override fun onReceive(context: Context, intent: Intent) {
			when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
				BluetoothAdapter.STATE_ON -> startListener()
				BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> stopListener()
			}
		}
	}

	fun isSupported(): Boolean = adapter != null

	/** Connecting to paired phones needs no permission of the user before Android 12, and no location either. */
	fun hasPermission(): Boolean =
		Build.VERSION.SDK_INT < Build.VERSION_CODES.S || AndroidUtils.hasPermission(app, BLUETOOTH_CONNECT)

	fun isEnabled(): Boolean = adapter?.isEnabled == true

	/** The paired phones, whether they are near or not. Empty while Bluetooth is off. */
	fun getPairedPhones(): List<PairedPhone> {
		if (!hasPermission() || !isEnabled()) {
			return emptyList()
		}
		return try {
			adapter?.bondedDevices.orEmpty().filter { isPhone(it) }
				.map { PairedPhone(it.address, it.getAliasNameOrNull() ?: it.address) }
		} catch (e: SecurityException) {
			LOG.warn("No access to the paired phones", e)
			emptyList()
		}
	}

	/** Not headphones, a bike computer or a car. */
	private fun isPhone(device: BluetoothDevice): Boolean {
		val type = device.bluetoothClass ?: return false
		return type.majorDeviceClass == BluetoothClass.Device.Major.PHONE || type.deviceClass in TABLETS
	}

	/** Sends [message] to the paired phone at [address] and returns its answer. Fails if the app isn't open there. */
	@WorkerThread
	fun send(address: String, message: ByteArray): RegisteredPhone {
		val adapter = adapter ?: throw IOException("No Bluetooth")
		try {
			adapter.getRemoteDevice(address).createRfcommSocketToServiceRecord(SERVICE_UUID).use { socket ->
				return withTimeout(socket) {
					socket.connect()
					write(socket, message)
					RegisteredPhone.decode(read(socket)) ?: throw IOException("Unknown answer")
				}
			}
		} catch (e: SecurityException) {
			throw IOException(e)
		}
	}

	@Synchronized
	fun startListening() {
		if (adapter == null || listening) {
			return
		}
		listening = true
		// Exported, because Bluetooth is not part of the system process; only the system can send this broadcast
		ContextCompat.registerReceiver(
			app, stateReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED
		)
		startListener()
	}

	@Synchronized
	fun stopListening() {
		if (listening) {
			listening = false
			app.unregisterReceiver(stateReceiver)
			stopListener()
		}
	}

	@Synchronized
	private fun startListener() {
		val adapter = adapter ?: return
		if (listening && listener?.isAlive != true && hasPermission() && isEnabled()) {
			listener = Listener(adapter).apply { start() }
		}
	}

	@Synchronized
	private fun stopListener() {
		listener?.close()
		listener = null
	}

	private inner class Listener(private val adapter: BluetoothAdapter) : Thread("SendToBluetooth") {

		@Volatile
		private var closed = false

		@Volatile
		private var server: BluetoothServerSocket? = null

		init {
			isDaemon = true
		}

		override fun run() {
			while (!closed) {
				try {
					adapter.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID).use {
						server = it
						while (!closed) {
							it.accept().use(::receive)
						}
					}
				} catch (e: SecurityException) {
					LOG.warn("Not allowed to receive places over Bluetooth", e)
					return
				} catch (e: IOException) {
					if (!closed) {
						LOG.info("Bluetooth stopped listening for places: ${e.message}")
					}
				}
				if (!closed) {
					try {
						sleep(RESTART_DELAY_MS)
					} catch (e: InterruptedException) {
						return
					}
				}
			}
		}

		private fun receive(socket: BluetoothSocket) {
			try {
				withTimeout<Unit>(socket) {
					val answer = onMessage(read(socket)) ?: return@withTimeout
					write(socket, answer.encode().encodeToByteArray())
					waitForHangUp(socket)
				}
			} catch (e: IOException) {
				LOG.info("A phone hung up: ${e.message}")
			}
		}

		/** Closing right after the answer could throw it away: the sender has it when it hangs up. */
		private fun waitForHangUp(socket: BluetoothSocket) {
			try {
				socket.inputStream.read()
			} catch (e: IOException) {
				// Android's way to say that the other side hung up
			}
		}

		fun close() {
			closed = true
			interrupt()
			try {
				server?.close()
			} catch (e: IOException) {
				LOG.warn("Bluetooth didn't stop listening", e)
			}
		}
	}

	private fun write(socket: BluetoothSocket, block: ByteArray) {
		val out = DataOutputStream(socket.outputStream)
		out.writeInt(block.size)
		out.write(block)
		out.flush()
	}

	private fun read(socket: BluetoothSocket): ByteArray {
		val input = DataInputStream(socket.inputStream)
		val size = input.readInt()
		if (size !in 1..SentPlace.MAX_SIZE_BYTES) {
			throw IOException("Block of $size bytes")
		}
		return ByteArray(size).also { input.readFully(it) }
	}

	/** Bluetooth sockets have no timeouts of their own, but closing one ends whatever is waiting for it. */
	private fun <T> withTimeout(socket: BluetoothSocket, action: () -> T): T {
		val timer = Timer("SendToTimeout", true)
		timer.schedule(TIMEOUT_MS) {
			try {
				socket.close()
			} catch (e: IOException) {
				LOG.warn("Can't close a Bluetooth connection", e)
			}
		}
		try {
			return action()
		} finally {
			timer.cancel()
		}
	}

	companion object {
		private val LOG = PlatformUtil.getLog(BluetoothPlaceChannel::class.java)

		// the same for every version of the app: the one that has its map on the screen gets the place
		private val SERVICE_UUID = UUID.fromString("6f1b8a5e-0d3c-4c57-9a41-7e2b1f6c8d90")
		private const val SERVICE_NAME = "VeloPilot places"

		private const val TIMEOUT_MS = 10_000L
		private const val RESTART_DELAY_MS = 3_000L

		// 0x011C is a tablet, which has no constant
		private val TABLETS = setOf(
			BluetoothClass.Device.COMPUTER_HANDHELD_PC_PDA, BluetoothClass.Device.COMPUTER_PALM_SIZE_PC_PDA, 0x011C
		)
	}
}
