package net.osmand.shared

import net.osmand.shared.media.MusicControlsState
import net.osmand.shared.media.MusicControlsState.Companion.LINGER_MILLIS
import net.osmand.shared.media.MusicControlsState.Companion.SETTLE_MILLIS
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MusicControlsStateTest {

	private val state = MusicControlsState()

	@Test
	fun hiddenWithoutMusic() {
		assertFalse(state.onAudioChecked(audioActive = false, voicePromptActive = false, now = 1000))
		assertFalse(state.visible)
	}

	@Test
	fun shownWhileMusicPlays() {
		assertTrue(state.onAudioChecked(audioActive = true, voicePromptActive = false, now = 1000))
		assertTrue(state.visible)
		assertTrue(state.playing)
	}

	@Test
	fun staysThroughGapBetweenTracksThenHides() {
		state.onAudioChecked(audioActive = true, voicePromptActive = false, now = 1000)

		state.onAudioChecked(audioActive = false, voicePromptActive = false, now = 1000 + LINGER_MILLIS - 1)
		assertTrue(state.visible)
		assertFalse(state.playing)

		state.onAudioChecked(audioActive = false, voicePromptActive = false, now = 1000 + LINGER_MILLIS)
		assertFalse(state.visible)
	}

	@Test
	fun voicePromptDoesNotShowControls() {
		state.onAudioChecked(audioActive = true, voicePromptActive = true, now = 1000)
		assertFalse(state.visible)

		// the tail of the prompt, just after it released the audio focus
		state.onAudioChecked(audioActive = true, voicePromptActive = false, now = 1000 + SETTLE_MILLIS - 1)
		assertFalse(state.visible)

		state.onAudioChecked(audioActive = false, voicePromptActive = false, now = 1000 + SETTLE_MILLIS)
		assertFalse(state.visible)
	}

	@Test
	fun musicThatPausesForPromptKeepsControls() {
		state.onAudioChecked(audioActive = true, voicePromptActive = false, now = 1000)

		state.onAudioChecked(audioActive = false, voicePromptActive = true, now = 2000)
		assertTrue(state.visible)
		assertTrue(state.playing)
	}

	@Test
	fun pausedByUserStaysAvailableUntilNavigationEnds() {
		state.onAudioChecked(audioActive = true, voicePromptActive = false, now = 1000)
		state.onPauseRequested(now = 2000)
		assertFalse(state.playing)
		assertTrue(state.visible)

		// the music fades out: this must not cancel the pause
		state.onAudioChecked(audioActive = true, voicePromptActive = false, now = 2000 + SETTLE_MILLIS - 1)
		assertFalse(state.playing)

		state.onAudioChecked(audioActive = false, voicePromptActive = false, now = 2000 + 10 * LINGER_MILLIS)
		assertTrue(state.visible)

		assertTrue(state.reset())
		assertFalse(state.visible)
	}

	@Test
	fun playRequestWinsUntilAudioStarts() {
		state.onPauseRequested(now = 1000)
		state.onPlayRequested(now = 2000)
		assertTrue(state.playing)

		state.onAudioChecked(audioActive = false, voicePromptActive = false, now = 2000 + SETTLE_MILLIS - 1)
		assertTrue(state.playing)

		// nothing started: give up
		state.onAudioChecked(audioActive = false, voicePromptActive = false, now = 2000 + LINGER_MILLIS)
		assertFalse(state.playing)
		assertFalse(state.visible)
	}

	@Test
	fun musicStartedElsewhereClearsPause() {
		state.onPauseRequested(now = 1000)
		state.onAudioChecked(audioActive = true, voicePromptActive = false, now = 1000 + SETTLE_MILLIS)
		assertTrue(state.playing)

		state.onAudioChecked(audioActive = false, voicePromptActive = false, now = 1000 + SETTLE_MILLIS + LINGER_MILLIS)
		assertFalse(state.visible)
	}
}
