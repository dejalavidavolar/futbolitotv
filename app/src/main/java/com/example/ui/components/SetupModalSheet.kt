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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.RestartAlt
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
import coil.compose.AsyncImage
import com.example.R
import com.example.model.EnergyPreset
import com.example.model.ScoreboardStyle
import com.example.model.SetupTab
import com.example.model.StreamSettings
import com.example.model.StudioUiState
import com.example.model.TeamInfo
import com.example.model.YouTubePrivacy
import com.example.ui.theme.JerseySwatches
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.SoftSilver

private enum class ImagePickTarget {
    HOME_LOGO,
    AWAY_LOGO,
    WATERMARK_LOGO,
}

/**
 * Clean 4-tab unified Setup Sheet:
 * 1. Partido (Rival + Reiniciar partido)
 * 2. Gráficos (6 TV scoreboard styles + Marca de canal)
 * 3. YouTube & Eco (Native Google account picker + YouTube Live + Energy presets)
 * 4. Mi equipo (Persistent Home team configuration)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupModalSheet(
    activeTab: SetupTab,
    state: StudioUiState,
    onSelectTab: (SetupTab) -> Unit,
    onDismiss: () -> Unit,
    onUpdateTeam: (isHome: Boolean, name: String?, abbr: String?, color: Long?, logoUri: String?, clearLogo: Boolean) -> Unit,
    onResetMatch: () -> Unit,
    onUpdateStyle: (ScoreboardStyle) -> Unit,
    onToggleShowScoreboard: (Boolean) -> Unit,
    onToggleWatermark: (Boolean) -> Unit,
    onUpdateWatermarkText: (String) -> Unit,
    onUpdateWatermarkLogo: (String?) -> Unit,
    onChooseYouTubeAccount: () -> Unit,
    onDisconnectYouTubeAccount: () -> Unit,
    onUpdateBroadcastTitle: (String) -> Unit,
    onSelectBroadcastPrivacy: (YouTubePrivacy) -> Unit,
    onUpdateRtmpUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onSelectEnergyPreset: (EnergyPreset) -> Unit,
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
                ImagePickTarget.HOME_LOGO -> onUpdateTeam(true, null, null, null, uri.toString(), false)
                ImagePickTarget.AWAY_LOGO -> onUpdateTeam(false, null, null, null, uri.toString(), false)
                ImagePickTarget.WATERMARK_LOGO -> onUpdateWatermarkLogo(uri.toString())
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
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            // Header row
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

            // 4 Segmented Pill Tabs: Partido | Gráficos | YouTube & Eco | Mi equipo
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
                        modifier = Modifier.weight(1.25f),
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

            // Scrollable Content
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
                        onUpdateRival = { name, abbr, color, logo, clear ->
                            onUpdateTeam(false, name, abbr, color, logo, clear)
                        },
                        onPickRivalLogo = { launchPhotoPicker(ImagePickTarget.AWAY_LOGO) },
                        onResetMatch = onResetMatch,
                    )
                    SetupTab.GRAPHICS -> GraphicsSetupTab(
                        state = state,
                        onUpdateStyle = onUpdateStyle,
                        onToggleShowScoreboard = onToggleShowScoreboard,
                        onToggleWatermark = onToggleWatermark,
                        onUpdateWatermarkText = onUpdateWatermarkText,
                        onPickWatermarkLogo = { launchPhotoPicker(ImagePickTarget.WATERMARK_LOGO) },
                        onClearWatermarkLogo = { onUpdateWatermarkLogo(null) },
                    )
                    SetupTab.YOUTUBE_ECO -> YoutubeEcoSetupTab(
                        state = state,
                        onChooseYouTubeAccount = onChooseYouTubeAccount,
                        onDisconnectYouTubeAccount = onDisconnectYouTubeAccount,
                        onUpdateBroadcastTitle = onUpdateBroadcastTitle,
                        onSelectBroadcastPrivacy = onSelectBroadcastPrivacy,
                        onUpdateRtmpUrl = onUpdateRtmpUrl,
                        onUpdateStreamKey = onUpdateStreamKey,
                        onSelectEnergyPreset = onSelectEnergyPreset,
                        onToggleAutoHideHud = onToggleAutoHideHud,
                        onStartBroadcast = {
                            onDismiss()
                            onStartBroadcast()
                        },
                    )
                    SetupTab.MY_TEAM -> MyTeamTab(
                        homeTeam = state.match.home,
                        onUpdateHome = { name, abbr, color, logo, clear ->
                            onUpdateTeam(true, name, abbr, color, logo, clear)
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
    onUpdateRival: (name: String?, abbr: String?, color: Long?, logoUri: String?, clearLogo: Boolean) -> Unit,
    onPickRivalLogo: () -> Unit,
    onResetMatch: () -> Unit,
) {
    SectionTitle(stringResource(R.string.section_rival_team))

    TeamEditorCard(
        label = stringResource(R.string.label_away_team),
        team = state.match.away,
        onNameChange = { onUpdateRival(it, null, null, null, false) },
        onAbbrChange = { onUpdateRival(null, it, null, null, false) },
        onColorSelect = { onUpdateRival(null, null, it, null, false) },
        onPickLogo = onPickRivalLogo,
        onClearLogo = { onUpdateRival(null, null, null, null, true) },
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
    onUpdateHome: (name: String?, abbr: String?, color: Long?, logoUri: String?, clearLogo: Boolean) -> Unit,
    onPickHomeLogo: () -> Unit,
) {
    SectionTitle(stringResource(R.string.section_my_team))
    Text(
        text = stringResource(R.string.subtitle_my_team),
        style = MaterialTheme.typography.bodySmall,
        color = SoftSilver,
    )

    TeamEditorCard(
        label = stringResource(R.string.label_home_team),
        team = homeTeam,
        onNameChange = { onUpdateHome(it, null, null, null, false) },
        onAbbrChange = { onUpdateHome(null, it, null, null, false) },
        onColorSelect = { onUpdateHome(null, null, it, null, false) },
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
    onColorSelect: (Long) -> Unit,
    onPickLogo: () -> Unit,
    onClearLogo: () -> Unit,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GraphicsSetupTab(
    state: StudioUiState,
    onUpdateStyle: (ScoreboardStyle) -> Unit,
    onToggleShowScoreboard: (Boolean) -> Unit,
    onToggleWatermark: (Boolean) -> Unit,
    onUpdateWatermarkText: (String) -> Unit,
    onPickWatermarkLogo: () -> Unit,
    onClearWatermarkLogo: () -> Unit,
) {
    // Live preview of the selected TV scoreboard style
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
            )
        }
    }

    ToggleRow(
        title = "Mostrar marcador en vivo",
        checked = state.overlay.showScoreboard,
        onCheckedChange = onToggleShowScoreboard,
    )

    SectionTitle(stringResource(R.string.section_scoreboard_style))

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        val styleItems = listOf(
            Triple(ScoreboardStyle.TNT_SPORTS, stringResource(R.string.style_tnt), Color(0xFF00D4FF)),
            Triple(ScoreboardStyle.ESPN, stringResource(R.string.style_espn), Color(0xFFD61920)),
            Triple(ScoreboardStyle.FOX_SPORTS, stringResource(R.string.style_fox), Color(0xFFFFB703)),
            Triple(ScoreboardStyle.LALIGA, stringResource(R.string.style_laliga), Color(0xFFFF4B44)),
            Triple(ScoreboardStyle.PREMIER_LEAGUE, stringResource(R.string.style_premier), Color(0xFF00FF85)),
            Triple(ScoreboardStyle.SERIE_A, stringResource(R.string.style_calcio), Color(0xFF0052CC)),
        )
        styleItems.forEach { (style, label, accent) ->
            val selected = state.overlay.style == style
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) accent.copy(alpha = 0.20f) else ObsidianContainer,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) accent else SlateOutline,
                ),
                modifier = Modifier
                    .testTag("style_${style.name.lowercase()}")
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onUpdateStyle(style) },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(accent),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) Color.White else SoftSilver,
                    )
                }
            }
        }
    }

    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_overlays))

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
}

@Composable
private fun YoutubeEcoSetupTab(
    state: StudioUiState,
    onChooseYouTubeAccount: () -> Unit,
    onDisconnectYouTubeAccount: () -> Unit,
    onUpdateBroadcastTitle: (String) -> Unit,
    onSelectBroadcastPrivacy: (YouTubePrivacy) -> Unit,
    onUpdateRtmpUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onSelectEnergyPreset: (EnergyPreset) -> Unit,
    onToggleAutoHideHud: (Boolean) -> Unit,
    onStartBroadcast: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var showKey by remember { mutableStateOf(false) }
    var manualExpanded by remember { mutableStateOf(state.streamSettings.hasManualKey && !state.youtubeAccount.isConnected) }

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
