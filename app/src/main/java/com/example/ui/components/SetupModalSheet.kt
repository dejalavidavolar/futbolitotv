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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.HighQuality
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
import com.example.model.ConnectionTestState
import com.example.model.GoalAudioClip
import com.example.model.GraphicsPack
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.SetupTab
import com.example.model.StreamConnectionState
import com.example.model.StreamSettings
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

private enum class ImagePickTarget {
    HOME_LOGO,
    AWAY_LOGO,
}

/**
 * High-fluidity 4-tab Setup Sheet using granular state + virtualized LazyColumn:
 * 1. Partido (Modern Rival card + Stadium + Reiniciar partido)
 * 2. Gráficos y audio (Estilos selector + Scoreboard toggle + Auto goal replay + Goal audios)
 * 3. YouTube (Clean Direct RTMP + Upload Speed Test + 4 Video Profiles + Local Video Backup)
 * 4. Mi equipo (Modern Home team card with white-ring emblem & 2 numbered color circles)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupModalSheet(
    activeTab: SetupTab,
    homeTeam: TeamInfo,
    awayTeam: TeamInfo,
    stadiumName: String,
    overlay: OverlayConfig,
    streamSettings: StreamSettings,
    connectionState: StreamConnectionState,
    connectionTest: ConnectionTestState,
    playingPreviewAudioId: String?,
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
    onSelectGraphicsPack: (GraphicsPack) -> Unit,
    onToggleShowScoreboard: (Boolean) -> Unit,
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

    // Static preview match for the Styles card so it never recomposes on match clock ticks
    val previewMatch = remember(homeTeam, awayTeam) {
        MatchState(
            home = homeTeam.copy(score = homeTeam.score),
            away = awayTeam.copy(score = awayTeam.score),
            elapsedSeconds = 0,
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

            // 4 Segmented Pill Tabs: Partido | Gráficos y audio | YouTube | Mi equipo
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
                        modifier = Modifier.weight(0.92f),
                        onClick = { onSelectTab(SetupTab.MATCH) },
                    )
                    SetupTabPill(
                        label = stringResource(R.string.tab_graphics),
                        selected = activeTab == SetupTab.GRAPHICS,
                        tag = "tab_graphics",
                        modifier = Modifier.weight(1.36f),
                        onClick = { onSelectTab(SetupTab.GRAPHICS) },
                    )
                    SetupTabPill(
                        label = stringResource(R.string.tab_youtube),
                        selected = activeTab == SetupTab.YOUTUBE_ECO,
                        tag = "tab_youtube",
                        modifier = Modifier.weight(0.92f),
                        onClick = { onSelectTab(SetupTab.YOUTUBE_ECO) },
                    )
                    SetupTabPill(
                        label = stringResource(R.string.tab_my_team),
                        selected = activeTab == SetupTab.MY_TEAM,
                        tag = "tab_my_team",
                        modifier = Modifier.weight(0.96f),
                        onClick = { onSelectTab(SetupTab.MY_TEAM) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Virtualized LazyColumn keyed per tab for zero-jank tab switches & silky scrolling
            key(activeTab) {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                ) {
                    when (activeTab) {
                        SetupTab.MATCH -> rivalMatchTabItems(
                            awayTeam = awayTeam,
                            stadiumName = stadiumName,
                            onUpdateRival = { name, abbr, color, secColor, clear ->
                                onUpdateTeam(false, name, abbr, color, secColor, clear)
                            },
                            onPickRivalLogo = { launchPhotoPicker(ImagePickTarget.AWAY_LOGO) },
                            onUpdateStadiumName = onUpdateStadiumName,
                            onResetMatch = onResetMatch,
                        )
                        SetupTab.GRAPHICS -> graphicsSetupTabItems(
                            previewMatch = previewMatch,
                            overlay = overlay,
                            playingPreviewAudioId = playingPreviewAudioId,
                            onSelectGraphicsPack = onSelectGraphicsPack,
                            onToggleShowScoreboard = onToggleShowScoreboard,
                            onToggleGoalReplayEnabled = onToggleGoalReplayEnabled,
                            onSelectGoalReplayDuration = onSelectGoalReplayDuration,
                            onToggleGoalAudioEnabled = onToggleGoalAudioEnabled,
                            onPickGoalAudios = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                            onTogglePreviewGoalAudio = onTogglePreviewGoalAudio,
                            onRemoveGoalAudioClip = onRemoveGoalAudioClip,
                        )
                        SetupTab.YOUTUBE_ECO -> youtubeSetupTabItems(
                            streamSettings = streamSettings,
                            connectionState = connectionState,
                            connectionTest = connectionTest,
                            onUpdateRtmpUrl = onUpdateRtmpUrl,
                            onUpdateStreamKey = onUpdateStreamKey,
                            onRunConnectionTest = onRunConnectionTest,
                            onApplyRecommendedProfile = onApplyRecommendedProfile,
                            onSelectVideoProfile = onSelectVideoProfile,
                            onToggleSaveRecording = onToggleSaveRecording,
                            onStartBroadcast = {
                                onDismiss()
                                onStartBroadcast()
                            },
                        )
                        SetupTab.MY_TEAM -> myTeamTabItems(
                            homeTeam = homeTeam,
                            onUpdateHome = { name, abbr, color, secColor, clear ->
                                onUpdateTeam(true, name, abbr, color, secColor, clear)
                            },
                            onPickHomeLogo = { launchPhotoPicker(ImagePickTarget.HOME_LOGO) },
                        )
                    }
                }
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
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) ObsidianBlack else SoftSilver,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun LazyListScope.rivalMatchTabItems(
    awayTeam: TeamInfo,
    stadiumName: String,
    onUpdateRival: (name: String?, abbr: String?, color: Long?, secondaryColor: Long?, clearLogo: Boolean) -> Unit,
    onPickRivalLogo: () -> Unit,
    onUpdateStadiumName: (String) -> Unit,
    onResetMatch: () -> Unit,
) {
    item(key = "rival_title") {
        SectionTitle(stringResource(R.string.section_rival_team))
    }

    item(key = "rival_card") {
        TeamEditorCard(
            label = stringResource(R.string.label_away_team),
            team = awayTeam,
            onNameChange = { onUpdateRival(it, null, null, null, false) },
            onAbbrChange = { onUpdateRival(null, it, null, null, false) },
            onPrimaryColorSelect = { onUpdateRival(null, null, it, null, false) },
            onSecondaryColorSelect = { onUpdateRival(null, null, null, it, false) },
            onPickLogo = onPickRivalLogo,
            onClearLogo = { onUpdateRival(null, null, null, null, true) },
        )
    }

    item(key = "stadium_input") {
        OutlinedTextField(
            value = stadiumName,
            onValueChange = onUpdateStadiumName,
            label = { Text(stringResource(R.string.label_stadium_name)) },
            placeholder = { Text(stringResource(R.string.placeholder_stadium_name)) },
            singleLine = true,
            colors = studioTextFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("stadium_name_input"),
        )
    }

    item(key = "reset_match") {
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
}

private fun LazyListScope.myTeamTabItems(
    homeTeam: TeamInfo,
    onUpdateHome: (name: String?, abbr: String?, color: Long?, secondaryColor: Long?, clearLogo: Boolean) -> Unit,
    onPickHomeLogo: () -> Unit,
) {
    item(key = "my_team_title") {
        SectionTitle(stringResource(R.string.section_my_team))
    }

    item(key = "my_team_card") {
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
    val primaryColor = Color(team.colorArgb)
    val secondaryColor = Color(team.secondaryColorArgb)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianContainer,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            // Left: Selectable circular emblem with clean crisp white border
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(82.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(ObsidianBlack)
                        .border(
                            width = 1.8.dp,
                            color = Color.White.copy(alpha = 0.88f),
                            shape = CircleShape,
                        )
                        .clickable { onPickLogo() }
                        .testTag("team_emblem_circle"),
                ) {
                    if (!team.logoUri.isNullOrBlank()) {
                        AsyncImage(
                            model = team.logoUri,
                            contentDescription = team.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape),
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AddPhotoAlternate,
                                contentDescription = stringResource(R.string.label_team_emblem_short),
                                tint = SoftSilver,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = stringResource(R.string.label_team_emblem_short),
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedSlate,
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (!team.logoUri.isNullOrBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = ObsidianBlack,
                        border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.75f)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable { onClearLogo() }
                            .testTag("team_emblem_clear_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.action_remove_logo),
                                tint = LiveCrimson,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            // Right: Team name + abbreviation inputs and two clean numbered color circles (1 & 2)
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedTextField(
                        value = team.name,
                        onValueChange = onNameChange,
                        label = { Text(label) },
                        singleLine = true,
                        colors = studioTextFieldColors(),
                        modifier = Modifier.weight(1.75f),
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

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.label_team_colors),
                        style = MaterialTheme.typography.labelMedium,
                        color = SoftSilver,
                    )
                    NumberedColorCircleButton(
                        number = "1",
                        color = primaryColor,
                        contentDescription = stringResource(R.string.label_color_primary),
                        tag = "team_primary_color_button",
                        onClick = { activeColorPickerTarget = 1 },
                    )
                    NumberedColorCircleButton(
                        number = "2",
                        color = secondaryColor,
                        contentDescription = stringResource(R.string.label_color_secondary),
                        tag = "team_secondary_color_button",
                        onClick = { activeColorPickerTarget = 2 },
                    )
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
private fun NumberedColorCircleButton(
    number: String,
    color: Color,
    contentDescription: String,
    tag: String,
    onClick: () -> Unit,
) {
    val labelColor = if (color.luminance() > 0.55f) ObsidianBlack else Color.White
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = contentDescription) { onClick() }
            .testTag(tag),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(color)
                .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape),
        ) {
            Text(
                text = number,
                fontFamily = TelemetryMonoFont,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = labelColor,
            )
        }
    }
}

private fun LazyListScope.graphicsSetupTabItems(
    previewMatch: MatchState,
    overlay: OverlayConfig,
    playingPreviewAudioId: String?,
    onSelectGraphicsPack: (GraphicsPack) -> Unit,
    onToggleShowScoreboard: (Boolean) -> Unit,
    onToggleGoalReplayEnabled: (Boolean) -> Unit,
    onSelectGoalReplayDuration: (Int) -> Unit,
    onToggleGoalAudioEnabled: (Boolean) -> Unit,
    onPickGoalAudios: () -> Unit,
    onTogglePreviewGoalAudio: (GoalAudioClip) -> Unit,
    onRemoveGoalAudioClip: (String) -> Unit,
) {
    // 1. Broadcast Styles Selector ("Estilos")
    item(key = "styles_title") {
        SectionTitle(stringResource(R.string.section_graphics_packs))
    }

    items(
        items = GraphicsPack.entries,
        key = { "pack_${it.id}" },
    ) { pack ->
        val selected = overlay.graphicsPack == pack
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ObsidianContainer,
            border = BorderStroke(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) PitchEmerald else SlateOutline.copy(alpha = 0.7f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable { onSelectGraphicsPack(pack) }
                .testTag("graphics_pack_${pack.id}"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Static lightweight broadcast preview stage (scoreboard + ESPN logo in official proportions)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF040836))
                        .padding(horizontal = 14.dp, vertical = 16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        ChampionsScoreboardGraphic(
                            match = previewMatch,
                            scale = 0.68f,
                        )
                        Spacer(modifier = Modifier.width(18.dp))
                        EspnBroadcastWatermark(height = 16.dp)
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (pack) {
                                GraphicsPack.CHAMPIONS -> stringResource(R.string.pack_champions_name)
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = when (pack) {
                                GraphicsPack.CHAMPIONS -> stringResource(R.string.pack_champions_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = SoftSilver,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    if (selected) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = PitchEmerald.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, PitchEmerald.copy(alpha = 0.7f)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = PitchEmerald,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.badge_pack_active),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = PitchEmerald,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 2. Scoreboard visibility toggle (fixed official proportional size)
    item(key = "show_scoreboard_card") {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ObsidianContainer,
            border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.padding(14.dp)) {
                ToggleRow(
                    title = stringResource(R.string.label_show_scoreboard),
                    checked = overlay.showScoreboard,
                    onCheckedChange = onToggleShowScoreboard,
                )
            }
        }
    }

    // 3. Automatic 10-15s Instant Goal Replay toggle + duration selector
    item(key = "replay_section") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
            SectionTitle(stringResource(R.string.section_goal_replay))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ObsidianContainer,
                border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                    ToggleRow(
                        title = stringResource(R.string.label_goal_replay_enabled),
                        checked = overlay.goalReplayEnabled,
                        onCheckedChange = onToggleGoalReplayEnabled,
                    )
                    Text(
                        text = stringResource(R.string.subtitle_goal_replay),
                        style = MaterialTheme.typography.bodySmall,
                        color = SoftSilver,
                    )
                    if (overlay.goalReplayEnabled) {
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
                                val selected = overlay.goalReplayDurationSec == seconds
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
        }
    }

    // 4. Random Goal Sound Effects Manager
    item(key = "goal_audios_section") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
            SectionTitle(stringResource(R.string.section_goal_audios))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ObsidianContainer,
                border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                    ToggleRow(
                        title = stringResource(R.string.label_goal_audio_enabled),
                        checked = overlay.goalAudioEnabled,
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

                    if (overlay.goalAudioClips.isEmpty()) {
                        Text(
                            text = stringResource(R.string.empty_goal_audios),
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSlate,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            overlay.goalAudioClips.forEach { clip ->
                                val isPlaying = playingPreviewAudioId == clip.id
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
    }
}

private fun LazyListScope.youtubeSetupTabItems(
    streamSettings: StreamSettings,
    connectionState: StreamConnectionState,
    connectionTest: ConnectionTestState,
    onUpdateRtmpUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onRunConnectionTest: () -> Unit,
    onApplyRecommendedProfile: () -> Unit,
    onSelectVideoProfile: (VideoProfile) -> Unit,
    onToggleSaveRecording: (Boolean) -> Unit,
    onStartBroadcast: () -> Unit,
) {
    // 1. Direct RTMP Streaming Card (clean, simple, reliable)
    item(key = "rtmp_card") {
        RtmpStreamingCard(
            streamSettings = streamSettings,
            connectionState = connectionState,
            onUpdateRtmpUrl = onUpdateRtmpUrl,
            onUpdateStreamKey = onUpdateStreamKey,
            onStartBroadcast = onStartBroadcast,
        )
    }

    // 2. Real Upload Connection Speed Test + Recommended Stream Mode
    item(key = "speed_test_card") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
            SectionTitle(stringResource(R.string.section_connection_test))
            ConnectionSpeedTestCard(
                test = connectionTest,
                activeProfile = streamSettings.videoProfile,
                onRunConnectionTest = onRunConnectionTest,
                onApplyRecommendedProfile = onApplyRecommendedProfile,
            )
        }
    }

    // 3. 4 Explicit Video Profiles (720p 30/60, 1080p 30/60) with Recommended Badge
    item(key = "video_profiles_section") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(2.dp))
            SectionTitle(stringResource(R.string.section_video_profile))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                VideoProfileCard(
                    title = stringResource(R.string.profile_720_30_title),
                    subtitle = stringResource(R.string.profile_720_30_desc),
                    selected = streamSettings.videoProfile == VideoProfile.HD_720_30,
                    isRecommended = connectionTest.recommendedProfile == VideoProfile.HD_720_30,
                    tag = "profile_720_30",
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectVideoProfile(VideoProfile.HD_720_30) },
                )
                VideoProfileCard(
                    title = stringResource(R.string.profile_720_60_title),
                    subtitle = stringResource(R.string.profile_720_60_desc),
                    selected = streamSettings.videoProfile == VideoProfile.HD_720_60,
                    isRecommended = connectionTest.recommendedProfile == VideoProfile.HD_720_60,
                    tag = "profile_720_60",
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectVideoProfile(VideoProfile.HD_720_60) },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                VideoProfileCard(
                    title = stringResource(R.string.profile_1080_30_title),
                    subtitle = stringResource(R.string.profile_1080_30_desc),
                    selected = streamSettings.videoProfile == VideoProfile.FHD_1080_30,
                    isRecommended = connectionTest.recommendedProfile == VideoProfile.FHD_1080_30,
                    tag = "profile_1080_30",
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectVideoProfile(VideoProfile.FHD_1080_30) },
                )
                VideoProfileCard(
                    title = stringResource(R.string.profile_1080_60_title),
                    subtitle = stringResource(R.string.profile_1080_60_desc),
                    selected = streamSettings.videoProfile == VideoProfile.FHD_1080_60,
                    isRecommended = connectionTest.recommendedProfile == VideoProfile.FHD_1080_60,
                    tag = "profile_1080_60",
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectVideoProfile(VideoProfile.FHD_1080_60) },
                )
            }
        }
    }

    // 4. Automatic Local Device Backup During Live Stream
    item(key = "local_recording_section") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
            SectionTitle(stringResource(R.string.section_local_recording))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ObsidianContainer,
                border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                    ToggleRow(
                        title = stringResource(R.string.label_save_recording),
                        checked = streamSettings.saveRecordingToDevice,
                        onCheckedChange = onToggleSaveRecording,
                    )
                    Text(
                        text = stringResource(R.string.subtitle_save_recording),
                        style = MaterialTheme.typography.bodySmall,
                        color = SoftSilver,
                    )
                }
            }
        }
    }
}

@Composable
private fun RtmpStreamingCard(
    streamSettings: StreamSettings,
    connectionState: StreamConnectionState,
    onUpdateRtmpUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onStartBroadcast: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var showKey by remember { mutableStateOf(false) }

    val isLiveRtmp = connectionState is StreamConnectionState.Live ||
        connectionState is StreamConnectionState.Reconnecting

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        selected = streamSettings.rtmpUrl == StreamSettings.DEFAULT_YOUTUBE_RTMP_URL,
                        onClick = { onUpdateRtmpUrl(StreamSettings.DEFAULT_YOUTUBE_RTMP_URL) },
                        label = { Text("YouTube RTMP") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                            selectedLabelColor = PitchEmerald,
                        ),
                    )
                    FilterChip(
                        selected = streamSettings.rtmpUrl == StreamSettings.SECURE_YOUTUBE_RTMPS_URL,
                        onClick = { onUpdateRtmpUrl(StreamSettings.SECURE_YOUTUBE_RTMPS_URL) },
                        label = { Text("YouTube RTMPS") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                            selectedLabelColor = PitchEmerald,
                        ),
                    )
                }

                OutlinedTextField(
                    value = streamSettings.rtmpUrl,
                    onValueChange = onUpdateRtmpUrl,
                    label = { Text(stringResource(R.string.label_rtmp_url)) },
                    singleLine = true,
                    colors = studioTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("rtmp_url_input"),
                )

                OutlinedTextField(
                    value = streamSettings.streamKey,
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
                    enabled = isLiveRtmp || streamSettings.hasManualKey,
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
    }
}

@Composable
private fun ConnectionSpeedTestCard(
    test: ConnectionTestState,
    activeProfile: VideoProfile,
    onRunConnectionTest: () -> Unit,
    onApplyRecommendedProfile: () -> Unit,
) {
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

                val isAlreadyApplied = activeProfile == recommended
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
