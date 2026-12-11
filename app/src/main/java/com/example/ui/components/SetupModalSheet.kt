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
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ClockDirection
import com.example.model.EnergyPreset
import com.example.model.ScoreboardPosition
import com.example.model.ScoreboardStyle
import com.example.model.SetupTab
import com.example.model.StreamSettings
import com.example.model.StudioUiState
import com.example.model.TeamInfo
import com.example.ui.theme.JerseySwatches
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.SoftSilver

private enum class ImagePickTarget {
    HOME_LOGO,
    AWAY_LOGO,
    WATERMARK_LOGO,
    SPONSOR_LOGO,
}

/**
 * Single unified minimalist setup sheet with 3 focused tabs:
 * 1. Partido (Fútbol 7 teams & clock)
 * 2. Gráficos (Scoreboard style, position, watermark, sponsor, lower-third)
 * 3. YouTube & Eco (RTMP stream key + battery/thermal presets)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupModalSheet(
    activeTab: SetupTab,
    state: StudioUiState,
    onSelectTab: (SetupTab) -> Unit,
    onDismiss: () -> Unit,
    onUpdateTeam: (isHome: Boolean, name: String?, abbr: String?, color: Long?, logoUri: String?, clearLogo: Boolean) -> Unit,
    onUpdateHalfDuration: (Int) -> Unit,
    onUpdateClockDirection: (ClockDirection) -> Unit,
    onAdjustAddedMinutes: (Int) -> Unit,
    onAdjustFouls: (isHome: Boolean, delta: Int) -> Unit,
    onSwapTeams: () -> Unit,
    onResetMatch: () -> Unit,
    onUpdateStyle: (ScoreboardStyle) -> Unit,
    onUpdatePosition: (ScoreboardPosition) -> Unit,
    onToggleShowScoreboard: (Boolean) -> Unit,
    onToggleWatermark: (Boolean) -> Unit,
    onUpdateWatermarkText: (String) -> Unit,
    onUpdateWatermarkLogo: (String?) -> Unit,
    onToggleSponsor: (Boolean) -> Unit,
    onUpdateSponsorText: (String) -> Unit,
    onUpdateSponsorLogo: (String?) -> Unit,
    onToggleFouls: (Boolean) -> Unit,
    onToggleLowerThird: (Boolean) -> Unit,
    onUpdateLowerThirdText: (String) -> Unit,
    onUpdateRtmpUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onSelectEnergyPreset: (EnergyPreset) -> Unit,
    onToggleAutoHideHud: (Boolean) -> Unit,
    onToggleLockLandscape: (Boolean) -> Unit,
    onStartBroadcast: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pickTarget by remember { mutableStateOf<ImagePickTarget?>(null) }

    // Zero-permission Android Photo Picker (Google Play Policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            when (pickTarget) {
                ImagePickTarget.HOME_LOGO -> onUpdateTeam(true, null, null, null, uri.toString(), false)
                ImagePickTarget.AWAY_LOGO -> onUpdateTeam(false, null, null, null, uri.toString(), false)
                ImagePickTarget.WATERMARK_LOGO -> onUpdateWatermarkLogo(uri.toString())
                ImagePickTarget.SPONSOR_LOGO -> onUpdateSponsorLogo(uri.toString())
                null -> Unit
            }
        }
        pickTarget = null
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
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            // Header row + 3 clean pill tabs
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

            Spacer(modifier = Modifier.height(8.dp))

            // 3 Segmented Pill Tabs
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
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Scrollable Tab Content
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                when (activeTab) {
                    SetupTab.MATCH -> MatchSetupTab(
                        state = state,
                        onUpdateTeam = onUpdateTeam,
                        onPickLogo = { isHome ->
                            launchPhotoPicker(if (isHome) ImagePickTarget.HOME_LOGO else ImagePickTarget.AWAY_LOGO)
                        },
                        onUpdateHalfDuration = onUpdateHalfDuration,
                        onUpdateClockDirection = onUpdateClockDirection,
                        onAdjustAddedMinutes = onAdjustAddedMinutes,
                        onAdjustFouls = onAdjustFouls,
                        onSwapTeams = onSwapTeams,
                        onResetMatch = onResetMatch,
                    )
                    SetupTab.GRAPHICS -> GraphicsSetupTab(
                        state = state,
                        onUpdateStyle = onUpdateStyle,
                        onUpdatePosition = onUpdatePosition,
                        onToggleShowScoreboard = onToggleShowScoreboard,
                        onToggleWatermark = onToggleWatermark,
                        onUpdateWatermarkText = onUpdateWatermarkText,
                        onPickWatermarkLogo = { launchPhotoPicker(ImagePickTarget.WATERMARK_LOGO) },
                        onClearWatermarkLogo = { onUpdateWatermarkLogo(null) },
                        onToggleSponsor = onToggleSponsor,
                        onUpdateSponsorText = onUpdateSponsorText,
                        onPickSponsorLogo = { launchPhotoPicker(ImagePickTarget.SPONSOR_LOGO) },
                        onClearSponsorLogo = { onUpdateSponsorLogo(null) },
                        onToggleFouls = onToggleFouls,
                        onToggleLowerThird = onToggleLowerThird,
                        onUpdateLowerThirdText = onUpdateLowerThirdText,
                    )
                    SetupTab.YOUTUBE_ECO -> YoutubeEcoSetupTab(
                        state = state,
                        onUpdateRtmpUrl = onUpdateRtmpUrl,
                        onUpdateStreamKey = onUpdateStreamKey,
                        onSelectEnergyPreset = onSelectEnergyPreset,
                        onToggleAutoHideHud = onToggleAutoHideHud,
                        onToggleLockLandscape = onToggleLockLandscape,
                        onStartBroadcast = {
                            onDismiss()
                            onStartBroadcast()
                        },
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
            .height(42.dp)
            .testTag(tag)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) ObsidianBlack else SoftSilver,
            )
        }
    }
}

@Composable
private fun MatchSetupTab(
    state: StudioUiState,
    onUpdateTeam: (isHome: Boolean, name: String?, abbr: String?, color: Long?, logoUri: String?, clearLogo: Boolean) -> Unit,
    onPickLogo: (isHome: Boolean) -> Unit,
    onUpdateHalfDuration: (Int) -> Unit,
    onUpdateClockDirection: (ClockDirection) -> Unit,
    onAdjustAddedMinutes: (Int) -> Unit,
    onAdjustFouls: (isHome: Boolean, delta: Int) -> Unit,
    onSwapTeams: () -> Unit,
    onResetMatch: () -> Unit,
) {
    SectionTitle(stringResource(R.string.section_teams))

    TeamEditorCard(
        label = stringResource(R.string.label_home_team),
        team = state.match.home,
        onNameChange = { onUpdateTeam(true, it, null, null, null, false) },
        onAbbrChange = { onUpdateTeam(true, null, it, null, null, false) },
        onColorSelect = { onUpdateTeam(true, null, null, it, null, false) },
        onPickLogo = { onPickLogo(true) },
        onClearLogo = { onUpdateTeam(true, null, null, null, null, true) },
        onAdjustFouls = { delta -> onAdjustFouls(true, delta) },
    )

    TeamEditorCard(
        label = stringResource(R.string.label_away_team),
        team = state.match.away,
        onNameChange = { onUpdateTeam(false, it, null, null, null, false) },
        onAbbrChange = { onUpdateTeam(false, null, it, null, null, false) },
        onColorSelect = { onUpdateTeam(false, null, null, it, null, false) },
        onPickLogo = { onPickLogo(false) },
        onClearLogo = { onUpdateTeam(false, null, null, null, null, true) },
        onAdjustFouls = { delta -> onAdjustFouls(false, delta) },
    )

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = onSwapTeams,
            modifier = Modifier.weight(1f).height(48.dp).testTag("swap_teams_button"),
            border = BorderStroke(1.dp, SlateOutline),
        ) {
            Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.action_swap_teams))
        }
        OutlinedButton(
            onClick = onResetMatch,
            modifier = Modifier.weight(1f).height(48.dp).testTag("reset_match_button"),
            border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.5f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = LiveCrimson),
        ) {
            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.action_reset_match))
        }
    }

    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_clock))

    // Fútbol 7 standard half duration chips
    Text(
        text = stringResource(R.string.label_half_duration),
        style = MaterialTheme.typography.bodySmall,
        color = MutedSlate,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(15, 20, 25, 30).forEach { mins ->
            val selected = state.match.halfDurationMinutes == mins
            FilterChip(
                selected = selected,
                onClick = { onUpdateHalfDuration(mins) },
                label = { Text("${mins} min") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                    selectedLabelColor = PitchEmerald,
                ),
            )
        }
    }

    // Count up vs Count down
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = state.match.clockDirection == ClockDirection.COUNT_UP,
            onClick = { onUpdateClockDirection(ClockDirection.COUNT_UP) },
            label = { Text(stringResource(R.string.mode_count_up)) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                selectedLabelColor = PitchEmerald,
            ),
        )
        FilterChip(
            selected = state.match.clockDirection == ClockDirection.COUNT_DOWN,
            onClick = { onUpdateClockDirection(ClockDirection.COUNT_DOWN) },
            label = { Text(stringResource(R.string.mode_count_down)) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                selectedLabelColor = PitchEmerald,
            ),
        )
    }

    // Added time (+1' / -1')
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianContainer)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = "${stringResource(R.string.label_added_time)}: +${state.match.addedMinutes}'",
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onAdjustAddedMinutes(-1) }, modifier = Modifier.height(40.dp)) {
                Text("-1'")
            }
            Button(
                onClick = { onAdjustAddedMinutes(1) },
                colors = ButtonDefaults.buttonColors(containerColor = PitchEmerald, contentColor = ObsidianBlack),
                modifier = Modifier.height(40.dp),
            ) {
                Text("+1'")
            }
        }
    }
}

@Composable
private fun TeamEditorCard(
    label: String,
    team: TeamInfo,
    onNameChange: (String) -> Unit,
    onAbbrChange: (String) -> Unit,
    onColorSelect: (Long) -> Unit,
    onPickLogo: () -> Unit,
    onClearLogo: () -> Unit,
    onAdjustFouls: (Int) -> Unit,
) {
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(team.colorArgb)),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = label, style = MaterialTheme.typography.titleSmall, color = Color.White)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Faltas: ${team.fouls}",
                        style = MaterialTheme.typography.labelMedium,
                        color = SoftSilver,
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ObsidianElevated,
                        modifier = Modifier.clickable { onAdjustFouls(-1) }.padding(horizontal = 8.dp, vertical = 4.dp),
                    ) { Text("-", color = SoftSilver) }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ObsidianElevated,
                        modifier = Modifier.clickable { onAdjustFouls(1) }.padding(horizontal = 8.dp, vertical = 4.dp),
                    ) { Text("+", color = PitchEmerald) }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = team.name,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(R.string.label_team_name)) },
                    singleLine = true,
                    colors = studioTextFieldColors(),
                    modifier = Modifier.weight(1.6f),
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

            // Jersey Color Swatches
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                JerseySwatches.forEach { argb ->
                    val selected = team.colorArgb == argb
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) Color.White else Color.White.copy(alpha = 0.25f),
                                shape = CircleShape,
                            )
                            .clickable { onColorSelect(argb) },
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = if (argb == 0xFFF8FAFCL || argb == 0xFFFACC15L) ObsidianBlack else Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // Optional team crest via zero-permission Photo Picker
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onPickLogo,
                    border = BorderStroke(1.dp, SlateOutline),
                    modifier = Modifier.height(40.dp),
                ) {
                    Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (team.logoUri == null) "Escudo (opcional)" else "Cambiar escudo")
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
}

@Composable
private fun GraphicsSetupTab(
    state: StudioUiState,
    onUpdateStyle: (ScoreboardStyle) -> Unit,
    onUpdatePosition: (ScoreboardPosition) -> Unit,
    onToggleShowScoreboard: (Boolean) -> Unit,
    onToggleWatermark: (Boolean) -> Unit,
    onUpdateWatermarkText: (String) -> Unit,
    onPickWatermarkLogo: () -> Unit,
    onClearWatermarkLogo: () -> Unit,
    onToggleSponsor: (Boolean) -> Unit,
    onUpdateSponsorText: (String) -> Unit,
    onPickSponsorLogo: () -> Unit,
    onClearSponsorLogo: () -> Unit,
    onToggleFouls: (Boolean) -> Unit,
    onToggleLowerThird: (Boolean) -> Unit,
    onUpdateLowerThirdText: (String) -> Unit,
) {
    // Live miniature scoreboard preview
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianBlack,
        border = BorderStroke(1.dp, SlateOutline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 12.dp),
        ) {
            ScoreboardGraphic(
                match = state.match,
                style = state.overlay.style,
                showFouls = state.overlay.showFouls,
            )
        }
    }

    ToggleRow(
        title = "Mostrar marcador en vivo",
        checked = state.overlay.showScoreboard,
        onCheckedChange = onToggleShowScoreboard,
    )

    SectionTitle(stringResource(R.string.section_scoreboard_style))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            ScoreboardStyle.MODERN to stringResource(R.string.style_modern),
            ScoreboardStyle.MINIMAL to stringResource(R.string.style_minimal),
            ScoreboardStyle.CLASSIC to stringResource(R.string.style_classic),
        ).forEach { (style, label) ->
            FilterChip(
                selected = state.overlay.style == style,
                onClick = { onUpdateStyle(style) },
                label = { Text(label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                    selectedLabelColor = PitchEmerald,
                ),
            )
        }
    }

    SectionTitle(stringResource(R.string.section_scoreboard_position))
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        listOf(
            ScoreboardPosition.TOP_LEFT to stringResource(R.string.pos_top_left),
            ScoreboardPosition.TOP_CENTER to stringResource(R.string.pos_top_center),
            ScoreboardPosition.BOTTOM_LEFT to stringResource(R.string.pos_bottom_left),
            ScoreboardPosition.BOTTOM_CENTER to stringResource(R.string.pos_bottom_center),
        ).forEach { (pos, label) ->
            FilterChip(
                selected = state.overlay.position == pos,
                onClick = { onUpdatePosition(pos) },
                label = { Text(label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                    selectedLabelColor = PitchEmerald,
                ),
            )
        }
    }

    ToggleRow(
        title = stringResource(R.string.label_show_fouls),
        checked = state.overlay.showFouls,
        onCheckedChange = onToggleFouls,
    )

    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_overlays))

    // Watermark card
    Surface(shape = RoundedCornerShape(16.dp), color = ObsidianContainer, modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
            ToggleRow(
                title = stringResource(R.string.label_watermark),
                checked = state.overlay.showWatermark,
                onCheckedChange = onToggleWatermark,
            )
            if (state.overlay.showWatermark) {
                OutlinedTextField(
                    value = state.overlay.watermarkText,
                    onValueChange = onUpdateWatermarkText,
                    label = { Text(stringResource(R.string.label_watermark_text)) },
                    singleLine = true,
                    colors = studioTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPickWatermarkLogo, border = BorderStroke(1.dp, SlateOutline)) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (state.overlay.watermarkLogoUri == null) "Logo del canal" else "Cambiar logo")
                    }
                    if (state.overlay.watermarkLogoUri != null) {
                        OutlinedButton(onClick = onClearWatermarkLogo, border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.4f))) {
                            Text(stringResource(R.string.action_remove_logo), color = LiveCrimson)
                        }
                    }
                }
            }
        }
    }

    // Sponsor card
    Surface(shape = RoundedCornerShape(16.dp), color = ObsidianContainer, modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
            ToggleRow(
                title = stringResource(R.string.label_sponsor),
                checked = state.overlay.showSponsor,
                onCheckedChange = onToggleSponsor,
            )
            if (state.overlay.showSponsor) {
                OutlinedTextField(
                    value = state.overlay.sponsorText,
                    onValueChange = onUpdateSponsorText,
                    label = { Text(stringResource(R.string.label_sponsor_text)) },
                    singleLine = true,
                    colors = studioTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPickSponsorLogo, border = BorderStroke(1.dp, SlateOutline)) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (state.overlay.sponsorLogoUri == null) stringResource(R.string.action_pick_logo) else "Cambiar imagen")
                    }
                    if (state.overlay.sponsorLogoUri != null) {
                        OutlinedButton(onClick = onClearSponsorLogo, border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.4f))) {
                            Text(stringResource(R.string.action_remove_logo), color = LiveCrimson)
                        }
                    }
                }
            }
        }
    }

    // Lower third (Zócalo)
    Surface(shape = RoundedCornerShape(16.dp), color = ObsidianContainer, modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
            ToggleRow(
                title = stringResource(R.string.label_lower_third),
                checked = state.overlay.showLowerThird,
                onCheckedChange = onToggleLowerThird,
            )
            OutlinedTextField(
                value = state.overlay.lowerThirdText,
                onValueChange = onUpdateLowerThirdText,
                placeholder = { Text(stringResource(R.string.label_lower_third_hint)) },
                singleLine = true,
                colors = studioTextFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun YoutubeEcoSetupTab(
    state: StudioUiState,
    onUpdateRtmpUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onSelectEnergyPreset: (EnergyPreset) -> Unit,
    onToggleAutoHideHud: (Boolean) -> Unit,
    onToggleLockLandscape: (Boolean) -> Unit,
    onStartBroadcast: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var showKey by remember { mutableStateOf(false) }
    var helpExpanded by remember { mutableStateOf(false) }

    SectionTitle(stringResource(R.string.section_youtube_rtmp))

    Surface(shape = RoundedCornerShape(16.dp), color = ObsidianContainer, modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(14.dp)) {
            // Quick RTMP vs RTMPS selector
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
                    label = { Text("YouTube RTMPS (SSL)") },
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

            // Expandable 3-step micro-guide
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { helpExpanded = !helpExpanded }
                    .padding(vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.youtube_help_title),
                    style = MaterialTheme.typography.bodySmall,
                    color = PitchEmerald,
                )
                Icon(
                    imageVector = if (helpExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = PitchEmerald,
                )
            }
            AnimatedVisibility(visible = helpExpanded) {
                Text(
                    text = stringResource(R.string.youtube_help_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = SoftSilver,
                )
            }

            if (state.streamSettings.isConfigured) {
                Button(
                    onClick = onStartBroadcast,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PitchEmerald,
                        contentColor = ObsidianBlack,
                    ),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sheet_go_live_button"),
                ) {
                    Icon(Icons.Filled.LiveTv, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_go_live),
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }

    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_energy_profile))

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EnergyPresetCard(
            title = stringResource(R.string.preset_eco_title),
            subtitle = stringResource(R.string.preset_eco_desc),
            selected = state.streamSettings.energyPreset == EnergyPreset.ECO,
            recommended = true,
            tag = "preset_eco",
            onClick = { onSelectEnergyPreset(EnergyPreset.ECO) },
        )
        EnergyPresetCard(
            title = stringResource(R.string.preset_balanced_title),
            subtitle = stringResource(R.string.preset_balanced_desc),
            selected = state.streamSettings.energyPreset == EnergyPreset.BALANCED,
            recommended = false,
            tag = "preset_balanced",
            onClick = { onSelectEnergyPreset(EnergyPreset.BALANCED) },
        )
        EnergyPresetCard(
            title = stringResource(R.string.preset_hd_title),
            subtitle = stringResource(R.string.preset_hd_desc),
            selected = state.streamSettings.energyPreset == EnergyPreset.FULL_HD,
            recommended = false,
            tag = "preset_hd",
            onClick = { onSelectEnergyPreset(EnergyPreset.FULL_HD) },
        )
    }

    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_behavior))

    ToggleRow(
        title = stringResource(R.string.label_auto_hide_hud),
        checked = state.streamSettings.autoHideHud,
        onCheckedChange = onToggleAutoHideHud,
    )
    ToggleRow(
        title = stringResource(R.string.label_landscape_lock),
        checked = state.streamSettings.lockLandscape,
        onCheckedChange = onToggleLockLandscape,
    )
}

@Composable
private fun EnergyPresetCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    recommended: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) PitchEmerald.copy(alpha = 0.14f) else ObsidianContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) PitchEmerald else SlateOutline,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.BatterySaver,
                contentDescription = null,
                tint = if (selected || recommended) PitchEmerald else SoftSilver,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) PitchEmerald else Color.White,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SoftSilver,
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = PitchEmerald,
                    modifier = Modifier.size(20.dp),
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
