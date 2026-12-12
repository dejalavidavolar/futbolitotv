package com.example

import android.app.Application
import android.media.MediaCodec
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalMediaStorage
import com.example.model.ConnectionTestState
import com.example.model.OverlayConfig
import com.example.model.SetupTab
import com.example.model.StreamConnectionState
import com.example.model.StreamSettings
import com.example.model.TeamInfo
import com.example.streaming.H264ReplayRingBuffer
import com.example.ui.components.SetupModalSheet
import com.example.ui.theme.SuenosTvTheme
import com.example.viewmodel.StudioViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudioRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    // --- 1. H.264 Rolling Replay Buffer Guarantees ---

    @Test
    fun h264ReplayRingBuffer_preservesAtLeast17Point5SecondsAndStartsOnKeyFrame() {
        val buffer = H264ReplayRingBuffer(maxBufferMs = 26_000L, minGuaranteedWindowMs = 17_500L)
        val dummyPacket = ByteArray(128) { 0x41 }

        // Simulate 35 seconds of 30fps video with an IDR keyframe every 1 second (every 30 frames)
        val totalFrames = 35 * 30
        for (frame in 0 until totalFrames) {
            val ptsUs = frame * 33_333L
            val flags = if (frame % 30 == 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
            buffer.append(dummyPacket, ptsUs, flags)
        }

        assertTrue("First packet after pruning must be an IDR keyframe", buffer.startsWithKeyFrame())
        val windowMs = buffer.bufferedWindowMs()
        assertTrue("Buffered replay window ($windowMs ms) must be >= 17,500 ms", windowMs >= 17_500L)
        assertTrue("Buffered replay window ($windowMs ms) must stay bounded <= 28,000 ms", windowMs <= 28_000L)
    }

    @Test
    fun h264ReplayRingBuffer_enforcesStrictlyMonotonicTimestamps() {
        val buffer = H264ReplayRingBuffer()
        val pkt = ByteArray(32)
        buffer.append(pkt, 1_000_000L, MediaCodec.BUFFER_FLAG_KEY_FRAME)
        // Out-of-order / duplicate timestamp must still advance cleanly by 1ms
        buffer.append(pkt, 900_000L, 0)
        buffer.append(pkt, 1_000_000L, 0)

        assertEquals(3, buffer.packetCount())
        assertEquals(2L, buffer.bufferedWindowMs())
    }

    // --- 2. StudioViewModel End-to-End State & Broadcast CUJs ---

    @Test
    fun studioViewModel_goalScoreClockResetAndVolumeClampingWorkCorrectly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = StudioViewModel(app)

        // Start clock triggers Champions Match Intro banner
        vm.toggleMatchClock()
        assertTrue(vm.uiState.value.match.clockRunning)
        assertNotNull(vm.uiState.value.match.activeMatchIntro)

        // Increment home score triggers GOOOL banner with exact previous -> new score
        vm.adjustScore(isHome = true, delta = 1)
        val afterGoal = vm.uiState.value.match
        assertEquals(1, afterGoal.home.score)
        val banner = afterGoal.activeGoalBanner
        assertNotNull(banner)
        assertEquals(0, banner?.previousScore)
        assertEquals(1, banner?.newScore)
        assertTrue(banner?.isHome == true)

        // Independent goal audio volume clamps cleanly to [0f, 1f]
        vm.updateGoalAudioVolume(1.4f)
        assertEquals(1.0f, vm.uiState.value.overlay.goalAudioVolume, 0.0001f)
        vm.updateGoalAudioVolume(-0.3f)
        assertEquals(0.0f, vm.uiState.value.overlay.goalAudioVolume, 0.0001f)
        vm.updateGoalAudioVolume(0.65f)
        assertEquals(0.65f, vm.uiState.value.overlay.goalAudioVolume, 0.0001f)

        // Team abbreviation normalizes to uppercase max 3 chars
        vm.updateTeam(isHome = false, name = "Club Rival", abbreviation = "rivx")
        assertEquals("Club Rival", vm.uiState.value.match.away.name)
        assertEquals("RIV", vm.uiState.value.match.away.abbreviation)

        // Reset match clears score, clock, and banners
        vm.resetMatch()
        val reset = vm.uiState.value.match
        assertEquals(0, reset.home.score)
        assertEquals(0, reset.away.score)
        assertFalse(reset.clockRunning)
        assertNull(reset.activeGoalBanner)
        assertNull(reset.activeMatchIntro)
    }

    @Test
    fun defaultGoalAudio_claudioPalmaIsExtractedFromRawResourcesAsPlayableFile() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val clip = LocalMediaStorage.persistBundledAudio(
            context = app,
            resId = R.raw.goal_claudio_palma,
            clipId = "default_claudio_palma",
            displayName = "Claudio Palma",
            fileName = "default_claudio_palma.mp3",
        )
        assertNotNull("Bundled Claudio Palma MP3 must extract cleanly", clip)
        assertEquals("Claudio Palma", clip?.displayName)
        val resolvedFile = LocalMediaStorage.resolveExistingFile(clip?.fileUri)
        assertNotNull("Extracted MP3 file must exist on disk", resolvedFile)
        assertTrue("Extracted MP3 must be > 100 KB", (resolvedFile?.length() ?: 0L) > 100_000L)
    }

    @Test
    fun defaultHomeTeam_suenosDeNinezFcNameAbbrAndEmblemAreBundled() = runBlocking {
        val defaultMatch = com.example.model.MatchState()
        assertEquals("Sueños de Niñez FC", defaultMatch.home.name)
        assertEquals("SDN", defaultMatch.home.abbreviation)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val logoUri = LocalMediaStorage.persistBundledImage(
            context = app,
            resId = R.raw.emblem_suenos_fc,
            slotKey = "home_logo",
        )
        assertNotNull("Bundled home emblem must extract cleanly", logoUri)
        val resolvedFile = LocalMediaStorage.resolveExistingFile(logoUri)
        assertNotNull("Extracted emblem PNG must exist on disk", resolvedFile)
        assertTrue("Extracted emblem PNG must be > 20 KB", (resolvedFile?.length() ?: 0L) > 20_000L)
    }

    // --- 3. Compose UI Verification (Clean YouTube Tab, Goal Audio Volume Slider, Fullscreen Text Editor) ---

    @Test
    fun setupModalSheet_cleanYoutubeTabVolumeSliderAndFullscreenEditorWork() {
        var activeTab by mutableStateOf<SetupTab?>(SetupTab.YOUTUBE_ECO)
        var stadium by mutableStateOf("Estadio Sueños")
        var overlay by mutableStateOf(OverlayConfig(goalAudioVolume = 0.85f))
        var streamSettings by mutableStateOf(StreamSettings())

        composeRule.setContent {
            SuenosTvTheme {
                SetupModalSheet(
                    activeTab = activeTab,
                    homeTeam = TeamInfo("Sueños de Niñez FC", "SNZ", 0xFF00E676),
                    awayTeam = TeamInfo("Atlético Rival", "RIV", 0xFFE53935),
                    stadiumName = stadium,
                    overlay = overlay,
                    streamSettings = streamSettings,
                    connectionState = StreamConnectionState.Idle,
                    connectionTest = ConnectionTestState(),
                    playingPreviewAudioId = null,
                    onSelectTab = { activeTab = it },
                    onDismiss = { activeTab = null },
                    onUpdateTeam = { _, _, _, _, _, _ -> },
                    onPickTeamLogo = { _, _ -> },
                    onUpdateStadiumName = { stadium = it },
                    onResetMatch = {},
                    onSelectGraphicsPack = {},
                    onToggleShowScoreboard = {},
                    onToggleGoalReplayEnabled = {},
                    onSelectGoalReplayDuration = {},
                    onToggleGoalAudioEnabled = {},
                    onUpdateGoalAudioVolume = { overlay = overlay.copy(goalAudioVolume = it) },
                    onAddGoalAudioClips = {},
                    onTogglePreviewGoalAudio = {},
                    onRemoveGoalAudioClip = {},
                    onUpdateRtmpUrl = { streamSettings = streamSettings.copy(rtmpUrl = it) },
                    onUpdateStreamKey = { streamSettings = streamSettings.copy(streamKey = it) },
                    onRunConnectionTest = {},
                    onApplyRecommendedProfile = {},
                    onSelectVideoProfile = {},
                    onToggleSaveRecording = {},
                    onStartBroadcast = {},
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Verify YouTube tab has NO "Abrir Studio" and NO "Título de la transmisión"
        composeRule.onNodeWithText("Abrir Studio").assertDoesNotExist()
        composeRule.onNodeWithText("Título de la transmisión").assertDoesNotExist()
        composeRule.onNodeWithTag("rtmp_url_input").assertIsDisplayed()
        composeRule.onNodeWithTag("stream_key_input").assertIsDisplayed()

        // 2. Switch to "Gráficos y audio" tab and verify Goal Audio Volume slider & badge exist
        composeRule.onNodeWithTag("tab_graphics").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("goal_audio_volume_slider").assertExists()
        composeRule.onNodeWithTag("goal_audio_volume_percent").assertTextContains("85%")

        // 3. Switch to "Partido" tab, tap stadium field -> opens Fullscreen Text Editor -> edit -> OK updates stadium
        composeRule.onNodeWithTag("tab_match").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stadium_name_input").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("fullscreen_text_editor").assertIsDisplayed()
        composeRule.onNodeWithTag("fullscreen_text_editor_input").performTextClearance()
        composeRule.onNodeWithTag("fullscreen_text_editor_input").performTextInput("Estadio Nacional")
        composeRule.onNodeWithTag("text_editor_ok_button").performClick()
        composeRule.waitForIdle()

        assertEquals("Estadio Nacional", stadium)
        composeRule.onNodeWithTag("fullscreen_text_editor").assertDoesNotExist()

        // 4. Re-open editor and press Cancelar -> keeps previous value unchanged
        composeRule.onNodeWithTag("stadium_name_input").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fullscreen_text_editor_input").performTextClearance()
        composeRule.onNodeWithTag("fullscreen_text_editor_input").performTextInput("Texto Descartado")
        composeRule.onNodeWithTag("text_editor_cancel_button").performClick()
        composeRule.waitForIdle()

        assertEquals("Estadio Nacional", stadium)
    }
}
