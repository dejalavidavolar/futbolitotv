package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.GoalAudioClip
import com.example.model.SetupTab
import com.example.model.StreamConnectionState
import com.example.model.StreamSettings
import com.example.model.StudioUiState
import com.example.model.TeamInfo
import com.example.model.VideoProfile
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.SoftSilver
import com.example.ui.theme.TelemetryMonoFont
import kotlin.math.roundToInt

private enum class ImagePickTarget {
    HOME_LOGO,
    AWAY_LOGO,
    WATERMARK_LOGO,
}

/**
 * Clean 4-tab unified Setup Sheet:
 * 1. Partido (Rival with 2 colors + Stadium + Reiniciar partido)
 * 2. Gráficos (Champions scoreboard + Movable watermark + Auto goal replay + Random goal audios)
 * 3. YouTube (Direct RTMP + Upload Speed Test with Recommended Mode + 4 Video Profiles + Local Video Saving)
 * 4. Mi equipo (Persistent Home team with 2 colors + Emblem)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupModalSheet(
    activeTab: SetupTab,
    state: StudioUiState,
    onSelectTab: (SetupTab) -> Unit,
    onDismiss: () -> Unit,
    onUpdateTeam: (
        isHome: Boolean,
        name: String?,
        abbr: String?,
        color: Long?,
        secondaryColor: Long?,
        clearLogo: Boolean,
    ) -> Unit,
    onPickTeamLogo: (isHome: Boolean, sourceUri: Uri) -> Unit,
    onUpdateStadiumName: (String) -> Unit,
    onResetMatch: () -> Unit,
    onToggleShowScoreboard: (Boolean) -> Unit,
    onUpdateScoreboardScale: (Float) -> Unit,
    onToggleWatermark: (Boolean) -> Unit,
    onUpdateWatermarkSize: (Float) -> Unit,
    onUpdateWatermarkOffset: (Float, Float) -> Unit,
    onPickWatermarkLogo: (sourceUri: Uri) -> Unit,
    onClearWatermarkLogo: () -> Unit,
    onToggleGoalReplayEnabled: (Boolean) -> Unit,
    onSelectGoalReplayDuration: (Int) -> Unit,
    onToggleGoalAudioEnabled: (Boolean) -> Unit,
    onAddGoalAudioClips: (List<Uri>) -> Unit,
    onTogglePreviewGoalAudio: (GoalAudioClip) -> Unit,
    onRemoveGoalAudioClip: (String) -> Unit,
    onUpdateRtmpUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onRunConnectionTest: () -> Unit,
    onApplyRecommendedProfile: () -> Unit,
    onSelectVideoProfile: (VideoProfile) -> Unit,
    onToggleSaveRecording: (Boolean) -> Unit,
    onToggleLocalRecording: () -> Unit,
    onToggleAutoHideHud: (Boolean) -> Unit,
    onStartBroadcast: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pickTarget by remember { mutableStateOf<ImagePickTarget?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            when (pickTarget) {
                ImagePickTarget.HOME_LOGO -> onPickTeamLogo(true, uri)
                ImagePickTarget.AWAY_LOGO -> onPickTeamLogo(false, uri)
                ImagePickTarget.WATERMARK_LOGO -> onPickWatermarkLogo(uri)
                null -> Unit
            }
        }
        pickTarget = null
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            onAddGoalAudioClips(uris)
        }
    }

    fun launchPhotoPicker(target: ImagePickTarget) {
        pickTarget = target
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = Color.White,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp).testTag("close_setup_sheet_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = SoftSilver,
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 4 Segmented Pill Tabs: Partido | Gráficos | YouTube | Mi equipo
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(4.dp),
                ) {
                    SetupTabPill(
                        label = stringResource(R.string.tab_match),
                        selected = activeTab == SetupTab.MATCH,
                        tag = "tab_match",
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectTab(SetupTab.MATCH) },
                    )
                    SetupTabPill(
                        label = stringResource(R.string.tab_graphics),
                        selected = activeTab == SetupTab.GRAPHICS,
                        tag = "tab_graphics",
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectTab(SetupTab.GRAPHICS) },
                    )
                    SetupTabPill(
                        label = stringResource(R.string.tab_youtube),
                        selected = activeTab == SetupTab.YOUTUBE_ECO,
                        tag = "tab_youtube",
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectTab(SetupTab.YOUTUBE_ECO) },
                    )
                    SetupTabPill(
                        label = stringResource(R.string.tab_my_team),
                        selected = activeTab == SetupTab.MY_TEAM,
                        tag = "tab_my_team",
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectTab(SetupTab.MY_TEAM) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                when (activeTab) {
                    SetupTab.MATCH -> RivalMatchTab(
                        state = state,
                        onUpdateRival = { name, abbr, color, secColor, clear ->
                            onUpdateTeam(false, name, abbr, color, secColor, clear)
                        },
                        onPickRivalLogo = { launchPhotoPicker(ImagePickTarget.AWAY_LOGO) },
                        onUpdateStadiumName = onUpdateStadiumName,
                        onResetMatch = onResetMatch,
                    )
                    SetupTab.GRAPHICS -> GraphicsSetupTab(
                        state = state,
                        onToggleShowScoreboard = onToggleShowScoreboard,
                        onUpdateScoreboardScale = onUpdateScoreboardScale,
                        onToggleWatermark = onToggleWatermark,
                        onUpdateWatermarkSize = onUpdateWatermarkSize,
                        onUpdateWatermarkOffset = onUpdateWatermarkOffset,
                        onPickWatermarkLogo = { launchPhotoPicker(ImagePickTarget.WATERMARK_LOGO) },
                        onClearWatermarkLogo = onClearWatermarkLogo,
                        onToggleGoalReplayEnabled = onToggleGoalReplayEnabled,
                        onSelectGoalReplayDuration = onSelectGoalReplayDuration,
                        onToggleGoalAudioEnabled = onToggleGoalAudioEnabled,
                        onPickGoalAudios = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                        onTogglePreviewGoalAudio = onTogglePreviewGoalAudio,
                        onRemoveGoalAudioClip = onRemoveGoalAudioClip,
                    )
                    SetupTab.YOUTUBE_ECO -> YoutubeSetupTab(
                        state = state,
                        onUpdateRtmpUrl = onUpdateRtmpUrl,
                        onUpdateStreamKey = onUpdateStreamKey,
                        onRunConnectionTest = onRunConnectionTest,
                        onApplyRecommendedProfile = onApplyRecommendedProfile,
                        onSelectVideoProfile = onSelectVideoProfile,
                        onToggleSaveRecording = onToggleSaveRecording,
                        onToggleLocalRecording = {
                            onDismiss()
                            onToggleLocalRecording()
                        },
                        onToggleAutoHideHud = onToggleAutoHideHud,
                        onStartBroadcast = {
                            onDismiss()
                            onStartBroadcast()
                        },
                    )
                    SetupTab.MY_TEAM -> MyTeamTab(
                        homeTeam = state.match.home,
                        onUpdateHome = { name, abbr, color, secColor, clear ->
                            onUpdateTeam(true, name, abbr, color, secColor, clear)
                        },
                        onPickHomeLogo = { launchPhotoPicker(ImagePickTarget.HOME_LOGO) },
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun SetupTabPill(
    label: String,
    selected: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) PitchEmerald else Color.Transparent,
        modifier = modifier
            .height(40.dp)
            .testTag(tag)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() },
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) ObsidianBlack else SoftSilver,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RivalMatchTab(
    state: StudioUiState,
    onUpdateRival: (name: String?, abbr: String?, color: Long?, secondaryColor: Long?, clearLogo: Boolean) -> Unit,
    onPickRivalLogo: () -> Unit,
    onUpdateStadiumName: (String) -> Unit,
    onResetMatch: () -> Unit,
) {
    SectionTitle(stringResource(R.string.section_rival_team))

    TeamEditorCard(
        label = stringResource(R.string.label_away_team),
        team = state.match.away,
        onNameChange = { onUpdateRival(it, null, null, null, false) },
        onAbbrChange = { onUpdateRival(null, it, null, null, false) },
        onPrimaryColorSelect = { onUpdateRival(null, null, it, null, false) },
        onSecondaryColorSelect = { onUpdateRival(null, null, null, it, false) },
        onPickLogo = onPickRivalLogo,
        onClearLogo = { onUpdateRival(null, null, null, null, true) },
    )

    OutlinedTextField(
        value = state.match.stadiumName,
        onValueChange = onUpdateStadiumName,
        label = { Text(stringResource(R.string.label_stadium_name)) },
        placeholder = { Text(stringResource(R.string.placeholder_stadium_name)) },
        singleLine = true,
        colors = studioTextFieldColors(),
        modifier = Modifier.fillMaxWidth().testTag("stadium_name_input"),
    )

    OutlinedButton(
        onClick = onResetMatch,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("reset_match_button"),
        border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.55f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = LiveCrimson),
    ) {
        Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(stringResource(R.string.action_reset_match), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MyTeamTab(
    homeTeam: TeamInfo,
    onUpdateHome: (name: String?, abbr: String?, color: Long?, secondaryColor: Long?, clearLogo: Boolean) -> Unit,
    onPickHomeLogo: () -> Unit,
) {
    SectionTitle(stringResource(R.string.section_my_team))

    TeamEditorCard(
        label = stringResource(R.string.label_home_team),
        team = homeTeam,
        onNameChange = { onUpdateHome(it, null, null, null, false) },
        onAbbrChange = { onUpdateHome(null, it, null, null, false) },
        onPrimaryColorSelect = { onUpdateHome(null, null, it, null, false) },
        onSecondaryColorSelect = { onUpdateHome(null, null, null, it, false) },
        onPickLogo = onPickHomeLogo,
        onClearLogo = { onUpdateHome(null, null, null, null, true) },
    )
}

@Composable
private fun TeamEditorCard(
    label: String,
    team: TeamInfo,
    onNameChange: (String) -> Unit,
    onAbbrChange: (String) -> Unit,
    onPrimaryColorSelect: (Long) -> Unit,
    onSecondaryColorSelect: (Long) -> Unit,
    onPickLogo: () -> Unit,
    onClearLogo: () -> Unit,
) {
    var activeColorPickerTarget by remember { mutableStateOf<Int?>(null) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Split 2-color miniature badge matching the vertical scoreboard stripe
                Column(
                    modifier = Modifier
                        .size(width = 8.dp, height = 18.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .border(0.5.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(3.dp)),
                ) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f).background(Color(team.colorArgb)))
                    Box(modifier = Modifier.fillMaxWidth().weight(1f).background(Color(team.secondaryColorArgb)))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = label, style = MaterialTheme.typography.titleSmall, color = Color.White)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = team.name,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(R.string.label_team_name)) },
                    singleLine = true,
                    colors = studioTextFieldColors(),
                    modifier = Modifier.weight(1.7f),
                )
                OutlinedTextField(
                    value = team.abbreviation,
                    onValueChange = { onAbbrChange(it.take(3)) },
                    label = { Text(stringResource(R.string.label_team_abbr)) },
                    singleLine = true,
                    colors = studioTextFieldColors(),
                    modifier = Modifier.weight(1f),
                )
            }

            // Modern interactive HSV Color Wheel tiles for Primary & Secondary team colors
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                ColorPickerTileButton(
                    label = stringResource(R.string.label_color_primary),
                    colorArgb = team.colorArgb,
                    onClick = { activeColorPickerTarget = 1 },
                    modifier = Modifier.weight(1f).testTag("team_primary_color_button"),
                )
                ColorPickerTileButton(
                    label = stringResource(R.string.label_color_secondary),
                    colorArgb = team.secondaryColorArgb,
                    onClick = { activeColorPickerTarget = 2 },
                    modifier = Modifier.weight(1f).testTag("team_secondary_color_button"),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!team.logoUri.isNullOrBlank()) {
                    AsyncImage(
                        model = team.logoUri,
                        contentDescription = team.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(36.dp),
                    )
                }
                OutlinedButton(
                    onClick = onPickLogo,
                    border = BorderStroke(1.dp, SlateOutline),
                    modifier = Modifier.height(40.dp),
                ) {
                    Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (team.logoUri == null) "Elegir emblema" else "Cambiar emblema")
                }
                if (team.logoUri != null) {
                    OutlinedButton(
                        onClick = onClearLogo,
                        border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.4f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LiveCrimson),
                        modifier = Modifier.height(40.dp),
                    ) {
                        Text(stringResource(R.string.action_remove_logo))
                    }
                }
            }
        }
    }

    when (activeColorPickerTarget) {
        1 -> ColorWheelPickerDialog(
            title = stringResource(R.string.label_color_primary),
            initialColorArgb = team.colorArgb,
            onDismiss = { activeColorPickerTarget = null },
            onConfirm = { colorLong ->
                onPrimaryColorSelect(colorLong)
                activeColorPickerTarget = null
            },
        )
        2 -> ColorWheelPickerDialog(
            title = stringResource(R.string.label_color_secondary),
            initialColorArgb = team.secondaryColorArgb,
            onDismiss = { activeColorPickerTarget = null },
            onConfirm = { colorLong ->
                onSecondaryColorSelect(colorLong)
                activeColorPickerTarget = null
            },
        )
    }
}

@Composable
private fun GraphicsSetupTab(
    state: StudioUiState,
    onToggleShowScoreboard: (Boolean) -> Unit,
    onUpdateScoreboardScale: (Float) -> Unit,
    onToggleWatermark: (Boolean) -> Unit,
    onUpdateWatermarkSize: (Float) -> Unit,
    onUpdateWatermarkOffset: (Float, Float) -> Unit,
    onPickWatermarkLogo: () -> Unit,
    onClearWatermarkLogo: () -> Unit,
    onToggleGoalReplayEnabled: (Boolean) -> Unit,
    onSelectGoalReplayDuration: (Int) -> Unit,
    onToggleGoalAudioEnabled: (Boolean) -> Unit,
    onPickGoalAudios: () -> Unit,
    onTogglePreviewGoalAudio: (GoalAudioClip) -> Unit,
    onRemoveGoalAudioClip: (String) -> Unit,
) {
    // Live scaled preview of the Champions League scoreboard
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF020056),
        border = BorderStroke(1.dp, SlateOutline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 20.dp, horizontal = 14.dp),
        ) {
            ChampionsScoreboardGraphic(
                match = state.match,
                scale = state.overlay.scoreboardScale,
            )
        }
    }

    // Scoreboard toggle + size slider
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
            ToggleRow(
                title = stringResource(R.string.label_show_scoreboard),
                checked = state.overlay.showScoreboard,
                onCheckedChange = onToggleShowScoreboard,
            )
            if (state.overlay.showScoreboard) {
                val pct = (state.overlay.scoreboardScale * 100f).roundToInt()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.label_scoreboard_size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SoftSilver,
                    )
                    Text(
                        text = "$pct%",
                        fontFamily = TelemetryMonoFont,
                        style = MaterialTheme.typography.labelLarge,
                        color = PitchEmerald,
                    )
                }
                Slider(
                    value = state.overlay.scoreboardScale,
                    onValueChange = onUpdateScoreboardScale,
                    valueRange = 0.50f..1.50f,
                    colors = SliderDefaults.colors(
                        thumbColor = PitchEmerald,
                        activeTrackColor = PitchEmerald,
                        inactiveTrackColor = SlateOutline,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("scoreboard_size_slider"),
                )
            }
        }
    }

    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_overlays))

    // Transparent Icon-Only Channel Watermark + size & position sliders
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(14.dp)) {
            ToggleRow(
                title = stringResource(R.string.label_watermark),
                checked = state.overlay.showWatermark,
                onCheckedChange = onToggleWatermark,
            )
            if (state.overlay.showWatermark) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!state.overlay.watermarkLogoUri.isNullOrBlank()) {
                        AsyncImage(
                            model = state.overlay.watermarkLogoUri,
                            contentDescription = stringResource(R.string.label_watermark),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(state.overlay.watermarkSizeDp.coerceIn(28f, 64f).dp),
                        )
                    }
                    OutlinedButton(
                        onClick = onPickWatermarkLogo,
                        border = BorderStroke(1.dp, SlateOutline),
                        modifier = Modifier.height(42.dp).testTag("pick_watermark_icon_button"),
                    ) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (state.overlay.watermarkLogoUri == null) {
                                stringResource(R.string.action_pick_watermark_icon)
                            } else {
                                stringResource(R.string.action_change_watermark_icon)
                            },
                        )
                    }
                    if (state.overlay.watermarkLogoUri != null) {
                        OutlinedButton(
                            onClick = onClearWatermarkLogo,
                            border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.4f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LiveCrimson),
                            modifier = Modifier.height(42.dp),
                        ) {
                            Text(stringResource(R.string.action_remove_logo))
                        }
                    }
                }

                // Watermark icon size slider
                val iconPct = ((state.overlay.watermarkSizeDp / 46f) * 100f).roundToInt()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.label_watermark_size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SoftSilver,
                        )
                        Text(
                            text = "$iconPct%",
                            fontFamily = TelemetryMonoFont,
                            style = MaterialTheme.typography.labelLarge,
                            color = PitchEmerald,
                        )
                    }
                    Slider(
                        value = state.overlay.watermarkSizeDp,
                        onValueChange = onUpdateWatermarkSize,
                        valueRange = 24f..96f,
                        colors = SliderDefaults.colors(
                            thumbColor = PitchEmerald,
                            activeTrackColor = PitchEmerald,
                            inactiveTrackColor = SlateOutline,
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("watermark_size_slider"),
                    )
                }

                // Watermark horizontal (X) & vertical (Y) position sliders
                val posXPct = (state.overlay.watermarkOffsetX * 100f).roundToInt()
                val posYPct = (state.overlay.watermarkOffsetY * 100f).roundToInt()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.label_watermark_pos_x),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SoftSilver,
                        )
                        Text(
                            text = "$posXPct%",
                            fontFamily = TelemetryMonoFont,
                            style = MaterialTheme.typography.labelLarge,
                            color = PitchEmerald,
                        )
                    }
                    Slider(
                        value = state.overlay.watermarkOffsetX,
                        onValueChange = { x -> onUpdateWatermarkOffset(x, state.overlay.watermarkOffsetY) },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = PitchEmerald,
                            activeTrackColor = PitchEmerald,
                            inactiveTrackColor = SlateOutline,
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("watermark_pos_x_slider"),
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.label_watermark_pos_y),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SoftSilver,
                        )
                        Text(
                            text = "$posYPct%",
                            fontFamily = TelemetryMonoFont,
                            style = MaterialTheme.typography.labelLarge,
                            color = PitchEmerald,
                        )
                    }
                    Slider(
                        value = state.overlay.watermarkOffsetY,
                        onValueChange = { y -> onUpdateWatermarkOffset(state.overlay.watermarkOffsetX, y) },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = PitchEmerald,
                            activeTrackColor = PitchEmerald,
                            inactiveTrackColor = SlateOutline,
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("watermark_pos_y_slider"),
                    )
                }
            }
        }
    }

    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_goal_replay))

    // Automatic 10-15s Instant Goal Replay toggle + duration selector
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
            ToggleRow(
                title = stringResource(R.string.label_goal_replay_enabled),
                checked = state.overlay.goalReplayEnabled,
                onCheckedChange = onToggleGoalReplayEnabled,
            )
            Text(
                text = stringResource(R.string.subtitle_goal_replay),
                style = MaterialTheme.typography.bodySmall,
                color = SoftSilver,
            )
            if (state.overlay.goalReplayEnabled) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Replay,
                        contentDescription = null,
                        tint = PitchEmerald,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.label_goal_replay_duration),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SoftSilver,
                        modifier = Modifier.weight(1f),
                    )
                    listOf(10, 12, 15).forEach { seconds ->
                        val selected = state.overlay.goalReplayDurationSec == seconds
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectGoalReplayDuration(seconds) },
                            label = {
                                Text(
                                    text = "${seconds}s",
                                    fontFamily = TelemetryMonoFont,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                                selectedLabelColor = PitchEmerald,
                            ),
                            modifier = Modifier.testTag("goal_replay_duration_${seconds}s"),
                        )
                    }
                }
            }
        }
    }

    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_goal_audios))

    // Random Goal Sound Effects Manager (supports multiple saved audio files)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
            ToggleRow(
                title = stringResource(R.string.label_goal_audio_enabled),
                checked = state.overlay.goalAudioEnabled,
                onCheckedChange = onToggleGoalAudioEnabled,
            )
            Text(
                text = stringResource(R.string.subtitle_goal_audios),
                style = MaterialTheme.typography.bodySmall,
                color = SoftSilver,
            )

            OutlinedButton(
                onClick = onPickGoalAudios,
                border = BorderStroke(1.dp, PitchEmerald.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = PitchEmerald),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("add_goal_audios_button"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_add_goal_audios), fontWeight = FontWeight.SemiBold)
            }

            if (state.overlay.goalAudioClips.isEmpty()) {
                Text(
                    text = stringResource(R.string.empty_goal_audios),
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedSlate,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.overlay.goalAudioClips.forEach { clip ->
                        val isPlaying = state.playingPreviewAudioId == clip.id
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianBlack,
                            border = BorderStroke(
                                1.dp,
                                if (isPlaying) PitchEmerald.copy(alpha = 0.65f) else SlateOutline.copy(alpha = 0.5f),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MusicNote,
                                    contentDescription = null,
                                    tint = if (isPlaying) PitchEmerald else SoftSilver,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = clip.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onTogglePreviewGoalAudio(clip) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(
                                            if (isPlaying) R.string.action_stop_audio else R.string.action_play_audio,
                                        ),
                                        tint = PitchEmerald,
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveGoalAudioClip(clip.id) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = stringResource(R.string.action_delete_audio),
                                        tint = LiveCrimson,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YoutubeSetupTab(
    state: StudioUiState,
    onUpdateRtmpUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onRunConnectionTest: () -> Unit,
    onApplyRecommendedProfile: () -> Unit,
    onSelectVideoProfile: (VideoProfile) -> Unit,
    onToggleSaveRecording: (Boolean) -> Unit,
    onToggleLocalRecording: () -> Unit,
    onToggleAutoHideHud: (Boolean) -> Unit,
    onStartBroadcast: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var showKey by remember { mutableStateOf(false) }

    val liveState = state.connectionState as? StreamConnectionState.Live
    val isLiveRtmp = liveState != null && !liveState.isLocalOnly
    val isLocalRecording = liveState != null && liveState.isLocalOnly
    val isBusy = state.connectionState is StreamConnectionState.Live ||
        state.connectionState is StreamConnectionState.Connecting ||
        state.connectionState is StreamConnectionState.Reconnecting

    // 1. Direct RTMP Streaming Card
    SectionTitle(stringResource(R.string.section_rtmp_stream))

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(
            1.dp,
            if (isLiveRtmp) LiveCrimson.copy(alpha = 0.65f) else SlateOutline.copy(alpha = 0.7f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.streamSettings.rtmpUrl == StreamSettings.DEFAULT_YOUTUBE_RTMP_URL,
                    onClick = { onUpdateRtmpUrl(StreamSettings.DEFAULT_YOUTUBE_RTMP_URL) },
                    label = { Text("YouTube RTMP") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                        selectedLabelColor = PitchEmerald,
                    ),
                )
                FilterChip(
                    selected = state.streamSettings.rtmpUrl == StreamSettings.SECURE_YOUTUBE_RTMPS_URL,
                    onClick = { onUpdateRtmpUrl(StreamSettings.SECURE_YOUTUBE_RTMPS_URL) },
                    label = { Text("YouTube RTMPS") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                        selectedLabelColor = PitchEmerald,
                    ),
                )
            }

            OutlinedTextField(
                value = state.streamSettings.rtmpUrl,
                onValueChange = onUpdateRtmpUrl,
                label = { Text(stringResource(R.string.label_rtmp_url)) },
                singleLine = true,
                colors = studioTextFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("rtmp_url_input"),
            )

            OutlinedTextField(
                value = state.streamSettings.streamKey,
                onValueChange = onUpdateStreamKey,
                label = { Text(stringResource(R.string.label_stream_key)) },
                placeholder = { Text(stringResource(R.string.placeholder_stream_key)) },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    Row {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = null,
                                tint = SoftSilver,
                            )
                        }
                        IconButton(onClick = {
                            clipboard.getText()?.text?.trim()?.let { onUpdateStreamKey(it) }
                        }) {
                            Icon(
                                imageVector = Icons.Filled.ContentPaste,
                                contentDescription = stringResource(R.string.action_paste),
                                tint = PitchEmerald,
                            )
                        }
                    }
                },
                colors = studioTextFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("stream_key_input"),
            )

            Button(
                onClick = onStartBroadcast,
                enabled = isLiveRtmp || (!isLocalRecording && state.streamSettings.hasManualKey),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isLiveRtmp) LiveCrimson else PitchEmerald,
                    contentColor = if (isLiveRtmp) Color.White else ObsidianBlack,
                    disabledContainerColor = SlateOutline.copy(alpha = 0.35f),
                    disabledContentColor = MutedSlate,
                ),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sheet_go_live_button"),
            ) {
                Icon(
                    imageVector = if (isLiveRtmp) Icons.Filled.Stop else Icons.Filled.LiveTv,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(if (isLiveRtmp) R.string.action_stop_live else R.string.action_go_live),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    // 2. Real Upload Connection Speed Test + Recommended Stream Mode
    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_connection_test))

    val test = state.connectionTest
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(
            1.dp,
            if (test.recommendedProfile != null) PitchEmerald.copy(alpha = 0.45f) else SlateOutline.copy(alpha = 0.7f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
            OutlinedButton(
                onClick = onRunConnectionTest,
                enabled = !test.isTesting,
                border = BorderStroke(1.dp, PitchEmerald.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = PitchEmerald),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("run_speed_test_button"),
            ) {
                if (test.isTesting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = PitchEmerald,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(stringResource(R.string.action_testing_connection), fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_run_speed_test), fontWeight = FontWeight.SemiBold)
                }
            }

            if (!test.errorMessage.isNullOrBlank()) {
                Text(
                    text = test.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = LiveCrimson,
                )
            }

            val measuredMbps = test.uploadMbps
            val recommended = test.recommendedProfile
            if (measuredMbps != null && recommended != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SpeedMetricBox(
                        label = stringResource(R.string.label_upload_speed),
                        value = "%.1f Mbps".format(measuredMbps),
                        modifier = Modifier.weight(1f),
                    )
                    SpeedMetricBox(
                        label = stringResource(R.string.label_latency),
                        value = if ((test.latencyMs ?: 0) > 0) "${test.latencyMs} ms" else "—",
                        modifier = Modifier.weight(1f),
                    )
                }

                val isAlreadyApplied = state.streamSettings.videoProfile == recommended
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PitchEmerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, PitchEmerald.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.label_recommended_mode),
                                style = MaterialTheme.typography.labelSmall,
                                color = SoftSilver,
                            )
                            Text(
                                text = videoProfileLabel(recommended),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = PitchEmerald,
                            )
                        }
                        Button(
                            onClick = onApplyRecommendedProfile,
                            enabled = !isAlreadyApplied,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PitchEmerald,
                                contentColor = ObsidianBlack,
                                disabledContainerColor = PitchEmerald.copy(alpha = 0.20f),
                                disabledContentColor = PitchEmerald,
                            ),
                            modifier = Modifier.height(40.dp).testTag("apply_recommended_profile_button"),
                        ) {
                            if (isAlreadyApplied) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Activo", fontWeight = FontWeight.Bold)
                            } else {
                                Text(stringResource(R.string.action_apply_recommended), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    // 3. 4 Explicit Video Profiles (720p 30/60, 1080p 30/60) with Recommended Badge
    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_video_profile))

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            VideoProfileCard(
                title = stringResource(R.string.profile_720_30_title),
                subtitle = stringResource(R.string.profile_720_30_desc),
                selected = state.streamSettings.videoProfile == VideoProfile.HD_720_30,
                isRecommended = test.recommendedProfile == VideoProfile.HD_720_30,
                tag = "profile_720_30",
                modifier = Modifier.weight(1f),
                onClick = { onSelectVideoProfile(VideoProfile.HD_720_30) },
            )
            VideoProfileCard(
                title = stringResource(R.string.profile_720_60_title),
                subtitle = stringResource(R.string.profile_720_60_desc),
                selected = state.streamSettings.videoProfile == VideoProfile.HD_720_60,
                isRecommended = test.recommendedProfile == VideoProfile.HD_720_60,
                tag = "profile_720_60",
                modifier = Modifier.weight(1f),
                onClick = { onSelectVideoProfile(VideoProfile.HD_720_60) },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            VideoProfileCard(
                title = stringResource(R.string.profile_1080_30_title),
                subtitle = stringResource(R.string.profile_1080_30_desc),
                selected = state.streamSettings.videoProfile == VideoProfile.FHD_1080_30,
                isRecommended = test.recommendedProfile == VideoProfile.FHD_1080_30,
                tag = "profile_1080_30",
                modifier = Modifier.weight(1f),
                onClick = { onSelectVideoProfile(VideoProfile.FHD_1080_30) },
            )
            VideoProfileCard(
                title = stringResource(R.string.profile_1080_60_title),
                subtitle = stringResource(R.string.profile_1080_60_desc),
                selected = state.streamSettings.videoProfile == VideoProfile.FHD_1080_60,
                isRecommended = test.recommendedProfile == VideoProfile.FHD_1080_60,
                tag = "profile_1080_60",
                modifier = Modifier.weight(1f),
                onClick = { onSelectVideoProfile(VideoProfile.FHD_1080_60) },
            )
        }
    }

    // 4. Local Device Video Saving (Simultaneous MP4 Copy + Standalone Offline Recording)
    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_local_recording))

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(
            1.dp,
            if (isLocalRecording) LiveCrimson.copy(alpha = 0.65f) else SlateOutline.copy(alpha = 0.7f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
            ToggleRow(
                title = stringResource(R.string.label_save_recording),
                checked = state.streamSettings.saveRecordingToDevice,
                onCheckedChange = onToggleSaveRecording,
            )
            Text(
                text = stringResource(R.string.subtitle_save_recording),
                style = MaterialTheme.typography.bodySmall,
                color = SoftSilver,
            )
            OutlinedButton(
                onClick = onToggleLocalRecording,
                enabled = isLocalRecording || !isBusy,
                border = BorderStroke(
                    1.dp,
                    if (isLocalRecording) LiveCrimson else PitchEmerald.copy(alpha = 0.7f),
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = if (isLocalRecording) LiveCrimson else PitchEmerald,
                ),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("toggle_local_recording_button"),
            ) {
                Icon(
                    imageVector = if (isLocalRecording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                    contentDescription = null,
                    tint = if (isLocalRecording) LiveCrimson else LiveCrimson,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        if (isLocalRecording) R.string.action_stop_recording else R.string.action_record_local,
                    ),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    // 5. HUD Auto-hide
    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_behavior))

    ToggleRow(
        title = stringResource(R.string.label_auto_hide_hud),
        checked = state.streamSettings.autoHideHud,
        onCheckedChange = onToggleAutoHideHud,
    )
}

@Composable
private fun videoProfileLabel(profile: VideoProfile): String = when (profile) {
    VideoProfile.HD_720_30 -> stringResource(R.string.profile_720_30_title)
    VideoProfile.HD_720_60 -> stringResource(R.string.profile_720_60_title)
    VideoProfile.FHD_1080_30 -> stringResource(R.string.profile_1080_30_title)
    VideoProfile.FHD_1080_60 -> stringResource(R.string.profile_1080_60_title)
}

@Composable
private fun SpeedMetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianBlack,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.5f)),
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = MutedSlate)
            Text(
                text = value,
                fontFamily = TelemetryMonoFont,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
    }
}

@Composable
private fun VideoProfileCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    isRecommended: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) PitchEmerald.copy(alpha = 0.14f) else ObsidianContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) PitchEmerald else SlateOutline,
        ),
        modifier = modifier
            .testTag(tag)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.HighQuality,
                contentDescription = null,
                tint = if (selected) PitchEmerald else SoftSilver,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) PitchEmerald else Color.White,
                    maxLines = 1,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SoftSilver,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isRecommended) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = PitchEmerald.copy(alpha = 0.18f),
                    ) {
                        Text(
                            text = stringResource(R.string.badge_recommended),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = PitchEmerald,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = PitchEmerald,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MutedSlate,
    )
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianBlack,
                checkedTrackColor = PitchEmerald,
            ),
        )
    }
}

@Composable
private fun studioTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = PitchEmerald,
    unfocusedBorderColor = SlateOutline,
    focusedLabelColor = PitchEmerald,
    unfocusedLabelColor = MutedSlate,
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    cursorColor = PitchEmerald,
)
