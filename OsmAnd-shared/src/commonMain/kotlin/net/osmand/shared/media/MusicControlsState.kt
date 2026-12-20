package net.osmand.shared.media

/**
 * Decides when the music controls are on the map, from regular checks of the audio output of the device.
 *
 * All the device reports is whether audio is coming out, which the spoken directions cause too, so those are left
 * out. The controls stay for a while after the music stops, which rides out gaps between tracks, and they stay
 * after a pause by the user so the music can be started again.
 */
class MusicControlsState {

	var playing = false
		private set
	var visible = false
		private set

	private var pausedByUser = false
	private var lastPlayingTime = NEVER
	private var ignoreChecksUntil = NEVER

	/**
	 * @return true if [playing] or [visible] changed
	 */
	fun onAudioChecked(audioActive: Boolean, voicePromptActive: Boolean, now: Long): Boolean {
		if (voicePromptActive) {
			// the end of a prompt still counts as active audio for a moment
			ignoreChecksUntil = now + SETTLE_MILLIS
			return false
		}
		if (now < ignoreChecksUntil) {
			return false
		}
		if (audioActive) {
			pausedByUser = false
			lastPlayingTime = now
		}
		val recentlyPlaying = lastPlayingTime != NEVER && now - lastPlayingTime < LINGER_MILLIS
		return applyState(audioActive, audioActive || pausedByUser || recentlyPlaying)
	}

	fun onPauseRequested(now: Long) {
		pausedByUser = true
		ignoreChecksUntil = now + SETTLE_MILLIS
		applyState(playing = false, visible = true)
	}

	fun onPlayRequested(now: Long) {
		pausedByUser = false
		lastPlayingTime = now
		ignoreChecksUntil = now + SETTLE_MILLIS
		applyState(playing = true, visible = true)
	}

	/**
	 * @return true if [playing] or [visible] changed
	 */
	fun reset(): Boolean {
		pausedByUser = false
		lastPlayingTime = NEVER
		ignoreChecksUntil = NEVER
		return applyState(playing = false, visible = false)
	}

	private fun applyState(playing: Boolean, visible: Boolean): Boolean {
		val changed = this.playing != playing || this.visible != visible
		this.playing = playing
		this.visible = visible
		return changed
	}

	companion object {
		const val LINGER_MILLIS = 10_000L
		const val SETTLE_MILLIS = 2_000L

		private const val NEVER = Long.MIN_VALUE
	}
}
