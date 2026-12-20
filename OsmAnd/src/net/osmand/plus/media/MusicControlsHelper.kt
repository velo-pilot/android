package net.osmand.plus.media

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import net.osmand.plus.OsmandApplication
import net.osmand.plus.api.AudioFocusHelperImpl
import net.osmand.shared.media.MusicControlsState

/**
 * Controls whatever music the device is playing, through the system: it needs no permissions and works with any
 * music app. Android tells us nothing when music starts or stops without notification access, so while there are
 * listeners the helper checks every few seconds, and only during navigation.
 */
class MusicControlsHelper(private val app: OsmandApplication) {

	private val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
	private val handler = Handler(Looper.getMainLooper())
	private val state = MusicControlsState()
	private val listeners = LinkedHashSet<Listener>()

	private val checkTask = object : Runnable {
		override fun run() {
			checkAudio()
			handler.postDelayed(this, CHECK_INTERVAL_MILLIS)
		}
	}

	val isPlaying: Boolean
		get() = state.playing

	val isVisible: Boolean
		get() = state.visible

	fun addListener(listener: Listener) {
		if (listeners.add(listener) && listeners.size == 1) {
			handler.post(checkTask)
		}
	}

	fun removeListener(listener: Listener) {
		if (listeners.remove(listener) && listeners.isEmpty()) {
			handler.removeCallbacks(checkTask)
		}
	}

	fun togglePlayback() {
		val now = SystemClock.elapsedRealtime()
		if (state.playing) {
			sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
			state.onPauseRequested(now)
		} else {
			sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
			state.onPlayRequested(now)
		}
		notifyListeners()
	}

	fun volumeUp() = adjustVolume(AudioManager.ADJUST_RAISE)

	fun volumeDown() = adjustVolume(AudioManager.ADJUST_LOWER)

	private fun adjustVolume(direction: Int) {
		// the system volume bar is the feedback
		audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
	}

	private fun sendMediaKey(keyCode: Int) {
		audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
		audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
	}

	private fun checkAudio() {
		val active = app.settings.MUSIC_CONTROLS_ON_MAP.get() && app.routingHelper.isFollowingMode
		val changed = if (active) {
			// AudioManager counts our own voice prompts as music: they hold the audio focus while they play
			state.onAudioChecked(audioManager.isMusicActive, AudioFocusHelperImpl.playbackAuthorized,
				SystemClock.elapsedRealtime())
		} else {
			state.reset()
		}
		if (changed) {
			notifyListeners()
		}
	}

	private fun notifyListeners() {
		listeners.toList().forEach { it.onMusicControlsChanged() }
	}

	fun interface Listener {
		fun onMusicControlsChanged()
	}

	private companion object {
		const val CHECK_INTERVAL_MILLIS = 2000L
	}
}
