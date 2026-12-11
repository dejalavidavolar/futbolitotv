package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.RestartAlt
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.GoalAudioClip
import com.example.model.SetupTab
import com.example.model.StreamSettings
import com.example.model.StudioUiState
import com.example.model.TeamInfo
import com.example.model.VideoProfile
import com.example.model.YouTubePrivacy
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.SoftSilver
import com.example.ui.theme.TelemetryMonoFont
import com.example.youtube.YouTubeAccountAuthHelper
import kotlin.math.roundToInt

private enum class ImagePickTarget {
    HOME_LOGO,
    AWAY_LOGO,
    WATERMARK_LOGO,
}

/**
 * Clean 4-tab unified Setup Sheet:
 * 1. Partido (Rival with 2 colors + Reiniciar partido)
 * 2. Gráficos (Configurable-size Champions scoreboard + Configurable-size transparent watermark icon)
 * 3. YouTube (Native Google account + SHA-1 diagnostics + Manual RTMP + 4 Video Profiles)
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
    onResetWatermarkPosition: () -> Unit,
    onPickWatermarkLogo: (sourceUri: Uri) -> Unit,
    onClearWatermarkLogo: () -> Unit,
    onToggleGoalReplayEnabled: (Boolean) -> Unit,
    onSelectGoalReplayDuration: (Int) -> Unit,
    onToggleGoalAudioEnabled: (Boolean) -> Unit,
    onAddGoalAudioClips: (List<Uri>) -> Unit,
    onTogglePreviewGoalAudio: (GoalAudioClip) -> Unit,
    onRemoveGoalAudioClip: (String) -> Unit,
    onChooseYouTubeAccount: () -> Unit,
    onDisconnectYouTubeAccount: () -> Unit,
    onUpdateBroadcastTitle: (String) -> Unit,
    onSelectBroadcastPrivacy: (YouTubePrivacy) -> Unit,
    onUpdateRtmpUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onSelectVideoProfile: (VideoProfile) -> Unit,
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
                        onResetWatermarkPosition = onResetWatermarkPosition,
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
                        onChooseYouTubeAccount = onChooseYouTubeAccount,
                        onDisconnectYouTubeAccount = onDisconnectYouTubeAccount,
                        onUpdateBroadcastTitle = onUpdateBroadcastTitle,
                        onSelectBroadcastPrivacy = onSelectBroadcastPrivacy,
                        onUpdateRtmpUrl = onUpdateRtmpUrl,
                        onUpdateStreamKey = onUpdateStreamKey,
                        onSelectVideoProfile = onSelectVideoProfile,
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
    onResetWatermarkPosition: () -> Unit,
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

    // Transparent Icon-Only Channel Watermark + size slider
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

                // Watermark horizontal (X) & vertical (Y) position sliders + fine directional nudges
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

                    // Compact directional nudge pad + reset position button
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ObsidianBlack,
                                border = BorderStroke(1.dp, SlateOutline),
                            ) {
                                IconButton(
                                    onClick = {
                                        onUpdateWatermarkOffset(
                                            (state.overlay.watermarkOffsetX - 0.05f).coerceIn(0f, 1f),
                                            state.overlay.watermarkOffsetY,
                                        )
                                    },
                                    modifier = Modifier.size(48.dp).testTag("watermark_nudge_left"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = "Mover izquierda",
                                        tint = Color.White,
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ObsidianBlack,
                                border = BorderStroke(1.dp, SlateOutline),
                            ) {
                                IconButton(
                                    onClick = {
                                        onUpdateWatermarkOffset(
                                            state.overlay.watermarkOffsetX,
                                            (state.overlay.watermarkOffsetY - 0.05f).coerceIn(0f, 1f),
                                        )
                                    },
                                    modifier = Modifier.size(48.dp).testTag("watermark_nudge_up"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.KeyboardArrowUp,
                                        contentDescription = "Mover arriba",
                                        tint = Color.White,
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ObsidianBlack,
                                border = BorderStroke(1.dp, SlateOutline),
                            ) {
                                IconButton(
                                    onClick = {
                                        onUpdateWatermarkOffset(
                                            state.overlay.watermarkOffsetX,
                                            (state.overlay.watermarkOffsetY + 0.05f).coerceIn(0f, 1f),
                                        )
                                    },
                                    modifier = Modifier.size(48.dp).testTag("watermark_nudge_down"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.KeyboardArrowDown,
                                        contentDescription = "Mover abajo",
                                        tint = Color.White,
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ObsidianBlack,
                                border = BorderStroke(1.dp, SlateOutline),
                            ) {
                                IconButton(
                                    onClick = {
                                        onUpdateWatermarkOffset(
                                            (state.overlay.watermarkOffsetX + 0.05f).coerceIn(0f, 1f),
                                            state.overlay.watermarkOffsetY,
                                        )
                                    },
                                    modifier = Modifier.size(48.dp).testTag("watermark_nudge_right"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = "Mover derecha",
                                        tint = Color.White,
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = onResetWatermarkPosition,
                            border = BorderStroke(1.dp, SlateOutline),
                            modifier = Modifier.height(44.dp).testTag("watermark_reset_pos_button"),
                        ) {
                            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_reset_position))
                        }
                    }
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
    onChooseYouTubeAccount: () -> Unit,
    onDisconnectYouTubeAccount: () -> Unit,
    onUpdateBroadcastTitle: (String) -> Unit,
    onSelectBroadcastPrivacy: (YouTubePrivacy) -> Unit,
    onUpdateRtmpUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onSelectVideoProfile: (VideoProfile) -> Unit,
    onToggleAutoHideHud: (Boolean) -> Unit,
    onStartBroadcast: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showKey by remember { mutableStateOf(false) }
    var manualExpanded by remember { mutableStateOf(state.streamSettings.hasManualKey && !state.youtubeAccount.isConnected) }
    val appSha1 = remember(context) { YouTubeAccountAuthHelper.getAppSigningSha1(context) }

    SectionTitle(stringResource(R.string.section_youtube_native))

    // Native Device Google Account -> YouTube Channel integration card
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(
            1.dp,
            if (state.youtubeAccount.isConnected) PitchEmerald.copy(alpha = 0.5f) else SlateOutline,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(14.dp)) {
            if (state.youtubeAccount.isConnected) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        if (state.youtubeAccount.channelThumbnailUri != null) {
                            AsyncImage(
                                model = state.youtubeAccount.channelThumbnailUri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(38.dp).clip(CircleShape),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.AccountCircle,
                                contentDescription = null,
                                tint = PitchEmerald,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = state.youtubeAccount.channelTitle ?: "Canal de YouTube",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = state.youtubeAccount.accountEmail.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = PitchEmerald,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = onChooseYouTubeAccount,
                            border = BorderStroke(1.dp, SlateOutline),
                            modifier = Modifier.height(38.dp),
                        ) {
                            Text(stringResource(R.string.action_change_youtube_account))
                        }
                        OutlinedButton(
                            onClick = onDisconnectYouTubeAccount,
                            border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.4f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LiveCrimson),
                            modifier = Modifier.height(38.dp),
                        ) {
                            Text(stringResource(R.string.action_disconnect_youtube))
                        }
                    }
                }

                OutlinedTextField(
                    value = state.streamSettings.broadcastTitle,
                    onValueChange = onUpdateBroadcastTitle,
                    label = { Text(stringResource(R.string.label_broadcast_title)) },
                    placeholder = { Text("${state.match.home.name} vs ${state.match.away.name} · Sueños TV") },
                    singleLine = true,
                    colors = studioTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = stringResource(R.string.label_broadcast_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedSlate,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        YouTubePrivacy.PUBLIC to stringResource(R.string.privacy_public),
                        YouTubePrivacy.UNLISTED to stringResource(R.string.privacy_unlisted),
                        YouTubePrivacy.PRIVATE to stringResource(R.string.privacy_private),
                    ).forEach { (privacy, label) ->
                        FilterChip(
                            selected = state.streamSettings.broadcastPrivacy == privacy,
                            onClick = { onSelectBroadcastPrivacy(privacy) },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                                selectedLabelColor = PitchEmerald,
                            ),
                        )
                    }
                }

                Button(
                    onClick = onStartBroadcast,
                    colors = ButtonDefaults.buttonColors(containerColor = PitchEmerald, contentColor = ObsidianBlack),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sheet_go_live_button"),
                ) {
                    Icon(Icons.Filled.LiveTv, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_go_live), fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onChooseYouTubeAccount,
                    enabled = !state.youtubeAccount.isConnectingAccount,
                    colors = ButtonDefaults.buttonColors(containerColor = PitchEmerald, contentColor = ObsidianBlack),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("choose_youtube_account_button"),
                ) {
                    if (state.youtubeAccount.isConnectingAccount) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = ObsidianBlack)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Conectando cuenta…", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Filled.AccountCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_connect_youtube_account),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                if (!state.youtubeAccount.statusNote.isNullOrBlank()) {
                    Text(
                        text = state.youtubeAccount.statusNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = SoftSilver,
                    )
                }

                // Exact SHA-1 & Package Copy card when Play Services returns code 8 / 10 on sideloaded builds
                if (state.youtubeAccount.needsSignatureSetup && !appSha1.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianBlack,
                        border = BorderStroke(1.dp, PitchEmerald.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.oauth_sha_card_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = PitchEmerald,
                            )
                            CopyableDiagnosticRow(
                                label = "Paquete",
                                value = context.packageName,
                                onCopy = { clipboard.setText(AnnotatedString(context.packageName)) },
                            )
                            CopyableDiagnosticRow(
                                label = "SHA-1",
                                value = appSha1,
                                onCopy = { clipboard.setText(AnnotatedString(appSha1)) },
                            )
                        }
                    }
                }
            }

            // Discreet collapsible manual RTMP fallback
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { manualExpanded = !manualExpanded }
                    .padding(vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.label_manual_rtmp_toggle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedSlate,
                )
                Icon(
                    imageVector = if (manualExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = MutedSlate,
                )
            }

            AnimatedVisibility(visible = manualExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

                    if (state.streamSettings.hasManualKey && !state.youtubeAccount.isConnected) {
                        Button(
                            onClick = onStartBroadcast,
                            colors = ButtonDefaults.buttonColors(containerColor = PitchEmerald, contentColor = ObsidianBlack),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Icon(Icons.Filled.LiveTv, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.action_go_live), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_video_profile))

    // 4 explicit video profiles: 720p 30fps, 720p 60fps, 1080p 30fps, 1080p 60fps
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            VideoProfileCard(
                title = stringResource(R.string.profile_720_30_title),
                subtitle = stringResource(R.string.profile_720_30_desc),
                selected = state.streamSettings.videoProfile == VideoProfile.HD_720_30,
                tag = "profile_720_30",
                modifier = Modifier.weight(1f),
                onClick = { onSelectVideoProfile(VideoProfile.HD_720_30) },
            )
            VideoProfileCard(
                title = stringResource(R.string.profile_720_60_title),
                subtitle = stringResource(R.string.profile_720_60_desc),
                selected = state.streamSettings.videoProfile == VideoProfile.HD_720_60,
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
                tag = "profile_1080_30",
                modifier = Modifier.weight(1f),
                onClick = { onSelectVideoProfile(VideoProfile.FHD_1080_30) },
            )
            VideoProfileCard(
                title = stringResource(R.string.profile_1080_60_title),
                subtitle = stringResource(R.string.profile_1080_60_desc),
                selected = state.streamSettings.videoProfile == VideoProfile.FHD_1080_60,
                tag = "profile_1080_60",
                modifier = Modifier.weight(1f),
                onClick = { onSelectVideoProfile(VideoProfile.FHD_1080_60) },
            )
        }
    }

    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_behavior))

    ToggleRow(
        title = stringResource(R.string.label_auto_hide_hud),
        checked = state.streamSettings.autoHideHud,
        onCheckedChange = onToggleAutoHideHud,
    )
}

@Composable
private fun CopyableDiagnosticRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = MutedSlate)
            Text(
                text = value,
                fontFamily = TelemetryMonoFont,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onCopy, modifier = Modifier.size(40.dp)) {
            Icon(
                imageVector = Icons.Filled.ContentCopy,
                contentDescription = stringResource(R.string.action_copy),
                tint = PitchEmerald,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun VideoProfileCard(
    title: String,
    subtitle: String,
    selected: Boolean,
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
