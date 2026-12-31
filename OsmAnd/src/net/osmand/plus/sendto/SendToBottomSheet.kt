package net.osmand.plus.sendto

import android.Manifest.permission.BLUETOOTH_CONNECT
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.fragment.app.FragmentManager
import net.osmand.data.LatLon
import net.osmand.plus.R
import net.osmand.plus.backup.webdav.WebDavLoginFragment
import net.osmand.plus.base.MenuBottomSheetDialogFragment
import net.osmand.plus.base.bottomsheetmenu.BottomSheetItemWithDescription
import net.osmand.plus.base.bottomsheetmenu.simpleitems.DividerItem
import net.osmand.plus.base.bottomsheetmenu.simpleitems.LongDescriptionItem
import net.osmand.plus.base.bottomsheetmenu.simpleitems.TitleItem
import net.osmand.plus.sendto.SendToHelper.Status
import net.osmand.plus.utils.AndroidUtils
import net.osmand.plus.utils.ColorUtilities
import net.osmand.shared.sendto.SendTarget

/**
 * The phones that a place can be sent to, each with how far it got. Below them what is still missing: Bluetooth, a
 * paired phone or the sync folder.
 */
class SendToBottomSheet : MenuBottomSheetDialogFragment() {

	private val helper: SendToHelper
		get() = app.sendToHelper

	private val askForPermission =
		registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
			if (granted) {
				helper.onBluetoothPermissionChanged()
			}
			updateMenuItems()
		}

	private val turnOnBluetooth =
		registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { updateMenuItems() }

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val outgoing = helper.getOutgoing()
		if (outgoing != null && savedInstanceState == null) {
			helper.loadPhones(outgoing)
			if (helper.bluetooth.isSupported() && !helper.bluetooth.hasPermission()) {
				@SuppressLint("InlinedApi") // before Android 12 there is always permission
				askForPermission.launch(BLUETOOTH_CONNECT)
			}
		}
	}

	override fun onStart() {
		super.onStart()
		if (helper.getOutgoing() == null) {
			// Restored after the app was closed
			dismiss()
			return
		}
		helper.onOutgoingChanged = { updateMenuItems() }
	}

	override fun onResume() {
		super.onResume()
		// A phone may be paired or the login finished since
		helper.getOutgoing()?.let { if (it.registered.isEmpty()) helper.loadPhones(it) }
		updateMenuItems()
	}

	override fun onStop() {
		super.onStop()
		helper.onOutgoingChanged = null
	}

	override fun createMenuItems(savedInstanceState: Bundle?) {
		items.add(TitleItem(getString(R.string.send_to)))
		val outgoing = helper.getOutgoing() ?: return
		val place = outgoing.place
		listOf(place.name, place.address).filter { it.isNotEmpty() }.joinToString("\n").takeIf { it.isNotEmpty() }
			?.let { items.add(LongDescriptionItem(it)) }

		val targets = helper.getTargets(outgoing)
		for (target in targets) {
			val status = outgoing.getStatus(target)
			addItem(getStatusIcon(status), target.name, getStatusText(target, status), status != null) {
				helper.send(outgoing, target)
			}
		}
		if (outgoing.loading) {
			items.add(LongDescriptionItem(getString(R.string.send_to_looking_in_cloud)))
		} else if (targets.isEmpty()) {
			items.add(LongDescriptionItem(getString(R.string.send_to_no_phones)))
		}
		items.add(DividerItem(requireContext()))
		addBluetoothItem()
		if (helper.isCloudAvailable() && !helper.isCloudConfigured()) {
			addItem(R.drawable.ic_action_cloud, getString(R.string.send_to_set_up_cloud), getString(R.string.send_to_set_up_cloud_descr)) {
				val manager = activity?.supportFragmentManager
				dismiss()
				manager?.let { WebDavLoginFragment.showInstance(it) }
			}
		}
	}

	private fun addBluetoothItem() {
		val bluetooth = helper.bluetooth
		if (!bluetooth.isSupported()) {
			return
		}
		if (!bluetooth.hasPermission()) {
			addItem(R.drawable.ic_action_bluetooth, getString(R.string.send_to_allow_bluetooth), getString(R.string.send_to_bluetooth_descr)) {
				@SuppressLint("InlinedApi")
				if (shouldShowRequestPermissionRationale(BLUETOOTH_CONNECT)) {
					askForPermission.launch(BLUETOOTH_CONNECT)
				} else {
					// Android doesn't ask any more
					val uri = Uri.fromParts("package", app.packageName, null)
					AndroidUtils.startActivityIfSafe(requireContext(), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
				}
			}
		} else if (!bluetooth.isEnabled()) {
			addItem(R.drawable.ic_action_bluetooth, getString(R.string.send_to_turn_on_bluetooth), getString(R.string.send_to_bluetooth_descr)) {
				turnOnBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
			}
		} else {
			addItem(R.drawable.ic_action_bluetooth, getString(R.string.send_to_pair), getString(R.string.send_to_pair_descr)) {
				AndroidUtils.startActivityIfSafe(requireContext(), Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
			}
		}
	}

	private fun addItem(
		@DrawableRes iconId: Int, title: String, description: String, activeIcon: Boolean = false, onClick: () -> Unit
	) {
		items.add(
			BottomSheetItemWithDescription.Builder()
				.setDescription(description)
				.setDescriptionMaxLines(5)
				.setIcon(if (activeIcon) getIcon(iconId, ColorUtilities.getActiveColorId(nightMode)) else getContentIcon(iconId))
				.setTitle(title)
				.setLayoutId(R.layout.bottom_sheet_item_with_descr_72dp)
				.setOnClickListener { onClick() }
				.create()
		)
	}

	@DrawableRes
	private fun getStatusIcon(status: Status?): Int = when (status) {
		null, Status.SENDING -> R.drawable.ic_action_secondary_devices
		Status.ARRIVED -> R.drawable.ic_action_done
		Status.WAITS_IN_CLOUD -> R.drawable.ic_action_cloud
		Status.NOT_REACHED, Status.CLOUD_FAILED -> R.drawable.ic_action_alert
	}

	private fun getStatusText(target: SendTarget, status: Status?): String = getString(
		when (status) {
			null -> when {
				target.phoneId == null -> R.string.shared_string_bluetooth
				target.bluetoothAddress == null -> R.string.webdav_sync
				else -> R.string.send_to_bluetooth_or_cloud
			}
			Status.SENDING -> R.string.send_to_sending
			Status.ARRIVED -> R.string.send_to_arrived
			Status.WAITS_IN_CLOUD -> R.string.send_to_waits_in_cloud
			Status.NOT_REACHED -> R.string.send_to_not_reached
			Status.CLOUD_FAILED -> R.string.send_to_cloud_failed
		}
	)

	override fun getDismissButtonTextId(): Int = R.string.shared_string_close

	companion object {
		private val TAG: String = SendToBottomSheet::class.java.simpleName

		@JvmStatic
		fun showInstance(
			manager: FragmentManager, helper: SendToHelper, latLon: LatLon, name: String?, address: String?
		) {
			if (AndroidUtils.isFragmentCanBeAdded(manager, TAG)) {
				helper.createOutgoing(latLon, name.orEmpty(), address.orEmpty())
				val fragment = SendToBottomSheet()
				fragment.setUsedOnMap(true)
				fragment.show(manager, TAG)
			}
		}
	}
}
