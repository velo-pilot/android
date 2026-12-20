package net.osmand.plus.views.mapwidgets.configure.buttons

import net.osmand.aidlapi.OsmAndCustomizationConstants.HUD_BTN_ID_SCHEME
import net.osmand.plus.OsmandApplication
import net.osmand.plus.R
import net.osmand.plus.media.MusicControlsHelper
import net.osmand.plus.settings.backend.preferences.CommonPreference
import net.osmand.shared.grid.ButtonPositionSize
import net.osmand.shared.grid.ButtonPositionSize.Companion.POS_BOTTOM
import net.osmand.shared.grid.ButtonPositionSize.Companion.POS_LEFT

class MusicButtonState(
	app: OsmandApplication,
	private val action: MusicAction,
	private val musicControls: MusicControlsHelper
) : MapButtonState(app, HUD_BTN_ID_SCHEME + action.idSuffix) {

	override fun getName(): String = app.getString(
		when (action) {
			MusicAction.VOLUME_DOWN -> R.string.music_volume_down
			MusicAction.PLAY_PAUSE -> R.string.music_controls_on_map
			MusicAction.VOLUME_UP -> R.string.music_volume_up
		}
	)

	override fun getDescription(): String = app.getString(R.string.music_controls_on_map_descr)

	override fun isEnabled(): Boolean = settings.MUSIC_CONTROLS_ON_MAP.get()

	override fun getVisibilityPref(): CommonPreference<Boolean> = settings.MUSIC_CONTROLS_ON_MAP

	override fun getDefaultLayoutId(): Int = when (action) {
		MusicAction.VOLUME_DOWN -> R.layout.map_music_volume_down_button
		MusicAction.PLAY_PAUSE -> R.layout.map_music_play_pause_button
		MusicAction.VOLUME_UP -> R.layout.map_music_volume_up_button
	}

	override fun getDefaultIconName(nightMode: Boolean?): String = when (action) {
		MusicAction.VOLUME_DOWN -> "ic_action_volume_down"
		MusicAction.PLAY_PAUSE -> if (musicControls.isPlaying) "ic_pause" else "ic_play_dark"
		MusicAction.VOLUME_UP -> "ic_action_volume_up"
	}

	override fun updatePosition(position: ButtonPositionSize) {
		super.updatePosition(position)
		if (!portrait) {
			position.setMoveHorizontal()
		}
	}

	override fun setupButtonPosition(position: ButtonPositionSize): ButtonPositionSize {
		return setupButtonPosition(position, POS_LEFT, POS_BOTTOM, false, true)
	}
}

enum class MusicAction(val idSuffix: String) {
	VOLUME_DOWN("music_volume_down"),
	PLAY_PAUSE("music_play_pause"),
	VOLUME_UP("music_volume_up")
}
