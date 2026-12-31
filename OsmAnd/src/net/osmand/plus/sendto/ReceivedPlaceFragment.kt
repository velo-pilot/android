package net.osmand.plus.sendto

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.FragmentManager
import net.osmand.data.LatLon
import net.osmand.data.PointDescription
import net.osmand.data.ValueHolder
import net.osmand.plus.R
import net.osmand.plus.activities.MapActivity
import net.osmand.plus.backup.ui.BackupUiUtils
import net.osmand.plus.base.BaseOsmAndFragment
import net.osmand.plus.helpers.AndroidUiHelper
import net.osmand.plus.routing.IRouteInformationListener
import net.osmand.plus.utils.AndroidUtils
import net.osmand.plus.utils.InsetTarget
import net.osmand.plus.utils.InsetTargetsCollection
import net.osmand.plus.widgets.dialogbutton.DialogButton
import net.osmand.shared.sendto.SentPlace

/**
 * A card on the map with a place that another phone sent. Nothing changes until the user chooses what to do with it.
 * It is not on the back stack: other screens that close themselves would take it along.
 */
class ReceivedPlaceFragment : BaseOsmAndFragment(), IRouteInformationListener {

	private val helper: SendToHelper
		get() = app.sendToHelper

	private val place: SentPlace?
		get() = helper.getWaitingPlace(arguments?.getString(PLACE_ID))

	/** Keeps "2 min ago" right while the card is open. */
	private val refreshTime = object : Runnable {
		override fun run() {
			updateContent()
			view?.postDelayed(this, REFRESH_MS)
		}
	}

	override fun isUsedOnMap(): Boolean = true

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		requireActivity().onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
			override fun handleOnBackPressed() = answer()
		})
	}

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
		updateNightMode()
		val view = inflate(R.layout.fragment_received_place, container, false)
		AndroidUtils.addStatusBarPadding21v(requireActivity(), view)
		val portrait = AndroidUiHelper.isOrientationPortrait(requireActivity())
		AndroidUtils.setBackground(
			view.context, view.findViewById(R.id.main_view), nightMode,
			if (portrait) R.drawable.bg_bottom_menu_light else R.drawable.bg_left_menu_light,
			if (portrait) R.drawable.bg_bottom_menu_dark else R.drawable.bg_left_menu_dark
		)
		view.findViewById<View>(R.id.navigate_button).setOnClickListener { navigate() }
		view.findViewById<View>(R.id.new_destination_button).setOnClickListener { replaceDestination() }
		view.findViewById<View>(R.id.show_on_map_button).setOnClickListener { showOnMap() }
		view.findViewById<View>(R.id.dismiss_button).setOnClickListener { answer() }
		return view
	}

	override fun getInsetTargets(): InsetTargetsCollection {
		val collection = super.getInsetTargets()
		collection.replace(InsetTarget.createBottomContainer(R.id.main_view))
		return collection
	}

	override fun onStart() {
		super.onStart()
		mapActivity?.contextMenu?.setBaseFragmentVisibility(false)
		app.routingHelper.addListener(this)
		updateContent()
	}

	override fun onResume() {
		super.onResume()
		view?.postDelayed(refreshTime, REFRESH_MS)
	}

	override fun onPause() {
		super.onPause()
		view?.removeCallbacks(refreshTime)
	}

	override fun onStop() {
		super.onStop()
		app.routingHelper.removeListener(this)
		mapActivity?.contextMenu?.setBaseFragmentVisibility(true)
	}

	private fun updateContent() {
		val view = view ?: return
		val place = place
		if (place == null) {
			// Restored after it was answered
			close()
			return
		}
		val location = PointDescription.getLocationName(view.context, place.latitude, place.longitude, true)
			.replace('\n', ' ')
		val texts = listOf(place.name, place.address).filter { it.isNotEmpty() }.ifEmpty { listOf(location) }
		view.findViewById<TextView>(R.id.title).text = texts.first()
		val address = view.findViewById<TextView>(R.id.description)
		address.text = texts.getOrNull(1)
		AndroidUiHelper.updateVisibility(address, texts.size > 1)

		// The clock of the other phone may be ahead
		val time = BackupUiUtils.getFormattedPassedTime(app, minOf(place.time, System.currentTimeMillis()), "", true)
		val sender = place.from.ifEmpty { getString(R.string.send_to_other_phone) }
		view.findViewById<TextView>(R.id.sender).text = getString(
			R.string.ltr_or_rtl_combine_via_bold_point, getString(R.string.send_to_sent_from, sender), time
		)

		val riding = app.routingHelper.isFollowingMode
		view.findViewById<DialogButton>(R.id.navigate_button)
			.setTitleId(if (riding) R.string.add_as_next_stop else R.string.quick_action_verb_navigate)
		AndroidUiHelper.updateVisibility(view.findViewById(R.id.new_destination_button), riding)
	}

	private fun navigate() {
		val place = place ?: return close()
		val actions = mapActivity?.mapActions ?: return
		if (app.routingHelper.isFollowingMode) {
			answer()
			actions.addFirstIntermediate(getLatLon(place), getDescription(place))
		} else {
			// Asks first if stops of an earlier route are left; the card stays if the answer is Cancel
			actions.planRouteTo(getLatLon(place), getDescription(place)) { answer() }
		}
	}

	private fun replaceDestination() {
		val place = place ?: return close()
		val actions = mapActivity?.mapActions ?: return
		answer()
		actions.replaceDestination(getLatLon(place), getDescription(place))
	}

	private fun showOnMap() {
		val place = place ?: return close()
		val mapActivity = mapActivity ?: return
		answer()
		val zoom = maxOf(app.settings.lastKnownMapZoom, MIN_ZOOM)
		app.settings.setMapLocationToShow(place.latitude, place.longitude, zoom, getDescription(place))
		MapActivity.launchMapActivityMoveToTop(mapActivity)
	}

	private fun getLatLon(place: SentPlace) = LatLon(place.latitude, place.longitude)

	private fun getDescription(place: SentPlace): PointDescription {
		val name = place.name.ifEmpty { place.address }
		return if (name.isEmpty()) PointDescription(place.latitude, place.longitude)
		else PointDescription(PointDescription.POINT_TYPE_ADDRESS, name)
	}

	private fun answer() {
		arguments?.getString(PLACE_ID)?.let { helper.onAnswered(it) }
		close()
	}

	private fun close() {
		if (isAdded) {
			parentFragmentManager.beginTransaction().remove(this).commitAllowingStateLoss()
		}
	}

	override fun newRouteIsCalculated(newRoute: Boolean, showToast: ValueHolder<Boolean>?) = updateLater()

	override fun routeWasCancelled() = updateLater()

	override fun routeWasFinished() = updateLater()

	/** Navigation that starts or stops changes what the buttons do. */
	private fun updateLater() {
		app.runInUIThread({ if (isResumed) updateContent() }, UPDATE_DELAY_MS)
	}

	companion object {
		private val TAG: String = ReceivedPlaceFragment::class.java.simpleName

		private const val PLACE_ID = "place_id"
		private const val MIN_ZOOM = 15
		private const val UPDATE_DELAY_MS = 500L
		private const val REFRESH_MS = 30_000L

		fun showInstance(manager: FragmentManager, placeId: String): Boolean {
			if (!AndroidUtils.isFragmentCanBeAdded(manager, TAG)) {
				return false
			}
			val fragment = ReceivedPlaceFragment()
			fragment.arguments = Bundle().apply { putString(PLACE_ID, placeId) }
			manager.beginTransaction().add(R.id.fragmentContainer, fragment, TAG).commitAllowingStateLoss()
			return true
		}
	}
}
