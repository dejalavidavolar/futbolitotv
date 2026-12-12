package com.example

import android.app.Application
import android.media.MediaCodec
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalMediaStorage
import com.example.model.ConnectionTestState
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.SetupTab
import com.example.model.StreamConnectionState
import com.example.model.StreamSettings
import com.example.model.StudioUiState
import com.example.model.TeamInfo
import com.example.streaming.H264ReplayRingBuffer
import com.example.ui.components.MinimalistHudLayer
import com.example.ui.components.ReplayCornerBadge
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

        // Simulate 35 seconds of 30fps video with an IDR keyframe every 2 seconds (every 60 frames)
        val totalFrames = 35 * 30
        for (frame in 0 until totalFrames) {
            val ptsUs = frame * 33_333L
            val flags = if (frame % 60 == 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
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
        buffer.append(pkt, 900_000L, 0)
        buffer.append(pkt, 1_000_000L, 0)

        assertEquals(3, buffer.packetCount())
        assertEquals(2L, buffer.bufferedWindowMs())
    }

    // --- 2. StudioViewModel End-to-End State & Broadcast CUJs ---

    @Test
    fun studioViewModel_goalScoreClockHudRevealAndResetWorkCorrectly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = StudioViewModel(app)

        // Explicit bottom-edge HUD hide/show controls work deterministically
        vm.hideHudControls()
        assertFalse(vm.uiState.value.hudVisible)
        vm.showHudControls()
        assertTrue(vm.uiState.value.hudVisible)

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

        // Team abbreviation normalizes to uppercase max 3 chars
        vm.updateTeam(isHome = false, name = "Club Rival", abbreviation = "rivx")
        assertEquals("Club Rival", vm.uiState.value.match.away.name)
        assertEquals("RIV", vm.uiState.value.match.away.abbreviation)

        // Reset match clears score, clock, replay flags, and banners
        vm.resetMatch()
        val reset = vm.uiState.value.match
        assertEquals(0, reset.home.score)
        assertEquals(0, reset.away.score)
        assertFalse(reset.clockRunning)
        assertFalse(reset.lastReplayIsHomeGoal)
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
    fun defaultHomeTeam_suenosDeNinezFcNameAbbrColorsAndEmblemAreBundled() = runBlocking {
        val defaultMatch = MatchState()
        assertEquals("Sueños de Niñez FC", defaultMatch.home.name)
        assertEquals("SDN", defaultMatch.home.abbreviation)
        assertEquals(0xFF15803DL, defaultMatch.home.colorArgb)
        assertEquals(0xFF111418L, defaultMatch.home.secondaryColorArgb)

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

    // --- 3. Compose UI Verification ---

    @Test
    fun replayCornerBadge_showsHomeEmblemOnlyOnHomeGoalReplays() {
        var isHomeGoal by mutableStateOf(true)
        composeRule.setContent {
            SuenosTvTheme {
                ReplayCornerBadge(
                    homeTeamLogoUri = "file:///tmp/emblem.png",
                    showHomeEmblem = isHomeGoal,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("replay_home_emblem").assertIsDisplayed()
        composeRule.onNodeWithText("REPETICIÓN").assertIsDisplayed()

        isHomeGoal = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("replay_home_emblem").assertDoesNotExist()
        composeRule.onNodeWithText("REPETICIÓN").assertIsDisplayed()
    }

    @Test
    fun bottomHudRevealZone_restoresHiddenControlsWhenTapped() {
        var hudVisible by mutableStateOf(false)
        composeRule.setContent {
            SuenosTvTheme {
                MinimalistHudLayer(
                    state = StudioUiState(hudVisible = hudVisible),
                    onShowHud = { hudVisible = true },
                    onHideHud = { hudVisible = false },
                    onToggleEcoScreen = {},
                    onOpenSettings = {},
                    onSelectZoom = {},
                    onAdjustScore = { _, _ -> },
                    onToggleClock = {},
                    onToggleBroadcast = {},
                    onDismissError = {},
                    onDismissSavedNotice = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bottom_hud_reveal_zone").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertTrue(hudVisible)
        composeRule.onNodeWithTag("open_settings_button").assertIsDisplayed()
    }

    @Test
    fun setupModalSheet_cleanYoutubeTabPhoneSyncedAudioAndFullscreenEditorWork() {
        var activeTab by mutableStateOf<SetupTab?>(SetupTab.YOUTUBE_ECO)
        var stadium by mutableStateOf("Estadio Sueños")
        val overlay by mutableStateOf(OverlayConfig())
        var streamSettings by mutableStateOf(StreamSettings())

        composeRule.setContent {
            SuenosTvTheme {
                SetupModalSheet(
                    activeTab = activeTab,
                    homeTeam = TeamInfo("Sueños de Niñez FC", "SDN", 0xFF15803DL, 0xFF111418L),
                    awayTeam = TeamInfo("Atlético Rival", "RIV", 0xFFE53935L),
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

        // 2. Switch to "Gráficos y audio" tab and verify Goal Audio Volume slider was removed (synced to phone volume)
        composeRule.onNodeWithTag("tab_graphics").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Volumen del audio de gol").assertDoesNotExist()
        composeRule.onNodeWithTag("goal_audio_volume_slider").assertDoesNotExist()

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
