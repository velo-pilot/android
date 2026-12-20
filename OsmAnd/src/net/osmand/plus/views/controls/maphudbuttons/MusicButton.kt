package net.osmand.plus.views.controls.maphudbuttons

import android.content.Context
import android.util.AttributeSet
import android.view.View
import net.osmand.plus.R
import net.osmand.plus.media.MusicControlsHelper
import net.osmand.plus.views.mapwidgets.configure.buttons.MapButtonState
import net.osmand.plus.views.mapwidgets.configure.buttons.MusicAction
import net.osmand.plus.views.mapwidgets.configure.buttons.MusicButtonState

/**
 * One of the three buttons for the music that plays during navigation. The layout's id says which one it is.
 */
class MusicButton @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
	defStyleAttr: Int = 0
) : MapButton(context, attrs, defStyleAttr) {

	private val action = when (id) {
		R.id.map_music_volume_down -> MusicAction.VOLUME_DOWN
		R.id.map_music_volume_up -> MusicAction.VOLUME_UP
		else -> MusicAction.PLAY_PAUSE
	}
	private val buttonsHelper = app.mapButtonsHelper
	private val buttonState: MusicButtonState = buttonsHelper.getMusicButtonState(action)
	private val musicControls: MusicControlsHelper = buttonsHelper.musicControlsHelper
	private val musicListener = MusicControlsHelper.Listener {
		setInvalidated(true)
		update()
	}

	init {
		setOnClickListener {
			when (action) {
				MusicAction.VOLUME_DOWN -> musicControls.volumeDown()
				MusicAction.PLAY_PAUSE -> musicControls.togglePlayback()
				MusicAction.VOLUME_UP -> musicControls.volumeUp()
			}
		}
	}

	override fun getButtonState(): MapButtonState? = buttonState

	override fun update() {
		super.update()
		if (action == MusicAction.PLAY_PAUSE) {
			contentDescription = app.getString(
				if (musicControls.isPlaying) R.string.shared_string_pause else R.string.shared_string_resume
			)
		}
	}

	override fun shouldShow(): Boolean {
		return musicControls.isVisible && !routeDialogOpened && visibilityHelper.shouldShowFabButton()
	}

	/** Also called on attaching and detaching. The window goes away when the app is in the background. */
	override fun onWindowVisibilityChanged(visibility: Int) {
		super.onWindowVisibilityChanged(visibility)
		if (visibility == View.VISIBLE) {
			musicControls.addListener(musicListener)
		} else {
			musicControls.removeListener(musicListener)
		}
	}
}
